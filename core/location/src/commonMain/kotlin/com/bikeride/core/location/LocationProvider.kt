package com.bikeride.core.location

import com.bikeride.core.common.AppResult
import com.bikeride.core.model.GeoPoint

data class LiveGpsFix(
    val lat: Double,
    val lng: Double,
    val headingDegrees: Double? = null,
    val speedMps: Double? = null,
) {
    fun toGeoPoint(): GeoPoint = GeoPoint(lat = lat, lng = lng)
}

interface LocationProvider {
    suspend fun getCurrentLocation(): AppResult<GeoPoint>
    suspend fun getLiveGpsFix(): AppResult<LiveGpsFix>
}

expect fun createPlatformLocationProvider(): LocationProvider
