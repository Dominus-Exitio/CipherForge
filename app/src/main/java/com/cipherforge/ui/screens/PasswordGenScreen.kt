package com.cipherforge.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cipherforge.ui.components.BusyButton
import com.cipherforge.ui.components.ChoiceChips
import com.cipherforge.ui.components.ErrorBanner
import com.cipherforge.ui.components.InfoCard
import com.cipherforge.ui.components.LabeledSwitch
import com.cipherforge.ui.components.LocalSnackbar
import com.cipherforge.ui.components.ModeSwitch
import com.cipherforge.ui.components.ScreenColumn
import com.cipherforge.ui.components.SecretField
import com.cipherforge.ui.components.SectionCard
import com.cipherforge.ui.components.StrengthMeter
import com.cipherforge.ui.components.TextInput
import com.cipherforge.ui.components.rememberCopier
import com.cipherforge.ui.theme.CodeStyle
import com.cipherforge.ui.theme.Extra
import com.cipherforge.viewmodel.GenMode
import com.cipherforge.viewmodel.PasswordGenViewModel
import com.cipherforge.viewmodel.VaultViewModel
import kotlinx.coroutines.launch

@Composable
fun PasswordGenScreen(onOpenVault: () -> Unit, vm: PasswordGenViewModel = viewModel()) {
    val vault: VaultViewModel = viewModel()
    val copy = rememberCopier()
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    var saveDialog by remember { mutableStateOf(false) }
    // Объявлено до ScreenColumn: используется и в колонке, и в диалоге сохранения ниже
    val g = vm.generated

    ScreenColumn {
        InfoCard(
            "Пароль генерируется криптографически стойким ГСЧ (SecureRandom) — каждый символ равновероятен. " +
                "Стойкость измеряется в битах энтропии: каждый бит удваивает число вариантов для перебора. " +
                "60+ бит — хороший пароль, 80+ — отличный. Парольная фраза из 6 случайных слов словаря EFF (7776 слов) " +
                "даёт ≈ 77 бит и запоминается гораздо легче, чем «Xk#9!qZ…». " +
                "Внизу можно проверить свой пароль: оценка учитывает словари, клавиатурные дорожки, годы и повторы."
        )

        ModeSwitch(GenMode.entries, vm.mode, { it.label }, { vm.selectMode(it) })

        // ---- Результат
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            SelectionContainer {
                Text(
                    colorize(g?.password ?: "…", Extra.colors.gold, MaterialTheme.colorScheme.secondary, MaterialTheme.colorScheme.onSurface),
                    style = CodeStyle.copy(fontSize = 22.sp, lineHeight = 30.sp),
                    modifier = Modifier.padding(18.dp)
                )
            }
        }
        vm.generatedEstimate?.let { StrengthMeter(it, compact = true) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            BusyButton("Ещё", { vm.regenerate() }, Modifier.weight(1f), Icons.Filled.Refresh, outlined = true)
            BusyButton("Копировать", { g?.let { copy(it.password, true) } }, Modifier.weight(1f), Icons.Filled.ContentCopy)
        }
        BusyButton(
            if (vault.isUnlocked) "Сохранить в хранилище" else "Сохранить в хранилище (открыть его)",
            { if (vault.isUnlocked) saveDialog = true else onOpenVault() },
            Modifier.fillMaxWidth(), Icons.Filled.Lock, outlined = true, enabled = g != null
        )
        ErrorBanner(vm.error) { vm.clearError() }

        // ---- Настройки
        SectionCard("Параметры", Icons.Filled.Tune) {
            when (vm.mode) {
                GenMode.CHARS -> {
                    val o = vm.options
                    Text("Длина: ${o.length}", style = MaterialTheme.typography.labelLarge)
                    Slider(o.length.toFloat(), { vm.updateOptions(o.copy(length = it.toInt())) }, valueRange = 8f..64f)
                    LabeledSwitch("Строчные a–z", o.lower, { vm.updateOptions(o.copy(lower = it)) })
                    LabeledSwitch("Заглавные A–Z", o.upper, { vm.updateOptions(o.copy(upper = it)) })
                    LabeledSwitch("Цифры 0–9", o.digits, { vm.updateOptions(o.copy(digits = it)) })
                    LabeledSwitch("Символы !@#…", o.symbols, { vm.updateOptions(o.copy(symbols = it)) })
                    LabeledSwitch("Без похожих символов", o.excludeAmbiguous, { vm.updateOptions(o.copy(excludeAmbiguous = it)) }, "Убрать l, I, 1, O, 0 — удобно, если пароль придётся перепечатывать")
                }
                GenMode.PASSPHRASE -> {
                    val o = vm.phraseOptions
                    Text("Слов: ${o.words}", style = MaterialTheme.typography.labelLarge)
                    Slider(o.words.toFloat(), { vm.updatePhrase(o.copy(words = it.toInt())) }, valueRange = 4f..10f, steps = 5)
                    Text("Разделитель", style = MaterialTheme.typography.labelLarge)
                    ChoiceChips(listOf("-", " ", ".", "_", ""), o.separator, { if (it.isEmpty()) "нет" else if (it == " ") "пробел" else it }, { vm.updatePhrase(o.copy(separator = it)) })
                    LabeledSwitch("С заглавной буквы", o.capitalize, { vm.updatePhrase(o.copy(capitalize = it)) })
                    LabeledSwitch("Добавить цифру", o.addNumber, { vm.updatePhrase(o.copy(addNumber = it)) })
                }
                GenMode.PIN -> {
                    Text("Цифр: ${vm.pinLength}", style = MaterialTheme.typography.labelLarge)
                    Slider(vm.pinLength.toFloat(), { vm.updatePin(it.toInt()) }, valueRange = 4f..12f, steps = 7)
                    Text(
                        "PIN короткий и стоек только там, где число попыток ограничено (карта, SIM, телефон).",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // ---- Проверка своего пароля
        SectionCard("Проверить свой пароль", Icons.Filled.Verified, subtitle = "Пароль никуда не отправляется и не сохраняется") {
            SecretField(vm.checkInput, { vm.checkInput = it }, "Пароль для проверки")
            if (vm.checkInput.isNotEmpty()) StrengthMeter(vm.checkEstimate, compact = false)
            if (g != null) TextButton(onClick = { vm.useGeneratedForCheck() }) { Text("Проверить сгенерированный") }
        }
    }

    if (saveDialog && g != null) {
        var title by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { saveDialog = false },
            title = { Text("Сохранить в хранилище") },
            text = { TextInput(title, { title = it }, "Для чего пароль (сайт, сервис)") },
            confirmButton = {
                TextButton(onClick = {
                    val ok = vault.addQuick(title.ifBlank { "Пароль" }, g.password)
                    saveDialog = false
                    scope.launch { snackbar.showSnackbar(if (ok) "Сохранено в хранилище" else "Хранилище заблокировано") }
                }) { Text("Сохранить") }
            },
            dismissButton = { TextButton(onClick = { saveDialog = false }) { Text("Отмена") } }
        )
    }
}

/** Цифры — золотом, символы — чернильно-синим: так пароль легче прочитать и перепечатать. */
private fun colorize(text: String, digit: Color, symbol: Color, letter: Color): AnnotatedString = buildAnnotatedString {
    for (ch in text) {
        val c = when {
            ch.isDigit() -> digit
            ch.isLetter() -> letter
            else -> symbol
        }
        withStyle(SpanStyle(color = c)) { append(ch) }
    }
}
