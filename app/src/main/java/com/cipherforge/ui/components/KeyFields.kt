package com.cipherforge.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.cipherforge.crypto.KeyAlgorithm
import com.cipherforge.data.KeyRepository
import com.cipherforge.data.MyKey
import com.cipherforge.qr.QrCodeGenerator
import com.cipherforge.util.shareText
import com.cipherforge.viewmodel.PeerKeyState
import com.cipherforge.viewmodel.friendlyMessage
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.launch

/** Диалог с QR-кодом (публичный ключ, короткий шифротекст). */
@Composable
fun QrCodeDialog(text: String, title: String, onDismiss: () -> Unit, subtitle: String? = null) {
    val bitmap = remember(text) { runCatching { QrCodeGenerator.generate(text) }.getOrNull() }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } },
        title = { Text(title) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "QR-код",
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(12.dp))
                    )
                } else {
                    Text("Строка слишком длинная для QR-кода")
                }
                if (subtitle != null) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                }
            }
        }
    )
}

/** Возвращает функцию запуска сканера QR (камера). Результат — строка из QR. */
@Composable
fun rememberQrScanner(prompt: String = "Наведи камеру на QR-код ключа", onResult: (String) -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let(onResult)
    }
    return {
        launcher.launch(
            ScanOptions()
                .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                .setPrompt(prompt)
                .setBeepEnabled(false)
                .setOrientationLocked(false)
        )
    }
}

/**
 * Выбор своего ключа из «Моих ключей». Если ключей нужного типа нет —
 * предлагает создать. Под выбором — отпечаток и кнопки «QR / копировать / поделиться».
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyKeyPicker(
    algorithm: KeyAlgorithm?,
    selectedId: Long?,
    onSelect: (Long?) -> Unit,
    onCreate: ((KeyAlgorithm) -> Unit)?,
    creating: Boolean = false,
    showShare: Boolean = true,
    label: String = "Мой ключ"
) {
    val context = LocalContext.current
    val all by KeyRepository.get(context).myKeys.collectAsState()
    val options = all.filter { algorithm == null || it.algorithm == algorithm }
    val selected = options.firstOrNull { it.id == selectedId }

    // Автовыбор: если ничего не выбрано (или выбранный удалён) — берём самый свежий ключ
    LaunchedEffect(options.map { it.id }, selectedId) {
        if (selected == null && options.isNotEmpty()) onSelect(options.first().id)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (options.isEmpty()) {
            val what = algorithm?.label ?: "RSA или EC"
            Banner("У тебя ещё нет ключа $what. Создай его — он сохранится в защищённом хранилище ключей телефона.", BannerKind.INFO)
            if (onCreate != null) {
                if (algorithm != null) {
                    BusyButton("Создать ${algorithm.label}-ключ", { onCreate(algorithm) }, icon = Icons.Filled.Add, busy = creating)
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BusyButton("EC P-256", { onCreate(KeyAlgorithm.EC) }, Modifier.weight(1f), Icons.Filled.Add, busy = creating)
                        BusyButton("RSA-2048", { onCreate(KeyAlgorithm.RSA) }, Modifier.weight(1f), Icons.Filled.Add, busy = creating, outlined = true)
                    }
                }
            }
            return@Column
        }

        var expanded by remember { mutableStateOf(false) }
        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
            OutlinedTextField(
                value = selected?.let { "${it.label} · ${it.sizeDescription}" } ?: "Выбери ключ",
                onValueChange = {},
                readOnly = true,
                label = { Text(label) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                modifier = Modifier
                    .menuAnchor()
                    .fillMaxWidth(),
                shape = MaterialTheme.shapes.medium
            )
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { k ->
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(k.label)
                                Text("${k.sizeDescription} · ${k.fingerprint}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        },
                        onClick = { onSelect(k.id); expanded = false }
                    )
                }
                if (onCreate != null) {
                    DropdownMenuItem(
                        text = { Text("Создать новый ключ…", color = MaterialTheme.colorScheme.primary) },
                        leadingIcon = { Icon(Icons.Filled.Add, null, tint = MaterialTheme.colorScheme.primary) },
                        onClick = { expanded = false; onCreate(algorithm ?: KeyAlgorithm.EC) }
                    )
                }
            }
        }
        if (selected != null) {
            Fingerprint(selected.fingerprint)
            if (showShare) MyKeyShareRow(selected)
        }
    }
}

/** Кнопки «показать QR / копировать / отправить» для своего публичного ключа. */
@Composable
fun MyKeyShareRow(key: MyKey) {
    val context = LocalContext.current
    val copy = rememberCopier()
    var showQr by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Публичный ключ:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        ActionIcon(Icons.Filled.QrCode2, "Показать QR") { showQr = true }
        ActionIcon(Icons.Filled.ContentCopy, "Копировать") { copy(key.shareString, false) }
        ActionIcon(Icons.Filled.Share, "Отправить") { shareText(context, key.shareString, "Мой публичный ключ CipherForge") }
    }
    if (showQr) {
        QrCodeDialog(
            text = key.shareString,
            title = key.label,
            subtitle = "Собеседник сканирует этот код в CipherForge.\nОтпечаток: ${key.fingerprint}",
            onDismiss = { showQr = false }
        )
    }
}

/**
 * Поле «ключ собеседника»: выбрать из контактов, вставить текстом или отсканировать QR.
 * Вставленный ключ можно сразу сохранить в контакты.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeerKeyField(state: PeerKeyState, label: String = "Ключ собеседника") {
    val context = LocalContext.current
    val repo = KeyRepository.get(context)
    val contacts by repo.contacts.collectAsState()
    val myKeys by repo.myKeys.collectAsState()
    // Пересчитываем список при изменении контактов/ключей
    val options = remember(contacts, myKeys, state.algorithm) { repo.publicKeyOptions(state.algorithm) }
    val scanner = rememberQrScanner { state.paste(it) }
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    var askName by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (options.isNotEmpty()) {
            var expanded by remember { mutableStateOf(false) }
            ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
                OutlinedTextField(
                    value = state.selected?.title ?: "Из контактов…",
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(label) },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                    modifier = Modifier
                        .menuAnchor()
                        .fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium
                )
                ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    options.forEach { o ->
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(o.title)
                                    Text("${o.algorithm.label} · ${o.fingerprint}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            },
                            onClick = { state.select(o); expanded = false }
                        )
                    }
                }
            }
            Text("или вставь / отсканируй новый:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextInput(
            value = state.pastedText,
            onValueChange = { state.paste(it) },
            label = if (options.isEmpty()) label else "Публичный ключ (CFKEY1:…)",
            minLines = 2,
            maxLines = 4,
            mono = true,
            isError = state.pasteProblem != null,
            supportingText = state.pasteProblem,
            trailingIcon = {
                IconButton(onClick = scanner) { Icon(Icons.Filled.QrCodeScanner, "Сканировать QR") }
            }
        )
        state.fingerprint?.let { fp ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Fingerprint(fp) }
                if (state.isPastedUnsaved) {
                    TextButton(onClick = { askName = true }) {
                        Icon(Icons.Filled.PersonAdd, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("В контакты")
                    }
                }
            }
            Text(
                "Сверь отпечаток с собеседником (голосом или при встрече) — так ты убедишься, что ключ не подменили.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    if (askName) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { askName = false },
            title = { Text("Сохранить контакт") },
            text = { TextInput(name, { name = it }, "Имя собеседника") },
            confirmButton = {
                TextButton(onClick = {
                    val text = state.pastedText
                    askName = false
                    scope.launch {
                        val msg = try {
                            val c = repo.addContact(name, text)
                            "Контакт «${c.name}» сохранён"
                        } catch (e: Exception) {
                            friendlyMessage(e)
                        }
                        snackbar.showSnackbar(msg)
                    }
                }) { Text("Сохранить") }
            },
            dismissButton = { TextButton(onClick = { askName = false }) { Text("Отмена") } }
        )
    }
}
