package com.bikeride.core.designsystem

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Another rider's position along the route (0 = start, 1 = destination). */
@Immutable
data class RideProgressMarker(val id: String, val fraction: Float, val colorHex: String)

/**
 * Uber-style trip progress: a track from start to destination with a bike icon at the rider's
 * position and small dots for the rest of the group.
 */
@Composable
fun RideProgressBar(
    fraction: Float,
    bikeColorHex: String,
    modifier: Modifier = Modifier,
    others: List<RideProgressMarker> = emptyList(),
) {
    val animated by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(durationMillis = 800), label = "ride-progress")
    val bikeSize = 24.dp
    val trackHeight = 6.dp
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(bikeSize)
            .semantics { contentDescription = "Ride ${(fraction * 100).toInt()} percent complete" },
    ) {
        val travel = maxWidth - bikeSize
        val trackShape = RoundedCornerShape(trackHeight / 2)

        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(horizontal = bikeSize / 2)
                .fillMaxWidth()
                .height(trackHeight)
                .clip(trackShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        )
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = bikeSize / 2)
                .width(travel * animated)
                .height(trackHeight)
                .clip(trackShape)
                .background(parseHexColor(bikeColorHex)),
        )
        Icon(
            Icons.Default.Flag,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.align(Alignment.CenterEnd).size(16.dp),
        )
        others.forEach { marker ->
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = bikeSize / 2 - 5.dp + travel * marker.fraction.coerceIn(0f, 1f))
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(parseHexColor(marker.colorHex))
                    .border(1.5.dp, Color.White, CircleShape),
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset(x = travel * animated)
                .size(bikeSize)
                .clip(CircleShape)
                .background(parseHexColor(bikeColorHex))
                .border(2.dp, Color.White, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.TwoWheeler, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
        }
    }
}
