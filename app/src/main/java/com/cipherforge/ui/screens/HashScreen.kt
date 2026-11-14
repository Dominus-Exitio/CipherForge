package com.cipherforge.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cipherforge.crypto.HashAlgorithm
import com.cipherforge.ui.components.ActionIcon
import com.cipherforge.ui.components.BusyButton
import com.cipherforge.ui.components.ChoiceChips
import com.cipherforge.ui.components.CodeBlock
import com.cipherforge.ui.components.ErrorBanner
import com.cipherforge.ui.components.InfoCard
import com.cipherforge.ui.components.LabeledSwitch
import com.cipherforge.ui.components.MultiChips
import com.cipherforge.ui.components.Pill
import com.cipherforge.ui.components.ProgressPanel
import com.cipherforge.ui.components.ScreenColumn
import com.cipherforge.ui.components.SecretField
import com.cipherforge.ui.components.SectionCard
import com.cipherforge.ui.components.TextInput
import com.cipherforge.ui.components.VerdictCard
import com.cipherforge.ui.components.rememberCopier
import com.cipherforge.ui.theme.Extra
import com.cipherforge.util.Format
import com.cipherforge.viewmodel.DataSource
import com.cipherforge.viewmodel.HashViewModel

@Composable
fun HashScreen(vm: HashViewModel = viewModel()) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { vm.selectFile(it) } }
    val copy = rememberCopier()

    ScreenColumn {
        InfoCard(
            "Хеш — «отпечаток» данных фиксированной длины. Изменение одного бита меняет примерно половину бит хеша, " +
                "а подобрать другие данные с тем же хешем практически невозможно. Поэтому сайты публикуют контрольные суммы: " +
                "скачал файл → посчитал SHA-256 → сравнил. HMAC — хеш с секретным ключом: без ключа его не подделать. " +
                "MD5 и SHA-1 сломаны (найдены коллизии) — используйте их только для сверки со старыми суммами."
        )

        ChoiceChips(DataSource.entries, vm.source, { it.label }, { vm.source = it })

        SectionCard("Данные", Icons.Filled.Tag) {
            when (vm.source) {
                DataSource.TEXT -> TextInput(vm.text, { vm.text = it }, "Текст", minLines = 3, maxLines = 8)
                DataSource.FILE -> {
                    vm.file?.let { f ->
                        Column {
                            Text(f.name, style = MaterialTheme.typography.bodyLarge)
                            Text(Format.bytes(f.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    BusyButton(if (vm.file == null) "Выбрать файл" else "Другой файл", { picker.launch(arrayOf("*/*")) }, icon = Icons.Filled.AttachFile, outlined = vm.file != null)
                }
            }
            Text("Алгоритмы", style = MaterialTheme.typography.labelLarge)
            MultiChips(
                HashAlgorithm.supported(), vm.selected,
                { if (it.legacy) "${it.label} ⚠" else it.label },
                { vm.toggle(it) }
            )
            LabeledSwitch("HMAC (хеш с секретным ключом)", vm.hmacEnabled, { vm.hmacEnabled = it })
            if (vm.hmacEnabled) SecretField(vm.hmacKey, { vm.hmacKey = it }, "Ключ HMAC")
        }

        SectionCard("Проверка целостности", Icons.Filled.Verified, subtitle = "Вставь контрольную сумму с сайта — алгоритм определится сам") {
            TextInput(vm.expected, { vm.expected = it }, "Ожидаемая сумма (hex или base64)", mono = true, maxLines = 4, supportingText = vm.expectedHint)
        }

        ErrorBanner(vm.error) { vm.clearError() }
        if (vm.busy && vm.source == DataSource.FILE) {
            ProgressPanel(vm.progress, "Читаю файл… ${(vm.progress * 100).toInt()}%", null)
        }
        BusyButton("Вычислить", { vm.compute() }, Modifier.fillMaxWidth(), Icons.Filled.Tag, busy = vm.busy)

        vm.verdict?.let { ok ->
            VerdictCard(
                ok = ok,
                title = if (ok) "Контрольная сумма совпадает" else "Контрольная сумма НЕ совпадает",
                lines = listOf(if (ok) "Файл не изменён и не повреждён." else "Файл повреждён при скачивании или подменён. Не открывайте его.")
            )
        }

        vm.results.forEach { row ->
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(row.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    when (row.matches) {
                        true -> Pill("совпадает", Extra.colors.successContainer, Extra.colors.onSuccessContainer)
                        false -> Pill("не совпадает", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
                        null -> Unit
                    }
                    Spacer(Modifier.width(4.dp))
                    ActionIcon(Icons.Filled.ContentCopy, "Копировать") { copy(row.hex, false) }
                }
                CodeBlock(row.hex)
                Text("base64: ${row.base64}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
