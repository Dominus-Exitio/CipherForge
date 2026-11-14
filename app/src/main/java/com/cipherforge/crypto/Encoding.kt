package com.cipherforge.crypto

import java.nio.ByteBuffer
import java.util.Base64

/** Вспомогательные кодировки: hex, «терпимый» base64, упаковка чисел. */
object Encoding {
    private const val HEX = "0123456789abcdef"

    fun toHex(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            sb.append(HEX[v ushr 4]).append(HEX[v and 0x0F])
        }
        return sb.toString()
    }

    /** Принимает hex с пробелами, двоеточиями и в любом регистре: "AB:CD ef". */
    fun fromHex(s: String): ByteArray {
        val clean = s.filter { !it.isWhitespace() && it != ':' && it != '-' }.lowercase()
        require(clean.length % 2 == 0) { "Нечётная длина hex-строки" }
        require(clean.all { it in HEX }) { "Строка содержит не-hex символы" }
        return ByteArray(clean.length / 2) { i ->
            ((HEX.indexOf(clean[2 * i]) shl 4) or HEX.indexOf(clean[2 * i + 1])).toByte()
        }
    }

    fun isHex(s: String): Boolean {
        val clean = s.filter { !it.isWhitespace() && it != ':' }
        return clean.isNotEmpty() && clean.length % 2 == 0 && clean.all { it.lowercaseChar() in HEX }
    }

    /**
     * Base64, устойчивый к тому, что делают мессенджеры: переносы строк, пробелы,
     * URL-safe алфавит (- и _), потерянные '=' в конце.
     */
    fun decodeBase64(s: String): ByteArray {
        var clean = s.filter { !it.isWhitespace() }.replace('-', '+').replace('_', '/')
        val pad = (4 - clean.length % 4) % 4
        if (pad in 1..2) clean += "=".repeat(pad)
        return try {
            Base64.getDecoder().decode(clean)
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("Строка не является корректным base64")
        }
    }

    fun encodeBase64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    /** Base64 с переносом каждые [width] символов — для «бронированных» блоков подписи. */
    fun encodeBase64Wrapped(bytes: ByteArray, width: Int = 64): String =
        encodeBase64(bytes).chunked(width).joinToString("\n")

    fun intToBytes(v: Int): ByteArray = ByteBuffer.allocate(4).putInt(v).array()
    fun shortToBytes(v: Int): ByteArray = byteArrayOf((v ushr 8).toByte(), v.toByte())
}
