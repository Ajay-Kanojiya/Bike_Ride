package com.bikeride.core.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val AsphaltDark = Color(0xFF121417)
private val CarbonSurface = Color(0xFF1C2026)
private val SignalOrange = Color(0xFFFF6B2C)
private val SignalOrangeDark = Color(0xFFE05216)
private val HighwayTeal = Color(0xFF0F9D8E)
private val MistBackground = Color(0xFFF6F7F9)

private val LightColors = lightColorScheme(
    primary = SignalOrangeDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE1D3),
    onPrimaryContainer = Color(0xFF3A1000),
    secondary = HighwayTeal,
    onSecondary = Color.White,
    background = MistBackground,
    onBackground = AsphaltDark,
    surface = Color.White,
    onSurface = AsphaltDark,
    surfaceVariant = Color(0xFFEAEEF3),
    onSurfaceVariant = Color(0xFF475467),
)

private val DarkColors = darkColorScheme(
    primary = SignalOrange,
    onPrimary = Color(0xFF2B0B00),
    primaryContainer = Color(0xFF5D2106),
    onPrimaryContainer = Color(0xFFFFDBCC),
    secondary = Color(0xFF4CD7C6),
    onSecondary = Color(0xFF003731),
    background = AsphaltDark,
    onBackground = Color(0xFFF2F4F7),
    surface = CarbonSurface,
    onSurface = Color(0xFFF2F4F7),
    surfaceVariant = Color(0xFF282E37),
    onSurfaceVariant = Color(0xFFB4BDC9),
)

private val BikeRideTypography = Typography(
    headlineMedium = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold, lineHeight = 30.sp),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold, lineHeight = 26.sp),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Normal, lineHeight = 20.sp),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, lineHeight = 16.sp),
)

@Composable
fun BikeRideTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = BikeRideTypography,
        content = content,
    )
}
