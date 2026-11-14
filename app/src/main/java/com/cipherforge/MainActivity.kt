package com.cipherforge

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import com.cipherforge.settings.AppSettings
import com.cipherforge.settings.ThemeMode
import com.cipherforge.ui.navigation.AppRoot
import com.cipherforge.ui.theme.CipherForgeTheme
import com.cipherforge.util.FileHelper
import com.cipherforge.util.IncomingShareHolder
import com.cipherforge.viewmodel.VaultViewModel

/**
 * Единственная Activity. Весь интерфейс — Jetpack Compose (см. ui/navigation/AppRoot.kt),
 * вся логика — во ViewModel (пакет viewmodel), криптография — в пакете crypto (без Android-зависимостей,
 * покрыта юнит-тестами).
 */
class MainActivity : ComponentActivity() {

    private val vault: VaultViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            FileHelper.clearWorkDir(this)            // временные расшифрованные файлы прошлой сессии
            IncomingShareHolder.handle(intent)       // «Поделиться → CipherForge»
        }
        val settings = AppSettings.get(this)

        setContent {
            val dark = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            // Иконки статус-бара — светлые на тёмной теме и тёмные на светлой
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                )
                onDispose {}
            }
            LaunchedEffect(settings.blockScreenshots) {
                if (settings.blockScreenshots) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
            CipherForgeTheme(darkTheme = dark) {
                AppRoot()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        IncomingShareHolder.handle(intent)
    }

    override fun onStart() {
        super.onStart()
        vault.onAppForeground()
    }

    override fun onStop() {
        super.onStop()
        // Поворот экрана — не уход из приложения, хранилище не блокируем
        if (!isChangingConfigurations) vault.onAppBackground()
    }
}
