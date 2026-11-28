package com.bikeride.feature.activeride

import androidx.compose.runtime.Immutable
import com.bikeride.core.maps.RouteGeometry
import com.bikeride.core.model.GeoPoint
import com.bikeride.core.model.NavigationStep
import kotlin.math.max
import kotlin.math.roundToInt

@Immutable
internal data class NavigationProgress(
    /** Next maneuver to perform; null means the next event is arriving at the destination. */
    val upcomingStep: NavigationStep?,
    val distanceToManeuverMeters: Int,
    val thenStep: NavigationStep?,
    val remainingMeters: Int,
    val remainingSec: Int,
    val isOffRoute: Boolean,
)

/** Turn-by-turn progress along a rider's personal route. Pure & platform-agnostic. */
internal class NavigationEngine(
    private val route: RouteGeometry,
    private val steps: List<NavigationStep>,
    private val routeDurationSec: Int,
) {
    private val stepAlong: List<Double> = steps.map { step ->
        route.project(GeoPoint(step.startLat, step.startLng))?.alongMeters ?: 0.0
    }

    fun progress(me: GeoPoint): NavigationProgress? {
        val here = route.project(me) ?: return null
        val remaining = max(0.0, route.totalMeters - here.alongMeters)
        // Step i's instruction describes the maneuver at its start point, so the next maneuver is
        // the first step whose start lies ahead of us (small tolerance absorbs GPS jitter at the turn).
        val nextIdx = stepAlong.indices.firstOrNull { it > 0 && stepAlong[it] > here.alongMeters + PASSED_TOLERANCE_M }
        val distanceToManeuver = nextIdx?.let { stepAlong[it] - here.alongMeters } ?: remaining
        val remainingSec = if (route.totalMeters > 0) {
            (routeDurationSec * (remaining / route.totalMeters)).roundToInt()
        } else {
            0
        }
        return NavigationProgress(
            upcomingStep = nextIdx?.let(steps::get),
            distanceToManeuverMeters = distanceToManeuver.roundToInt(),
            thenStep = nextIdx?.let { steps.getOrNull(it + 1) },
            remainingMeters = remaining.roundToInt(),
            remainingSec = remainingSec,
            isOffRoute = here.offsetMeters > OFF_ROUTE_THRESHOLD_M,
        )
    }

    companion object {
        const val OFF_ROUTE_THRESHOLD_M = 60.0
        private const val PASSED_TOLERANCE_M = 8.0
    }
}

/**
 * Decides when to speak a maneuver: once when first within 800 m, 200 m and 30 m of it.
 * Keys prompts by maneuver location so a refreshed route does not repeat announcements.
 */
internal class VoicePromptPlanner(
    private val thresholdsMeters: List<Int> = listOf(800, 200, 30),
) {
    private val announced = mutableSetOf<String>()

    fun nextPrompt(progress: NavigationProgress, unit: com.bikeride.core.model.SpeedUnit, destinationName: String): String? {
        val step = progress.upcomingStep
        val key = step?.let { "${(it.startLat * 1e4).roundToInt()},${(it.startLng * 1e4).roundToInt()}" } ?: "arrive"
        val distance = progress.distanceToManeuverMeters
        // Use the most specific threshold we are inside; skip if it was already spoken.
        val threshold = thresholdsMeters.filter { distance <= it }.minOrNull() ?: return null
        if ("$key@$threshold" in announced) return null
        // Mark this and any larger thresholds as done so we never announce "in 800 m" after "in 200 m".
        thresholdsMeters.filter { it >= threshold }.forEach { announced += "$key@$it" }
        val action = step?.instruction?.takeIf { it.isNotBlank() } ?: "arrive at $destinationName"
        return if (threshold <= thresholdsMeters.min()) {
            if (step == null) "You have arrived at $destinationName" else action
        } else {
            "In ${NavFormat.spokenDistance(distance, unit)}, ${action.replaceFirstChar { it.lowercase() }}"
        }
    }

    fun reset() = announced.clear()
}

/**
 * Google Maps–style automatic zoom while navigating: wider at speed, tighter on approach to a
 * turn or the destination. Returns a map zoom level (Google Maps scale) quantised to 0.5 so the camera does
 * not "breathe" on every GPS jitter.
 */
internal object NavigationCamera {
    fun zoomFor(speedMps: Double, distanceToManeuverMeters: Int?, remainingMeters: Int?): Double {
        val kmh = speedMps * 3.6
        val bySpeed = when {
            kmh < 15 -> 18.0
            kmh < 40 -> 17.5
            kmh < 70 -> 16.5
            kmh < 100 -> 15.5
            else -> 15.0
        }
        val byManeuver = when {
            distanceToManeuverMeters == null -> 0.0
            distanceToManeuverMeters <= 100 -> 18.0
            distanceToManeuverMeters <= 300 -> 17.5
            else -> 0.0
        }
        val byArrival = if (remainingMeters != null && remainingMeters <= 500) 17.5 else 0.0
        val zoom = maxOf(bySpeed, byManeuver, byArrival)
        return kotlin.math.round(zoom * 2) / 2.0
    }
}
