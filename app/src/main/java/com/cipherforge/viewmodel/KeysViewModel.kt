package com.cipherforge.viewmodel

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.cipherforge.crypto.KeyAlgorithm
import com.cipherforge.crypto.KeyCodec
import com.cipherforge.data.Contact
import com.cipherforge.data.MyKey
import kotlinx.coroutines.flow.StateFlow

/** Экран «Ключи»: мои пары ключей и контакты (публичные ключи собеседников). */
class KeysViewModel(application: Application) : BaseViewModel(application) {

    val myKeys: StateFlow<List<MyKey>> get() = keys.myKeys
    val contacts: StateFlow<List<Contact>> get() = keys.contacts

    var message by mutableStateOf<String?>(null)
        private set

    // Диалог нового ключа
    var newKeyLabel by mutableStateOf("")
    var newKeyAlgorithm by mutableStateOf(KeyAlgorithm.EC)
    var newKeyRsaBits by mutableStateOf(2048)

    // Диалог нового контакта
    var contactName by mutableStateOf("")
    var contactKeyText by mutableStateOf("")

    val contactKeyPreview: String?
        get() = if (contactKeyText.isBlank()) null else runCatching {
            val p = KeyCodec.parsePublicKey(contactKeyText)
            "${KeyCodec.keySizeDescription(p.key)} · ${KeyCodec.fingerprint(p.key)}"
        }.getOrElse { "⚠ ${it.message}" }

    fun generate(onDone: () -> Unit = {}) = launchTask {
        keys.generate(newKeyLabel, newKeyAlgorithm, newKeyRsaBits)
        message = "Ключ создан"
        newKeyLabel = ""
        onDone()
    }

    fun rename(id: Long, label: String) = launchTask { keys.rename(id, label) }

    fun delete(key: MyKey) = launchTask {
        keys.delete(key.id)
        message = "Ключ «${key.label}» удалён"
    }

    fun addContact(onDone: () -> Unit = {}) = launchTask {
        val c = keys.addContact(contactName, contactKeyText)
        message = "Контакт «${c.name}» сохранён"
        contactName = ""
        contactKeyText = ""
        onDone()
    }

    /** Быстрое сохранение ключа, вставленного на другом экране. */
    fun saveContact(name: String, keyText: String) = launchTask {
        val c = keys.addContact(name, keyText)
        message = "Контакт «${c.name}» сохранён"
    }

    fun deleteContact(c: Contact) = launchTask {
        keys.deleteContact(c.id)
        message = "Контакт «${c.name}» удалён"
    }

    fun consumeMessage() { message = null }
}
