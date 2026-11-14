package com.cipherforge.crypto

import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.spec.MGF1ParameterSpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource

/**
 * RSA сам по себе умеет шифровать только короткие данные (для 2048 бит + OAEP-SHA256 —
 * максимум ~190 байт), поэтому для реальных сообщений используется гибридная схема:
 * сообщение шифруется AES-256-GCM случайным одноразовым ключом, а сам этот AES-ключ
 * шифруется («оборачивается») RSA публичным ключом получателя.
 */
object RsaCipher {
    const val DEFAULT_KEY_SIZE = 2048
    private const val TRANSFORMATION = "RSA/ECB/OAEPWithSHA-256AndMGF1Padding"

    private val oaepParams = OAEPParameterSpec(
        "SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT
    )

    fun generateKeyPair(bits: Int = DEFAULT_KEY_SIZE): KeyPair {
        val gen = KeyPairGenerator.getInstance("RSA")
        gen.initialize(bits)
        return gen.generateKeyPair()
    }

    /** RSA-OAEP: зашифровать короткий секрет (ключ) публичным ключом. */
    fun wrapKey(secret: ByteArray, publicKey: PublicKey): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, publicKey, oaepParams)
        return cipher.doFinal(secret)
    }

    fun unwrapKey(wrapped: ByteArray, privateKey: PrivateKey): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, privateKey, oaepParams)
        return cipher.doFinal(wrapped)
    }

    /** Формат результата: base64(RSA-зашифрованный AES-ключ) + "." + base64(nonce + AES-шифротекст). */
    fun encryptHybrid(plainText: String, recipientPublicKey: PublicKey): String {
        val aesKey = RawKeyCipher.generateKey()
        try {
            val cipherText = RawKeyCipher.encrypt(AeadAlgorithm.AES_256_GCM, plainText, aesKey)
            val encryptedKey = wrapKey(aesKey, recipientPublicKey)
            return Base64.getEncoder().encodeToString(encryptedKey) + "." + cipherText
        } finally {
            aesKey.fill(0)
        }
    }

    fun decryptHybrid(payload: String, myPrivateKey: PrivateKey): String {
        val parts = payload.trim().split(".", limit = 2)
        require(parts.size == 2) { "Некорректный формат: ожидается «ключ.шифротекст»" }
        val (encryptedKeyB64, cipherText) = parts
        val aesKeyBytes = try {
            unwrapKey(Encoding.decodeBase64(encryptedKeyB64), myPrivateKey)
        } catch (e: Exception) {
            throw IllegalArgumentException("Сообщение зашифровано не для этого ключа")
        }
        try {
            return RawKeyCipher.decrypt(AeadAlgorithm.AES_256_GCM, cipherText, aesKeyBytes)
        } finally {
            aesKeyBytes.fill(0)
        }
    }

    /** Грубая проверка «похоже на RSA-сообщение CipherForge». */
    fun looksLikeHybrid(text: String): Boolean {
        val parts = text.trim().split(".")
        return parts.size == 2 && parts.all { it.length > 40 && runCatching { Encoding.decodeBase64(it) }.isSuccess }
    }
}
