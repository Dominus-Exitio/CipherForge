package com.cipherforge.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cipherforge.crypto.StreamCipher
import com.cipherforge.ui.components.Banner
import com.cipherforge.ui.components.BannerKind
import com.cipherforge.ui.components.BusyButton
import com.cipherforge.ui.components.ChoiceChips
import com.cipherforge.ui.components.ErrorBanner
import com.cipherforge.ui.components.Fingerprint
import com.cipherforge.ui.components.InfoCard
import com.cipherforge.ui.components.KeyValueRow
import com.cipherforge.ui.components.ModeSwitch
import com.cipherforge.ui.components.PeerKeyField
import com.cipherforge.ui.components.ProgressPanel
import com.cipherforge.ui.components.ScreenColumn
import com.cipherforge.ui.components.SecretField
import com.cipherforge.ui.components.SectionCard
import com.cipherforge.ui.components.VerdictCard
import com.cipherforge.util.FileHelper
import com.cipherforge.util.Format
import com.cipherforge.viewmodel.FileCryptoViewModel
import com.cipherforge.viewmodel.FileMode
import com.cipherforge.viewmodel.FileProtection
import com.cipherforge.ui.components.LocalSnackbar
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch

@Composable
fun FileScreen(vm: FileCryptoViewModel = viewModel()) {
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { vm.selectFile(it) } }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        uri?.let { vm.saveTo(it) }
    }
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()

    ScreenColumn {
        InfoCard(
            "Файл читается и шифруется фрагментами по 64 КиБ, поэтому даже гигабайтное видео не займёт память. " +
                "Каждый фрагмент защищён своим тегом AEAD, а номер фрагмента и флаг «последний» входят в nonce — " +
                "файл нельзя незаметно обрезать, переставить части или подменить заголовок. " +
                "Имя исходного файла хранится внутри шифротекста. Результат — файл .cfenc, который можно сохранить или отправить. " +
                "Режим «Для получателя»: файл шифруется случайным ключом, а ключ — RSA-ключом получателя; пароль не нужен."
        )

        ModeSwitch(FileMode.entries, vm.mode, { it.label }, { vm.mode = it })

        SectionCard("Файл", Icons.Filled.Description) {
            val f = vm.selected
            if (f == null) {
                BusyButton("Выбрать файл", { picker.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth(), Icons.Filled.AttachFile, busy = vm.busy)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(f.name, style = MaterialTheme.typography.bodyLarge)
                        Text(Format.bytes(f.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { picker.launch(arrayOf("*/*")) }) { Icon(Icons.Filled.AttachFile, "Другой файл") }
                    IconButton(onClick = { vm.clearFile() }) { Icon(Icons.Filled.Close, "Убрать") }
                }
                vm.describeHeader()?.let { Banner(it, BannerKind.INFO) }
            }
            vm.info?.let { Banner(it, BannerKind.INFO) }
        }

        SectionCard("Защита", Icons.Filled.Shield) {
            when (vm.mode) {
                FileMode.ENCRYPT -> {
                    ChoiceChips(FileProtection.entries, vm.protection, { it.label }, { vm.protection = it })
                    when (vm.protection) {
                        FileProtection.PASSWORD -> {
                            SecretField(vm.password, { vm.password = it }, "Пароль", showStrength = true)
                            SecretField(
                                vm.passwordConfirm, { vm.passwordConfirm = it }, "Повтори пароль",
                                isError = vm.passwordConfirm.isNotEmpty() && vm.passwordConfirm != vm.password,
                                supportingText = if (vm.passwordConfirm.isNotEmpty() && vm.passwordConfirm != vm.password) "Пароли не совпадают" else null
                            )
                        }
                        FileProtection.RECIPIENT -> PeerKeyField(vm.peer, "Получатель (RSA-ключ)")
                    }
                    val algs = vm.supportedAlgorithms()
                    if (algs.size > 1) ChoiceChips(algs, vm.algorithm, { it.label }, { vm.algorithm = it })
                }
                FileMode.DECRYPT -> when (val h = vm.header) {
                    is StreamCipher.HeaderInfo.PasswordProtected -> SecretField(vm.password, { vm.password = it }, "Пароль от файла")
                    is StreamCipher.HeaderInfo.RecipientProtected -> {
                        val key = vm.matchingKey
                        if (key != null) {
                            Banner("Файл зашифрован для твоего ключа «${key.label}» — пароль не нужен.", BannerKind.SUCCESS)
                            Fingerprint(key.fingerprint)
                        } else {
                            Banner("Файл зашифрован для чужого RSA-ключа — расшифровать его может только получатель.", BannerKind.ERROR)
                        }
                    }
                    null -> Text("Выбери файл .cfenc — способ защиты определится автоматически.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        ErrorBanner(vm.error) { vm.clearError() }

        if (vm.running) {
            ProgressPanel(
                progress = vm.progress,
                label = if (vm.processedBytes == 0L) "Подготовка ключа…" else "Обработано ${Format.bytes(vm.processedBytes)} из ${Format.bytes(vm.selected?.size ?: -1)}",
                onCancel = { vm.cancel() }
            )
        }

        BusyButton(
            if (vm.mode == FileMode.ENCRYPT) "Зашифровать файл" else "Расшифровать файл",
            { vm.run() },
            Modifier.fillMaxWidth(),
            if (vm.mode == FileMode.ENCRYPT) Icons.Filled.Lock else Icons.Filled.LockOpen,
            busy = vm.busy,
            enabled = vm.canRun
        )

        vm.result?.let { r ->
            VerdictCard(
                ok = true,
                title = if (r.wasEncryption) "Файл зашифрован" else "Файл расшифрован",
                lines = listOf(
                    r.displayName,
                    "${Format.bytes(r.size)} · ${Format.decimal(r.elapsedMs / 1000.0, 1)} с · ${Format.throughput(r.bytesPerSecond)}"
                )
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                BusyButton("Сохранить", { saver.launch(r.displayName) }, Modifier.weight(1f), Icons.Filled.Save)
                BusyButton("Поделиться", { FileHelper.shareFile(context, r.file, r.displayName) }, Modifier.weight(1f), Icons.Filled.Share, outlined = true)
            }
            if (!r.wasEncryption) {
                BusyButton("Открыть", {
                    if (!FileHelper.openFile(context, r.file)) scope.launch { snackbar.showSnackbar("Нет приложения, которое умеет открывать такие файлы") }
                }, Modifier.fillMaxWidth(), Icons.AutoMirrored.Filled.OpenInNew, outlined = true)
            }
            KeyValueRow("Где лежит сейчас", "временная папка приложения (очищается при перезапуске)")
        }
    }
}
