package com.cipherforge.viewmodel

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cipherforge.crypto.CorruptedDataException
import com.cipherforge.crypto.NotCipherForgeFileException
import com.cipherforge.crypto.WrongPasswordException
import com.cipherforge.data.KeyRepository
import com.cipherforge.settings.AppSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import javax.crypto.AEADBadTagException

/**
 * Общая основа ViewModel всех экранов-инструментов:
 *  - флаг [busy] — идёт длительная операция (показываем индикатор, блокируем кнопки);
 *  - [error] — понятное человеку сообщение об ошибке;
 *  - [launchTask] — запуск операции в фоне. Тяжёлая криптография (PBKDF2, RSA, файлы)
 *    больше не выполняется в UI-потоке — в первой версии экран «замерзал» на секунду.
 */
abstract class BaseViewModel(application: Application) : AndroidViewModel(application) {
    protected val app: Application get() = getApplication()
    protected val settings: AppSettings get() = AppSettings.get(app)
    protected val keys: KeyRepository get() = KeyRepository.get(app)

    var busy by mutableStateOf(false)
        protected set
    var error by mutableStateOf<String?>(null)
        protected set

    fun clearError() {
        error = null
    }

    protected fun launchTask(block: suspend CoroutineScope.() -> Unit): Job = viewModelScope.launch {
        busy = true
        error = null
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            error = friendlyMessage(e)
        } finally {
            busy = false
        }
    }

    /** Синхронная операция с перехватом ошибки — для быстрых действий. */
    protected fun <T> guard(block: () -> T): T? {
        error = null
        return try {
            block()
        } catch (e: Exception) {
            error = friendlyMessage(e)
            null
        }
    }
}

fun friendlyMessage(e: Throwable): String = when (e) {
    is WrongPasswordException -> "Неверный пароль или данные повреждены"
    is AEADBadTagException -> "Неверный ключ, или шифротекст изменён/повреждён"
    is CorruptedDataException, is NotCipherForgeFileException -> e.message ?: "Файл повреждён"
    is OutOfMemoryError -> "Недостаточно памяти"
    is IllegalArgumentException, is IllegalStateException -> e.message ?: "Некорректные данные"
    else -> e.message?.let { "Ошибка: $it" } ?: "Ошибка: ${e.javaClass.simpleName}"
}
