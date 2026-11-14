package com.cipherforge.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.cipherforge.crypto.Encoding
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Обёртка над Android Keystore — системным хранилищем ключей (на большинстве телефонов
 * аппаратным: TEE или отдельный чип StrongBox).
 *
 * Здесь живёт один AES-256 ключ, который НИКОГДА не покидает Keystore: приложение
 * не может его прочитать, только попросить систему зашифровать/расшифровать им данные.
 * Им шифруются приватные RSA/EC-ключи пользователя перед сохранением в базу.
 */
object KeystoreWrapper {
    private const val PROVIDER = "AndroidKeyStore"
    private const val ALIAS = "cipherforge_key_wrap_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_SIZE = 12

    @Synchronized
    private fun masterKey(): SecretKey {
        val ks = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    /** Результат: base64(iv || ciphertext || tag). IV генерирует сам Keystore. */
    fun wrap(data: ByteArray): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, masterKey())
        return Encoding.encodeBase64(cipher.iv + cipher.doFinal(data))
    }

    fun unwrap(encoded: String): ByteArray {
        val data = Encoding.decodeBase64(encoded)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, masterKey(), GCMParameterSpec(128, data, 0, IV_SIZE))
        return cipher.doFinal(data, IV_SIZE, data.size - IV_SIZE)
    }
}
