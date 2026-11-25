package com.bikeride.core.location

import androidx.compose.runtime.Composable

/**
 * Returns a platform-native launcher lambda that checks/requests location permission
 * and invokes [onResult] with `true` when location access is granted.
 */
@Composable
expect fun rememberLocationPermissionRequester(
    onResult: (granted: Boolean) -> Unit,
): () -> Unit
