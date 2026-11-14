package com.cipherforge.viewmodel

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.cipherforge.crypto.AesCipher
import com.cipherforge.crypto.KeyDerivation
import com.cipherforge.data.AppDatabase
import com.cipherforge.data.NoteEntity
import com.cipherforge.data.VaultMetaEntity
import com.cipherforge.util.FileHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import javax.crypto.spec.SecretKeySpec

/** Расшифрованная (в памяти) заметка. Содержимое расшифровывается только по нажатию «Показать». */
data class VaultNote(
    val id: Long,
    val title: String,
    val encryptedContent: String,
    val createdAt: Long,
    val updatedAt: Long
)

/**
 * Хранилище заметок под мастер-паролем.
 *
 * Что изменилось по сравнению с первой версией:
 *  - пароль проверяется по «верификатору» (зашифрованной известной строке) — раньше при
 *    пустом хранилище подходил любой пароль;
 *  - PBKDF2 считается в фоне (экран не замирает), число итераций хранится в базе;
 *  - заголовки заметок тоже шифруются; есть редактирование, удаление, поиск;
 *  - смена мастер-пароля (все заметки перешифровываются в одной транзакции);
 *  - автоблокировка при сворачивании приложения;
 *  - зашифрованная резервная копия (экспорт/импорт).
 */
class VaultViewModel(application: Application) : BaseViewModel(application) {

    private val db = AppDatabase.getInstance(application)
    private val noteDao = db.noteDao()
    private val metaDao = db.vaultMetaDao()

    /** null — ещё не знаем (идёт загрузка). */
    var vaultExists by mutableStateOf<Boolean?>(null)
        private set
    var isUnlocked by mutableStateOf(false)
        private set

    var masterPasswordInput by mutableStateOf("")
    var masterPasswordConfirm by mutableStateOf("")
    var search by mutableStateOf("")

    var notes by mutableStateOf<List<VaultNote>>(emptyList())
        private set
    var revealedId by mutableStateOf<Long?>(null)
        private set
    var revealedContent by mutableStateOf("")
        private set
    var message by mutableStateOf<String?>(null)
        private set

    // Редактор: null — закрыт, 0 — новая заметка, иначе id
    var editingId by mutableStateOf<Long?>(null)
        private set
    var editTitle by mutableStateOf("")
    var editContent by mutableStateOf("")

    private var vaultKey: SecretKeySpec? = null
    private var meta: VaultMetaEntity? = null
    private var entities: List<NoteEntity> = emptyList()
    private var backgroundSince: Long? = null

    val filteredNotes: List<VaultNote>
        get() = if (search.isBlank()) notes else notes.filter { it.title.contains(search.trim(), ignoreCase = true) }

    init {
        viewModelScope.launch {
            meta = metaDao.get()
            vaultExists = meta != null
        }
        viewModelScope.launch {
            noteDao.observeAll().collect { list ->
                entities = list
                refreshDecrypted()
            }
        }
    }

    private suspend fun refreshDecrypted() {
        val key = vaultKey
        if (key == null) {
            notes = emptyList()
            return
        }
        notes = withContext(Dispatchers.Default) {
            entities.map { e ->
                val title = if (e.titleEncrypted) runCatching { AesCipher.decrypt(e.title, key) }.getOrDefault("⚠ не расшифровано") else e.title
                VaultNote(e.id, title, e.encryptedContent, e.createdAt, e.updatedAt)
            }
        }
    }

    // ------------------------------------------------------------ создание / вход

    fun createVault() {
        val pwd = masterPasswordInput
        when {
            pwd.length < 8 -> { error = "Мастер-пароль — минимум 8 символов"; return }
            pwd != masterPasswordConfirm -> { error = "Пароли не совпадают"; return }
        }
        val iterations = settings.pbkdf2Iterations
        launchTask {
            val salt = KeyDerivation.generateSalt()
            val key = withContext(Dispatchers.Default) { KeyDerivation.deriveKey(pwd.toCharArray(), salt, iterations) }
            val newMeta = VaultMetaEntity(
                saltBase64 = KeyDerivation.saltToString(salt),
                verifier = AesCipher.encrypt(VERIFIER_PLAIN, key),
                iterations = iterations
            )
            metaDao.insert(newMeta)
            meta = newMeta
            vaultExists = true
            onUnlocked(key)
        }
    }

    fun unlock() {
        val m = meta ?: run { error = "Хранилище ещё не создано"; return }
        val pwd = masterPasswordInput
        if (pwd.isEmpty()) { error = "Введи мастер-пароль"; return }
        launchTask {
            val key = withContext(Dispatchers.Default) {
                KeyDerivation.deriveKey(pwd.toCharArray(), KeyDerivation.saltFromString(m.saltBase64), m.iterations)
            }
            val ok = checkPassword(m, key)
            if (!ok) throw IllegalArgumentException("Неверный мастер-пароль")
            if (m.verifier == null) {
                // Хранилище первой версии: досоздаём верификатор, чтобы дальше проверка была надёжной
                val upgraded = m.copy(verifier = AesCipher.encrypt(VERIFIER_PLAIN, key))
                metaDao.insert(upgraded)
                meta = upgraded
            }
            onUnlocked(key)
        }
    }

    private suspend fun checkPassword(m: VaultMetaEntity, key: SecretKeySpec): Boolean {
        m.verifier?.let { v ->
            val plain = runCatching { AesCipher.decrypt(v, key) }.getOrNull() ?: return false
            return MessageDigest.isEqual(plain.toByteArray(), VERIFIER_PLAIN.toByteArray())
        }
        // Старое хранилище без верификатора: проверяем по заметке, прочитанной прямо из базы.
        // (Список в памяти загружается асинхронно и в первые мгновения может быть пуст —
        // тогда подошёл бы любой пароль.)
        val first = noteDao.getAll().lastOrNull() ?: return true
        return runCatching { AesCipher.decrypt(first.encryptedContent, key) }.isSuccess
    }

    private suspend fun onUnlocked(key: SecretKeySpec) {
        vaultKey = key
        isUnlocked = true
        masterPasswordInput = ""
        masterPasswordConfirm = ""
        backgroundSince = null
        // Шифруем заголовки заметок, сохранённых первой версией приложения открытым текстом
        val legacy = entities.filter { !it.titleEncrypted }
        if (legacy.isNotEmpty()) {
            noteDao.updateAll(legacy.map { it.copy(title = AesCipher.encrypt(it.title, key), titleEncrypted = true) })
            message = "Заголовки ${legacy.size} старых заметок теперь тоже зашифрованы"
        }
        refreshDecrypted()
    }

    fun lock() {
        vaultKey = null
        isUnlocked = false
        notes = emptyList()
        revealedId = null
        revealedContent = ""
        editingId = null
        editTitle = ""
        editContent = ""
        search = ""
    }

    // ------------------------------------------------------------ автоблокировка

    private var externalActivityExpected = false

    /** Вызывается перед открытием системного диалога (выбор файла, «Поделиться») — это не уход из приложения. */
    fun expectExternalActivity() {
        externalActivityExpected = true
    }

    fun onAppBackground() {
        if (!isUnlocked) return
        if (externalActivityExpected) {
            externalActivityExpected = false
            return
        }
        if (settings.autoLockMinutes == 0) lock() else backgroundSince = SystemClock.elapsedRealtime()
    }

    fun onAppForeground() {
        externalActivityExpected = false
        val since = backgroundSince ?: return
        backgroundSince = null
        val minutes = settings.autoLockMinutes
        if (minutes > 0 && SystemClock.elapsedRealtime() - since >= minutes * 60_000L) {
            lock()
            message = "Хранилище заблокировано автоматически"
        }
    }

    // ------------------------------------------------------------ заметки

    fun startNew(title: String = "", content: String = "") {
        editingId = 0L
        editTitle = title
        editContent = content
    }

    fun startEdit(note: VaultNote) {
        val key = vaultKey ?: return
        val content = guard { AesCipher.decrypt(note.encryptedContent, key) } ?: return
        editingId = note.id
        editTitle = note.title
        editContent = content
    }

    fun cancelEdit() {
        editingId = null
        editTitle = ""
        editContent = ""
    }

    fun saveEdit() {
        val key = vaultKey ?: return
        val id = editingId ?: return
        if (editTitle.isBlank() || editContent.isEmpty()) { error = "Заполни заголовок и содержимое"; return }
        val title = editTitle.trim()
        val content = editContent
        launchTask {
            val now = System.currentTimeMillis()
            val encTitle = AesCipher.encrypt(title, key)
            val encContent = AesCipher.encrypt(content, key)
            if (id == 0L) {
                noteDao.insert(NoteEntity(title = encTitle, encryptedContent = encContent, titleEncrypted = true, createdAt = now, updatedAt = now))
                message = "Заметка «$title» сохранена"
            } else {
                val old = entities.firstOrNull { it.id == id } ?: throw IllegalStateException("Заметка не найдена")
                noteDao.update(old.copy(title = encTitle, encryptedContent = encContent, titleEncrypted = true, updatedAt = now))
                message = "Изменения сохранены"
                if (revealedId == id) hideRevealed()
            }
            cancelEdit()
        }
    }

    /** Быстрое добавление (например, из генератора паролей). */
    fun addQuick(title: String, content: String): Boolean {
        val key = vaultKey ?: return false
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            noteDao.insert(
                NoteEntity(
                    title = AesCipher.encrypt(title, key), encryptedContent = AesCipher.encrypt(content, key),
                    titleEncrypted = true, createdAt = now, updatedAt = now
                )
            )
        }
        return true
    }

    fun delete(note: VaultNote) = launchTask {
        noteDao.delete(note.id)
        if (revealedId == note.id) hideRevealed()
        message = "Заметка «${note.title}» удалена"
    }

    fun reveal(note: VaultNote) {
        val key = vaultKey ?: return
        revealedContent = guard { AesCipher.decrypt(note.encryptedContent, key) } ?: return
        revealedId = note.id
    }

    fun hideRevealed() {
        revealedId = null
        revealedContent = ""
    }

    fun decryptContent(note: VaultNote): String? {
        val key = vaultKey ?: return null
        return guard { AesCipher.decrypt(note.encryptedContent, key) }
    }

    // ------------------------------------------------------------ смена пароля

    fun changePassword(newPassword: String, confirm: String, onDone: () -> Unit) {
        val oldKey = vaultKey ?: return
        when {
            newPassword.length < 8 -> { error = "Новый пароль — минимум 8 символов"; return }
            newPassword != confirm -> { error = "Пароли не совпадают"; return }
        }
        val iterations = settings.pbkdf2Iterations
        launchTask {
            val salt = KeyDerivation.generateSalt()
            val newKey = withContext(Dispatchers.Default) { KeyDerivation.deriveKey(newPassword.toCharArray(), salt, iterations) }
            val current = noteDao.getAll()
            val reencrypted = withContext(Dispatchers.Default) {
                current.map { e ->
                    val title = if (e.titleEncrypted) AesCipher.decrypt(e.title, oldKey) else e.title
                    val content = AesCipher.decrypt(e.encryptedContent, oldKey)
                    e.copy(title = AesCipher.encrypt(title, newKey), encryptedContent = AesCipher.encrypt(content, newKey), titleEncrypted = true)
                }
            }
            val newMeta = VaultMetaEntity(
                saltBase64 = KeyDerivation.saltToString(salt),
                verifier = AesCipher.encrypt(VERIFIER_PLAIN, newKey),
                iterations = iterations
            )
            // Всё или ничего: если что-то упадёт, в базе останется старая версия
            db.withTransaction {
                noteDao.updateAll(reencrypted)
                metaDao.insert(newMeta)
            }
            meta = newMeta
            vaultKey = newKey
            refreshDecrypted()
            message = "Мастер-пароль изменён, перешифровано заметок: ${reencrypted.size}"
            onDone()
        }
    }

    // ------------------------------------------------------------ резервная копия

    var backupFile by mutableStateOf<File?>(null)
        private set

    /**
     * Экспорт: JSON с параметрами KDF, верификатором и уже зашифрованными заметками.
     * Расшифровать копию можно только мастер-паролем, действовавшим на момент экспорта.
     */
    fun exportBackup() {
        val m = meta ?: return
        if (vaultKey == null) return
        launchTask {
            val json = JSONObject().apply {
                put("format", BACKUP_FORMAT)
                put("version", 1)
                put("salt", m.saltBase64)
                put("iterations", m.iterations)
                put("verifier", m.verifier)
                put("exportedAt", System.currentTimeMillis())
                put("notes", JSONArray().apply {
                    noteDao.getAll().filter { it.titleEncrypted }.forEach { e ->
                        put(JSONObject().apply {
                            put("title", e.title)
                            put("content", e.encryptedContent)
                            put("createdAt", e.createdAt)
                            put("updatedAt", e.updatedAt)
                        })
                    }
                })
            }
            val stamp = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
            val f = FileHelper.uniqueFile(app, "cipherforge-vault-$stamp.cfvault")
            withContext(Dispatchers.IO) { f.writeText(json.toString(2)) }
            backupFile = f
            message = "Резервная копия готова: сохрани её или отправь себе"
        }
    }

    fun clearBackup() { backupFile = null }

    /** Импорт: заметки из копии перешифровываются текущим ключом и ДОБАВЛЯЮТСЯ к существующим. */
    fun importBackup(uri: Uri, backupPassword: String, onDone: () -> Unit) {
        val key = vaultKey ?: return
        if (backupPassword.isEmpty()) { error = "Введи пароль резервной копии"; return }
        launchTask {
            val text = withContext(Dispatchers.IO) { FileHelper.readText(app, uri, 20 * 1024 * 1024) }
            val json = runCatching { JSONObject(text) }.getOrNull()
            require(json != null && json.optString("format") == BACKUP_FORMAT) { "Это не резервная копия CipherForge" }
            val salt = KeyDerivation.saltFromString(json.getString("salt"))
            val iterations = json.getInt("iterations")
            val backupKey = withContext(Dispatchers.Default) { KeyDerivation.deriveKey(backupPassword.toCharArray(), salt, iterations) }
            val verifier = json.optString("verifier", "")
            val ok = verifier.isNotEmpty() && runCatching { AesCipher.decrypt(verifier, backupKey) == VERIFIER_PLAIN }.getOrDefault(false)
            if (!ok) throw IllegalArgumentException("Неверный пароль резервной копии")
            val arr = json.getJSONArray("notes")
            val imported = withContext(Dispatchers.Default) {
                (0 until arr.length()).map { i ->
                    val o = arr.getJSONObject(i)
                    val title = AesCipher.decrypt(o.getString("title"), backupKey)
                    val content = AesCipher.decrypt(o.getString("content"), backupKey)
                    NoteEntity(
                        title = AesCipher.encrypt(title, key), encryptedContent = AesCipher.encrypt(content, key),
                        titleEncrypted = true, createdAt = o.optLong("createdAt"), updatedAt = o.optLong("updatedAt")
                    )
                }
            }
            db.withTransaction { imported.forEach { noteDao.insert(it) } }
            message = "Импортировано заметок: ${imported.size}"
            onDone()
        }
    }

    fun consumeMessage() { message = null }

    override fun onCleared() {
        vaultKey = null
        super.onCleared()
    }

    companion object {
        private const val VERIFIER_PLAIN = "CipherForge vault verifier v1"
        private const val BACKUP_FORMAT = "cipherforge-vault-backup"
    }
}
