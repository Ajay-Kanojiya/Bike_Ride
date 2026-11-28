package com.bikeride.core.maps

import com.bikeride.core.model.GeoPoint
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sqrt

/** Position of a point relative to a route polyline. */
data class RouteProjection(val alongMeters: Double, val offsetMeters: Double)

/**
 * Route polyline with cumulative distances, used to project a GPS fix onto the route
 * (local equirectangular approximation — accurate to well under a metre at ride scales).
 */
class RouteGeometry(val points: List<GeoPoint>) {
    private val cumulative: DoubleArray = DoubleArray(points.size).also { acc ->
        for (i in 1 until points.size) acc[i] = acc[i - 1] + distanceMeters(points[i - 1], points[i])
    }
    val totalMeters: Double = cumulative.lastOrNull() ?: 0.0

    fun project(p: GeoPoint): RouteProjection? {
        if (points.size < 2) return null
        var best: RouteProjection? = null
        for (i in 0 until points.size - 1) {
            val a = points[i]
            val b = points[i + 1]
            val kx = METERS_PER_DEG_LAT * cos(p.lat * PI / 180.0)
            val ax = (a.lng - p.lng) * kx
            val ay = (a.lat - p.lat) * METERS_PER_DEG_LAT
            val bx = (b.lng - p.lng) * kx
            val by = (b.lat - p.lat) * METERS_PER_DEG_LAT
            val dx = bx - ax
            val dy = by - ay
            val lenSq = dx * dx + dy * dy
            val t = if (lenSq == 0.0) 0.0 else (-(ax * dx + ay * dy) / lenSq).coerceIn(0.0, 1.0)
            val cx = ax + t * dx
            val cy = ay + t * dy
            val offset = sqrt(cx * cx + cy * cy)
            if (best == null || offset < best.offsetMeters) {
                best = RouteProjection(alongMeters = cumulative[i] + t * sqrt(lenSq), offsetMeters = offset)
            }
        }
        return best
    }

    companion object {
        private const val METERS_PER_DEG_LAT = 111_195.0

        fun distanceMeters(a: GeoPoint, b: GeoPoint): Double {
            val kx = METERS_PER_DEG_LAT * cos((a.lat + b.lat) / 2.0 * PI / 180.0)
            val dx = (b.lng - a.lng) * kx
            val dy = (b.lat - a.lat) * METERS_PER_DEG_LAT
            return sqrt(dx * dx + dy * dy)
        }
    }
}

/** Fraction of [encodedPolyline] already covered at [position] (0..1), or null when off the route. */
fun routeProgressFraction(encodedPolyline: String, position: GeoPoint, maxOffsetMeters: Double = 300.0): Float? {
    val route = RouteGeometry(PolylineDecoder.decode(encodedPolyline))
    if (route.totalMeters <= 0.0) return null
    val projection = route.project(position)?.takeIf { it.offsetMeters <= maxOffsetMeters } ?: return null
    return (projection.alongMeters / route.totalMeters).toFloat().coerceIn(0f, 1f)
}
