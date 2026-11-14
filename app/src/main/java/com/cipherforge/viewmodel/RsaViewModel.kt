package com.cipherforge.viewmodel

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.cipherforge.crypto.KeyAlgorithm
import com.cipherforge.crypto.RsaCipher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * RSA-переписка (гибридное шифрование). Мой ключ берётся из «Моих ключей» (сохраняется
 * между запусками), ключ получателя — из контактов, вставкой или по QR.
 * При расшифровке приложение само перебирает все мои RSA-ключи.
 */
class RsaViewModel(application: Application) : BaseViewModel(application) {

    val peer = PeerKeyState(KeyAlgorithm.RSA)
    var myKeyId by mutableStateOf<Long?>(null)
    var inputText by mutableStateOf("")
    var outputText by mutableStateOf("")
        private set
    var status by mutableStateOf<String?>(null)
        private set

    fun createKey() = launchTask {
        myKeyId = keys.generate("", KeyAlgorithm.RSA)
        status = "Создан новый RSA-2048 ключ"
    }

    fun encrypt() {
        val pub = peer.publicKey
        if (pub == null) { error = peer.pasteProblem ?: "Выбери или вставь ключ получателя"; return }
        if (inputText.isEmpty()) { error = "Введи сообщение"; return }
        launchTask {
            outputText = withContext(Dispatchers.Default) { RsaCipher.encryptHybrid(inputText, pub) }
            status = "Зашифровано для: ${peer.displayName}. Прочитать сможет только владелец ключа."
        }
    }

    fun decrypt() {
        if (inputText.isBlank()) { error = "Вставь зашифрованное сообщение"; return }
        launchTask {
            val candidates = keys.loadMyKeys().filter { it.algorithm == KeyAlgorithm.RSA }
                .sortedByDescending { it.id == myKeyId }
            if (candidates.isEmpty()) throw IllegalStateException("У тебя ещё нет RSA-ключа — сообщение тебе не могли зашифровать")
            for (k in candidates) {
                val pk = keys.privateKey(k.id)
                val plain = withContext(Dispatchers.Default) { runCatching { RsaCipher.decryptHybrid(inputText, pk) }.getOrNull() }
                if (plain != null) {
                    outputText = plain
                    status = "Расшифровано ключом «${k.label}»"
                    return@launchTask
                }
            }
            throw IllegalArgumentException("Ни один из твоих RSA-ключей не подошёл")
        }
    }

    fun useOutputAsInput() {
        if (outputText.isNotEmpty()) { inputText = outputText; outputText = ""; status = null }
    }
}
