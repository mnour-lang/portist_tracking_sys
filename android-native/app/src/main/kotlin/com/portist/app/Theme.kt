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

/** ألوان الحالات: كهرماني = ينتظر إجراءً أو مالاً، أخضر = مكتمل */
data class Signals(val wait: Color, val waitBg: Color, val done: Color, val doneBg: Color, val line: Color)
val LocalSignals = staticCompositionLocalOf { Signals(Color(0xFF8A4B00), Color(0xFFFCEBD0), Color(0xFF0B5F56), Color(0xFFD5ECE7), Color(0xFFDCE4E1)) }

private val Light = lightColorScheme(
    primary = Color(0xFF0E7A6F), onPrimary = Color.White, primaryContainer = Color(0xFFD5ECE7), onPrimaryContainer = Color(0xFF07403A),
    secondary = Color(0xFF3E5F5A), secondaryContainer = Color(0xFFD5ECE7), onSecondaryContainer = Color(0xFF07403A),
    background = Color(0xFFF3F6F4), onBackground = Color(0xFF12211F), surface = Color(0xFFF3F6F4), onSurface = Color(0xFF12211F),
    surfaceVariant = Color(0xFFE5ECE9), onSurfaceVariant = Color(0xFF4C605C), surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White, surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White, surfaceContainerHighest = Color(0xFFE5ECE9), outline = Color(0xFF82948F), outlineVariant = Color(0xFFDCE4E1), error = Color(0xFFB3261E))
private val Dark = darkColorScheme(
    primary = Color(0xFF6FD0C2), onPrimary = Color(0xFF003731), primaryContainer = Color(0xFF14463F), onPrimaryContainer = Color(0xFFC9EFE8),
    secondary = Color(0xFFA9CBC5), secondaryContainer = Color(0xFF14463F), onSecondaryContainer = Color(0xFFC9EFE8),
    background = Color(0xFF0D1716), onBackground = Color(0xFFE2EBE8), surface = Color(0xFF0D1716), onSurface = Color(0xFFE2EBE8),
    surfaceVariant = Color(0xFF243330), onSurfaceVariant = Color(0xFFA3B8B3), surfaceContainerLowest = Color(0xFF162321), surfaceContainerLow = Color(0xFF162321), surfaceContainer = Color(0xFF162321),
    surfaceContainerHigh = Color(0xFF1B2A27), surfaceContainerHighest = Color(0xFF243330), outline = Color(0xFF7C918C), outlineVariant = Color(0xFF2A3B37), error = Color(0xFFFFB4AB))

private fun t(size: Int, line: Int, w: FontWeight = FontWeight.Normal) = TextStyle(fontFamily = Plex, fontSize = size.sp, lineHeight = line.sp, fontWeight = w)
private val Type = Typography(
    headlineMedium = t(26, 38, FontWeight.SemiBold), headlineSmall = t(22, 32, FontWeight.SemiBold), titleLarge = t(20, 30, FontWeight.SemiBold), titleMedium = t(16, 25, FontWeight.SemiBold), titleSmall = t(14, 22, FontWeight.Medium),
    bodyLarge = t(16, 26), bodyMedium = t(14, 23), bodySmall = t(13, 20), labelLarge = t(15, 22, FontWeight.Medium), labelMedium = t(13, 18, FontWeight.Medium), labelSmall = t(12, 17, FontWeight.Medium))

@Composable fun PortistTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val sg = if (dark) Signals(Color(0xFFFFC27A), Color(0xFF45300F), Color(0xFF8ADBCF), Color(0xFF14463F), Color(0xFF2A3B37)) else LocalSignals.current
    CompositionLocalProvider(LocalLayoutDirection provides if (Ui.arabic) LayoutDirection.Rtl else LayoutDirection.Ltr, LocalSignals provides sg) {
        MaterialTheme(if (dark) Dark else Light, Shapes(small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(12.dp), large = RoundedCornerShape(16.dp)), Type, content)
    }
}
