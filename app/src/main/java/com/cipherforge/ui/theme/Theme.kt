package com.cipherforge.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Палитра «чернила + состаренное золото».
 *  Тёмная тема — ночной кабинет: фон цвета чернил, текст цвета пергамента, акценты — тусклое золото.
 *  Светлая тема — пергамент: тёплая бумага, чернильный текст, золото потемнее для контраста.
 *  Третий цвет — патина (зеленоватая бронза) — для «успеха»: подпись верна, сумма совпала.
 */

// ---- Тёмная («чернила»)
private val InkBg = Color(0xFF0E121B)
private val InkSurface = Color(0xFF141A26)
private val InkSurfaceVariant = Color(0xFF1C2433)
private val Parchment = Color(0xFFECE4D3)
private val ParchmentMuted = Color(0xFFB4AB98)
private val AgedGold = Color(0xFFC9A55C)
private val GoldDeep = Color(0xFF3A2E14)
private val GoldPale = Color(0xFFF0DDB0)
private val InkBlue = Color(0xFF8FA3C7)
private val InkBlueDeep = Color(0xFF24314A)
private val Patina = Color(0xFF7FB5A3)
private val PatinaDeep = Color(0xFF1D3A33)
private val Cinnabar = Color(0xFFE07A6E)
private val CinnabarDeep = Color(0xFF4A1E1A)

// ---- Светлая («пергамент»)
private val PaperBg = Color(0xFFF5EFE2)
private val PaperSurface = Color(0xFFFBF7EE)
private val PaperVariant = Color(0xFFECE3D0)
private val InkText = Color(0xFF1B1F29)
private val InkTextMuted = Color(0xFF4E4A3F)
private val GoldDark = Color(0xFF8C6A24)
private val GoldContainer = Color(0xFFF1DFB5)
private val InkNavy = Color(0xFF2F3E5C)
private val InkNavyContainer = Color(0xFFD8E0EF)
private val PatinaDark = Color(0xFF2F6B5B)
private val PatinaLight = Color(0xFFC9E8DE)
private val Vermilion = Color(0xFFA6382E)
private val VermilionLight = Color(0xFFF7DAD5)

private val DarkColors = darkColorScheme(
    primary = AgedGold,
    onPrimary = Color(0xFF1E1606),
    primaryContainer = GoldDeep,
    onPrimaryContainer = GoldPale,
    secondary = InkBlue,
    onSecondary = Color(0xFF0F1A2E),
    secondaryContainer = InkBlueDeep,
    onSecondaryContainer = Color(0xFFD6E0F5),
    tertiary = Patina,
    onTertiary = Color(0xFF0B201A),
    tertiaryContainer = PatinaDeep,
    onTertiaryContainer = Color(0xFFCDEDE2),
    error = Cinnabar,
    onError = Color(0xFF2B0B07),
    errorContainer = CinnabarDeep,
    onErrorContainer = Color(0xFFFFD9D3),
    background = InkBg,
    onBackground = Parchment,
    surface = InkSurface,
    onSurface = Parchment,
    surfaceVariant = InkSurfaceVariant,
    onSurfaceVariant = ParchmentMuted,
    outline = Color(0xFF5A5440),
    outlineVariant = Color(0xFF2C3242),
    inverseSurface = Parchment,
    inverseOnSurface = InkBg,
    inversePrimary = GoldDark,
    surfaceTint = AgedGold,
    surfaceContainerLowest = Color(0xFF0A0D14),
    surfaceContainerLow = Color(0xFF121823),
    surfaceContainer = Color(0xFF171E2B),
    surfaceContainerHigh = Color(0xFF1E2635),
    surfaceContainerHighest = Color(0xFF252E3F),
    surfaceBright = Color(0xFF2B3446),
    surfaceDim = InkBg
)

private val LightColors = lightColorScheme(
    primary = GoldDark,
    onPrimary = Color.White,
    primaryContainer = GoldContainer,
    onPrimaryContainer = Color(0xFF2E2205),
    secondary = InkNavy,
    onSecondary = Color.White,
    secondaryContainer = InkNavyContainer,
    onSecondaryContainer = Color(0xFF121D33),
    tertiary = PatinaDark,
    onTertiary = Color.White,
    tertiaryContainer = PatinaLight,
    onTertiaryContainer = Color(0xFF0B2A22),
    error = Vermilion,
    onError = Color.White,
    errorContainer = VermilionLight,
    onErrorContainer = Color(0xFF410E09),
    background = PaperBg,
    onBackground = InkText,
    surface = PaperSurface,
    onSurface = InkText,
    surfaceVariant = PaperVariant,
    onSurfaceVariant = InkTextMuted,
    outline = Color(0xFF8A8070),
    outlineVariant = Color(0xFFD8CDB6),
    inverseSurface = InkText,
    inverseOnSurface = PaperBg,
    inversePrimary = AgedGold,
    surfaceTint = GoldDark,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF8F2E6),
    surfaceContainer = Color(0xFFF1EADA),
    surfaceContainerHigh = Color(0xFFEBE3D1),
    surfaceContainerHighest = Color(0xFFE5DCC8),
    surfaceBright = PaperSurface,
    surfaceDim = Color(0xFFE2D9C6)
)

/** Цвета, которых нет в стандартной схеме Material. */
@Immutable
data class ExtraColors(
    val success: Color,
    val onSuccessContainer: Color,
    val successContainer: Color,
    val warning: Color,
    val gold: Color,
    val hairline: Color
)

val LocalExtraColors = staticCompositionLocalOf {
    ExtraColors(Patina, Color.White, PatinaDeep, AgedGold, AgedGold, Color(0x33C9A55C))
}

private val DarkExtra = ExtraColors(
    success = Patina, onSuccessContainer = Color(0xFFCDEDE2), successContainer = PatinaDeep,
    warning = Color(0xFFE0B35C), gold = AgedGold, hairline = Color(0x40C9A55C)
)
private val LightExtra = ExtraColors(
    success = PatinaDark, onSuccessContainer = Color(0xFF0B2A22), successContainer = PatinaLight,
    warning = Color(0xFF9A6B10), gold = GoldDark, hairline = Color(0x598C6A24)
)

/** Моноширинный шрифт для ключей, шифротекстов и хешей. */
val MonoFamily = FontFamily.Monospace

private val Serif = FontFamily.Serif

private fun typography(): Typography {
    val base = Typography()
    return base.copy(
        displaySmall = base.displaySmall.copy(fontFamily = Serif, fontWeight = FontWeight.SemiBold),
        headlineLarge = base.headlineLarge.copy(fontFamily = Serif, fontWeight = FontWeight.SemiBold),
        headlineMedium = base.headlineMedium.copy(fontFamily = Serif, fontWeight = FontWeight.SemiBold),
        headlineSmall = base.headlineSmall.copy(fontFamily = Serif, fontWeight = FontWeight.SemiBold),
        titleLarge = base.titleLarge.copy(fontFamily = Serif, fontWeight = FontWeight.SemiBold),
        titleMedium = base.titleMedium.copy(fontFamily = Serif, fontWeight = FontWeight.SemiBold),
        labelSmall = base.labelSmall.copy(letterSpacing = 1.2.sp, fontWeight = FontWeight.Medium)
    )
}

val CodeStyle = TextStyle(fontFamily = MonoFamily, fontSize = 13.sp, lineHeight = 19.sp)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun CipherForgeTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    val colors: ColorScheme = if (darkTheme) DarkColors else LightColors
    androidx.compose.runtime.CompositionLocalProvider(LocalExtraColors provides if (darkTheme) DarkExtra else LightExtra) {
        MaterialTheme(colorScheme = colors, typography = typography(), shapes = AppShapes, content = content)
    }
}

object Extra {
    val colors: ExtraColors
        @Composable get() = LocalExtraColors.current
}
