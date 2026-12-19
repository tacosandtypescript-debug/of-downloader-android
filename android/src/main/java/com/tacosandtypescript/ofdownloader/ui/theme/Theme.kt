package com.tacosandtypescript.ofdownloader.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Paleta del sistema de diseño: negro carbón con superficies en cinco niveles de profundidad y un único acento violeta. */
object Palette {
    val Carbon = Color(0xFF0A0A0D)
    val Surface1 = Color(0xFF111116)
    val Surface2 = Color(0xFF16161C)
    val Surface3 = Color(0xFF1C1C24)
    val Surface4 = Color(0xFF24242E)
    val Surface5 = Color(0xFF2D2D39)
    val Accent = Color(0xFFA78BFA)
    val AccentDeep = Color(0xFF6D4FE0)
    val Teal = Color(0xFF5EDDC3)
    val Success = Color(0xFF4ADE80)
    val Info = Color(0xFF60A5FA)
    val Warning = Color(0xFFFBBF24)
    val Danger = Color(0xFFF87171)
    val Outline = Color(0xFF34343F)
}

object Spacing {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp
}

private val OfDarkScheme = darkColorScheme(
    primary = Palette.Accent,
    onPrimary = Color(0xFF1A0F4A),
    primaryContainer = Color(0xFF2E2266),
    onPrimaryContainer = Color(0xFFE9E2FF),
    secondary = Palette.Teal,
    onSecondary = Color(0xFF00382D),
    secondaryContainer = Color(0xFF0F3D35),
    onSecondaryContainer = Color(0xFFB6F5E6),
    tertiary = Palette.Warning,
    onTertiary = Color(0xFF3F2E00),
    background = Palette.Carbon,
    onBackground = Color(0xFFEDEDF2),
    surface = Palette.Surface1,
    onSurface = Color(0xFFEDEDF2),
    surfaceVariant = Palette.Surface4,
    onSurfaceVariant = Color(0xFFA9ADBD),
    surfaceContainerLowest = Palette.Carbon,
    surfaceContainerLow = Palette.Surface2,
    surfaceContainer = Palette.Surface3,
    surfaceContainerHigh = Palette.Surface4,
    surfaceContainerHighest = Palette.Surface5,
    outline = Color(0xFF50505E),
    outlineVariant = Palette.Outline,
    error = Palette.Danger,
    onError = Color(0xFF3B0A0A),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

private val base = FontFamily.SansSerif

private val AppTypography = Typography(
    displaySmall = TextStyle(fontFamily = base, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 38.sp, letterSpacing = (-0.5).sp),
    headlineLarge = TextStyle(fontFamily = base, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-0.4).sp),
    headlineMedium = TextStyle(fontFamily = base, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 32.sp, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontFamily = base, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontFamily = base, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = base, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = 0.1.sp),
    titleSmall = TextStyle(fontFamily = base, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    bodyLarge = TextStyle(fontFamily = base, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = base, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = base, fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontFamily = base, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.2.sp),
    labelMedium = TextStyle(fontFamily = base, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.3.sp),
    labelSmall = TextStyle(fontFamily = base, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.3.sp),
)

@Composable
fun OfDownloaderTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = OfDarkScheme, shapes = AppShapes, typography = AppTypography, content = content)
}
