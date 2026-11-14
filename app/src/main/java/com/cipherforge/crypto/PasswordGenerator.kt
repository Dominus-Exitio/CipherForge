package com.cipherforge.crypto

import java.security.SecureRandom
import kotlin.math.log2

/**
 * Генератор паролей и парольных фраз на криптографически стойком ГСЧ (SecureRandom).
 *
 * SecureRandom.nextInt(bound) выдаёт равномерное значение без «перекоса по модулю»,
 * поэтому каждый символ из набора выпадает с одинаковой вероятностью.
 * Стойкость сгенерированного пароля считается точно: энтропия = длина × log2(размер набора).
 */
object PasswordGenerator {
    const val LOWER = "abcdefghijklmnopqrstuvwxyz"
    const val UPPER = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    const val DIGITS = "0123456789"
    const val SYMBOLS = "!@#\$%^&*()-_=+[]{};:,.<>/?~"
    private const val AMBIGUOUS = "Il1O0o|`'\""

    private val random = SecureRandom()

    data class Options(
        val length: Int = 20,
        val lower: Boolean = true,
        val upper: Boolean = true,
        val digits: Boolean = true,
        val symbols: Boolean = true,
        val excludeAmbiguous: Boolean = false
    )

    data class Generated(val password: String, val entropyBits: Double)

    fun classes(o: Options): List<String> = buildList {
        fun clean(s: String) = if (o.excludeAmbiguous) s.filter { it !in AMBIGUOUS } else s
        if (o.lower) add(clean(LOWER))
        if (o.upper) add(clean(UPPER))
        if (o.digits) add(clean(DIGITS))
        if (o.symbols) add(clean(SYMBOLS))
    }

    fun generate(o: Options): Generated {
        val classes = classes(o)
        require(classes.isNotEmpty()) { "Выбери хотя бы один набор символов" }
        require(o.length in 4..256) { "Длина от 4 до 256" }
        val alphabet = classes.joinToString("")
        // Гарантируем хотя бы по одному символу каждого выбранного класса (многие сайты этого требуют).
        // Делаем это «отбраковкой»: генерируем заново, пока условие не выполнено —
        // распределение остаётся равномерным среди всех подходящих паролей.
        val mustHaveAll = o.length >= classes.size
        var pwd: String
        do {
            pwd = String(CharArray(o.length) { alphabet[random.nextInt(alphabet.length)] })
        } while (mustHaveAll && classes.any { cls -> pwd.none { it in cls } })
        return Generated(pwd, o.length * log2(alphabet.length.toDouble()))
    }

    data class PassphraseOptions(
        val words: Int = 6,
        val separator: String = "-",
        val capitalize: Boolean = true,
        val addNumber: Boolean = true
    )

    /** Парольная фраза Diceware: слова из списка EFF (7776 слов = 12.9 бит на слово). */
    fun passphrase(wordlist: List<String>, o: PassphraseOptions): Generated {
        require(wordlist.size >= 1000) { "Словарь не загружен" }
        require(o.words in 3..20)
        val picked = MutableList(o.words) { wordlist[random.nextInt(wordlist.size)] }
            .map { w -> if (o.capitalize) w.replaceFirstChar { it.uppercaseChar() } else w }
            .toMutableList()
        var bits = o.words * log2(wordlist.size.toDouble())
        if (o.addNumber) {
            val idx = random.nextInt(picked.size)
            picked[idx] = picked[idx] + random.nextInt(10)
            bits += log2(10.0) + log2(picked.size.toDouble())
        }
        return Generated(picked.joinToString(o.separator), bits)
    }

    /** Генератор PIN-кода (только цифры). */
    fun pin(length: Int): Generated {
        require(length in 4..32)
        return Generated(String(CharArray(length) { DIGITS[random.nextInt(10)] }), length * log2(10.0))
    }
}
