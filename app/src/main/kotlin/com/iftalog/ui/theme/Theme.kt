package com.iftalog.ui.theme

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

private val Amber = Color(0xFFE6A317)
private val AmberDark = Color(0xFF8A5A00)
private val Ink = Color(0xFF14241C)
private val Night = Color(0xFF101411)
private val Paper = Color(0xFFF6F3EA)

private val NightColors = darkColorScheme(
    primary = Amber,
    onPrimary = Color(0xFF2A1C00),
    primaryContainer = Color(0xFF5C4300),
    onPrimaryContainer = Color(0xFFFFE3A8),
    secondary = Color(0xFF8FCBB2),
    onSecondary = Color(0xFF083226),
    secondaryContainer = Color(0xFF1E4A3A),
    onSecondaryContainer = Color(0xFFC9F3E2),
    background = Night,
    onBackground = Color(0xFFE7E4DA),
    surface = Night,
    onSurface = Color(0xFFE7E4DA),
    surfaceVariant = Color(0xFF2A312C),
    onSurfaceVariant = Color(0xFFC5CDC4),
    surfaceContainer = Color(0xFF1A211C),
    surfaceContainerHigh = Color(0xFF24302A),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF8E998F),
)

private val DayColors = lightColorScheme(
    primary = AmberDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDEA0),
    onPrimaryContainer = Color(0xFF2A1C00),
    secondary = Color(0xFF1F6B52),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFC9F3E2),
    onSecondaryContainer = Color(0xFF083226),
    background = Paper,
    onBackground = Ink,
    surface = Paper,
    onSurface = Ink,
    surfaceVariant = Color(0xFFE4E0D4),
    onSurfaceVariant = Color(0xFF3E4942),
    surfaceContainer = Color(0xFFFFFCF6),
    surfaceContainerHigh = Color(0xFFEFEADF),
    error = Color(0xFFBA1A1A),
    outline = Color(0xFF6F7A72),
)

private val AppType = Typography(
    headlineMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 28.sp, lineHeight = 34.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp),
    bodyLarge = TextStyle(fontSize = 17.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp),
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
)

@Composable
fun IftaTheme(content: @Composable () -> Unit) {
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    MaterialTheme(
        colorScheme = if (dark) NightColors else DayColors,
        typography = AppType,
        shapes = AppShapes,
        content = content,
    )
}
