package com.cipherforge.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cipherforge.crypto.KeyAlgorithm
import com.cipherforge.crypto.KeyCodec
import com.cipherforge.data.Contact
import com.cipherforge.data.MyKey
import com.cipherforge.ui.components.ActionIcon
import com.cipherforge.ui.components.BusyButton
import com.cipherforge.ui.components.ChoiceChips
import com.cipherforge.ui.components.ConfirmDialog
import com.cipherforge.ui.components.ErrorBanner
import com.cipherforge.ui.components.Fingerprint
import com.cipherforge.ui.components.GoldDivider
import com.cipherforge.ui.components.InfoCard
import com.cipherforge.ui.components.LocalSnackbar
import com.cipherforge.ui.components.MyKeyShareRow
import com.cipherforge.ui.components.Pill
import com.cipherforge.ui.components.QrCodeDialog
import com.cipherforge.ui.components.ScreenColumn
import com.cipherforge.ui.components.SectionCard
import com.cipherforge.ui.components.TextInput
import com.cipherforge.ui.components.rememberQrScanner
import com.cipherforge.viewmodel.KeysViewModel
import java.text.DateFormat
import java.util.Date

@Composable
fun KeysScreen(vm: KeysViewModel = viewModel()) {
    val myKeys by vm.myKeys.collectAsState()
    val contacts by vm.contacts.collectAsState()
    val snackbar = LocalSnackbar.current
    var newKeyDialog by remember { mutableStateOf(false) }
    var newContactDialog by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<MyKey?>(null) }
    var contactToDelete by remember { mutableStateOf<Contact?>(null) }
    var toRename by remember { mutableStateOf<MyKey?>(null) }

    LaunchedEffect(vm.message) {
        vm.message?.let { snackbar.showSnackbar(it); vm.consumeMessage() }
    }

    ScreenColumn {
        InfoCard(
            "«Мои ключи» — пары ключей, созданные на этом телефоне. Приватная часть зашифрована ключом из Android Keystore " +
                "(аппаратное хранилище), поэтому даже копия базы данных без телефона бесполезна. Публичную часть можно смело " +
                "показывать: QR-код, копирование, «Поделиться». «Контакты» — публичные ключи собеседников. " +
                "EC P-256 — для ECDH и подписей ECDSA; RSA — для шифрования сообщений и файлов получателю и подписей RSA-PSS."
        )
        ErrorBanner(vm.error) { vm.clearError() }

        SectionCard(
            "Мои ключи", Icons.Filled.VpnKey,
            trailing = { IconButton(onClick = { newKeyDialog = true }) { Icon(Icons.Filled.Add, "Создать ключ", tint = MaterialTheme.colorScheme.primary) } }
        ) {
            if (myKeys.isEmpty()) {
                Text("Ключей пока нет.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                BusyButton("Создать ключ", { newKeyDialog = true }, icon = Icons.Filled.Add)
            }
            myKeys.forEachIndexed { i, k ->
                if (i > 0) GoldDivider()
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(k.label, style = MaterialTheme.typography.titleSmall)
                            Text(
                                "${k.sizeDescription} · создан ${DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(k.createdAt))}",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { toRename = k }) { Icon(Icons.Filled.Edit, "Переименовать") }
                        IconButton(onClick = { toDelete = k }) { Icon(Icons.Filled.Delete, "Удалить", tint = MaterialTheme.colorScheme.error) }
                    }
                    Fingerprint(k.fingerprint)
                    MyKeyShareRow(k)
                }
            }
        }

        SectionCard(
            "Контакты", Icons.Filled.Contacts,
            trailing = { IconButton(onClick = { newContactDialog = true }) { Icon(Icons.Filled.PersonAdd, "Добавить контакт", tint = MaterialTheme.colorScheme.primary) } }
        ) {
            if (contacts.isEmpty()) {
                Text(
                    "Попроси собеседника показать QR-код своего ключа (вкладка «Ключи» у него) и отсканируй его.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                BusyButton("Добавить контакт", { newContactDialog = true }, icon = Icons.Filled.PersonAdd, outlined = true)
            }
            contacts.forEachIndexed { i, c ->
                if (i > 0) GoldDivider()
                ContactRow(c, onDelete = { contactToDelete = c })
            }
        }
    }

    if (newKeyDialog) {
        AlertDialog(
            onDismissRequest = { newKeyDialog = false },
            title = { Text("Новый ключ") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextInput(vm.newKeyLabel, { vm.newKeyLabel = it }, "Название (например, «Личный»)")
                    ChoiceChips(KeyAlgorithm.entries, vm.newKeyAlgorithm, { it.label }, { vm.newKeyAlgorithm = it })
                    if (vm.newKeyAlgorithm == KeyAlgorithm.RSA) {
                        ChoiceChips(listOf(2048, 3072, 4096), vm.newKeyRsaBits, { "$it бит" }, { vm.newKeyRsaBits = it })
                        Text("Чем длиннее ключ, тем дольше генерация (4096 — до нескольких секунд).", style = MaterialTheme.typography.bodySmall)
                    } else {
                        Text("EC P-256 ≈ RSA-3072 по стойкости, но ключи и подписи в разы короче.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.generate { newKeyDialog = false } }, enabled = !vm.busy) {
                    Text(if (vm.busy) "Создаю…" else "Создать")
                }
            },
            dismissButton = { TextButton(onClick = { newKeyDialog = false }) { Text("Отмена") } }
        )
    }

    if (newContactDialog) {
        val scanner = rememberQrScanner { vm.contactKeyText = it }
        AlertDialog(
            onDismissRequest = { newContactDialog = false },
            title = { Text("Новый контакт") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextInput(vm.contactName, { vm.contactName = it }, "Имя")
                    TextInput(
                        vm.contactKeyText, { vm.contactKeyText = it }, "Публичный ключ", minLines = 2, maxLines = 5, mono = true,
                        trailingIcon = { IconButton(onClick = scanner) { Icon(Icons.Filled.QrCodeScanner, "Сканировать QR") } }
                    )
                    vm.contactKeyPreview?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    ErrorBanner(vm.error) { vm.clearError() }
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.addContact { newContactDialog = false } }, enabled = vm.contactKeyText.isNotBlank() && !vm.busy) { Text("Сохранить") }
            },
            dismissButton = { TextButton(onClick = { newContactDialog = false }) { Text("Отмена") } }
        )
    }

    toDelete?.let { k ->
        ConfirmDialog(
            title = "Удалить ключ «${k.label}»?",
            text = "Сообщения и файлы, зашифрованные для этого ключа, станет невозможно расшифровать. Отменить удаление нельзя.",
            confirm = "Удалить",
            onConfirm = { vm.delete(k) },
            onDismiss = { toDelete = null },
            destructive = true
        )
    }

    contactToDelete?.let { c ->
        ConfirmDialog(
            title = "Удалить контакт «${c.name}»?",
            text = "Ключ собеседника будет удалён из списка контактов.",
            confirm = "Удалить",
            onConfirm = { vm.deleteContact(c) },
            onDismiss = { contactToDelete = null },
            destructive = true
        )
    }

    toRename?.let { k ->
        var label by remember(k.id) { mutableStateOf(k.label) }
        AlertDialog(
            onDismissRequest = { toRename = null },
            title = { Text("Переименовать ключ") },
            text = { TextInput(label, { label = it }, "Название") },
            confirmButton = { TextButton(onClick = { vm.rename(k.id, label); toRename = null }, enabled = label.isNotBlank()) { Text("Сохранить") } },
            dismissButton = { TextButton(onClick = { toRename = null }) { Text("Отмена") } }
        )
    }
}

@Composable
private fun ContactRow(c: Contact, onDelete: () -> Unit) {
    var showQr by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(c.name, style = MaterialTheme.typography.titleSmall)
                Pill(KeyCodec.keySizeDescription(c.publicKey))
            }
            ActionIcon(Icons.Filled.QrCode2, "QR") { showQr = true }
            IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, "Удалить", tint = MaterialTheme.colorScheme.error) }
        }
        Fingerprint(c.fingerprint)
    }
    if (showQr) {
        QrCodeDialog(KeyCodec.toShareString(c.publicKey), c.name, { showQr = false }, "Отпечаток: ${c.fingerprint}")
    }
}

