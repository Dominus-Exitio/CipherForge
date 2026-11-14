package com.cipherforge.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cipherforge.ui.components.BusyButton
import com.cipherforge.ui.components.ChoiceChips
import com.cipherforge.ui.components.ErrorBanner
import com.cipherforge.ui.components.InfoCard
import com.cipherforge.ui.components.LabeledSwitch
import com.cipherforge.ui.components.ModeSwitch
import com.cipherforge.ui.components.MyKeyPicker
import com.cipherforge.ui.components.PeerKeyField
import com.cipherforge.ui.components.ResultCard
import com.cipherforge.ui.components.ScreenColumn
import com.cipherforge.ui.components.SectionCard
import com.cipherforge.ui.components.TextInput
import com.cipherforge.ui.components.VerdictCard
import com.cipherforge.util.FileHelper
import com.cipherforge.util.Format
import com.cipherforge.viewmodel.DataSource
import com.cipherforge.viewmodel.SignMode
import com.cipherforge.viewmodel.SignatureViewModel

@Composable
fun SignatureScreen(vm: SignatureViewModel = viewModel()) {
    val context = LocalContext.current
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::selectFile) }
    val sigPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::loadSignatureFile) }
    val sigSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val f = vm.signatureFile
        if (uri != null && f != null) runCatching { FileHelper.copyToUri(context, f, uri) }
    }
    var manualKey by remember { mutableStateOf(false) }

    ScreenColumn {
        InfoCard(
            "Подпись создаётся приватным ключом, а проверяется публичным. Она доказывает две вещи: " +
                "автора (ключ, которым подписано) и целостность (изменение хоть одной буквы ломает подпись). " +
                "EC-ключи подписывают алгоритмом ECDSA P-256, RSA-ключи — RSA-PSS. " +
                "Текстовая подпись вставляется в мессенджер целиком; подпись файла сохраняется отдельным файлом .sig. " +
                "При проверке подписант определяется по отпечатку ключа среди твоих контактов."
        )

        ModeSwitch(SignMode.entries, vm.mode, { it.label }, { vm.mode = it; vm.reset() })
        ChoiceChips(DataSource.entries, vm.source, { it.label }, { vm.source = it; vm.reset() })

        when (vm.mode) {
            SignMode.SIGN -> SectionCard("Подписать", Icons.Filled.Draw) {
                MyKeyPicker(null, vm.myKeyId, { vm.myKeyId = it }, onCreate = { vm.createKey(it) }, creating = vm.busy, label = "Ключ подписи")
                DataInput(vm) { filePicker.launch(it) }
                ErrorBanner(vm.error) { vm.clearError() }
                BusyButton("Подписать", { vm.sign() }, Modifier.fillMaxWidth(), Icons.Filled.Draw, busy = vm.busy)
            }
            SignMode.VERIFY -> SectionCard("Проверить", Icons.Filled.Verified) {
                DataInput(vm) { filePicker.launch(it) }
                if (vm.source == DataSource.FILE) {
                    TextInput(vm.signatureText, { vm.signatureText = it }, "Подпись (BEGIN CIPHERFORGE SIGNATURE…)", minLines = 3, maxLines = 8, mono = true)
                    BusyButton("Загрузить файл .sig", { sigPicker.launch(arrayOf("*/*")) }, icon = Icons.Filled.FileOpen, outlined = true)
                }
                LabeledSwitch(
                    "Указать ключ вручную", manualKey, { manualKey = it; if (!it) vm.verifier.clear() },
                    "Если подписанта нет в контактах"
                )
                if (manualKey) PeerKeyField(vm.verifier, "Публичный ключ подписанта")
                ErrorBanner(vm.error) { vm.clearError() }
                BusyButton("Проверить подпись", { vm.verify() }, Modifier.fillMaxWidth(), Icons.Filled.Verified, busy = vm.busy)
            }
        }

        vm.verdict?.let { v ->
            VerdictCard(
                ok = v.valid,
                title = if (v.valid) "Подпись верна" else "Подпись НЕ верна",
                lines = listOfNotNull(
                    v.signer?.let { "Подписал: $it" },
                    v.fingerprint?.let { "Ключ: $it" },
                    v.algorithm?.let { "Алгоритм: $it" },
                    if (!v.valid) "Данные изменены после подписи, или подписано другим ключом." else null,
                    v.note
                )
            )
            v.message?.let { ResultCard("Подписанный текст", it, allowQr = false) }
        }

        if (vm.mode == SignMode.SIGN && vm.signedOutput.isNotEmpty()) {
            ResultCard(
                if (vm.source == DataSource.TEXT) "Подписанное сообщение — отправь целиком" else "Подпись файла",
                vm.signedOutput,
                allowQr = vm.signedOutput.length < 1200
            )
            val sigFile = vm.signatureFile
            if (sigFile != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    BusyButton("Сохранить .sig", { sigSaver.launch(sigFile.name) }, Modifier.weight(1f), Icons.Filled.Save)
                    BusyButton("Отправить", { FileHelper.shareFile(context, sigFile) }, Modifier.weight(1f), Icons.Filled.Share, outlined = true)
                }
            }
        }
    }
}

@Composable
private fun DataInput(vm: SignatureViewModel, pick: (Array<String>) -> Unit) {
    when (vm.source) {
        DataSource.TEXT -> TextInput(
            vm.text, { vm.text = it },
            if (vm.mode == SignMode.SIGN) "Текст для подписи" else "Подписанное сообщение целиком",
            minLines = 4, maxLines = 12, mono = vm.mode == SignMode.VERIFY
        )
        DataSource.FILE -> {
            val f = vm.file
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (f != null) {
                    Text(f.name, style = MaterialTheme.typography.bodyLarge)
                    Text(Format.bytes(f.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                BusyButton(if (f == null) "Выбрать файл" else "Другой файл", { pick(arrayOf("*/*")) }, icon = Icons.Filled.AttachFile, outlined = f != null)
            }
        }
    }
}
