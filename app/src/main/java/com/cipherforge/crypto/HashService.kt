package com.cipherforge.crypto

import java.io.InputStream
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Хеш-функции и HMAC.
 *
 * Хеш — «отпечаток» данных фиксированной длины: изменение одного бита входа меняет
 * примерно половину бит результата. Им проверяют, что скачанный файл совпадает с
 * оригиналом (контрольная сумма на сайте). HMAC — хеш с секретным ключом: подделать
 * его без ключа нельзя, поэтому он подтверждает и целостность, и источник.
 *
 * MD5 и SHA-1 оставлены только для сверки со старыми контрольными суммами — для
 * безопасности они непригодны (для обоих найдены практические коллизии).
 */
enum class HashAlgorithm(val label: String, val jcaName: String, val hmacName: String?, val digestBytes: Int, val legacy: Boolean = false) {
    MD5("MD5", "MD5", "HmacMD5", 16, legacy = true),
    SHA1("SHA-1", "SHA-1", "HmacSHA1", 20, legacy = true),
    SHA256("SHA-256", "SHA-256", "HmacSHA256", 32),
    SHA384("SHA-384", "SHA-384", "HmacSHA384", 48),
    SHA512("SHA-512", "SHA-512", "HmacSHA512", 64),
    SHA3_256("SHA3-256", "SHA3-256", "HmacSHA3-256", 32);

    val isSupported: Boolean by lazy { runCatching { MessageDigest.getInstance(jcaName) }.isSuccess }
    val isHmacSupported: Boolean by lazy { hmacName != null && runCatching { Mac.getInstance(hmacName) }.isSuccess }

    companion object {
        fun supported() = entries.filter { it.isSupported }

        /** Угадывает алгоритм по длине контрольной суммы (hex). SHA-256 и SHA3-256 различить нельзя. */
        fun guessByHexLength(hexLength: Int): List<HashAlgorithm> =
            supported().filter { it.digestBytes * 2 == hexLength }
    }
}

object HashService {

    fun digest(data: ByteArray, alg: HashAlgorithm): ByteArray = MessageDigest.getInstance(alg.jcaName).digest(data)

    /** Несколько хешей за ОДИН проход по файлу — большой файл читается один раз. */
    fun digestMany(input: InputStream, algorithms: Collection<HashAlgorithm>, onProgress: (Long) -> Unit = {}): Map<HashAlgorithm, ByteArray> {
        val digests = algorithms.associateWith { MessageDigest.getInstance(it.jcaName) }
        Signatures.pump(input, onProgress) { buf, n -> digests.values.forEach { it.update(buf, 0, n) } }
        return digests.mapValues { it.value.digest() }
    }

    fun hmac(key: ByteArray, data: ByteArray, alg: HashAlgorithm): ByteArray {
        val mac = newMac(key, alg)
        return mac.doFinal(data)
    }

    fun hmac(key: ByteArray, input: InputStream, alg: HashAlgorithm, onProgress: (Long) -> Unit = {}): ByteArray {
        val mac = newMac(key, alg)
        Signatures.pump(input, onProgress) { buf, n -> mac.update(buf, 0, n) }
        return mac.doFinal()
    }

    private fun newMac(key: ByteArray, alg: HashAlgorithm): Mac {
        val name = alg.hmacName ?: throw IllegalArgumentException("HMAC для ${alg.label} не поддерживается")
        require(key.isNotEmpty()) { "Ключ HMAC не может быть пустым" }
        return Mac.getInstance(name).apply { init(SecretKeySpec(key, name)) }
    }

    /**
     * Извлекает ожидаемую сумму из того, что вставил пользователь: голый hex,
     * строка формата `sha256sum` ("abc123…  file.zip"), hex с пробелами/двоеточиями или base64.
     */
    fun parseExpected(input: String): ByteArray? {
        val text = input.trim()
        if (text.isEmpty()) return null
        val firstToken = text.split(Regex("\\s+")).first()
        if (Encoding.isHex(firstToken) && firstToken.length >= 32) return Encoding.fromHex(firstToken)
        if (Encoding.isHex(text)) return Encoding.fromHex(text)
        return runCatching { Encoding.decodeBase64(text) }.getOrNull()?.takeIf { it.size >= 16 }
    }

    /** Сравнение за постоянное время (не выдаёт по таймингу, сколько байт совпало). */
    fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean = MessageDigest.isEqual(a, b)
}
