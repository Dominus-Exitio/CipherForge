package com.cipherforge.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Password
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cipherforge.settings.AppSettings
import com.cipherforge.ui.components.Banner
import com.cipherforge.ui.components.BannerKind
import com.cipherforge.ui.components.BusyButton
import com.cipherforge.ui.components.CodeBlock
import com.cipherforge.ui.components.ConfirmDialog
import com.cipherforge.ui.components.ErrorBanner
import com.cipherforge.ui.components.InfoCard
import com.cipherforge.ui.components.LocalSnackbar
import com.cipherforge.ui.components.ScreenColumn
import com.cipherforge.ui.components.SecretField
import com.cipherforge.ui.components.SectionCard
import com.cipherforge.ui.components.TextInput
import com.cipherforge.ui.components.rememberCopier
import com.cipherforge.ui.theme.Extra
import com.cipherforge.util.FileHelper
import com.cipherforge.util.Format
import com.cipherforge.viewmodel.VaultNote
import com.cipherforge.viewmodel.VaultViewModel
import java.text.DateFormat
import java.util.Date

@Composable
fun VaultScreen(vm: VaultViewModel = viewModel()) {
    val snackbar = LocalSnackbar.current
    LaunchedEffect(vm.message) {
        vm.message?.let { snackbar.showSnackbar(it); vm.consumeMessage() }
    }
    when {
        vm.vaultExists == null -> Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        !vm.isUnlocked -> LockedVault(vm)
        else -> UnlockedVault(vm)
    }
}

@Composable
private fun LockedVault(vm: VaultViewModel) {
    val creating = vm.vaultExists == false
    val autoLock = AppSettings.get(LocalContext.current).autoLockMinutes
    ScreenColumn {
        Column(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(88.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Lock, null, tint = Extra.colors.gold, modifier = Modifier.size(44.dp))
                }
            }
            Text(if (creating) "Создай хранилище" else "Хранилище заблокировано", style = MaterialTheme.typography.headlineSmall)
            Text(
                if (creating) "Пароли, коды восстановления, секреты — всё шифруется ключом из мастер-пароля."
                else "Введи мастер-пароль. Он нигде не хранится — ключ выводится из него заново.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }

        SectionCard {
            SecretField(vm.masterPasswordInput, { vm.masterPasswordInput = it }, "Мастер-пароль", showStrength = creating)
            if (creating) {
                SecretField(
                    vm.masterPasswordConfirm, { vm.masterPasswordConfirm = it }, "Повтори мастер-пароль",
                    isError = vm.masterPasswordConfirm.isNotEmpty() && vm.masterPasswordConfirm != vm.masterPasswordInput
                )
                Banner("Мастер-пароль невозможно восстановить. Забудешь — заметки будут потеряны навсегда.", BannerKind.WARNING)
            }
            ErrorBanner(vm.error) { vm.clearError() }
            BusyButton(
                if (vm.busy) "Вывожу ключ (PBKDF2)…" else if (creating) "Создать хранилище" else "Разблокировать",
                { if (creating) vm.createVault() else vm.unlock() },
                Modifier.fillMaxWidth(), Icons.Filled.LockOpen, busy = vm.busy
            )
        }

        InfoCard(
            "Ключ шифрования получается из мастер-пароля функцией PBKDF2-HMAC-SHA256 со случайной солью " +
                "(сотни тысяч итераций — подбор пароля становится очень дорогим). Каждая заметка — и заголовок, и текст — " +
                "шифруется AES-256-GCM. В базе лежат только шифротексты, соль и «верификатор» для проверки пароля. " +
                "Автоблокировка: " + when (autoLock) {
                    -1 -> "выключена."
                    0 -> "сразу при сворачивании приложения."
                    else -> "через $autoLock мин. в фоне."
                }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UnlockedVault(vm: VaultViewModel) {
    val context = LocalContext.current
    val copy = rememberCopier()
    var menu by remember { mutableStateOf(false) }
    var changePwd by remember { mutableStateOf(false) }
    var importUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var toDelete by remember { mutableStateOf<VaultNote?>(null) }

    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> importUri = uri }
    val backupSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val f = vm.backupFile
        if (uri != null && f != null) runCatching { FileHelper.copyToUri(context, f, uri) }
        vm.clearBackup()
    }

    ScreenColumn {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Хранилище открыто", style = MaterialTheme.typography.titleLarge)
                Text("${vm.notes.size} ${Format.plural(vm.notes.size.toLong(), "запись", "записи", "записей")}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { vm.lock() }) { Icon(Icons.Filled.Lock, "Заблокировать", tint = Extra.colors.gold) }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Ещё") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Сменить мастер-пароль") }, leadingIcon = { Icon(Icons.Filled.Password, null) }, onClick = { menu = false; changePwd = true })
                    DropdownMenuItem(text = { Text("Резервная копия (экспорт)") }, leadingIcon = { Icon(Icons.Filled.Backup, null) }, onClick = { menu = false; vm.exportBackup() })
                    DropdownMenuItem(text = { Text("Импорт из копии") }, leadingIcon = { Icon(Icons.Filled.Upload, null) }, onClick = {
                        menu = false; vm.expectExternalActivity(); importPicker.launch(arrayOf("*/*"))
                    })
                }
            }
        }

        ErrorBanner(vm.error) { vm.clearError() }

        vm.backupFile?.let { f ->
            SectionCard("Резервная копия готова", Icons.Filled.Backup, subtitle = "Зашифрована твоим мастер-паролем") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BusyButton("Сохранить", { vm.expectExternalActivity(); backupSaver.launch(f.name) }, Modifier.weight(1f), Icons.Filled.Save)
                    BusyButton("Отправить", { vm.expectExternalActivity(); FileHelper.shareFile(context, f) }, Modifier.weight(1f), Icons.Filled.Share, outlined = true)
                }
            }
        }

        if (vm.editingId != null) {
            NoteEditor(vm)
        } else {
            BusyButton("Новая запись", { vm.startNew() }, Modifier.fillMaxWidth(), Icons.Filled.Add)
        }

        if (vm.notes.size > 3) {
            OutlinedTextField(
                value = vm.search,
                onValueChange = { vm.search = it },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                placeholder = { Text("Поиск по заголовкам") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium
            )
        }

        if (vm.notes.isEmpty()) {
            Text(
                "Здесь пока пусто. Добавь первую запись — например, пароль от почты или код восстановления.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        vm.filteredNotes.forEach { note ->
            val revealed = vm.revealedId == note.id
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, if (revealed) Extra.colors.gold else Extra.colors.hairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(note.title, style = MaterialTheme.typography.titleSmall)
                            if (note.updatedAt > 0) {
                                Text(
                                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(note.updatedAt)),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(onClick = { if (revealed) vm.hideRevealed() else vm.reveal(note) }) {
                            Icon(if (revealed) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, if (revealed) "Скрыть" else "Показать")
                        }
                        IconButton(onClick = { vm.decryptContent(note)?.let { copy(it, true) } }) {
                            Icon(Icons.Filled.ContentCopy, "Копировать", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    if (revealed) {
                        Column(Modifier.padding(end = 12.dp, top = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            CodeBlock(vm.revealedContent)
                            Row {
                                TextButton(onClick = { vm.startEdit(note) }) {
                                    Icon(Icons.Filled.Edit, null, Modifier.size(18.dp)); Spacer(Modifier.size(4.dp)); Text("Изменить")
                                }
                                TextButton(onClick = { toDelete = note }) {
                                    Icon(Icons.Filled.Delete, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
                                    Spacer(Modifier.size(4.dp))
                                    Text("Удалить", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }

    toDelete?.let { n ->
        ConfirmDialog("Удалить «${n.title}»?", "Запись будет удалена без возможности восстановления.", "Удалить", { vm.delete(n) }, { toDelete = null }, destructive = true)
    }

    if (changePwd) {
        var p1 by remember { mutableStateOf("") }
        var p2 by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { changePwd = false },
            title = { Text("Новый мастер-пароль") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecretField(p1, { p1 = it }, "Новый пароль", showStrength = true)
                    SecretField(p2, { p2 = it }, "Повтори", isError = p2.isNotEmpty() && p1 != p2)
                    Text("Все записи будут перешифрованы новым ключом.", style = MaterialTheme.typography.bodySmall)
                    ErrorBanner(vm.error) { vm.clearError() }
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.changePassword(p1, p2) { changePwd = false } }, enabled = !vm.busy) {
                    Text(if (vm.busy) "Перешифровываю…" else "Сменить")
                }
            },
            dismissButton = { TextButton(onClick = { changePwd = false }) { Text("Отмена") } }
        )
    }

    importUri?.let { uri ->
        var pwd by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { importUri = null },
            title = { Text("Импорт резервной копии") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Введи мастер-пароль, который действовал при создании копии. Записи добавятся к текущим.", style = MaterialTheme.typography.bodySmall)
                    SecretField(pwd, { pwd = it }, "Пароль копии")
                    ErrorBanner(vm.error) { vm.clearError() }
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.importBackup(uri, pwd) { importUri = null } }, enabled = !vm.busy) {
                    Text(if (vm.busy) "Импортирую…" else "Импортировать")
                }
            },
            dismissButton = { TextButton(onClick = { importUri = null }) { Text("Отмена") } }
        )
    }
}

@Composable
private fun NoteEditor(vm: VaultViewModel) {
    SectionCard(if (vm.editingId == 0L) "Новая запись" else "Редактирование", Icons.Filled.Edit) {
        TextInput(vm.editTitle, { vm.editTitle = it }, "Заголовок (сайт, сервис)")
        TextInput(vm.editContent, { vm.editContent = it }, "Содержимое (пароль, секрет, заметка)", minLines = 3, maxLines = 10)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BusyButton("Сохранить", { vm.saveEdit() }, Modifier.weight(1f), Icons.Filled.Save, busy = vm.busy)
            BusyButton("Отмена", { vm.cancelEdit() }, Modifier.weight(1f), outlined = true)
        }
    }
}
