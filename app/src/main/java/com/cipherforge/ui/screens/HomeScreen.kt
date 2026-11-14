package com.cipherforge.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cipherforge.data.KeyRepository
import com.cipherforge.ui.components.Pill
import com.cipherforge.ui.components.ScreenColumn
import com.cipherforge.ui.components.SmallLabel
import com.cipherforge.ui.navigation.Dest
import com.cipherforge.ui.navigation.ToolGroup
import com.cipherforge.ui.theme.Extra
import com.cipherforge.util.Format
import com.cipherforge.viewmodel.VaultViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(onOpen: (Dest) -> Unit) {
    val context = LocalContext.current
    val repo = KeyRepository.get(context)
    val myKeys by repo.myKeys.collectAsState()
    val contacts by repo.contacts.collectAsState()
    val vault: VaultViewModel = viewModel()

    ScreenColumn {
        // ---- «Титульный лист»
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            border = BorderStroke(1.dp, Extra.colors.hairline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                Modifier.background(
                    Brush.linearGradient(
                        listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.surfaceContainerLow)
                    )
                )
            ) {
                Icon(
                    Icons.Filled.Shield, null,
                    tint = Extra.colors.gold.copy(alpha = 0.10f),
                    modifier = Modifier
                        .size(170.dp)
                        .align(Alignment.CenterEnd)
                        .offset(x = 40.dp)
                )
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallLabel("Офлайн-криптография")
                    Text(
                        "Всё шифруется на этом телефоне. Ничего не отправляется на сервер.",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Spacer(Modifier.height(4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Pill(if (vault.isUnlocked) "Хранилище открыто" else "Хранилище закрыто")
                        Pill("Ключей: ${myKeys.size}")
                        Pill("${contacts.size} ${Format.plural(contacts.size.toLong(), "контакт", "контакта", "контактов")}")
                    }
                }
            }
        }

        ToolGroup.entries.forEach { group ->
            val tools = Dest.entries.filter { it.group == group }
            if (tools.isNotEmpty()) {
                SmallLabel(group.title)
                ToolGrid(tools, onOpen)
            }
        }
    }
}

@Composable
private fun ToolGrid(tools: List<Dest>, onOpen: (Dest) -> Unit) {
    // Две колонки; последняя карточка в нечётном ряду растягивается на всю ширину
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        tools.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                row.forEach { d -> ToolCard(d, Modifier.weight(1f)) { onOpen(d) } }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ToolCard(dest: Dest, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 128.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, Extra.colors.hairline)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(dest.icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(20.dp))
            }
            Text(dest.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                dest.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
