package com.cipherforge.crypto

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Вывод ключей.
 *
 * 1. PBKDF2-HMAC-SHA256 — ключ из пароля человека. Пароль намеренно «прокручивается»
 *    сотни тысяч раз, чтобы каждая попытка подбора стоила атакующему дорого.
 *    Число итераций сохраняется рядом с солью (в хранилище и в заголовке шифротекста),
 *    поэтому его можно увеличивать, не ломая старые данные.
 *
 *    Уточнение: рекомендация OWASP (2023) для PBKDF2-HMAC-SHA256 — 600 000 итераций
 *    (210 000 — это рекомендация для PBKDF2-HMAC-SHA512). Хранилища, созданные первой
 *    версией приложения, продолжают работать со своими 210 000 итераций.
 *
 *    Почему не Argon2: его нет в стандартной библиотеке Android, нужна внешняя
 *    зависимость. Замена затронет только эту функцию.
 *
 * 2. HKDF-SHA256 (RFC 5869) — ключ из уже случайного секрета (например, общего секрета ECDH).
 */
object KeyDerivation {
    private const val ALGO = "PBKDF2WithHmacSHA256"
    const val LEGACY_ITERATIONS = 210_000
    const val DEFAULT_ITERATIONS = 600_000
    const val MIN_ITERATIONS = 10_000
    const val MAX_ITERATIONS = 10_000_000
    private const val KEY_LENGTH_BITS = 256
    const val SALT_SIZE = 16

    private val random = SecureRandom()

    fun generateSalt(): ByteArray = ByteArray(SALT_SIZE).also { random.nextBytes(it) }

    fun deriveKeyBytes(password: CharArray, salt: ByteArray, iterations: Int = DEFAULT_ITERATIONS): ByteArray {
        require(iterations in MIN_ITERATIONS..MAX_ITERATIONS) { "Недопустимое число итераций PBKDF2: $iterations" }
        val spec = PBEKeySpec(password, salt, iterations, KEY_LENGTH_BITS)
        try {
            return SecretKeyFactory.getInstance(ALGO).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int = LEGACY_ITERATIONS): SecretKeySpec =
        SecretKeySpec(deriveKeyBytes(password, salt, iterations), "AES")

    fun saltToString(salt: ByteArray): String = Base64.getEncoder().encodeToString(salt)
    fun saltFromString(s: String): ByteArray = Base64.getDecoder().decode(s)

    /** HKDF-SHA256: extract + expand. */
    fun hkdfSha256(ikm: ByteArray, salt: ByteArray?, info: ByteArray, length: Int = 32): ByteArray {
        require(length in 1..255 * 32)
        val mac = Mac.getInstance("HmacSHA256")
        val realSalt = if (salt == null || salt.isEmpty()) ByteArray(32) else salt
        mac.init(SecretKeySpec(realSalt, "HmacSHA256"))
        val prk = mac.doFinal(ikm)

        mac.init(SecretKeySpec(prk, "HmacSHA256"))
        val out = ByteArray(length)
        var t = ByteArray(0)
        var pos = 0
        var counter = 1
        while (pos < length) {
            mac.update(t)
            mac.update(info)
            mac.update(counter.toByte())
            t = mac.doFinal()
            val n = minOf(t.size, length - pos)
            System.arraycopy(t, 0, out, pos, n)
            pos += n
            counter++
        }
        return out
    }
}
