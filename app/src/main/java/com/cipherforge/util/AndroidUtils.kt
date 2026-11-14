package com.cipherforge.util

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import java.io.File

/** Буфер обмена с пометкой «секрет» и автоочисткой. */
object ClipboardHelper {
    private const val LABEL = "CipherForge"
    private val handler = Handler(Looper.getMainLooper())
    private var pendingClear: Runnable? = null

    /**
     * @param sensitive на Android 13+ система не покажет содержимое во всплывающем превью.
     * @param clearAfterSeconds через сколько секунд очистить буфер (0 — не очищать).
     */
    fun copy(context: Context, text: String, sensitive: Boolean, clearAfterSeconds: Int) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText(LABEL, text)
        if (sensitive) {
            clip.description.extras = PersistableBundle().apply {
                if (Build.VERSION.SDK_INT >= 33) putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                else putBoolean("android.content.extra.IS_SENSITIVE", true)
            }
        }
        cm.setPrimaryClip(clip)

        pendingClear?.let { handler.removeCallbacks(it) }
        if (sensitive && clearAfterSeconds > 0) {
            val r = Runnable {
                // Очищаем, только если в буфере всё ещё наш текст (метка CipherForge).
                // Если система не даёт прочитать описание (приложение в фоне) — очищаем на всякий случай.
                val desc = runCatching { cm.primaryClipDescription }.getOrNull()
                if (desc == null || desc.label == LABEL) {
                    if (Build.VERSION.SDK_INT >= 28) cm.clearPrimaryClip()
                    else cm.setPrimaryClip(ClipData.newPlainText("", ""))
                }
                pendingClear = null
            }
            pendingClear = r
            handler.postDelayed(r, clearAfterSeconds * 1000L)
        }
    }
}

/** Работа с файлами: имена, размеры, временная папка, «Поделиться», «Открыть». */
object FileHelper {
    data class PickedFile(val uri: Uri, val name: String, val size: Long)

    fun describe(context: Context, uri: Uri): PickedFile {
        var name: String? = null
        var size = -1L
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val si = c.getColumnIndex(OpenableColumns.SIZE)
                    if (ni >= 0 && !c.isNull(ni)) name = c.getString(ni)
                    if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
                }
            }
        }
        return PickedFile(uri, name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "file", size)
    }

    /** Папка для результатов. Очищается при каждом холодном старте приложения. */
    fun workDir(context: Context): File = File(context.cacheDir, "shared").apply { mkdirs() }

    fun clearWorkDir(context: Context) {
        workDir(context).listFiles()?.forEach { it.deleteRecursively() }
    }

    /** Уникальное имя в рабочей папке: report.pdf → report (2).pdf. */
    fun uniqueFile(context: Context, name: String): File {
        val dir = workDir(context)
        var f = File(dir, name)
        if (!f.exists()) return f
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "")
        var i = 2
        while (f.exists()) {
            f = File(dir, if (ext.isEmpty()) "$base ($i)" else "$base ($i).$ext")
            i++
        }
        return f
    }

    fun mimeOf(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext == "cfenc") return "application/octet-stream"
        if (ext == "sig") return "text/plain"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    private fun uriFor(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.files", file)

    fun shareFile(context: Context, file: File, displayName: String = file.name) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeOf(displayName)
            putExtra(Intent.EXTRA_STREAM, uriFor(context, file))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Поделиться: $displayName").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun openFile(context: Context, file: File): Boolean {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uriFor(context, file), mimeOf(file.name))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    fun copyToUri(context: Context, file: File, target: Uri) {
        val out = context.contentResolver.openOutputStream(target, "w") ?: throw IllegalStateException("Не удалось открыть файл для записи")
        out.use { o -> file.inputStream().use { it.copyTo(o, 64 * 1024) } }
    }

    fun readText(context: Context, uri: Uri, maxBytes: Int = 64 * 1024): String {
        val input = context.contentResolver.openInputStream(uri) ?: throw IllegalStateException("Не удалось открыть файл")
        return input.use { String(com.cipherforge.crypto.StreamCipher.readFully(it, maxBytes), Charsets.UTF_8) }
    }
}

fun shareText(context: Context, text: String, title: String = "Поделиться") {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** То, чем с приложением «поделились» из другого приложения (текст или файл). */
sealed interface IncomingShare {
    data class Text(val text: String) : IncomingShare
    data class Stream(val uri: Uri) : IncomingShare
}

object IncomingShareHolder {
    var pending by mutableStateOf<IncomingShare?>(null)

    fun handle(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val stream: Uri? = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)
                pending = when {
                    stream != null -> IncomingShare.Stream(stream)
                    !text.isNullOrBlank() -> IncomingShare.Text(text)
                    else -> null
                }
            }
            Intent.ACTION_VIEW -> intent.data?.let { pending = IncomingShare.Stream(it) }
        }
    }
}
