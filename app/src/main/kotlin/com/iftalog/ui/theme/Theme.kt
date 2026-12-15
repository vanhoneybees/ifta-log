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

private val Blue = Color(0xFF6BA6FF)
private val BlueDeep = Color(0xFF1B4F91)
private val Ink = Color(0xFF12151A)
private val Night = Color(0xFF07080B)
private val Steel = Color(0xFFE6E9EE)

private val NightColors = darkColorScheme(
    primary = Blue,
    onPrimary = Color(0xFF00264D),
    primaryContainer = Color(0xFF1A4F8C),
    onPrimaryContainer = Color(0xFFD7E8FF),
    secondary = Color(0xFFB7C0CB),
    onSecondary = Color(0xFF22272E),
    secondaryContainer = Color(0xFF343C46),
    onSecondaryContainer = Color(0xFFE4E8EE),
    tertiary = Color(0xFF8EB4D8),
    onTertiary = Color(0xFF0E2436),
    tertiaryContainer = Color(0xFF23445F),
    onTertiaryContainer = Color(0xFFD4E7F6),
    background = Night,
    onBackground = Color(0xFFE7EAF0),
    surface = Night,
    onSurface = Color(0xFFE7EAF0),
    surfaceVariant = Color(0xFF2A313A),
    onSurfaceVariant = Color(0xFFB4BCC6),
    surfaceTint = Blue,
    inverseSurface = Color(0xFFE7EAF0),
    inverseOnSurface = Ink,
    inversePrimary = BlueDeep,
    surfaceDim = Night,
    surfaceBright = Color(0xFF343B45),
    surfaceContainerLowest = Color(0xFF050608),
    surfaceContainerLow = Color(0xFF101216),
    surfaceContainer = Color(0xFF16191E),
    surfaceContainerHigh = Color(0xFF1E232A),
    surfaceContainerHighest = Color(0xFF282E36),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF7C8794),
    outlineVariant = Color(0xFF3A424C),
    scrim = Color.Black,
)

private val DayColors = lightColorScheme(
    primary = BlueDeep,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E6FA),
    onPrimaryContainer = Color(0xFF062444),
    secondary = Color(0xFF4E5762),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD9DEE6),
    onSecondaryContainer = Ink,
    tertiary = Color(0xFF2A5274),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD3E4F4),
    onTertiaryContainer = Color(0xFF0E2433),
    background = Steel,
    onBackground = Ink,
    surface = Steel,
    onSurface = Ink,
    surfaceVariant = Color(0xFFD5DAE2),
    onSurfaceVariant = Color(0xFF424954),
    surfaceTint = BlueDeep,
    inverseSurface = Ink,
    inverseOnSurface = Color(0xFFE7EAF0),
    inversePrimary = Color(0xFFA9C9FF),
    surfaceDim = Color(0xFFD4D8DF),
    surfaceBright = Color(0xFFF7F8FA),
    surfaceContainerLowest = Color(0xFFF7F8FA),
    surfaceContainerLow = Color(0xFFF0F2F5),
    surfaceContainer = Steel,
    surfaceContainerHigh = Color(0xFFDDE1E7),
    surfaceContainerHighest = Color(0xFFD2D7DE),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    outline = Color(0xFF6A7380),
    outlineVariant = Color(0xFFC2C8D1),
    scrim = Color.Black,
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
