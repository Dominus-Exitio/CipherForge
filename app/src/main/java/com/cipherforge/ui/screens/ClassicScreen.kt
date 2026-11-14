package com.cipherforge.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cipherforge.crypto.ClassicCiphers
import com.cipherforge.ui.components.ActionPair
import com.cipherforge.ui.components.BusyButton
import com.cipherforge.ui.components.ChoiceChips
import com.cipherforge.ui.components.ErrorBanner
import com.cipherforge.ui.components.InfoCard
import com.cipherforge.ui.components.ResultCard
import com.cipherforge.ui.components.ScreenColumn
import com.cipherforge.ui.components.SectionCard
import com.cipherforge.ui.components.TextInput
import com.cipherforge.ui.components.rememberCopier
import com.cipherforge.ui.theme.CodeStyle
import com.cipherforge.ui.theme.Extra
import com.cipherforge.viewmodel.CipherType
import com.cipherforge.viewmodel.CipherViewModel

@Composable
fun ClassicScreen(vm: CipherViewModel = viewModel()) {
    val copy = rememberCopier()
    ScreenColumn {
        InfoCard(infoFor(vm.selectedCipher), title = "Об алгоритме «${vm.selectedCipher.label}»")

        ChoiceChips(
            CipherType.entries, vm.selectedCipher, { it.label }, { vm.selectCipher(it) },
            enabled = { it.aead?.isSupported ?: true }
        )

        SectionCard("Текст", Icons.Filled.AutoStories) {
            TextInput(vm.inputText, { vm.inputText = it }, "Текст", minLines = 3, maxLines = 10)

            when (vm.selectedCipher) {
                CipherType.CAESAR -> {
                    Text("Сдвиг: ${vm.shift}", style = MaterialTheme.typography.labelLarge)
                    Slider(vm.shift.toFloat(), { vm.shift = it.toInt() }, valueRange = 1f..32f, steps = 30)
                }
                CipherType.VIGENERE -> TextInput(vm.keyword, { vm.keyword = it }, "Ключевое слово (латиница или кириллица)")
                CipherType.ATBASH -> Text(
                    "У Атбаша нет ключа: алфавит просто «переворачивается» (А↔Я, Б↔Ю). Шифрование и расшифровка совпадают.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                CipherType.AES, CipherType.CHACHA -> {
                    TextInput(
                        vm.keyInput, { vm.keyInput = it.trim() }, "Ключ 256 бит (base64)", mono = true, maxLines = 3,
                        isError = vm.keyProblem != null, supportingText = vm.keyProblem,
                        trailingIcon = if (vm.keyInput.isNotEmpty()) {
                            { IconButton(onClick = { copy(vm.keyInput, true) }) { Icon(Icons.Filled.ContentCopy, "Копировать ключ") } }
                        } else null
                    )
                    BusyButton("Сгенерировать ключ", { vm.generateKey() }, icon = Icons.Filled.Key, outlined = true)
                }
            }

            ErrorBanner(vm.error) { vm.clearError() }
            if (vm.selectedCipher == CipherType.ATBASH) {
                BusyButton("Преобразовать", { vm.encrypt() }, Modifier.fillMaxWidth(), Icons.Filled.Refresh)
            } else {
                ActionPair("Зашифровать", { vm.encrypt() }, Icons.Filled.Lock, "Расшифровать", { vm.decrypt() }, Icons.Filled.LockOpen)
            }
            if (vm.selectedCipher == CipherType.CAESAR) {
                BusyButton("Взломать перебором (не зная сдвига)", { vm.crack() }, Modifier.fillMaxWidth(), Icons.Filled.Search, outlined = true)
            }
        }

        ResultCard("Результат", vm.outputText, onUseAsInput = { vm.useOutputAsInput() })

        if (vm.crackResults.isNotEmpty()) {
            SectionCard("Взлом Цезаря", Icons.Filled.Search, subtitle = "Отсортировано по похожести на русский/английский текст (χ²). Нажми, чтобы применить.") {
                vm.crackResults.take(6).forEachIndexed { i, c ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.small)
                            .background(if (i == 0) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh)
                            .clickable { vm.applyCandidate(c) }
                            .padding(10.dp)
                    ) {
                        Text(
                            "Сдвиг ${c.shift}" + if (i == 0) " · самый вероятный" else "",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (i == 0) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                        )
                        Text(c.plainText, style = CodeStyle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        if (vm.selectedCipher.educational && vm.inputText.count { it.isLetter() } >= 10) {
            FrequencyChart(vm.inputText)
        }
    }
}

/** Гистограмма частот букв — основа частотного криптоанализа. */
@Composable
private fun FrequencyChart(text: String) {
    val freqs = remember(text) { ClassicCiphers.letterFrequencies(text).take(14) }
    if (freqs.isEmpty()) return
    val max = freqs.first().share
    SectionCard("Частоты букв", Icons.Filled.BarChart, subtitle = "Шифры замены сохраняют частоты: самая частая буква шифротекста — скорее всего «о» или «e»") {
        Row(
            Modifier
                .fillMaxWidth()
                .height(120.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            freqs.forEach { f ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height((90 * (f.share / max)).dp.coerceAtLeast(2.dp))
                            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                            .background(Extra.colors.gold)
                    )
                    Text(f.letter.toString(), style = CodeStyle)
                }
            }
        }
    }
}

private fun infoFor(t: CipherType): String = when (t) {
    CipherType.CAESAR -> "Каждая буква сдвигается на фиксированное число позиций: при сдвиге 3 «А» → «Г». " +
        "Ключей всего 32 (для русского) — шифр ломается перебором за доли секунды, что и показывает кнопка «Взломать». " +
        "Поддерживаются латиница и русский алфавит с «ё», регистр сохраняется."
    CipherType.VIGENERE -> "Многоалфавитный шифр: сдвиг каждой буквы задаётся очередной буквой ключевого слова. " +
        "Три века считался «неразгадываемым», пока Касиски (1863) не показал, как найти длину ключа по повторам. " +
        "Ключ может быть русским или латинским; небуквенные символы не шифруются и не сдвигают ключ."
    CipherType.ATBASH -> "Древнееврейский шифр: алфавит записывается задом наперёд. Ключа нет, поэтому это скорее кодировка, чем шифр."
    CipherType.AES -> "Современный стандарт (AES-256 в режиме GCM). Ключ — 256 случайных бит; перебрать 2²⁵⁶ вариантов невозможно. " +
        "GCM ещё и проверяет целостность: изменённый шифротекст не расшифруется. Ключ нужно передать собеседнику безопасно — " +
        "для этого есть ECDH, RSA или шифрование по паролю."
    CipherType.CHACHA -> "ChaCha20-Poly1305 — потоковый шифр Д. Бернштейна + код аутентичности Poly1305. Используется в TLS 1.3, WireGuard, Signal. " +
        "Быстрее AES на процессорах без аппаратного ускорения AES. Доступен на Android 9+."
}
