package com.cipherforge.util

import java.util.Locale
import kotlin.math.abs

/** Форматирование чисел, размеров и длительностей по-русски (чистый Kotlin, без Android). */
object Format {

    /** Склонение: plural(5, "файл", "файла", "файлов") → "файлов". */
    fun plural(n: Long, one: String, few: String, many: String): String {
        val v = abs(n) % 100
        val v1 = v % 10
        return when {
            v in 11..19 -> many
            v1 == 1L -> one
            v1 in 2..4 -> few
            else -> many
        }
    }

    fun bytes(size: Long): String {
        if (size < 0) return "размер неизвестен"
        if (size < 1024) return "$size Б"
        val units = listOf("КБ", "МБ", "ГБ", "ТБ")
        var v = size.toDouble() / 1024
        var i = 0
        while (v >= 1024 && i < units.lastIndex) {
            v /= 1024; i++
        }
        return String.format(Locale.US, if (v < 10) "%.2f %s" else "%.1f %s", v, units[i]).replace('.', ',')
    }

    fun decimal(v: Double, digits: Int = 1): String = String.format(Locale.US, "%.${digits}f", v).replace('.', ',')

    /** Большие числа с разделителем разрядов: 600000 → "600 000". */
    fun grouped(n: Long): String = String.format(Locale.US, "%,d", n).replace(',', ' ')

    /** Время подбора пароля: от «мгновенно» до «дольше возраста Вселенной». */
    fun duration(seconds: Double): String {
        if (seconds.isNaN()) return "—"
        if (seconds < 1) return "мгновенно"
        val minute = 60.0
        val hour = 3600.0
        val day = 86400.0
        val month = day * 30.44
        val year = day * 365.25
        fun fmt(v: Double, one: String, few: String, many: String): String {
            val n = v.toLong()
            return "$n ${plural(n, one, few, many)}"
        }
        return when {
            seconds < minute -> fmt(seconds, "секунда", "секунды", "секунд")
            seconds < hour -> fmt(seconds / minute, "минута", "минуты", "минут")
            seconds < day -> fmt(seconds / hour, "час", "часа", "часов")
            seconds < month -> fmt(seconds / day, "день", "дня", "дней")
            seconds < year -> fmt(seconds / month, "месяц", "месяца", "месяцев")
            seconds < year * 1_000 -> fmt(seconds / year, "год", "года", "лет")
            seconds < year * 1_000_000 -> fmt(seconds / year / 1_000, "тысяча лет", "тысячи лет", "тысяч лет")
            seconds < year * 1e9 -> fmt(seconds / year / 1e6, "миллион лет", "миллиона лет", "миллионов лет")
            seconds < year * 1.38e10 -> fmt(seconds / year / 1e9, "миллиард лет", "миллиарда лет", "миллиардов лет")
            else -> "дольше возраста Вселенной"
        }
    }

    /** Скорость в МБ/с. */
    fun throughput(bytesPerSecond: Double): String = decimal(bytesPerSecond / (1024 * 1024), 1) + " МБ/с"
}
