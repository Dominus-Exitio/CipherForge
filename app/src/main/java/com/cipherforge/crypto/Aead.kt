package com.cipherforge.crypto

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * AEAD-алгоритмы (Authenticated Encryption with Associated Data): шифрование + проверка
 * целостности одним действием. Если хоть один бит шифротекста или «связанных данных» (AAD)
 * изменён, расшифровка падает с ошибкой, а не выдаёт мусор.
 *
 * Оба алгоритма используют 256-битный ключ, 96-битный nonce и 128-битный тег.
 *  - AES-256-GCM — стандарт; на большинстве ARMv8-телефонов ускорен аппаратно.
 *  - ChaCha20-Poly1305 — потоковый шифр Бернштейна; быстр в чисто программной реализации.
 *    На Android доступен с API 28 (Conscrypt), поэтому проверяем [isSupported].
 */
enum class AeadAlgorithm(val id: Byte, val label: String) {
    AES_256_GCM(1, "AES-256-GCM"),
    CHACHA20_POLY1305(2, "ChaCha20-Poly1305");

    val keySizeBytes: Int get() = 32

    /** Разные провайдеры называют ChaCha20 по-разному: JDK — "ChaCha20-Poly1305", Conscrypt — "ChaCha20/Poly1305/NoPadding". */
    private val transformations: List<String>
        get() = when (this) {
            AES_256_GCM -> listOf("AES/GCM/NoPadding")
            CHACHA20_POLY1305 -> listOf("ChaCha20/Poly1305/NoPadding", "ChaCha20-Poly1305")
        }

    private val keyAlgorithm: String
        get() = when (this) {
            AES_256_GCM -> "AES"
            CHACHA20_POLY1305 -> "ChaCha20"
        }

    val isSupported: Boolean by lazy { runCatching { newCipher() }.isSuccess }

    fun newCipher(): Cipher {
        var last: Exception? = null
        for (t in transformations) {
            try {
                return Cipher.getInstance(t)
            } catch (e: Exception) {
                last = e
            }
        }
        throw UnsupportedOperationException("$label не поддерживается на этом устройстве", last)
    }

    fun keySpec(key: ByteArray): SecretKeySpec = SecretKeySpec(key, keyAlgorithm)

    private fun params(nonce: ByteArray) = when (this) {
        AES_256_GCM -> GCMParameterSpec(TAG_BITS, nonce)
        CHACHA20_POLY1305 -> IvParameterSpec(nonce)
    }

    /** Возвращает ciphertext||tag. */
    fun seal(key: ByteArray, nonce: ByteArray, plain: ByteArray, aad: ByteArray? = null): ByteArray {
        val c = newCipher()
        c.init(Cipher.ENCRYPT_MODE, keySpec(key), params(nonce))
        if (aad != null) c.updateAAD(aad)
        return c.doFinal(plain)
    }

    /** Бросает javax.crypto.AEADBadTagException, если ключ неверный или данные изменены. */
    fun open(key: ByteArray, nonce: ByteArray, sealed: ByteArray, aad: ByteArray? = null): ByteArray {
        val c = newCipher()
        c.init(Cipher.DECRYPT_MODE, keySpec(key), params(nonce))
        if (aad != null) c.updateAAD(aad)
        return c.doFinal(sealed)
    }

    companion object {
        const val NONCE_SIZE = 12
        const val TAG_SIZE = 16
        private const val TAG_BITS = 128

        fun byId(id: Byte): AeadAlgorithm =
            entries.firstOrNull { it.id == id } ?: throw IllegalArgumentException("Неизвестный алгоритм шифрования ($id)")

        fun supported(): List<AeadAlgorithm> = entries.filter { it.isSupported }
    }
}

/**
 * Шифрование «сырым» ключом (без пароля): формат base64(nonce || ciphertext || tag).
 * Для AES формат совпадает с [AesCipher], поэтому старые шифротексты по-прежнему читаются.
 */
object RawKeyCipher {
    private val random = SecureRandom()

    fun generateKey(): ByteArray = ByteArray(32).also { random.nextBytes(it) }

    fun encrypt(alg: AeadAlgorithm, plainText: String, key: ByteArray): String {
        val nonce = ByteArray(AeadAlgorithm.NONCE_SIZE).also { random.nextBytes(it) }
        val sealed = alg.seal(key, nonce, plainText.toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(nonce + sealed)
    }

    fun decrypt(alg: AeadAlgorithm, encoded: String, key: ByteArray): String {
        val data = Encoding.decodeBase64(encoded)
        require(data.size >= AeadAlgorithm.NONCE_SIZE + AeadAlgorithm.TAG_SIZE) { "Шифротекст слишком короткий" }
        val nonce = data.copyOfRange(0, AeadAlgorithm.NONCE_SIZE)
        val body = data.copyOfRange(AeadAlgorithm.NONCE_SIZE, data.size)
        return String(alg.open(key, nonce, body), Charsets.UTF_8)
    }

    fun keyToString(key: ByteArray): String = Base64.getEncoder().encodeToString(key)

    fun keyFromString(s: String): ByteArray {
        val bytes = Encoding.decodeBase64(s)
        require(bytes.size == 32) { "Ключ должен быть 256-битным (32 байта в base64), сейчас ${bytes.size} байт" }
        return bytes
    }
}

/**
 * AES-256-GCM с ключом SecretKey — используется хранилищем заметок.
 * Формат прежний: base64(iv + ciphertext+tag), поэтому существующие заметки читаются.
 */
object AesCipher {
    fun generateKey(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    fun encrypt(plainText: String, key: SecretKey): String =
        RawKeyCipher.encrypt(AeadAlgorithm.AES_256_GCM, plainText, key.encoded)

    fun decrypt(encoded: String, key: SecretKey): String =
        RawKeyCipher.decrypt(AeadAlgorithm.AES_256_GCM, encoded, key.encoded)

    fun keyToString(key: SecretKey): String = Base64.getEncoder().encodeToString(key.encoded)
    fun keyFromString(s: String): SecretKey = SecretKeySpec(RawKeyCipher.keyFromString(s), "AES")
}
