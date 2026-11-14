package com.cipherforge.crypto

/**
 * Классические шифры — обучающий режим.
 *
 * Поддерживаются два алфавита: латиница (26 букв) и русский (33 буквы, включая «ё»).
 * Каждая буква сдвигается внутри СВОЕГО алфавита, регистр сохраняется,
 * остальные символы (цифры, пробелы, знаки) не меняются.
 *
 * Исправления относительно первой версии:
 *  - сдвиг Цезаря для кириллицы раньше брался по модулю 26 (а не 32/33) — сдвиг 27
 *    давал для русского текста сдвиг 1;
 *  - буква «ё» терялась (не входила в диапазон 'а'..'я');
 *  - Виженер «съедал» позицию ключа на русских буквах, но сами буквы не шифровал;
 *  - ключ Виженера можно задавать и по-русски.
 */
object ClassicCiphers {

    const val LATIN = "abcdefghijklmnopqrstuvwxyz"
    const val CYRILLIC = "абвгдеёжзийклмнопрстуфхцчшщъыьэюя"

    private val alphabets = listOf(LATIN, CYRILLIC)

    /** Находит алфавит и позицию буквы (в нижнем регистре). null — символ не буква наших алфавитов. */
    private fun locate(ch: Char): Pair<String, Int>? {
        val lower = ch.lowercaseChar()
        for (a in alphabets) {
            val i = a.indexOf(lower)
            if (i >= 0) return a to i
        }
        return null
    }

    private fun shiftChar(ch: Char, shift: Int): Char {
        val (alphabet, index) = locate(ch) ?: return ch
        val n = alphabet.length
        val shifted = alphabet[((index + shift) % n + n) % n]
        return if (ch.isUpperCase()) shifted.uppercaseChar() else shifted
    }

    // ---------- Цезарь ----------

    fun caesarEncrypt(text: String, shift: Int): String = text.map { shiftChar(it, shift) }.joinToString("")
    fun caesarDecrypt(text: String, shift: Int): String = caesarEncrypt(text, -shift)

    // ---------- Виженер ----------

    fun vigenereEncrypt(text: String, key: String): String = vigenere(text, key, encrypt = true)
    fun vigenereDecrypt(text: String, key: String): String = vigenere(text, key, encrypt = false)

    private fun vigenere(text: String, key: String, encrypt: Boolean): String {
        val shifts = key.mapNotNull { locate(it)?.second }
        require(shifts.isNotEmpty()) { "Ключ должен содержать хотя бы одну букву (латиница или кириллица)" }
        var ki = 0
        val sb = StringBuilder(text.length)
        for (ch in text) {
            if (locate(ch) != null) {
                val s = shifts[ki % shifts.size]
                ki++
                sb.append(shiftChar(ch, if (encrypt) s else -s))
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    // ---------- Атбаш ----------

    /** Атбаш — «зеркальный» шифр: первая буква алфавита ↔ последняя. Шифрование = расшифрование. */
    fun atbash(text: String): String = text.map { ch ->
        val (alphabet, index) = locate(ch) ?: return@map ch
        val mirrored = alphabet[alphabet.length - 1 - index]
        if (ch.isUpperCase()) mirrored.uppercaseChar() else mirrored
    }.joinToString("")

    // ---------- Частотный анализ и взлом Цезаря ----------

    private val englishFreq = doubleArrayOf(
        .08167, .01492, .02782, .04253, .12702, .02228, .02015, .06094, .06966, .00153, .00772, .04025, .02406,
        .06749, .07507, .01929, .00095, .05987, .06327, .09056, .02758, .00978, .02360, .00150, .01974, .00074
    )

    // Порядок совпадает с CYRILLIC: а б в г д е ё ж з и й к л м н о п р с т у ф х ц ч ш щ ъ ы ь э ю я
    private val russianFreq = doubleArrayOf(
        .0801, .0159, .0454, .0170, .0298, .0845, .0004, .0094, .0165, .0735, .0121, .0349, .0440, .0321, .0670,
        .1097, .0281, .0473, .0547, .0626, .0262, .0026, .0097, .0048, .0144, .0073, .0036, .0004, .0190, .0174,
        .0032, .0064, .0201
    )

    data class LetterFrequency(val letter: Char, val count: Int, val share: Double)

    /** Частоты букв во входном тексте (для гистограммы на экране). Сортировка — по убыванию. */
    fun letterFrequencies(text: String): List<LetterFrequency> {
        val counts = HashMap<Char, Int>()
        for (ch in text) {
            if (locate(ch) != null) {
                val l = ch.lowercaseChar()
                counts[l] = (counts[l] ?: 0) + 1
            }
        }
        val total = counts.values.sum().coerceAtLeast(1)
        return counts.map { (c, n) -> LetterFrequency(c, n, n.toDouble() / total) }
            .sortedByDescending { it.count }
    }

    data class CrackCandidate(val shift: Int, val plainText: String, val score: Double)

    /**
     * Взлом Цезаря перебором с оценкой хи-квадрат: для каждого сдвига расшифровываем текст
     * и сравниваем распределение букв с эталонными частотами языка.
     * Чем меньше score — тем больше результат похож на осмысленный текст.
     */
    fun crackCaesar(cipherText: String): List<CrackCandidate> {
        val hasCyrillic = cipherText.any { it.lowercaseChar() in CYRILLIC }
        val maxShift = if (hasCyrillic) CYRILLIC.length else LATIN.length
        return (0 until maxShift).map { shift ->
            val candidate = caesarDecrypt(cipherText, shift)
            CrackCandidate(shift, candidate, chiSquared(candidate))
        }.sortedBy { it.score }
    }

    private fun chiSquared(text: String): Double {
        val latin = IntArray(LATIN.length)
        val cyr = IntArray(CYRILLIC.length)
        for (ch in text) {
            val l = ch.lowercaseChar()
            val li = LATIN.indexOf(l)
            if (li >= 0) latin[li]++ else {
                val ci = CYRILLIC.indexOf(l)
                if (ci >= 0) cyr[ci]++
            }
        }
        return chi(latin, englishFreq) + chi(cyr, russianFreq)
    }

    private fun chi(counts: IntArray, expected: DoubleArray): Double {
        val total = counts.sum()
        if (total == 0) return 0.0
        var sum = 0.0
        for (i in counts.indices) {
            val e = expected[i] * total
            val d = counts[i] - e
            sum += d * d / e
        }
        return sum
    }
}
