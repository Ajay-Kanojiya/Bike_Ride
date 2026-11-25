package com.bikeride.core.common

import kotlin.math.ceil

object RideMath {
    const val DEFAULT_SEARCH_RADIUS_KM: Int = 30
    const val MAX_BOARDING_PROGRESS_RATIO: Double = 0.60
    const val DEFAULT_ETA_MULTIPLIER: Double = 1.20

    fun computeDefaultEtaSeconds(googleDurationSeconds: Int): Int =
        ceil(googleDurationSeconds * DEFAULT_ETA_MULTIPLIER).toInt()

    fun formatDuration(seconds: Int): String {
        val totalMinutes = (seconds + 30) / 60
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return when {
            hours > 0 && minutes > 0 -> "${hours}h ${minutes}m"
            hours > 0 -> "${hours}h"
            else -> "${minutes.coerceAtLeast(1)}m"
        }
    }

    fun formatDistanceKm(meters: Int): String {
        val km = meters / 1000.0
        val tenths = ((km * 10).toInt()) / 10.0
        return "$tenths km"
    }
}
