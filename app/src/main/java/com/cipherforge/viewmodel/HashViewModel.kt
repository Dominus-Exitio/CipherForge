package com.cipherforge.viewmodel

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.cipherforge.crypto.Encoding
import com.cipherforge.crypto.HashAlgorithm
import com.cipherforge.crypto.HashService
import com.cipherforge.util.FileHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class HashRow(val algorithm: HashAlgorithm, val isHmac: Boolean, val value: ByteArray, val matches: Boolean?) {
    val hex: String get() = Encoding.toHex(value)
    val base64: String get() = Encoding.encodeBase64(value)
    val title: String get() = if (isHmac) "HMAC-${algorithm.label}" else algorithm.label
}

/**
 * Хеши и контрольные суммы. Главный сценарий — «проверить скачанный файл»:
 * выбрал файл, вставил сумму с сайта → приложение само поймёт алгоритм по длине
 * и покажет: совпадает или нет.
 */
class HashViewModel(application: Application) : BaseViewModel(application) {

    var source by mutableStateOf(DataSource.FILE)
    var text by mutableStateOf("")
    var file by mutableStateOf<FileHelper.PickedFile?>(null)
        private set
    var selected by mutableStateOf(setOf(HashAlgorithm.SHA256))
        private set
    var hmacEnabled by mutableStateOf(false)
    var hmacKey by mutableStateOf("")
    var expected by mutableStateOf("")
    var results by mutableStateOf<List<HashRow>>(emptyList())
        private set
    var progress by mutableFloatStateOf(0f)
        private set

    fun toggle(alg: HashAlgorithm) {
        selected = if (alg in selected) selected - alg else selected + alg
    }

    fun selectFile(uri: Uri) = launchTask {
        file = withContext(Dispatchers.IO) { FileHelper.describe(app, uri) }
        results = emptyList()
    }

    /** Алгоритмы, которые подходят под длину вставленной контрольной суммы. */
    val expectedBytes: ByteArray? get() = HashService.parseExpected(expected)

    val expectedHint: String?
        get() {
            if (expected.isBlank()) return null
            val b = expectedBytes ?: return "Не похоже на контрольную сумму (нужен hex или base64)"
            val guess = HashAlgorithm.guessByHexLength(b.size * 2)
            return if (guess.isEmpty()) "Длина ${b.size * 8} бит не соответствует известным алгоритмам"
            else "Похоже на ${guess.joinToString(" или ") { it.label }} — будет проверено автоматически"
        }

    fun compute() {
        val exp = expectedBytes
        val algs = (selected + (exp?.let { HashAlgorithm.guessByHexLength(it.size * 2) } ?: emptyList()))
            .filter { it.isSupported }
            .sortedBy { it.ordinal }
        if (algs.isEmpty()) { error = "Выбери хотя бы один алгоритм"; return }
        if (hmacEnabled && hmacKey.isEmpty()) { error = "Введи ключ HMAC"; return }
        val keyBytes = hmacKey.toByteArray(Charsets.UTF_8)
        val src = source
        val f = file
        if (src == DataSource.FILE && f == null) { error = "Выбери файл"; return }
        progress = 0f
        launchTask {
            val rows = withContext(Dispatchers.IO) {
                fun open() = app.contentResolver.openInputStream(f!!.uri)?.buffered(128 * 1024)
                    ?: throw IllegalStateException("Не удалось открыть файл")
                val onProgress: (Long) -> Unit = { done ->
                    if (f != null && f.size > 0) progress = (done.toFloat() / f.size).coerceIn(0f, 1f)
                }
                if (hmacEnabled) {
                    algs.filter { it.isHmacSupported }.map { alg ->
                        val v = if (src == DataSource.TEXT) HashService.hmac(keyBytes, text.toByteArray(Charsets.UTF_8), alg)
                        else open().use { HashService.hmac(keyBytes, it, alg, onProgress) }
                        HashRow(alg, true, v, null)
                    }
                } else {
                    val map = if (src == DataSource.TEXT) algs.associateWith { HashService.digest(text.toByteArray(Charsets.UTF_8), it) }
                    else open().use { HashService.digestMany(it, algs, onProgress) }
                    algs.map { HashRow(it, false, map.getValue(it), null) }
                }
            }
            results = rows.map { row ->
                if (exp != null && exp.size == row.value.size) row.copy(matches = HashService.constantTimeEquals(exp, row.value)) else row
            }
            progress = 1f
        }
    }

    /** Итог сверки: true — совпала хотя бы одна сумма подходящей длины. */
    val verdict: Boolean?
        get() {
            val checked = results.filter { it.matches != null }
            if (checked.isEmpty()) return null
            return checked.any { it.matches == true }
        }
}
