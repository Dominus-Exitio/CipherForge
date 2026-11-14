package com.cipherforge.crypto

import com.cipherforge.util.Format
import kotlin.math.log2
import kotlin.math.min
import kotlin.math.pow

/**
 * Оценка стойкости пароля, придуманного человеком (упрощённая идея zxcvbn).
 *
 * Наивная формула «длина × log2(алфавит)» сильно завышает стойкость: «Password123!»
 * формально содержит 4 класса символов, но подбирается за секунды, потому что
 * атакующий перебирает не случайные строки, а словари и шаблоны. Поэтому пароль
 * разбивается на «куски», и каждый оценивается так, как его будет перебирать атакующий:
 *  - популярный пароль из утечек — почти 0 бит;
 *  - словарное слово (в т.ч. с заменами 4→a, 0→o, @→a) — ~11 бит;
 *  - клавиатурная дорожка (qwerty, йцукен, 1qaz) — ~6 бит + длина;
 *  - последовательность (abcd, 1234, 9876) и повтор (aaaa) — почти бесплатно;
 *  - год (1990, 2024) — ~7 бит;
 *  - остальные символы — log2(алфавита) бит каждый.
 */
object PasswordStrength {

    data class CrackTime(val scenario: String, val guessesPerSecond: Double, val seconds: Double) {
        val text: String get() = Format.duration(seconds)
    }

    data class Estimate(
        val bits: Double,
        val score: Int,          // 0..4
        val label: String,
        val warnings: List<String>,
        val crackTimes: List<CrackTime>
    )

    val labels = listOf("Очень слабый", "Слабый", "Средний", "Хороший", "Отличный")

    /** Сценарии атаки (порядки величин для одной современной видеокарты). */
    private val scenarios = listOf(
        "Онлайн-атака на сайт (10 попыток/с)" to 10.0,
        "Утечка базы с PBKDF2 600 000 итераций (~15 тыс./с)" to 1.5e4,
        "Утечка базы с быстрым хешем MD5/SHA (~10 млрд/с)" to 1e10
    )

    private val common = listOf(
        "123456", "123456789", "12345678", "12345", "1234567", "password", "qwerty", "qwerty123", "111111", "123123",
        "1234567890", "1234", "000000", "abc123", "password1", "iloveyou", "1q2w3e4r", "1q2w3e", "qwertyuiop", "654321",
        "666666", "987654321", "123321", "7777777", "1qaz2wsx", "zaq12wsx", "dragon", "monkey", "letmein", "football",
        "baseball", "welcome", "admin", "admin123", "login", "princess", "sunshine", "master", "shadow", "superman",
        "michael", "trustno1", "starwars", "passw0rd", "p@ssw0rd", "hello", "freedom", "whatever", "qazwsx", "121212",
        "asdfgh", "zxcvbnm", "asdfghjkl", "football1", "secret", "777777", "555555", "pass", "test", "test123",
        "йцукен", "пароль", "привет", "любовь", "солнышко", "наташа", "максим", "qwe123", "parol", "privet",
        "lubov", "ghbdtn", "gfhjkm", "marina", "natasha", "1q2w3e4r5t", "q1w2e3r4", "q1w2e3r4t5y6", "1111", "0000",
        "112233", "159753", "123qwe", "qweasd", "qweasdzxc", "samsung", "nokia", "google", "killer", "pokemon",
        "minecraft", "batman", "cheese", "charlie", "loveyou", "jennifer", "hunter2", "matrix", "soccer", "hockey"
    ).withIndex().associate { (i, w) -> w to i + 1 }

    private val dictionary = setOf(
        "password", "pass", "love", "admin", "dragon", "monkey", "master", "shadow", "sunshine", "princess", "football",
        "baseball", "soccer", "hockey", "welcome", "hello", "secret", "summer", "winter", "spring", "autumn", "flower",
        "freedom", "computer", "internet", "orange", "banana", "apple", "cookie", "chocolate", "pepper", "ginger",
        "tiger", "lion", "eagle", "falcon", "wolf", "bear", "horse", "kitty", "puppy", "angel", "devil", "magic",
        "star", "moon", "money", "power", "super", "batman", "superman", "spider", "ninja", "pirate", "killer",
        "letmein", "iloveyou", "qwerty", "london", "paris", "moscow", "russia", "america", "family", "friend",
        "happy", "lucky", "music", "guitar", "summer", "silver", "golden", "diamond", "crystal", "thunder", "storm",
        "google", "yandex", "samsung", "apple", "android", "windows", "linux", "matrix", "cipher", "forge",
        "parol", "privet", "lubov", "solnce", "kotik", "zaika", "masha", "sasha", "natasha", "marina", "maksim",
        "dima", "andrey", "sergey", "ivan", "olga", "elena", "anna", "katya", "zenit", "spartak", "dinamo",
        "пароль", "привет", "любовь", "солнце", "солнышко", "котик", "зайка", "маша", "саша", "наташа", "марина",
        "максим", "дима", "андрей", "сергей", "иван", "ольга", "елена", "анна", "катя", "зенит", "спартак", "москва",
        "россия", "весна", "лето", "осень", "зима", "мама", "папа", "семья", "счастье", "собака", "кошка"
    )

    private val keyboardRows = listOf(
        "1234567890-=", "qwertyuiop[]", "asdfghjkl;'", "zxcvbnm,./",
        "йцукенгшщзхъ", "фывапролджэ", "ячсмитьбю",
        "1qaz2wsx3edc4rfv5tgb6yhn7ujm8ik9ol0p", "qazwsxedcrfvtgbyhnujmikolp",
        "zaqxswcdevfrbgtnhymjukilop", "!@#\$%^&*()_+"
    )

    private val leet = mapOf('4' to 'a', '@' to 'a', '3' to 'e', '1' to 'i', '!' to 'i', '0' to 'o', '$' to 's', '5' to 's', '7' to 't', '+' to 't')

    private data class Match(val length: Int, val bits: Double, val warning: String?)

    /**
     * @param knownEntropyBits если пароль сгенерирован приложением, его энтропия известна точно —
     *        тогда используется она, а не эвристика.
     */
    fun estimate(password: String, knownEntropyBits: Double? = null): Estimate {
        if (password.isEmpty()) return build(0.0, emptyList())
        if (knownEntropyBits != null) return build(knownEntropyBits, emptyList())

        val warnings = LinkedHashSet<String>()
        val lower = password.lowercase()
        common[lower]?.let { rank ->
            warnings += "Пароль из списка самых популярных — его проверят первым"
            return build(log2(rank.toDouble() + 1), warnings.toList())
        }

        val pool = poolSize(password)
        val perChar = log2(pool.toDouble())
        var bits = 0.0
        var i = 0
        while (i < password.length) {
            val m = bestMatch(password, i, perChar)
            if (m == null) {
                bits += perChar
                i++
            } else {
                bits += m.bits
                m.warning?.let { warnings += it }
                i += m.length
            }
        }
        // Повтор целого блока: "abcabcabc"
        repeatedUnit(password)?.let { unit ->
            val unitEstimate = estimate(unit).bits
            val alt = unitEstimate + log2(password.length.toDouble() / unit.length)
            if (alt < bits) {
                bits = alt
                warnings += "Повтор одного и того же фрагмента"
            }
        }
        bits = min(bits, password.length * perChar)

        if (password.length < 12) warnings += "Короче 12 символов — лучше длиннее"
        if (classCount(password) <= 1 && password.length < 20) warnings += "Только один тип символов"
        return build(bits, warnings.toList())
    }

    private fun build(bits: Double, warnings: List<String>): Estimate {
        val score = when {
            bits < 28 -> 0
            bits < 40 -> 1
            bits < 60 -> 2
            bits < 80 -> 3
            else -> 4
        }
        val guesses = 2.0.pow(bits) / 2  // в среднем перебирается половина пространства
        return Estimate(
            bits = bits,
            score = score,
            label = labels[score],
            warnings = warnings,
            crackTimes = scenarios.map { (name, rate) -> CrackTime(name, rate, guesses / rate) }
        )
    }

    private fun bestMatch(p: String, start: Int, perChar: Double): Match? {
        val candidates = listOfNotNull(
            repeatMatch(p, start, perChar),
            sequenceMatch(p, start, perChar),
            keyboardMatch(p, start),
            dictionaryMatch(p, start),
            yearMatch(p, start)
        )
        // Выбираем то, что сильнее всего «сжимает» пароль (меньше бит на символ).
        return candidates
            .filter { it.bits < it.length * perChar }
            .minByOrNull { it.bits / it.length }
    }

    private fun repeatMatch(p: String, start: Int, perChar: Double): Match? {
        var end = start + 1
        while (end < p.length && p[end] == p[start]) end++
        val len = end - start
        return if (len >= 3) Match(len, perChar + log2(len.toDouble()), "Повторяющиеся символы (aaa, 111)") else null
    }

    private fun sequenceMatch(p: String, start: Int, perChar: Double): Match? {
        if (start + 2 >= p.length) return null
        val delta = p[start + 1] - p[start]
        if (delta != 1 && delta != -1) return null
        if (!p[start].isLetterOrDigit()) return null
        var end = start + 1
        while (end < p.length && p[end] - p[end - 1] == delta && p[end].isLetterOrDigit()) end++
        val len = end - start
        return if (len >= 3) Match(len, perChar + log2(len.toDouble()) + 1, "Последовательность символов (abc, 123)") else null
    }

    private fun keyboardMatch(p: String, start: Int): Match? {
        val lower = p.lowercase()
        var best = 0
        for (row in keyboardRows) {
            for (variant in listOf(row, row.reversed())) {
                var len = min(lower.length - start, 16)
                while (len >= 4) {
                    if (variant.contains(lower.substring(start, start + len))) {
                        if (len > best) best = len
                        break
                    }
                    len--
                }
            }
        }
        return if (best >= 4) Match(best, 6 + log2(best.toDouble()), "Клавиатурная дорожка (qwerty, йцукен)") else null
    }

    private fun dictionaryMatch(p: String, start: Int): Match? {
        val maxLen = min(p.length - start, 12)
        var len = maxLen
        while (len >= 4) {
            val chunk = p.substring(start, start + len)
            val normalized = chunk.lowercase().map { leet[it] ?: it }.joinToString("")
            if (normalized in dictionary) {
                var bits = 11.0
                if (chunk.any { it.isUpperCase() }) bits += 1
                if (chunk.lowercase() != normalized) bits += 1
                return Match(len, bits, "Словарное слово (даже с заменами 0→o, @→a)")
            }
            len--
        }
        return null
    }

    private fun yearMatch(p: String, start: Int): Match? {
        if (start + 4 > p.length) return null
        val chunk = p.substring(start, start + 4)
        val year = chunk.toIntOrNull() ?: return null
        return if (year in 1940..2039) Match(4, 7.0, "Похоже на год — их перебирают в первую очередь") else null
    }

    private fun repeatedUnit(p: String): String? {
        for (unitLen in 1..p.length / 2) {
            if (p.length % unitLen != 0) continue
            val unit = p.substring(0, unitLen)
            if (unit.repeat(p.length / unitLen) == p) return unit
        }
        return null
    }

    private fun classCount(p: String): Int = listOf(
        p.any { it in 'a'..'z' }, p.any { it in 'A'..'Z' }, p.any { it.isDigit() },
        p.any { it.lowercaseChar() in 'а'..'я' || it.lowercaseChar() == 'ё' },
        p.any { !it.isLetterOrDigit() }
    ).count { it }

    fun poolSize(p: String): Int {
        var pool = 0
        if (p.any { it in 'a'..'z' }) pool += 26
        if (p.any { it in 'A'..'Z' }) pool += 26
        if (p.any { it.isDigit() }) pool += 10
        if (p.any { it in 'а'..'я' || it == 'ё' }) pool += 33
        if (p.any { it in 'А'..'Я' || it == 'Ё' }) pool += 33
        if (p.any { !it.isLetterOrDigit() && it.code < 128 }) pool += 33
        if (p.any { it.code >= 128 && it.lowercaseChar() !in ClassicCiphers.CYRILLIC }) pool += 50
        return pool.coerceAtLeast(10)
    }
}
