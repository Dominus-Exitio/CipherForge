package com.cipherforge.viewmodel

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.cipherforge.crypto.AeadAlgorithm
import com.cipherforge.crypto.EcdhKeyExchange
import com.cipherforge.crypto.KeyAlgorithm
import com.cipherforge.crypto.RawKeyCipher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * ECDH-переписка: мой EC-ключ + публичный ключ собеседника → общий ключ (HKDF),
 * одинаковый на обоих телефонах. Для защиты от подмены ключа показывается
 * «код безопасности», который собеседники сверяют голосом.
 */
class EcdhViewModel(application: Application) : BaseViewModel(application) {

    val peer = PeerKeyState(KeyAlgorithm.EC)
    var myKeyId by mutableStateOf<Long?>(null)
    var algorithm by mutableStateOf(settings.defaultAead)
    var inputText by mutableStateOf("")
    var outputText by mutableStateOf("")
        private set

    private var sharedKey: ByteArray? = null
    var safetyCode by mutableStateOf<String?>(null)
        private set
    var agreedWith by mutableStateOf<String?>(null)
        private set
    /** Отпечатки ключей, для которых согласован текущий общий ключ — чтобы сбросить его при смене. */
    private var agreedFor: Pair<Long?, String?>? = null

    val isAgreed: Boolean
        get() = sharedKey != null && agreedFor == (myKeyId to peer.fingerprint) && safetyCode != null

    fun createKey() = launchTask {
        myKeyId = keys.generate("", KeyAlgorithm.EC)
    }

    fun agree() {
        val myKey = keys.findMyKeyById(myKeyId)
        if (myKey == null) { error = "Выбери или создай свой EC-ключ"; return }
        val theirs = peer.publicKey
        if (theirs == null) { error = peer.pasteProblem ?: "Выбери или вставь ключ собеседника"; return }
        launchTask {
            val priv = keys.privateKey(myKey.id)
            val k = withContext(Dispatchers.Default) { EcdhKeyExchange.deriveSharedKey(priv, myKey.publicKey, theirs) }
            sharedKey?.fill(0)
            sharedKey = k
            agreedFor = myKeyId to peer.fingerprint
            agreedWith = peer.displayName
            safetyCode = EcdhKeyExchange.safetyCode(myKey.publicKey, theirs)
        }
    }

    fun encrypt() = withKey { key ->
        require(inputText.isNotEmpty()) { "Введи сообщение" }
        RawKeyCipher.encrypt(algorithm, inputText, key)
    }

    fun decrypt() = withKey { key ->
        require(inputText.isNotBlank()) { "Вставь шифротекст" }
        // Пробуем выбранный алгоритм, затем остальные — собеседник мог выбрать другой.
        val algs = listOf(algorithm) + AeadAlgorithm.supported().filter { it != algorithm }
        var last: Exception? = null
        for (a in algs) {
            try {
                return@withKey RawKeyCipher.decrypt(a, inputText, key)
            } catch (e: Exception) {
                last = e
            }
        }
        throw IllegalArgumentException("Не удалось расшифровать: другой ключ или сообщение повреждено", last)
    }

    private fun withKey(op: (ByteArray) -> String) {
        val key = sharedKey
        if (key == null || !isAgreed) { error = "Сначала согласуй общий ключ (шаг 2)"; return }
        guard { op(key) }?.let { outputText = it }
    }

    fun useOutputAsInput() {
        if (outputText.isNotEmpty()) { inputText = outputText; outputText = "" }
    }

    override fun onCleared() {
        sharedKey?.fill(0)
        super.onCleared()
    }
}
