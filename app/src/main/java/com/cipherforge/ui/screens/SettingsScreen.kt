package com.cipherforge.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.cipherforge.BuildConfig
import com.cipherforge.crypto.AeadAlgorithm
import com.cipherforge.settings.AppSettings
import com.cipherforge.settings.ThemeMode
import com.cipherforge.ui.components.BusyButton
import com.cipherforge.ui.components.ChoiceChips
import com.cipherforge.ui.components.GoldDivider
import com.cipherforge.ui.components.KeyValueRow
import com.cipherforge.ui.components.LabeledSwitch
import com.cipherforge.ui.components.LocalSnackbar
import com.cipherforge.ui.components.ScreenColumn
import com.cipherforge.ui.components.SectionCard
import com.cipherforge.ui.navigation.Dest
import com.cipherforge.util.FileHelper
import com.cipherforge.util.Format
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(onOpen: (Dest) -> Unit) {
    val context = LocalContext.current
    val s = AppSettings.get(context)
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()

    ScreenColumn {
        SectionCard("Оформление", Icons.Filled.Palette) {
            ChoiceChips(ThemeMode.entries, s.themeMode, { it.label }, { s.updateTheme(it) })
        }

        SectionCard("Безопасность", Icons.Filled.Security) {
            Label("Очищать буфер обмена после копирования секрета")
            ChoiceChips(AppSettings.CLIPBOARD_CHOICES, s.clipboardClearSeconds, { if (it == 0) "никогда" else "$it с" }, { s.updateClipboard(it) })
            GoldDivider()
            Label("Автоблокировка хранилища")
            ChoiceChips(
                AppSettings.AUTOLOCK_CHOICES, s.autoLockMinutes,
                { when (it) { -1 -> "никогда"; 0 -> "сразу"; else -> "$it мин" } },
                { s.updateAutoLock(it) }
            )
            GoldDivider()
            LabeledSwitch(
                "Запретить скриншоты", s.blockScreenshots, { s.updateBlockScreenshots(it) },
                "Экран не попадёт на скриншоты, запись экрана и в превью недавних приложений"
            )
        }

        SectionCard("Криптография", Icons.Filled.Speed) {
            Label("Итерации PBKDF2 для новых шифротекстов и хранилищ")
            ChoiceChips(AppSettings.ITERATION_CHOICES, s.pbkdf2Iterations, { Format.grouped(it.toLong()) }, { s.updateIterations(it) })
            Text(
                "Больше — дороже перебор для атакующего, но дольше ожидание для тебя. 600 000 — рекомендация OWASP (2023) для PBKDF2-SHA256. " +
                    "Сколько это занимает на твоём телефоне — смотри в бенчмарке.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            BusyButton("Открыть бенчмарк", { onOpen(Dest.BENCHMARK) }, icon = Icons.Filled.Speed, outlined = true)
            GoldDivider()
            Label("Алгоритм по умолчанию")
            ChoiceChips(AeadAlgorithm.entries, s.defaultAead, { it.label }, { s.updateAead(it) }, enabled = { it.isSupported })
        }

        SectionCard("Данные", Icons.Filled.CleaningServices) {
            Text(
                "Результаты шифрования файлов и резервные копии лежат во временной папке приложения, пока ты их не сохранишь. " +
                    "Она очищается автоматически при каждом запуске.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            BusyButton("Очистить сейчас", {
                FileHelper.clearWorkDir(context)
                scope.launch { snackbar.showSnackbar("Временные файлы удалены") }
            }, icon = Icons.Filled.CleaningServices, outlined = true)
        }

        SectionCard("О приложении", Icons.Filled.Info) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                KeyValueRow("Версия", BuildConfig.VERSION_NAME)
                KeyValueRow("Режим работы", "полностью офлайн")
                KeyValueRow("Симметричные", "AES-256-GCM, ChaCha20-Poly1305")
                KeyValueRow("Асимметричные", "RSA-OAEP, ECDH P-256")
                KeyValueRow("Подписи", "ECDSA P-256, RSA-PSS")
                KeyValueRow("Вывод ключей", "PBKDF2-SHA256, HKDF-SHA256")
                KeyValueRow("Хранение ключей", "Android Keystore")
            }
            Text(
                "Учебный проект курса «Современные технологии в программировании». " +
                    "Не используйте для защиты по-настоящему критичных данных без независимого аудита.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge)
}
