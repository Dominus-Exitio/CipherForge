package com.cipherforge.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cipherforge.crypto.PasswordStrength
import com.cipherforge.settings.AppSettings
import com.cipherforge.ui.theme.CodeStyle
import com.cipherforge.ui.theme.Extra
import com.cipherforge.util.ClipboardHelper
import com.cipherforge.util.shareText
import kotlinx.coroutines.launch

/** Общий Snackbar приложения — чтобы любой экран мог показать «Скопировано». */
val LocalSnackbar = staticCompositionLocalOf<SnackbarHostState> { error("SnackbarHostState не задан") }

// ------------------------------------------------------------------ каркас экрана

/** Прокручиваемая колонка экрана-инструмента с отступами и учётом клавиатуры. */
@Composable
fun ScreenColumn(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = {
            content()
            Spacer(Modifier.height(24.dp))
        }
    )
}

/** Карточка-секция с заголовком и золотой «волосяной» рамкой. */
@Composable
fun SectionCard(
    title: String? = null,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(1.dp, Extra.colors.hairline)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (title != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (icon != null) {
                        Box(
                            Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleMedium)
                        if (subtitle != null) {
                            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    trailing?.invoke(this)
                }
            }
            content()
        }
    }
}

/** Заголовок шага «1 · Мой ключ» — золотой номер в кружке. */
@Composable
fun StepTitle(number: Int, title: String, done: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(if (done) Extra.colors.success else MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center
        ) {
            if (done) Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.surface, modifier = Modifier.size(18.dp))
            else Text("$number", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelLarge)
        }
        Spacer(Modifier.width(10.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
    }
}

/** Раскрывающаяся подсказка «Как это работает» — учебная часть приложения. */
@Composable
fun InfoCard(text: String, title: String = "Как это работает") {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
    ) {
        Column(
            Modifier
                .clickable { expanded = !expanded }
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Lightbulb, null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.weight(1f))
                Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            AnimatedVisibility(expanded) {
                Text(
                    text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
    }
}

// ------------------------------------------------------------------ выбор вариантов

/** Сегментированный переключатель режимов (Зашифровать / Расшифровать и т.п.). */
@Composable
fun <T> ModeSwitch(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Row(Modifier.padding(4.dp)) {
            options.forEach { opt ->
                val isSel = opt == selected
                val bg by animateColorAsState(if (isSel) MaterialTheme.colorScheme.primary else Color.Transparent, label = "seg")
                val fg by animateColorAsState(if (isSel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant, label = "segText")
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(50))
                        .background(bg)
                        .clickable { onSelect(opt) }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(label(opt), color = fg, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> ChoiceChips(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    enabled: (T) -> Boolean = { true }
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEach { opt ->
            FilterChip(
                selected = opt == selected,
                onClick = { onSelect(opt) },
                enabled = enabled(opt),
                label = { Text(label(opt)) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> MultiChips(options: List<T>, selected: Set<T>, label: (T) -> String, onToggle: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEach { opt ->
            FilterChip(
                selected = opt in selected,
                onClick = { onToggle(opt) },
                label = { Text(label(opt)) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        }
    }
}

@Composable
fun LabeledSwitch(title: String, checked: Boolean, onChange: (Boolean) -> Unit, subtitle: String? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .clickable { onChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

// ------------------------------------------------------------------ поля ввода

@Composable
fun TextInput(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    minLines: Int = 1,
    maxLines: Int = Int.MAX_VALUE,
    mono: Boolean = false,
    supportingText: String? = null,
    isError: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    trailingIcon: (@Composable () -> Unit)? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = modifier.fillMaxWidth(),
        minLines = minLines,
        maxLines = maxLines,
        textStyle = if (mono) CodeStyle.copy(color = MaterialTheme.colorScheme.onSurface) else MaterialTheme.typography.bodyLarge,
        supportingText = if (supportingText != null) { { Text(supportingText) } } else null,
        isError = isError,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        trailingIcon = trailingIcon,
        shape = MaterialTheme.shapes.medium
    )
}

/** Поле пароля с кнопкой «показать/скрыть» и (по желанию) индикатором стойкости. */
@Composable
fun SecretField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    showStrength: Boolean = false,
    supportingText: String? = null,
    isError: Boolean = false
) {
    var visible by remember { mutableStateOf(false) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrect = false),
            trailingIcon = {
                IconButton(onClick = { visible = !visible }) {
                    Icon(if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, if (visible) "Скрыть" else "Показать")
                }
            },
            supportingText = if (supportingText != null) { { Text(supportingText) } } else null,
            isError = isError,
            shape = MaterialTheme.shapes.medium
        )
        if (showStrength && value.isNotEmpty()) {
            val estimate = remember(value) { PasswordStrength.estimate(value) }
            StrengthMeter(estimate, compact = true)
        }
    }
}

/** Цвет уровня стойкости: от киновари к золоту и патине. */
@Composable
fun strengthColor(score: Int): Color = when (score) {
    0 -> MaterialTheme.colorScheme.error
    1 -> Color(0xFFD9853B)
    2 -> Extra.colors.warning
    3 -> Extra.colors.gold
    else -> Extra.colors.success
}

@Composable
fun StrengthMeter(estimate: PasswordStrength.Estimate, compact: Boolean = false) {
    val color = strengthColor(estimate.score)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(5) { i ->
                val target = if (i <= estimate.score) 1f else 0f
                val alpha by animateFloatAsState(target, label = "meter")
                Box(
                    Modifier
                        .weight(1f)
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                ) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(color.copy(alpha = alpha))
                    )
                }
            }
        }
        Row {
            Text(estimate.label, color = color, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Text("≈ ${estimate.bits.toInt()} бит", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (compact) {
            estimate.warnings.firstOrNull()?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            estimate.crackTimes.forEach { ct ->
                Row(Modifier.fillMaxWidth()) {
                    Text(ct.scenario, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Text(ct.text, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                }
            }
            estimate.warnings.forEach { w ->
                Row(verticalAlignment = Alignment.Top) {
                    Icon(Icons.Filled.Warning, null, tint = Extra.colors.warning, modifier = Modifier.size(16.dp).padding(top = 2.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(w, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

// ------------------------------------------------------------------ вывод результатов

/** Моноширинный блок для ключей/шифротекста с возможностью выделить текст. */
@Composable
fun CodeBlock(text: String, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE, color: Color = MaterialTheme.colorScheme.onSurface) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerHighest
    ) {
        SelectionContainer {
            Text(
                text,
                style = CodeStyle,
                color = color,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(12.dp)
            )
        }
    }
}

/** Отпечаток ключа золотом. */
@Composable
fun Fingerprint(fp: String, label: String = "Отпечаток") {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("$label: ", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(fp, style = CodeStyle, color = Extra.colors.gold, fontWeight = FontWeight.SemiBold)
    }
}

/** Возвращает функцию «скопировать» с учётом настроек автоочистки буфера. */
@Composable
fun rememberCopier(): (text: String, sensitive: Boolean) -> Unit {
    val context = LocalContext.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    return remember(context, snackbar) {
        { text, sensitive ->
            val seconds = AppSettings.get(context).clipboardClearSeconds
            ClipboardHelper.copy(context, text, sensitive, seconds)
            val msg = if (sensitive && seconds > 0) "Скопировано · буфер очистится через $seconds с" else "Скопировано"
            scope.launch { snackbar.showSnackbar(msg) }
        }
    }
}

/**
 * Карточка результата: текст + действия «Копировать», «Поделиться», «QR», «↕ во ввод».
 * @param sensitive результат — секрет (расшифрованный текст, пароль): буфер обмена очистится.
 */
@Composable
fun ResultCard(
    title: String,
    text: String,
    sensitive: Boolean = false,
    subtitle: String? = null,
    onUseAsInput: (() -> Unit)? = null,
    allowQr: Boolean = true
) {
    if (text.isEmpty()) return
    val copy = rememberCopier()
    val context = LocalContext.current
    var showQr by remember { mutableStateOf(false) }
    SectionCard(title = title, subtitle = subtitle) {
        CodeBlock(text, maxLines = 40)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            ActionIcon(Icons.Filled.ContentCopy, "Копировать") { copy(text, sensitive) }
            if (!sensitive) ActionIcon(Icons.Filled.Share, "Поделиться") { shareText(context, text) }
            if (allowQr && !sensitive && text.length <= QR_MAX_CHARS) ActionIcon(Icons.Filled.QrCode2, "QR-код") { showQr = true }
            Spacer(Modifier.weight(1f))
            if (onUseAsInput != null) {
                TextButton(onClick = onUseAsInput) {
                    Icon(Icons.Filled.SwapVert, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Во ввод")
                }
            }
        }
    }
    if (showQr) QrCodeDialog(text = text, title = title, onDismiss = { showQr = false })
}

const val QR_MAX_CHARS = 2000

@Composable
fun ActionIcon(icon: ImageVector, description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(icon, description, tint = MaterialTheme.colorScheme.primary)
    }
}

enum class BannerKind { INFO, SUCCESS, WARNING, ERROR }

@Composable
fun Banner(text: String, kind: BannerKind = BannerKind.INFO, onDismiss: (() -> Unit)? = null) {
    val (bg, fg, icon) = when (kind) {
        BannerKind.INFO -> Triple(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer, Icons.Filled.Info)
        BannerKind.SUCCESS -> Triple(Extra.colors.successContainer, Extra.colors.onSuccessContainer, Icons.Filled.CheckCircle)
        BannerKind.WARNING -> Triple(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer, Icons.Filled.Warning)
        BannerKind.ERROR -> Triple(MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer, Icons.Filled.ErrorOutline)
    }
    Surface(shape = MaterialTheme.shapes.medium, color = bg, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(text, color = fg, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(end = 8.dp))
            if (onDismiss != null) {
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.Close, "Закрыть", tint = fg, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
fun ErrorBanner(error: String?, onDismiss: () -> Unit) {
    AnimatedVisibility(error != null) {
        Banner(error ?: "", BannerKind.ERROR, onDismiss)
    }
}

/** Крупная карточка вердикта: «Подпись верна» / «Сумма не совпадает». */
@Composable
fun VerdictCard(ok: Boolean, title: String, lines: List<String> = emptyList()) {
    val bg = if (ok) Extra.colors.successContainer else MaterialTheme.colorScheme.errorContainer
    val fg = if (ok) Extra.colors.onSuccessContainer else MaterialTheme.colorScheme.onErrorContainer
    Surface(shape = MaterialTheme.shapes.large, color = bg, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
            Icon(if (ok) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline, null, tint = fg, modifier = Modifier.size(32.dp))
            Spacer(Modifier.width(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = fg)
                lines.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = fg) }
            }
        }
    }
}

// ------------------------------------------------------------------ кнопки

/** Кнопка с индикатором работы. */
@Composable
fun BusyButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    busy: Boolean = false,
    enabled: Boolean = true,
    outlined: Boolean = false
) {
    val inner: @Composable RowScope.() -> Unit = {
        if (busy) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = if (outlined) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onPrimary)
            Spacer(Modifier.width(8.dp))
        } else if (icon != null) {
            Icon(icon, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (outlined) {
        OutlinedButton(onClick = onClick, enabled = enabled && !busy, modifier = modifier.heightIn(min = 48.dp), content = inner)
    } else {
        Button(onClick = onClick, enabled = enabled && !busy, modifier = modifier.heightIn(min = 48.dp), content = inner)
    }
}

/** Две главные кнопки в ряд (например, «Зашифровать» и «Расшифровать»). */
@Composable
fun ActionPair(
    first: String, onFirst: () -> Unit, firstIcon: ImageVector?,
    second: String, onSecond: () -> Unit, secondIcon: ImageVector?,
    busy: Boolean = false
) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        BusyButton(first, onFirst, Modifier.weight(1f), firstIcon, busy = busy)
        BusyButton(second, onSecond, Modifier.weight(1f), secondIcon, enabled = !busy, outlined = true)
    }
}

// ------------------------------------------------------------------ прочее

@Composable
fun ProgressPanel(progress: Float, label: String, onCancel: (() -> Unit)?) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (progress < 0f) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            if (onCancel != null) TextButton(onClick = onCancel) { Text("Отмена") }
        }
    }
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit, destructive: Boolean = false) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = { onConfirm(); onDismiss() }) {
                Text(confirm, color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}

/** Горизонтальная полоса-диаграмма: подпись, значение и «слиток» золота пропорциональной длины. */
@Composable
fun BarRow(label: String, valueText: String, fraction: Float, highlight: Boolean = false, note: String? = null) {
    val animated by animateFloatAsState(fraction.coerceIn(0f, 1f), label = "bar")
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), fontWeight = if (highlight) FontWeight.SemiBold else FontWeight.Normal)
            Text(valueText, style = CodeStyle, color = if (highlight) Extra.colors.gold else MaterialTheme.colorScheme.onSurface)
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
        ) {
            Box(
                Modifier
                    .fillMaxWidth(animated.coerceAtLeast(0.005f))
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(if (highlight) Extra.colors.gold else MaterialTheme.colorScheme.secondary)
            )
        }
        if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun GoldDivider() {
    HorizontalDivider(color = Extra.colors.hairline)
}

@Composable
fun KeyValueRow(key: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(key, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun SmallLabel(text: String) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelSmall, color = Extra.colors.gold)
}

@Composable
fun Pill(text: String, color: Color = MaterialTheme.colorScheme.primaryContainer, textColor: Color = MaterialTheme.colorScheme.onPrimaryContainer) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(color)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = textColor)
    }
}
