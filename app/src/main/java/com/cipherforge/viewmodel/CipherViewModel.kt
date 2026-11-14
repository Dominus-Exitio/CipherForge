package com.cipherforge.viewmodel

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.cipherforge.crypto.AeadAlgorithm
import com.cipherforge.crypto.ClassicCiphers
import com.cipherforge.crypto.RawKeyCipher

enum class CipherType(val label: String, val educational: Boolean) {
    CAESAR("Цезарь", true),
    VIGENERE("Виженер", true),
    ATBASH("Атбаш", true),
    AES("AES-256-GCM", false),
    CHACHA("ChaCha20", false);

    val aead: AeadAlgorithm?
        get() = when (this) {
            AES -> AeadAlgorithm.AES_256_GCM
            CHACHA -> AeadAlgorithm.CHACHA20_POLY1305
            else -> null
        }
}

/**
 * Экран «Классика и ключи»: учебные шифры + шифрование готовым 256-битным ключом.
 *
 * Исправленная ошибка первой версии: поле ключа AES было «привязано» к уже разобранному
 * ключу, и при вводе первого же символа (невалидный base64) ключ сбрасывался в null —
 * вставить или набрать ключ было невозможно. Теперь хранится введённый текст,
 * а валидность проверяется отдельно.
 */
class CipherViewModel(application: Application) : BaseViewModel(application) {

    var selectedCipher by mutableStateOf(CipherType.CAESAR)
        private set
    var inputText by mutableStateOf("")
    var shift by mutableStateOf(3)
    var keyword by mutableStateOf("")
    var keyInput by mutableStateOf("")
    var outputText by mutableStateOf("")
        private set
    var crackResults by mutableStateOf<List<ClassicCiphers.CrackCandidate>>(emptyList())
        private set

    /** null — ключ корректен или пуст; иначе — что не так. */
    val keyProblem: String?
        get() = if (keyInput.isBlank()) null else runCatching { RawKeyCipher.keyFromString(keyInput) }.exceptionOrNull()?.message

    fun selectCipher(type: CipherType) {
        selectedCipher = type
        error = null
        outputText = ""
        crackResults = emptyList()
    }

    fun generateKey() {
        keyInput = RawKeyCipher.keyToString(RawKeyCipher.generateKey())
    }

    fun encrypt() = run(encrypt = true)
    fun decrypt() = run(encrypt = false)

    private fun run(encrypt: Boolean) {
        crackResults = emptyList()
        val result = guard {
            require(inputText.isNotEmpty()) { "Введи текст" }
            when (selectedCipher) {
                CipherType.CAESAR -> if (encrypt) ClassicCiphers.caesarEncrypt(inputText, shift) else ClassicCiphers.caesarDecrypt(inputText, shift)
                CipherType.VIGENERE -> if (encrypt) ClassicCiphers.vigenereEncrypt(inputText, keyword) else ClassicCiphers.vigenereDecrypt(inputText, keyword)
                CipherType.ATBASH -> ClassicCiphers.atbash(inputText)
                CipherType.AES, CipherType.CHACHA -> {
                    val alg = selectedCipher.aead!!
                    require(alg.isSupported) { "${alg.label} доступен на Android 9 и новее" }
                    require(keyInput.isNotBlank()) { if (encrypt) "Сгенерируй или вставь ключ" else "Вставь ключ, которым было зашифровано" }
                    val key = RawKeyCipher.keyFromString(keyInput)
                    if (encrypt) RawKeyCipher.encrypt(alg, inputText, key) else RawKeyCipher.decrypt(alg, inputText, key)
                }
            }
        }
        outputText = result ?: ""
    }

    /** Взлом Цезаря перебором всех сдвигов с частотным анализом. */
    fun crack() {
        if (inputText.isBlank()) {
            error = "Вставь шифротекст, который нужно взломать"
            return
        }
        error = null
        crackResults = ClassicCiphers.crackCaesar(inputText)
    }

    fun applyCandidate(c: ClassicCiphers.CrackCandidate) {
        shift = c.shift
        outputText = c.plainText
    }

    /** Переложить результат во входное поле — удобно, чтобы сразу расшифровать обратно. */
    fun useOutputAsInput() {
        if (outputText.isNotEmpty()) {
            inputText = outputText
            outputText = ""
        }
    }
}
