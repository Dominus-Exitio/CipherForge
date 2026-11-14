package com.cipherforge.crypto

import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.AEADBadTagException

/**
 * Шифрование текста по паролю: «ввёл пароль — получил шифротекст».
 *
 * Под капотом: PBKDF2-HMAC-SHA256 (случайная соль) → 256-битный ключ → AES-256-GCM
 * или ChaCha20-Poly1305. Всё, что нужно для расшифровки, кроме пароля, лежит в самом
 * шифротексте, поэтому собеседнику достаточно знать пароль.
 *
 * Бинарный формат (затем base64):
 *   "CFP" | версия=1 | id алгоритма | итерации (4 байта, BE) | соль (16) | nonce (12) | шифротекст+тег
 * Весь заголовок (до шифротекста) передаётся в AEAD как AAD — подменить число итераций
 * или алгоритм незаметно нельзя.
 */
object PasswordCrypto {
    private val MAGIC = byteArrayOf('C'.code.toByte(), 'F'.code.toByte(), 'P'.code.toByte())
    private const val VERSION: Byte = 1
    private const val HEADER_SIZE = 3 + 1 + 1 + 4 + KeyDerivation.SALT_SIZE + AeadAlgorithm.NONCE_SIZE
    private val random = SecureRandom()

    data class Info(val algorithm: AeadAlgorithm, val iterations: Int)

    fun encrypt(
        plainText: String,
        password: CharArray,
        algorithm: AeadAlgorithm = AeadAlgorithm.AES_256_GCM,
        iterations: Int = KeyDerivation.DEFAULT_ITERATIONS
    ): String = Encoding.encodeBase64(encryptBytes(plainText.toByteArray(Charsets.UTF_8), password, algorithm, iterations))

    fun decrypt(encoded: String, password: CharArray): String =
        String(decryptBytes(Encoding.decodeBase64(encoded.trim()), password), Charsets.UTF_8)

    fun encryptBytes(
        plain: ByteArray,
        password: CharArray,
        algorithm: AeadAlgorithm = AeadAlgorithm.AES_256_GCM,
        iterations: Int = KeyDerivation.DEFAULT_ITERATIONS
    ): ByteArray {
        val salt = KeyDerivation.generateSalt()
        val nonce = ByteArray(AeadAlgorithm.NONCE_SIZE).also { random.nextBytes(it) }
        val header = ByteBuffer.allocate(HEADER_SIZE)
            .put(MAGIC).put(VERSION).put(algorithm.id).putInt(iterations).put(salt).put(nonce)
            .array()
        val key = KeyDerivation.deriveKeyBytes(password, salt, iterations)
        try {
            return header + algorithm.seal(key, nonce, plain, header)
        } finally {
            key.fill(0)
        }
    }

    fun decryptBytes(data: ByteArray, password: CharArray): ByteArray {
        val info = inspect(data) ?: throw IllegalArgumentException("Это не шифротекст CipherForge (зашифрованный паролем)")
        require(data.size >= HEADER_SIZE + AeadAlgorithm.TAG_SIZE) { "Шифротекст обрезан" }
        val header = data.copyOfRange(0, HEADER_SIZE)
        val salt = header.copyOfRange(9, 9 + KeyDerivation.SALT_SIZE)
        val nonce = header.copyOfRange(9 + KeyDerivation.SALT_SIZE, HEADER_SIZE)
        val key = KeyDerivation.deriveKeyBytes(password, salt, info.iterations)
        try {
            return info.algorithm.open(key, nonce, data.copyOfRange(HEADER_SIZE, data.size), header)
        } catch (e: AEADBadTagException) {
            throw WrongPasswordException()
        } finally {
            key.fill(0)
        }
    }

    /** Читает заголовок без пароля: можно показать пользователю, чем и как зашифровано. */
    fun inspect(data: ByteArray): Info? {
        if (data.size < HEADER_SIZE) return null
        if (!data.copyOfRange(0, 3).contentEquals(MAGIC) || data[3] != VERSION) return null
        val alg = runCatching { AeadAlgorithm.byId(data[4]) }.getOrNull() ?: return null
        val iterations = ByteBuffer.wrap(data, 5, 4).int
        if (iterations !in KeyDerivation.MIN_ITERATIONS..KeyDerivation.MAX_ITERATIONS) return null
        return Info(alg, iterations)
    }

    fun inspect(encoded: String): Info? =
        runCatching { inspect(Encoding.decodeBase64(encoded.trim())) }.getOrNull()
}

class WrongPasswordException : Exception("Неверный пароль или данные повреждены")
