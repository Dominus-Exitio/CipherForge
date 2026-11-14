package com.cipherforge.crypto

import java.io.InputStream
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.interfaces.ECKey
import java.security.interfaces.RSAKey
import java.security.spec.MGF1ParameterSpec
import java.security.spec.PSSParameterSpec

/**
 * Цифровые подписи. Подписывает владелец приватного ключа, проверить может любой,
 * у кого есть его публичный ключ. Подпись доказывает две вещи: автора (ключ) и то,
 * что текст/файл не изменён ни на бит.
 *
 *  - ECDSA P-256 + SHA-256 — для EC-ключей (тех же, что используются в ECDH);
 *  - RSA-PSS + SHA-256 (MGF1-SHA256, соль 32 байта) — для RSA-ключей. PSS — современная
 *    вероятностная схема, рекомендуемая вместо старой PKCS#1 v1.5.
 */
enum class SignatureAlgorithm(val label: String, val keyAlgorithm: KeyAlgorithm) {
    ECDSA_P256_SHA256("ECDSA-P256-SHA256", KeyAlgorithm.EC),
    RSA_PSS_SHA256("RSA-PSS-SHA256", KeyAlgorithm.RSA);

    fun newSignature(): Signature = when (this) {
        ECDSA_P256_SHA256 -> Signature.getInstance("SHA256withECDSA")
        RSA_PSS_SHA256 -> {
            // На Android (Conscrypt) алгоритм называется "SHA256withRSA/PSS",
            // в настольной Java — "RSASSA-PSS" с явными параметрами. Результат идентичен.
            try {
                Signature.getInstance("SHA256withRSA/PSS")
            } catch (e: Exception) {
                Signature.getInstance("RSASSA-PSS").apply {
                    setParameter(PSSParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, 32, 1))
                }
            }
        }
    }

    companion object {
        fun forKey(key: java.security.Key): SignatureAlgorithm = when (key) {
            is ECKey -> ECDSA_P256_SHA256
            is RSAKey -> RSA_PSS_SHA256
            else -> throw IllegalArgumentException("Ключ ${key.algorithm} не подходит для подписи")
        }

        fun byLabel(label: String): SignatureAlgorithm? = entries.firstOrNull { it.label.equals(label.trim(), ignoreCase = true) }
    }
}

object Signatures {
    private const val BUFFER = 64 * 1024

    fun sign(data: ByteArray, privateKey: PrivateKey): ByteArray {
        val s = SignatureAlgorithm.forKey(privateKey).newSignature()
        s.initSign(privateKey)
        s.update(data)
        return s.sign()
    }

    fun verify(data: ByteArray, signature: ByteArray, publicKey: PublicKey): Boolean {
        val s = SignatureAlgorithm.forKey(publicKey).newSignature()
        s.initVerify(publicKey)
        s.update(data)
        return runCatching { s.verify(signature) }.getOrDefault(false)
    }

    /** Подпись файла потоком — файл не загружается в память целиком. */
    fun sign(input: InputStream, privateKey: PrivateKey, onProgress: (Long) -> Unit = {}): ByteArray {
        val s = SignatureAlgorithm.forKey(privateKey).newSignature()
        s.initSign(privateKey)
        pump(input, onProgress) { buf, n -> s.update(buf, 0, n) }
        return s.sign()
    }

    fun verify(input: InputStream, signature: ByteArray, publicKey: PublicKey, onProgress: (Long) -> Unit = {}): Boolean {
        val s = SignatureAlgorithm.forKey(publicKey).newSignature()
        s.initVerify(publicKey)
        pump(input, onProgress) { buf, n -> s.update(buf, 0, n) }
        return runCatching { s.verify(signature) }.getOrDefault(false)
    }

    internal inline fun pump(input: InputStream, onProgress: (Long) -> Unit, consume: (ByteArray, Int) -> Unit) {
        val buf = ByteArray(BUFFER)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            if (n == 0) continue
            consume(buf, n)
            total += n
            onProgress(total)
        }
    }
}

/**
 * «Бронированный» текстовый формат подписи — его можно вставить в любой мессенджер или письмо.
 *
 * Подписанное сообщение:
 * ```
 * -----BEGIN CIPHERFORGE SIGNED MESSAGE-----
 * Привет! Встречаемся в 18:00.
 * -----BEGIN CIPHERFORGE SIGNATURE-----
 * Algorithm: ECDSA-P256-SHA256
 * Key: 3F2A 91C0 ...
 *
 * MEUCIQ...
 * -----END CIPHERFORGE SIGNATURE-----
 * ```
 * Отдельная подпись файла (.sig) — только блок SIGNATURE (плюс строка File: для удобства).
 *
 * Перед подписью текст нормализуется так же, как в OpenPGP cleartext signatures:
 * переводы строк → \n, пробелы в конце строк и пустые строки в конце убираются.
 * Иначе мессенджеры, которые «чистят» пробелы, ломали бы подпись.
 */
object SignatureArmor {
    private const val MSG_BEGIN = "-----BEGIN CIPHERFORGE SIGNED MESSAGE-----"
    private const val SIG_BEGIN = "-----BEGIN CIPHERFORGE SIGNATURE-----"
    private const val SIG_END = "-----END CIPHERFORGE SIGNATURE-----"

    data class ParsedSignature(
        val algorithm: SignatureAlgorithm?,
        val keyFingerprint: String?,
        val fileName: String?,
        val signature: ByteArray
    )

    data class ParsedSignedMessage(val message: String, val signature: ParsedSignature)

    fun canonicalize(text: String): String =
        text.replace("\r\n", "\n").replace('\r', '\n')
            .lines().joinToString("\n") { it.trimEnd() }
            .trimEnd('\n')

    fun canonicalBytes(text: String): ByteArray = canonicalize(text).toByteArray(Charsets.UTF_8)

    fun armorSignature(signature: ByteArray, publicKey: PublicKey, fileName: String? = null): String = buildString {
        appendLine(SIG_BEGIN)
        appendLine("Algorithm: ${SignatureAlgorithm.forKey(publicKey).label}")
        appendLine("Key: ${KeyCodec.fingerprint(publicKey)}")
        if (fileName != null) appendLine("File: ${fileName.replace("\n", " ")}")
        appendLine()
        appendLine(Encoding.encodeBase64Wrapped(signature))
        append(SIG_END)
    }

    /** Подписать текст и упаковать «сообщение + подпись» в один блок. */
    fun signMessage(message: String, privateKey: PrivateKey, publicKey: PublicKey): String {
        val canonical = canonicalize(message)
        val sig = Signatures.sign(canonical.toByteArray(Charsets.UTF_8), privateKey)
        return "$MSG_BEGIN\n$canonical\n${armorSignature(sig, publicKey)}"
    }

    fun isSignedMessage(text: String) = text.contains(MSG_BEGIN) && text.contains(SIG_BEGIN)
    fun isSignature(text: String) = text.contains(SIG_BEGIN) && text.contains(SIG_END)

    fun parseSignedMessage(text: String): ParsedSignedMessage {
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        val start = normalized.indexOf(MSG_BEGIN)
        val sigStart = normalized.indexOf(SIG_BEGIN)
        require(start >= 0 && sigStart > start) { "Не найден блок подписанного сообщения" }
        val body = normalized.substring(start + MSG_BEGIN.length, sigStart).removePrefix("\n")
        return ParsedSignedMessage(canonicalize(body), parseSignature(normalized.substring(sigStart)))
    }

    fun parseSignature(text: String): ParsedSignature {
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        val start = normalized.indexOf(SIG_BEGIN)
        val end = normalized.indexOf(SIG_END)
        require(start >= 0 && end > start) { "Не найден блок подписи (BEGIN/END CIPHERFORGE SIGNATURE)" }
        val lines = normalized.substring(start + SIG_BEGIN.length, end).lines().map { it.trim() }.filter { it.isNotEmpty() }
        var alg: SignatureAlgorithm? = null
        var fp: String? = null
        var file: String? = null
        val b64 = StringBuilder()
        for (line in lines) {
            when {
                line.startsWith("Algorithm:") -> alg = SignatureAlgorithm.byLabel(line.substringAfter(':'))
                line.startsWith("Key:") -> fp = line.substringAfter(':').trim()
                line.startsWith("File:") -> file = line.substringAfter(':').trim()
                else -> b64.append(line)
            }
        }
        require(b64.isNotEmpty()) { "Блок подписи пуст" }
        return ParsedSignature(alg, fp, file, Encoding.decodeBase64(b64.toString()))
    }
}
