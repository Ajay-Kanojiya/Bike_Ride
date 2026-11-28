package com.bikeride.feature.activeride

import com.bikeride.core.model.NetworkType
import com.bikeride.core.model.SpeedUnit
import kotlin.math.roundToInt

/** Unit-aware display & speech formatting for navigation and rider telemetry. */
internal object NavFormat {
    private const val METERS_PER_MILE = 1609.344
    private const val FEET_PER_METER = 3.28084

    fun distance(meters: Int, unit: SpeedUnit): String = when (unit) {
        SpeedUnit.KMH -> when {
            meters < 1000 -> "${roundTo(meters, 10)} m"
            else -> "${oneDecimal(meters / 1000.0)} km"
        }
        SpeedUnit.MPH -> when {
            meters < 161 -> "${roundTo((meters * FEET_PER_METER).roundToInt(), 50)} ft"
            else -> "${oneDecimal(meters / METERS_PER_MILE)} mi"
        }
    }

    fun spokenDistance(meters: Int, unit: SpeedUnit): String = when (unit) {
        SpeedUnit.KMH -> if (meters < 1000) "${roundTo(meters, 50).coerceAtLeast(50)} meters" else "${oneDecimal(meters / 1000.0)} kilometers"
        SpeedUnit.MPH -> if (meters < 161) {
            "${roundTo((meters * FEET_PER_METER).roundToInt(), 100).coerceAtLeast(100)} feet"
        } else {
            "${oneDecimal(meters / METERS_PER_MILE)} miles"
        }
    }

    fun speed(speedMps: Double?, unit: SpeedUnit): Int {
        val mps = (speedMps ?: 0.0).coerceAtLeast(0.0)
        return when (unit) {
            SpeedUnit.KMH -> (mps * 3.6).roundToInt()
            SpeedUnit.MPH -> (mps * 2.236936).roundToInt()
        }
    }

    fun duration(seconds: Int): String {
        val minutes = (seconds + 30) / 60
        return when {
            minutes < 1 -> "<1 min"
            minutes < 60 -> "$minutes min"
            else -> "${minutes / 60} h ${minutes % 60} min"
        }
    }

    /** "now", "12s ago", "3m ago"; null when the timestamp is unknown. */
    fun lastSeen(ageSec: Long?): String? = when {
        ageSec == null -> null
        ageSec < 5 -> "now"
        ageSec < 60 -> "${ageSec}s ago"
        ageSec < 3600 -> "${ageSec / 60}m ago"
        else -> "${ageSec / 3600}h ago"
    }

    fun isStale(ageSec: Long?): Boolean = ageSec == null || ageSec > STALE_AFTER_SEC

    fun network(type: NetworkType?, bars: Int?): String? {
        if (type == null) return null
        if (type == NetworkType.OFFLINE) return type.label
        return if (bars != null) "${type.label} · ${bars.coerceIn(0, 4)}/4" else type.label
    }

    /** Along-route gap to another rider when both are on the route, else straight-line distance. */
    fun relativePosition(alongDeltaMeters: Double?, straightLineMeters: Double?, unit: SpeedUnit): String? = when {
        alongDeltaMeters != null && kotlin.math.abs(alongDeltaMeters) < 100 -> "With you"
        alongDeltaMeters != null && alongDeltaMeters > 0 -> "${distance(alongDeltaMeters.roundToInt(), unit)} ahead"
        alongDeltaMeters != null -> "${distance((-alongDeltaMeters).roundToInt(), unit)} behind"
        straightLineMeters != null -> "${distance(straightLineMeters.roundToInt(), unit)} away"
        else -> null
    }

    const val STALE_AFTER_SEC = 60L

    private fun roundTo(value: Int, step: Int): Int = ((value + step / 2) / step) * step

    private fun oneDecimal(value: Double): String {
        val tenths = (value * 10).roundToInt()
        return "${tenths / 10}.${tenths % 10}"
    }
}
