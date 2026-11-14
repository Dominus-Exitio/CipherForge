package com.cipherforge.crypto

import java.security.KeyFactory
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.interfaces.ECPublicKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/** Тип асимметричного ключа: RSA (шифрование + подписи RSA-PSS) или EC P-256 (ECDH + ECDSA). */
enum class KeyAlgorithm(val jcaName: String, val label: String) {
    RSA("RSA", "RSA"),
    EC("EC", "EC P-256");

    companion object {
        fun of(name: String): KeyAlgorithm = entries.first { it.name == name || it.jcaName == name }
    }
}

/**
 * Кодирование ключей в строки для хранения и передачи (QR-код, сообщение, файл).
 *
 * Формат обмена публичным ключом: `CFKEY1:<RSA|EC>:<base64 X.509>`.
 * Префикс позволяет сразу понять тип ключа. Для совместимости принимается и
 * «голый» base64 из первой версии приложения — тип тогда определяется перебором.
 */
object KeyCodec {
    private const val SHARE_PREFIX = "CFKEY1"

    fun encodePublicKey(key: PublicKey): String = Base64.getEncoder().encodeToString(key.encoded)
    fun encodePrivateKey(key: PrivateKey): String = Base64.getEncoder().encodeToString(key.encoded)

    fun decodePublicKey(base64: String, algorithm: String): PublicKey =
        KeyFactory.getInstance(algorithm).generatePublic(X509EncodedKeySpec(Encoding.decodeBase64(base64)))

    fun decodePrivateKey(base64: String, algorithm: String): PrivateKey =
        decodePrivateKey(Encoding.decodeBase64(base64), algorithm)

    fun decodePrivateKey(bytes: ByteArray, algorithm: String): PrivateKey =
        KeyFactory.getInstance(algorithm).generatePrivate(PKCS8EncodedKeySpec(bytes))

    fun algorithmOf(key: PublicKey): KeyAlgorithm = when (key) {
        is RSAPublicKey -> KeyAlgorithm.RSA
        is ECPublicKey -> KeyAlgorithm.EC
        else -> KeyAlgorithm.of(key.algorithm)
    }

    /** Строка для QR-кода / отправки собеседнику. */
    fun toShareString(key: PublicKey): String = "$SHARE_PREFIX:${algorithmOf(key).name}:${encodePublicKey(key)}"

    data class ParsedPublicKey(val key: PublicKey, val algorithm: KeyAlgorithm)

    /** Разбирает ключ в формате CFKEY1 или голый base64. Бросает IllegalArgumentException с понятным текстом. */
    fun parsePublicKey(input: String): ParsedPublicKey {
        val text = input.trim()
        require(text.isNotEmpty()) { "Ключ не указан" }
        if (text.startsWith("$SHARE_PREFIX:")) {
            val parts = text.split(":", limit = 3)
            require(parts.size == 3) { "Повреждённая строка ключа" }
            val alg = runCatching { KeyAlgorithm.of(parts[1]) }.getOrNull()
                ?: throw IllegalArgumentException("Неизвестный тип ключа: ${parts[1]}")
            val key = runCatching { decodePublicKey(parts[2], alg.jcaName) }.getOrNull()
                ?: throw IllegalArgumentException("Не удалось прочитать $alg-ключ")
            return ParsedPublicKey(key, alg)
        }
        for (alg in KeyAlgorithm.entries) {
            val key = runCatching { decodePublicKey(text, alg.jcaName) }.getOrNull()
            if (key != null) return ParsedPublicKey(key, alg)
        }
        throw IllegalArgumentException("Это не похоже на публичный ключ")
    }

    /** Полный SHA-256 от закодированного публичного ключа. */
    fun fingerprintBytes(key: PublicKey): ByteArray = MessageDigest.getInstance("SHA-256").digest(key.encoded)

    /**
     * Отпечаток для сверки глазами: первые 10 байт SHA-256 в виде "AB12 CD34 EF56 7890 1A2B".
     * Если отпечатки у тебя и у собеседника совпадают — ключ не подменили по дороге.
     */
    fun fingerprint(key: PublicKey): String = formatFingerprint(fingerprintBytes(key))

    fun formatFingerprint(bytes: ByteArray): String =
        Encoding.toHex(bytes.copyOfRange(0, minOf(10, bytes.size))).uppercase().chunked(4).joinToString(" ")

    /** Короткий идентификатор ключа (8 байт) — пишется в заголовки файлов и подписей. */
    fun keyId(key: PublicKey): ByteArray = fingerprintBytes(key).copyOfRange(0, 8)

    fun keySizeDescription(key: PublicKey): String = when (key) {
        is RSAPublicKey -> "RSA-${key.modulus.bitLength()}"
        is ECPublicKey -> "EC P-${key.params.curve.field.fieldSize}"
        else -> key.algorithm
    }
}
