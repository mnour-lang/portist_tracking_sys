package com.portist.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Plex = FontFamily(Font(R.font.plex_arabic_regular), Font(R.font.plex_arabic_medium, FontWeight.Medium), Font(R.font.plex_arabic_semibold, FontWeight.SemiBold))

/** ألوان الحالات: كهرماني = ينتظر إجراءً أو مالاً، أخضر = مكتمل. وdeep وما بعده للوح الداكن (DeepPanel): العنصر الملوَّن الوحيد في الشاشة */
data class Signals(val wait: Color, val waitBg: Color, val done: Color, val doneBg: Color, val line: Color, val deep: Color, val onDeep: Color, val deepSub: Color, val deepLine: Color, val mark: Color, val late: Color)
private val Day = Signals(Color(0xFF8A4B00), Color(0xFFFDF0DA), Color(0xFF0B5F56), Color(0xFFE0F2EE), Color(0xFFE3E8E7), Color(0xFF0C3C3D), Color.White, Color(0xFFA9C7C5), Color(0xFF2C6463), Color(0xFF7FD6CA), Color(0xFFFF9CAB))
private val Night = Signals(Color(0xFFFFC27A), Color(0xFF3F2D10), Color(0xFF8ADBCF), Color(0xFF153F39), Color(0xFF273332), Color(0xFF14312F), Color(0xFFEAF4F3), Color(0xFFA5C2BF), Color(0xFF335652), Color(0xFF7FD6CA), Color(0xFFFF9CAB))
val LocalSignals = staticCompositionLocalOf { Day }

private val Light = lightColorScheme(
    primary = Color(0xFF0E7A6F), onPrimary = Color.White, primaryContainer = Color(0xFFE2F2EF), onPrimaryContainer = Color(0xFF07403A), inversePrimary = Color(0xFF7FD6CA),
    secondary = Color(0xFF3E5F5A), secondaryContainer = Color(0xFFE2F2EF), onSecondaryContainer = Color(0xFF07403A),
    background = Color(0xFFF4F6F6), onBackground = Color(0xFF10201F), surface = Color(0xFFF4F6F6), onSurface = Color(0xFF10201F), surfaceTint = Color.Transparent,
    surfaceVariant = Color(0xFFECF0EF), onSurfaceVariant = Color(0xFF566462), surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White, surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White, surfaceContainerHighest = Color(0xFFECF0EF), inverseSurface = Color(0xFF14302F), inverseOnSurface = Color(0xFFF0F6F5), outline = Color(0xFF84938F), outlineVariant = Color(0xFFE3E8E7), error = Color(0xFFC02C46))
private val Dark = darkColorScheme(
    primary = Color(0xFF6FD0C2), onPrimary = Color(0xFF003731), primaryContainer = Color(0xFF163F3A), onPrimaryContainer = Color(0xFFC9EFE8), inversePrimary = Color(0xFF0E7A6F),
    secondary = Color(0xFFA9CBC5), secondaryContainer = Color(0xFF163F3A), onSecondaryContainer = Color(0xFFC9EFE8),
    background = Color(0xFF0F1515), onBackground = Color(0xFFE4EBEA), surface = Color(0xFF0F1515), onSurface = Color(0xFFE4EBEA), surfaceTint = Color.Transparent,
    surfaceVariant = Color(0xFF243030), onSurfaceVariant = Color(0xFFA2B1AF), surfaceContainerLowest = Color(0xFF182121), surfaceContainerLow = Color(0xFF182121), surfaceContainer = Color(0xFF182121),
    surfaceContainerHigh = Color(0xFF1D2727), surfaceContainerHighest = Color(0xFF243030), inverseSurface = Color(0xFFDDE8E6), inverseOnSurface = Color(0xFF12211F), outline = Color(0xFF758582), outlineVariant = Color(0xFF273332), error = Color(0xFFFF9CAB), onError = Color(0xFF4A0815))

private fun t(size: Int, line: Int, w: FontWeight = FontWeight.Normal) = TextStyle(fontFamily = Plex, fontSize = size.sp, lineHeight = line.sp, fontWeight = w)
private val Type = Typography(
    headlineMedium = t(26, 38, FontWeight.SemiBold), headlineSmall = t(22, 32, FontWeight.SemiBold), titleLarge = t(19, 28, FontWeight.SemiBold), titleMedium = t(16, 24, FontWeight.SemiBold), titleSmall = t(14, 22, FontWeight.Medium),
    bodyLarge = t(16, 26), bodyMedium = t(14, 23), bodySmall = t(13, 20), labelLarge = t(15, 22, FontWeight.Medium), labelMedium = t(13, 18, FontWeight.Medium), labelSmall = t(12, 17, FontWeight.Medium))

@Composable fun PortistTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides if (Ui.arabic) LayoutDirection.Rtl else LayoutDirection.Ltr, LocalSignals provides if (dark) Night else Day) {
        MaterialTheme(if (dark) Dark else Light, Shapes(extraSmall = RoundedCornerShape(10.dp), small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(14.dp), large = RoundedCornerShape(18.dp), extraLarge = RoundedCornerShape(24.dp)), Type, content)
    }
}
