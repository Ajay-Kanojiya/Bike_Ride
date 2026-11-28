package com.bikeride.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bikeride.core.model.MarkerIcon

/** Parses "#RRGGBB" into a Compose colour, or returns [fallback] for malformed input. */
fun parseHexColor(hex: String, fallback: Color = Color(0xFF1A73E8)): Color {
    val digits = hex.removePrefix("#")
    if (digits.length != 6) return fallback
    val rgb = digits.toLongOrNull(16) ?: return fallback
    return Color(0xFF000000 or rgb)
}

/** Circular rider badge in the rider's marker colour showing their marker icon or initial. */
@Composable
fun RiderAvatar(
    name: String,
    markerIcon: MarkerIcon,
    markerColorHex: String,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    dimmed: Boolean = false,
) {
    val label = markerIcon.glyph.ifBlank { name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "R" }
    Box(
        modifier = modifier
            .size(size)
            .alpha(if (dimmed) 0.45f else 1f)
            .clip(CircleShape)
            .background(parseHexColor(markerColorHex))
            .border(2.dp, Color.White, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.45f).sp,
        )
    }
}
