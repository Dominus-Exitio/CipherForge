package com.cipherforge.viewmodel

import android.app.Application
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.cipherforge.crypto.Benchmark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Бенчмарк AES vs ChaCha20 (и не только) на этом телефоне. */
class BenchmarkViewModel(application: Application) : BaseViewModel(application) {

    val results = mutableStateListOf<Benchmark.Result>()
    var currentTask by mutableStateOf<String?>(null)
        private set
    var done by mutableIntStateOf(0)
        private set
    var total by mutableIntStateOf(0)
        private set
    var quick by mutableStateOf(false)

    private var job: Job? = null

    val deviceInfo: String
        get() = "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · " +
            (Build.SUPPORTED_ABIS.firstOrNull() ?: "?")

    fun run() {
        results.clear()
        val tasks = Benchmark.tasks(budgetMs = if (quick) 150 else 500, pbkdf2Iterations = settings.pbkdf2Iterations)
        total = tasks.size
        done = 0
        job = launchTask {
            for (t in tasks) {
                currentTask = t.name
                val r = withContext(Dispatchers.Default) {
                    coroutineContext.ensureActive()
                    t.run()
                }
                results.add(r)
                done++
            }
            currentTask = null
        }
    }

    fun cancel() {
        job?.cancel()
        currentTask = null
        busy = false
    }

    /** Короткий вывод для пользователя: кто быстрее на этом устройстве. */
    val verdict: String?
        get() {
            val aes = results.firstOrNull { it.name.startsWith("AES-256-GCM — шифрование") }?.value ?: return null
            val chacha = results.firstOrNull { it.name.startsWith("ChaCha20-Poly1305 — шифрование") }?.value ?: return null
            if (chacha <= 0) return "ChaCha20-Poly1305 недоступен на этом устройстве — используйте AES-256-GCM."
            val ratio = aes / chacha
            return when {
                ratio > 1.15 -> "AES-256-GCM быстрее в ${"%.1f".format(ratio)} раза — скорее всего, процессор ускоряет AES аппаратно (ARMv8 Crypto Extensions). Оптимальный выбор — AES."
                ratio < 0.87 -> "ChaCha20-Poly1305 быстрее в ${"%.1f".format(1 / ratio)} раза — аппаратного ускорения AES, похоже, нет. На этом устройстве выгоднее ChaCha20."
                else -> "Алгоритмы идут почти вровень — выбирайте любой, оба одинаково надёжны."
            }
        }
}
