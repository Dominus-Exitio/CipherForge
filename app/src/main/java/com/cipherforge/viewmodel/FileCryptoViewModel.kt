package com.cipherforge.viewmodel

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.cipherforge.crypto.AeadAlgorithm
import com.cipherforge.crypto.KeyCodec
import com.cipherforge.crypto.StreamCipher
import com.cipherforge.data.MyKey
import com.cipherforge.crypto.KeyAlgorithm
import com.cipherforge.util.FileHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

enum class FileMode(val label: String) { ENCRYPT("Зашифровать"), DECRYPT("Расшифровать") }
enum class FileProtection(val label: String) { PASSWORD("Паролем"), RECIPIENT("Для получателя (RSA)") }

data class FileResult(
    val file: File,
    val displayName: String,
    val size: Long,
    val elapsedMs: Long,
    val wasEncryption: Boolean
) {
    val bytesPerSecond: Double get() = if (elapsedMs <= 0) 0.0 else size * 1000.0 / elapsedMs
}

/**
 * Шифрование файлов целиком (потоком, фрагментами по 64 КиБ).
 * Результат сохраняется во временную папку приложения, откуда его можно
 * «Сохранить как…» (системный диалог), «Поделиться» или открыть.
 */
class FileCryptoViewModel(application: Application) : BaseViewModel(application) {

    var mode by mutableStateOf(FileMode.ENCRYPT)
    var selected by mutableStateOf<FileHelper.PickedFile?>(null)
        private set
    /** Заголовок выбранного зашифрованного файла (без пароля видно, чем он защищён). */
    var header by mutableStateOf<StreamCipher.HeaderInfo?>(null)
        private set
    /** Для файла, зашифрованного под RSA-ключ, — наш подходящий ключ (если есть). */
    var matchingKey by mutableStateOf<MyKey?>(null)
        private set

    var protection by mutableStateOf(FileProtection.PASSWORD)
    var password by mutableStateOf("")
    var passwordConfirm by mutableStateOf("")
    /** Получатель для режима RSA (контакт, свой ключ или вставленный). */
    val peer = PeerKeyState(KeyAlgorithm.RSA)
    var algorithm by mutableStateOf(settings.defaultAead)

    var progress by mutableFloatStateOf(0f)
        private set
    var processedBytes by mutableLongStateOf(0L)
        private set
    var result by mutableStateOf<FileResult?>(null)
        private set
    /** Идёт шифрование/расшифровка (в отличие от busy — не включается при выборе файла). */
    var running by mutableStateOf(false)
        private set
    var info by mutableStateOf<String?>(null)
        private set

    private var job: Job? = null

    fun selectFile(uri: Uri) {
        result = null
        error = null
        info = null
        header = null
        matchingKey = null
        launchTask {
            val picked = withContext(Dispatchers.IO) { FileHelper.describe(app, uri) }
            selected = picked
            val h = withContext(Dispatchers.IO) {
                app.contentResolver.openInputStream(uri)?.use { StreamCipher.inspect(it) }
            }
            header = h
            if (h != null) {
                mode = FileMode.DECRYPT
                if (h is StreamCipher.HeaderInfo.RecipientProtected) {
                    matchingKey = keys.findMyKeyByKeyId(h.recipientKeyId)
                }
            } else if (mode == FileMode.DECRYPT) {
                mode = FileMode.ENCRYPT
                info = "Файл не зашифрован CipherForge — переключено на шифрование"
            }
        }
    }

    fun clearFile() {
        selected = null; header = null; matchingKey = null; result = null; info = null
    }

    val canRun: Boolean
        get() {
            if (selected == null || busy) return false
            return when (mode) {
                FileMode.ENCRYPT -> when (protection) {
                    FileProtection.PASSWORD -> password.isNotEmpty() && password == passwordConfirm
                    FileProtection.RECIPIENT -> peer.publicKey != null
                }
                FileMode.DECRYPT -> when (header) {
                    is StreamCipher.HeaderInfo.PasswordProtected -> password.isNotEmpty()
                    is StreamCipher.HeaderInfo.RecipientProtected -> matchingKey != null
                    null -> false
                }
            }
        }

    fun run() {
        val file = selected ?: return
        result = null
        progress = 0f
        processedBytes = 0
        running = true
        job = launchTask {
            try {
                val start = System.currentTimeMillis()
                val res = withContext(Dispatchers.IO) {
                    val currentJob = coroutineContext[Job]
                    var lastUpdate = 0L
                    val onProgress: (Long) -> Unit = { done ->
                        currentJob?.ensureActive() // кнопка «Отмена»
                        val now = System.currentTimeMillis()
                        if (now - lastUpdate > 80) {
                            lastUpdate = now
                            processedBytes = done
                            progress = if (file.size > 0) (done.toFloat() / file.size).coerceIn(0f, 1f) else -1f
                        }
                    }
                    when (mode) {
                        FileMode.ENCRYPT -> encrypt(file, onProgress)
                        FileMode.DECRYPT -> decrypt(file, onProgress)
                    }
                }
                progress = 1f
                result = res.copy(elapsedMs = System.currentTimeMillis() - start)
                if (mode == FileMode.ENCRYPT) { password = ""; passwordConfirm = "" }
            } finally {
                running = false
            }
        }
    }

    private suspend fun encrypt(file: FileHelper.PickedFile, onProgress: (Long) -> Unit): FileResult {
        val prot: StreamCipher.Protection = when (protection) {
            FileProtection.PASSWORD -> StreamCipher.Protection.Password(password.toCharArray(), settings.pbkdf2Iterations)
            FileProtection.RECIPIENT -> StreamCipher.Protection.Recipient(peer.publicKey ?: throw IllegalStateException("Выбери получателя"))
        }
        val out = FileHelper.uniqueFile(app, StreamCipher.suggestEncryptedName(file.name))
        try {
            val input = app.contentResolver.openInputStream(file.uri) ?: throw IllegalStateException("Не удалось открыть файл")
            input.use { i ->
                out.outputStream().buffered(128 * 1024).use { o ->
                    StreamCipher.encrypt(i, o, file.name, file.size, prot, algorithm, onProgress = onProgress)
                }
            }
        } catch (e: Throwable) {
            out.delete()
            throw e
        }
        return FileResult(out, out.name, out.length(), 0, wasEncryption = true)
    }

    private suspend fun decrypt(file: FileHelper.PickedFile, onProgress: (Long) -> Unit): FileResult {
        val unlock: StreamCipher.Unlock = when (header) {
            is StreamCipher.HeaderInfo.RecipientProtected -> {
                val key = matchingKey ?: throw IllegalStateException("Нет подходящего ключа")
                StreamCipher.Unlock.PrivateKey(keys.privateKey(key.id))
            }
            else -> StreamCipher.Unlock.Password(password.toCharArray())
        }
        val tmp = FileHelper.uniqueFile(app, "decrypting.tmp")
        val meta = try {
            val input = app.contentResolver.openInputStream(file.uri) ?: throw IllegalStateException("Не удалось открыть файл")
            input.buffered(128 * 1024).use { i ->
                tmp.outputStream().buffered(128 * 1024).use { o -> StreamCipher.decrypt(i, o, unlock, onProgress) }
            }
        } catch (e: Throwable) {
            tmp.delete() // частично расшифрованные данные не оставляем
            throw e
        }
        val target = FileHelper.uniqueFile(app, meta.fileName)
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true); tmp.delete()
        }
        return FileResult(target, meta.fileName, target.length(), 0, wasEncryption = false)
    }

    fun cancel() {
        job?.cancel()
        busy = false
        running = false
        progress = 0f
        info = "Операция отменена"
    }

    fun saveTo(uri: Uri) {
        val r = result ?: return
        launchTask {
            withContext(Dispatchers.IO) { FileHelper.copyToUri(app, r.file, uri) }
            info = "Сохранено: ${r.displayName}"
        }
    }

    fun describeHeader(): String? = when (val h = header) {
        is StreamCipher.HeaderInfo.PasswordProtected ->
            "Зашифровано паролем · ${h.algorithm.label} · PBKDF2 × ${"%,d".format(h.iterations).replace(',', ' ')}"
        is StreamCipher.HeaderInfo.RecipientProtected ->
            "Зашифровано для RSA-ключа ${KeyCodec.formatFingerprint(h.recipientKeyId)} · ${h.algorithm.label}"
        null -> null
    }

    fun supportedAlgorithms(): List<AeadAlgorithm> = AeadAlgorithm.supported()
}
