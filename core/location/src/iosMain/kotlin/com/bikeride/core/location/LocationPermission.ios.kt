package com.bikeride.core.location

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import platform.CoreLocation.CLLocationManager
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedAlways
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedWhenInUse
import platform.CoreLocation.kCLAuthorizationStatusNotDetermined

@Composable
actual fun rememberLocationPermissionRequester(
    onResult: (granted: Boolean) -> Unit,
): () -> Unit {
    val manager = remember { CLLocationManager() }
    return remember(manager, onResult) {
        {
            val status = manager.authorizationStatus
            when (status) {
                kCLAuthorizationStatusAuthorizedWhenInUse,
                kCLAuthorizationStatusAuthorizedAlways -> onResult(true)
                kCLAuthorizationStatusNotDetermined -> {
                    manager.requestWhenInUseAuthorization()
                    onResult(true)
                }
                else -> onResult(false)
            }
        }
    }
}
