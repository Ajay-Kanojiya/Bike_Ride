package com.bikeride.core.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.LocationManager
import com.bikeride.core.common.AppError
import com.bikeride.core.common.AppResult
import com.bikeride.core.model.GeoPoint
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.tasks.await

object AndroidLocationContextHolder {
    lateinit var appContext: Context
}

private class AndroidLocationProvider : LocationProvider {
    override suspend fun getCurrentLocation(): AppResult<GeoPoint> =
        when (val fix = getLiveGpsFix()) {
            is AppResult.Success -> AppResult.Success(fix.data.toGeoPoint())
            is AppResult.Error -> fix
        }

    override suspend fun getLiveGpsFix(): AppResult<LiveGpsFix> {
        val context = AndroidLocationContextHolder.appContext
        val locationManager = context.getSystemService(LocationManager::class.java)
        if (locationManager?.isLocationEnabled == false) {
            return AppResult.Error(
                AppError.Validation("Device location is turned off. Enable Location in settings or search an area.")
            )
        }
        return fetchFusedFix(context)
    }

    @SuppressLint("MissingPermission")
    private suspend fun fetchFusedFix(context: Context): AppResult<LiveGpsFix> = try {
        val client = LocationServices.getFusedLocationProviderClient(context)
        val fresh = client.getCurrentLocation(
            Priority.PRIORITY_HIGH_ACCURACY,
            CancellationTokenSource().token,
        ).await()
        val loc = fresh ?: client.lastLocation.await()
        if (loc != null) {
            AppResult.Success(
                LiveGpsFix(
                    lat = loc.latitude,
                    lng = loc.longitude,
                    headingDegrees = if (loc.hasBearing()) loc.bearing.toDouble() else null,
                    speedMps = if (loc.hasSpeed()) loc.speed.toDouble() else null,
                )
            )
        } else {
            AppResult.Error(AppError.Validation("Location unavailable. Search an area manually."))
        }
    } catch (se: SecurityException) {
        AppResult.Error(AppError.Validation("Location permission is not granted."))
    } catch (t: Throwable) {
        AppResult.Error(AppError.Unknown(t.message ?: "Unable to fetch GPS location."))
    }
}

actual fun createPlatformLocationProvider(): LocationProvider = AndroidLocationProvider()
