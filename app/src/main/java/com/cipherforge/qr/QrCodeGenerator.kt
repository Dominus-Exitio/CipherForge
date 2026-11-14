package com.cipherforge.qr

import android.graphics.Bitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/**
 * Генерация QR-кода из строки (публичный ключ, короткий шифротекст).
 *
 * Отличия от первой версии: пиксели заполняются одним массивом (setPixels) вместо
 * 262 144 вызовов setPixel — в десятки раз быстрее; цвета — чернила на пергаменте;
 * уровень коррекции подбирается по длине (длинные строки — уровень L, чтобы влезли).
 */
object QrCodeGenerator {
    private const val INK = 0xFF0E121B.toInt()
    private const val PAPER = 0xFFFBF7EE.toInt()

    fun generate(text: String, size: Int = 640): Bitmap {
        val level = if (text.length > 600) ErrorCorrectionLevel.L else ErrorCorrectionLevel.M
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to level,
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.MARGIN to 2
        )
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints)
        val w = matrix.width
        val h = matrix.height
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            val offset = y * w
            for (x in 0 until w) pixels[offset + x] = if (matrix[x, y]) INK else PAPER
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { setPixels(pixels, 0, w, 0, 0, w, h) }
    }
}
