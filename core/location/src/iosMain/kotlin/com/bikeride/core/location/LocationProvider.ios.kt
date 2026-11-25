package com.bikeride.core.location

import com.bikeride.core.common.AppError
import com.bikeride.core.common.AppResult
import com.bikeride.core.model.GeoPoint
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import platform.CoreLocation.CLLocation
import platform.CoreLocation.CLLocationManager
import platform.CoreLocation.CLLocationManagerDelegateProtocol
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedAlways
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedWhenInUse
import platform.CoreLocation.kCLLocationAccuracyBestForNavigation
import platform.Foundation.NSError
import platform.darwin.NSObject

@OptIn(ExperimentalForeignApi::class)
private class IosLocationProvider : LocationProvider {
    private val latestLocation = MutableStateFlow<CLLocation?>(null)
    private val manager = CLLocationManager()

    private val delegate = object : NSObject(), CLLocationManagerDelegateProtocol {
        override fun locationManager(manager: CLLocationManager, didUpdateLocations: List<*>) {
            val newest = didUpdateLocations.lastOrNull() as? CLLocation ?: return
            latestLocation.value = newest
        }

        override fun locationManagerDidChangeAuthorization(manager: CLLocationManager) {
            startUpdatesIfAuthorized()
        }

        override fun locationManager(manager: CLLocationManager, didFailWithError: NSError) {
            // Keep last known fix if transient GPS error occurs
        }
    }

    init {
        manager.delegate = delegate
        manager.desiredAccuracy = kCLLocationAccuracyBestForNavigation
        manager.distanceFilter = 2.0
        startUpdatesIfAuthorized()
    }

    private fun startUpdatesIfAuthorized() {
        val status = manager.authorizationStatus
        if (status == kCLAuthorizationStatusAuthorizedWhenInUse ||
            status == kCLAuthorizationStatusAuthorizedAlways
        ) {
            manager.startUpdatingLocation()
        }
    }

    override suspend fun getCurrentLocation(): AppResult<GeoPoint> =
        when (val fix = getLiveGpsFix()) {
            is AppResult.Success -> AppResult.Success(fix.data.toGeoPoint())
            is AppResult.Error -> fix
        }

    override suspend fun getLiveGpsFix(): AppResult<LiveGpsFix> {
        manager.requestWhenInUseAuthorization()
        startUpdatesIfAuthorized()

        val location = latestLocation.value
            ?: manager.location
            ?: withTimeoutOrNull(4_000L) {
                latestLocation.filterNotNull().first()
            }

        return if (location != null) {
            val point = location.coordinate.useContents { GeoPoint(lat = latitude, lng = longitude) }
            val heading = location.course.takeIf { it >= 0.0 }
            val speed = location.speed.takeIf { it >= 0.0 }
            AppResult.Success(
                LiveGpsFix(
                    lat = point.lat,
                    lng = point.lng,
                    headingDegrees = heading,
                    speedMps = speed,
                )
            )
        } else {
            AppResult.Error(AppError.Validation("Current location unavailable. Search an area manually."))
        }
    }
}

actual fun createPlatformLocationProvider(): LocationProvider = IosLocationProvider()
