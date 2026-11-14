package com.cipherforge.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.cipherforge.crypto.KeyAlgorithm
import com.cipherforge.crypto.KeyCodec
import com.cipherforge.data.PublicKeyOption
import java.security.PublicKey

/**
 * Состояние поля «ключ собеседника»: либо выбран сохранённый контакт/свой ключ,
 * либо ключ вставлен текстом / отсканирован из QR. Используется на нескольких экранах.
 */
class PeerKeyState(val algorithm: KeyAlgorithm?) {
    var selected by mutableStateOf<PublicKeyOption?>(null)
        private set
    var pastedText by mutableStateOf("")
        private set

    fun select(option: PublicKeyOption?) {
        selected = option
        if (option != null) pastedText = ""
    }

    fun paste(text: String) {
        pastedText = text
        if (text.isNotBlank()) selected = null
    }

    /** Разобранный вставленный ключ (или ошибка разбора). */
    private val parsedPaste: Result<KeyCodec.ParsedPublicKey>?
        get() = if (pastedText.isBlank()) null else runCatching { KeyCodec.parsePublicKey(pastedText) }

    val pasteProblem: String?
        get() {
            val r = parsedPaste ?: return null
            val parsed = r.getOrElse { return it.message }
            if (algorithm != null && parsed.algorithm != algorithm) return "Нужен ${algorithm.label}-ключ, а вставлен ${parsed.algorithm.label}"
            return null
        }

    val publicKey: PublicKey?
        get() = selected?.publicKey ?: parsedPaste?.getOrNull()?.takeIf { pasteProblem == null }?.key

    val fingerprint: String?
        get() = publicKey?.let { KeyCodec.fingerprint(it) }

    val displayName: String?
        get() = selected?.title ?: if (publicKey != null) "Вставленный ключ" else null

    val isPastedUnsaved: Boolean get() = selected == null && publicKey != null

    fun clear() {
        selected = null
        pastedText = ""
    }
}
