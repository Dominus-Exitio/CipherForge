package com.cipherforge.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.cipherforge.crypto.AeadAlgorithm
import com.cipherforge.crypto.KeyDerivation

enum class ThemeMode(val label: String) { SYSTEM("Как в системе"), LIGHT("Светлая"), DARK("Тёмная") }

/**
 * Настройки приложения. Хранятся в SharedPreferences, а наружу отдаются как Compose-состояние —
 * при изменении настройки интерфейс перерисовывается сам.
 */
class AppSettings private constructor(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var themeMode by mutableStateOf(
        runCatching { ThemeMode.valueOf(prefs.getString(KEY_THEME, null) ?: "") }.getOrDefault(ThemeMode.SYSTEM)
    )
        private set

    /** Через сколько секунд очищать буфер обмена после копирования секрета (0 — не очищать). */
    var clipboardClearSeconds by mutableIntStateOf(prefs.getInt(KEY_CLIPBOARD, 60))
        private set

    /** Автоблокировка хранилища: -1 — никогда, 0 — сразу при сворачивании, N — через N минут в фоне. */
    var autoLockMinutes by mutableIntStateOf(prefs.getInt(KEY_AUTOLOCK, 1))
        private set

    /** FLAG_SECURE: запрет скриншотов и превью в списке недавних приложений. */
    var blockScreenshots by mutableStateOf(prefs.getBoolean(KEY_SECURE, false))
        private set

    /** Итерации PBKDF2 для НОВЫХ шифротекстов и хранилищ (старые хранят своё значение). */
    var pbkdf2Iterations by mutableIntStateOf(prefs.getInt(KEY_ITERATIONS, KeyDerivation.DEFAULT_ITERATIONS))
        private set

    var defaultAead by mutableStateOf(
        runCatching { AeadAlgorithm.valueOf(prefs.getString(KEY_AEAD, null) ?: "") }.getOrDefault(AeadAlgorithm.AES_256_GCM)
    )
        private set

    fun updateTheme(v: ThemeMode) { themeMode = v; prefs.edit().putString(KEY_THEME, v.name).apply() }
    fun updateClipboard(v: Int) { clipboardClearSeconds = v; prefs.edit().putInt(KEY_CLIPBOARD, v).apply() }
    fun updateAutoLock(v: Int) { autoLockMinutes = v; prefs.edit().putInt(KEY_AUTOLOCK, v).apply() }
    fun updateBlockScreenshots(v: Boolean) { blockScreenshots = v; prefs.edit().putBoolean(KEY_SECURE, v).apply() }
    fun updateIterations(v: Int) { pbkdf2Iterations = v; prefs.edit().putInt(KEY_ITERATIONS, v).apply() }
    fun updateAead(v: AeadAlgorithm) { defaultAead = v; prefs.edit().putString(KEY_AEAD, v.name).apply() }

    companion object {
        private const val KEY_THEME = "theme"
        private const val KEY_CLIPBOARD = "clipboard_clear"
        private const val KEY_AUTOLOCK = "auto_lock"
        private const val KEY_SECURE = "block_screenshots"
        private const val KEY_ITERATIONS = "pbkdf2_iterations"
        private const val KEY_AEAD = "default_aead"

        val ITERATION_CHOICES = listOf(210_000, 600_000, 1_000_000)
        val CLIPBOARD_CHOICES = listOf(0, 30, 60, 120)
        val AUTOLOCK_CHOICES = listOf(0, 1, 5, 15, -1)

        @Volatile
        private var INSTANCE: AppSettings? = null

        fun get(context: Context): AppSettings =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: AppSettings(context.applicationContext).also { INSTANCE = it }
            }
    }
}
