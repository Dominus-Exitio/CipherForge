package com.cipherforge.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Password
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.ui.graphics.vector.ImageVector

enum class ToolGroup(val title: String) {
    ENCRYPT("Шифрование"),
    EXCHANGE("Переписка с собеседником"),
    UTILITIES("Инструменты"),
    LEARN("Учебный раздел")
}

/**
 * Все экраны приложения. Верхнеуровневые (topLevel) — во вкладках нижней панели,
 * остальные открываются с главного экрана поверх него (кнопка «назад» возвращает).
 */
enum class Dest(
    val title: String,
    val icon: ImageVector,
    val description: String = "",
    val topLevel: Boolean = false,
    val group: ToolGroup? = null
) {
    HOME("CipherForge", Icons.Filled.Home, topLevel = true),
    VAULT("Хранилище", Icons.Filled.Lock, topLevel = true),
    KEYS("Ключи", Icons.Filled.VpnKey, topLevel = true),
    SETTINGS("Настройки", Icons.Filled.Settings, topLevel = true),

    TEXT_PASSWORD("Текст по паролю", Icons.Filled.Password, "Ввёл пароль — получил шифротекст", group = ToolGroup.ENCRYPT),
    FILES("Файлы", Icons.Filled.FolderOpen, "Фото, PDF, архивы — любого размера", group = ToolGroup.ENCRYPT),

    RSA("RSA-сообщения", Icons.Filled.Key, "Зашифровать для получателя", group = ToolGroup.EXCHANGE),
    ECDH("ECDH-чат", Icons.Filled.SwapHoriz, "Общий ключ и код безопасности", group = ToolGroup.EXCHANGE),
    SIGNATURES("Подписи", Icons.Filled.Draw, "ECDSA / RSA-PSS: подписать и проверить", group = ToolGroup.EXCHANGE),

    HASHES("Хеши и HMAC", Icons.Filled.Tag, "Проверка скачанных файлов", group = ToolGroup.UTILITIES),
    PASSWORD_GEN("Генератор паролей", Icons.Filled.Casino, "Пароли, фразы и оценка стойкости", group = ToolGroup.UTILITIES),
    BENCHMARK("Бенчмарк", Icons.Filled.Speed, "AES против ChaCha20 на этом телефоне", group = ToolGroup.UTILITIES),

    CLASSIC("Классические шифры", Icons.Filled.AutoStories, "Цезарь, Виженер, Атбаш, взлом; AES/ChaCha ключом", group = ToolGroup.LEARN);

    companion object {
        val bottomBar = listOf(HOME, VAULT, KEYS, SETTINGS)
    }
}
