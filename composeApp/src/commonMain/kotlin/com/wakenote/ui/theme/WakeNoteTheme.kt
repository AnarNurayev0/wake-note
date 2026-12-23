package com.wakenote.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wakenote.domain.model.ThemeMode

private val WakeAmber = Color(0xFFF59E0B)
private val WakeIndigo = Color(0xFF4F46E5)
private val WakeIndigoLight = Color(0xFF818CF8)

private val LightColors = lightColorScheme(
    primary = WakeIndigo,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEEF2FF),
    onPrimaryContainer = Color(0xFF1E1B4B),
    secondary = WakeAmber,
    onSecondary = Color(0xFF1F1600),
    secondaryContainer = Color(0xFFFEF3C7),
    onSecondaryContainer = Color(0xFF451A03),
    background = Color(0xFFF7F7F5),
    onBackground = Color(0xFF1A1A1A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1A1A1A),
    surfaceVariant = Color(0xFFEFEEEA),
    onSurfaceVariant = Color(0xFF5C5C57),
    outline = Color(0xFFDCDCD6),
    error = Color(0xFFDC2626),
    onError = Color.White
)

private val DarkColors = darkColorScheme(
    primary = WakeIndigoLight,
    onPrimary = Color(0xFF111033),
    primaryContainer = Color(0xFF27255C),
    onPrimaryContainer = Color(0xFFE0E7FF),
    secondary = WakeAmber,
    onSecondary = Color(0xFF1F1600),
    secondaryContainer = Color(0xFF422A06),
    onSecondaryContainer = Color(0xFFFDE68A),
    background = Color(0xFF141416),
    onBackground = Color(0xFFF1F1EE),
    surface = Color(0xFF1D1D20),
    onSurface = Color(0xFFF1F1EE),
    surfaceVariant = Color(0xFF27272B),
    onSurfaceVariant = Color(0xFFA7A7A2),
    outline = Color(0xFF34343A),
    error = Color(0xFFF87171),
    onError = Color(0xFF2A0505)
)

private val WakeNoteTypography = Typography(
    headlineLarge = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.25).sp),
    titleLarge = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 13.sp, lineHeight = 19.sp),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium)
)

private val WakeNoteShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun WakeNoteTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    MaterialTheme(
        colorScheme = if (useDark) DarkColors else LightColors,
        typography = WakeNoteTypography,
        shapes = WakeNoteShapes,
        content = content
    )
}
