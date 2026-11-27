package com.bikeride.core.designsystem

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

// Core brand tokens
private val SignalOrange = Color(0xFFFF6B2C)
private val SignalOrangeDeep = Color(0xFFE04F16)
private val HighwayTeal = Color(0xFF0D9488)
private val HighwayTealBright = Color(0xFF2DD4BF)

// Neutrals (Light)
private val SlateInk = Color(0xFF0F172A)
private val SlateSecondary = Color(0xFF475569)
private val CloudCanvas = Color(0xFFF5F7FA)
private val PureSurface = Color(0xFFFFFFFF)
private val SoftSurfaceVariant = Color(0xFFE8EEF5)
private val LightOutline = Color(0xFFCBD5E1)
private val LightOutlineVariant = Color(0xFFE2E8F0)

// Neutrals (Dark)
private val AsphaltCanvas = Color(0xFF0D1015)
private val CarbonSurface = Color(0xFF151922)
private val CarbonSurfaceHigh = Color(0xFF1E2430)
private val CarbonSurfaceHighest = Color(0xFF272F3E)
private val FrostInk = Color(0xFFF1F5F9)
private val FrostSecondary = Color(0xFF94A3B8)
private val DarkOutline = Color(0xFF3B4559)
private val DarkOutlineVariant = Color(0xFF252D3B)

private val LightColors = lightColorScheme(
    primary = SignalOrangeDeep,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE4D6),
    onPrimaryContainer = Color(0xFF3E1200),
    secondary = HighwayTeal,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCCFBF1),
    onSecondaryContainer = Color(0xFF042F2E),
    tertiary = Color(0xFF3B82F6),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDBEAFE),
    onTertiaryContainer = Color(0xFF1E3A8A),
    background = CloudCanvas,
    onBackground = SlateInk,
    surface = PureSurface,
    onSurface = SlateInk,
    surfaceVariant = SoftSurfaceVariant,
    onSurfaceVariant = SlateSecondary,
    surfaceContainerLowest = PureSurface,
    surfaceContainerLow = Color(0xFFF8FAFC),
    surfaceContainer = Color(0xFFF1F5F9),
    surfaceContainerHigh = Color(0xFFE9EFF6),
    surfaceContainerHighest = Color(0xFFE2E8F0),
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D),
)

private val DarkColors = darkColorScheme(
    primary = SignalOrange,
    onPrimary = Color(0xFF2D0A00),
    primaryContainer = Color(0xFF5A1F06),
    onPrimaryContainer = Color(0xFFFFDBCC),
    secondary = HighwayTealBright,
    onSecondary = Color(0xFF003731),
    secondaryContainer = Color(0xFF0F3D38),
    onSecondaryContainer = Color(0xFF99F6E4),
    tertiary = Color(0xFF60A5FA),
    onTertiary = Color(0xFF0B254B),
    tertiaryContainer = Color(0xFF172D4F),
    onTertiaryContainer = Color(0xFFDBEAFE),
    background = AsphaltCanvas,
    onBackground = FrostInk,
    surface = CarbonSurface,
    onSurface = FrostInk,
    surfaceVariant = CarbonSurfaceHigh,
    onSurfaceVariant = FrostSecondary,
    surfaceContainerLowest = Color(0xFF090C10),
    surfaceContainerLow = Color(0xFF12161E),
    surfaceContainer = CarbonSurface,
    surfaceContainerHigh = CarbonSurfaceHigh,
    surfaceContainerHighest = CarbonSurfaceHighest,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF5B1414),
    onErrorContainer = Color(0xFFFECACA),
)

private val BikeRideTypography = Typography(
    displaySmall = TextStyle(
        fontSize = 30.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 36.sp,
        letterSpacing = (-0.5).sp,
    ),
    headlineMedium = TextStyle(
        fontSize = 24.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 30.sp,
        letterSpacing = (-0.3).sp,
    ),
    headlineSmall = TextStyle(
        fontSize = 20.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 26.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleLarge = TextStyle(
        fontSize = 20.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 26.sp,
        letterSpacing = (-0.1).sp,
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 22.sp,
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 20.sp,
    ),
    bodyLarge = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 24.sp,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 20.sp,
    ),
    labelLarge = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 20.sp,
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 14.sp,
    ),
)

private val BikeRideShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun BikeRideTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = BikeRideTypography,
        shapes = BikeRideShapes,
        content = content,
    )
}
