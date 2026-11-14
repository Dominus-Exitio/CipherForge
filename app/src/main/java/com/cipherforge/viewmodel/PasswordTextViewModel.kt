package com.cipherforge.viewmodel

import android.app.Application
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.cipherforge.crypto.AeadAlgorithm
import com.cipherforge.crypto.PasswordCrypto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** «Ввёл пароль — получил шифротекст». PBKDF2 + AES-GCM/ChaCha20 под капотом. */
class PasswordTextViewModel(application: Application) : BaseViewModel(application) {

    var inputText by mutableStateOf("")
    var password by mutableStateOf("")
    var algorithm by mutableStateOf(settings.defaultAead)
    var outputText by mutableStateOf("")
        private set
    var lastAction by mutableStateOf<String?>(null)
        private set

    /** Если во входном поле шифротекст CipherForge — показываем, чем он зашифрован. */
    val detected: PasswordCrypto.Info? by derivedStateOf {
        if (inputText.length < 40) null else PasswordCrypto.inspect(inputText)
    }

    fun encrypt() {
        if (inputText.isEmpty()) { error = "Введи текст"; return }
        if (password.isEmpty()) { error = "Придумай пароль"; return }
        val alg = algorithm
        val iterations = settings.pbkdf2Iterations
        launchTask {
            outputText = withContext(Dispatchers.Default) {
                PasswordCrypto.encrypt(inputText, password.toCharArray(), alg, iterations)
            }
            lastAction = "Зашифровано: ${alg.label}, PBKDF2 × ${"%,d".format(iterations).replace(',', ' ')}"
        }
    }

    fun decrypt() {
        if (inputText.isBlank()) { error = "Вставь шифротекст"; return }
        if (password.isEmpty()) { error = "Введи пароль"; return }
        launchTask {
            outputText = withContext(Dispatchers.Default) {
                PasswordCrypto.decrypt(inputText, password.toCharArray())
            }
            lastAction = "Расшифровано"
        }
    }

    fun useOutputAsInput() {
        if (outputText.isNotEmpty()) {
            inputText = outputText
            outputText = ""
            lastAction = null
        }
    }

    fun clearAll() {
        inputText = ""; password = ""; outputText = ""; lastAction = null; error = null
    }

    fun supportedAlgorithms(): List<AeadAlgorithm> = AeadAlgorithm.supported()
}
