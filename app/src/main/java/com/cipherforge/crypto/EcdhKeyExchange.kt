package com.cipherforge.crypto

import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.spec.ECGenParameterSpec
import javax.crypto.KeyAgreement

/**
 * ECDH (Elliptic Curve Diffie-Hellman) — обмен ключами на эллиптической кривой P-256.
 *
 * Сама ECC данные не шифрует. Два участника обмениваются публичными ключами по открытому
 * каналу, и каждый независимо вычисляет один и тот же общий секрет — по сети он не идёт.
 * Из секрета через HKDF выводится 256-битный ключ, которым шифруется переписка.
 *
 * Изменение относительно первой версии: вместо голого SHA-256(secret) используется
 * HKDF-SHA256, в который «вшиты» оба публичных ключа (salt) и метка протокола (info).
 * Это стандартная практика (так делают TLS 1.3, Signal): ключ привязан к конкретной паре.
 */
object EcdhKeyExchange {
    private const val CURVE = "secp256r1"
    private val INFO = "CipherForge ECDH v2 / AEAD key".toByteArray()

    fun generateKeyPair(): KeyPair {
        val gen = KeyPairGenerator.getInstance("EC")
        gen.initialize(ECGenParameterSpec(CURVE))
        return gen.generateKeyPair()
    }

    /** Каждая сторона вызывает это со своим приватным ключом и публичным ключом собеседника. */
    fun deriveSharedKey(myPrivateKey: PrivateKey, myPublicKey: PublicKey, theirPublicKey: PublicKey): ByteArray {
        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(myPrivateKey)
        agreement.doPhase(theirPublicKey, true)
        val sharedSecret = agreement.generateSecret()
        try {
            return KeyDerivation.hkdfSha256(sharedSecret, transcript(myPublicKey, theirPublicKey), INFO, 32)
        } finally {
            sharedSecret.fill(0)
        }
    }

    /** Хеш двух публичных ключей в каноническом (отсортированном) порядке — одинаков у обеих сторон. */
    private fun transcript(a: PublicKey, b: PublicKey): ByteArray {
        val ea = a.encoded
        val eb = b.encoded
        val (first, second) = if (compare(ea, eb) <= 0) ea to eb else eb to ea
        return MessageDigest.getInstance("SHA-256").digest(first + second)
    }

    private fun compare(a: ByteArray, b: ByteArray): Int {
        for (i in 0 until minOf(a.size, b.size)) {
            val d = (a[i].toInt() and 0xFF) - (b[i].toInt() and 0xFF)
            if (d != 0) return d
        }
        return a.size - b.size
    }

    /**
     * «Код безопасности» как в Signal/WhatsApp: 12 цифр, одинаковые на обоих телефонах.
     * Сверьте их голосом или при встрече — если совпали, посредника (MITM) между вами нет.
     */
    fun safetyCode(a: PublicKey, b: PublicKey): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(transcript(a, b))
        val number = BigInteger(1, digest.copyOfRange(0, 8)).mod(BigInteger.TEN.pow(12))
        return number.toString().padStart(12, '0').chunked(4).joinToString(" ")
    }
}
