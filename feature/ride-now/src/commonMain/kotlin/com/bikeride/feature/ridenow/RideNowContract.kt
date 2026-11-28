package com.bikeride.feature.ridenow

import androidx.compose.runtime.Immutable
import com.bikeride.core.model.GeoPoint
import com.bikeride.core.model.MapLayer
import com.bikeride.core.model.PlaceLocation
import com.bikeride.core.model.PlacePrediction
import com.bikeride.core.model.RoutePreview

/** "Ride now": Google Maps–style search → route preview → Start (live immediately, others join by QR). */
@Immutable
data class RideNowUiState(
    val myLocation: GeoPoint? = null,
    val isLocating: Boolean = true,
    val query: String = "",
    val predictions: List<PlacePrediction> = emptyList(),
    /** placeId → "12 km away", so far-away matches with similar names are obvious. */
    val predictionDistances: Map<String, String> = emptyMap(),
    val isSearching: Boolean = false,
    val destination: PlaceLocation? = null,
    val route: RoutePreview? = null,
    val isLoadingRoute: Boolean = false,
    val isStarting: Boolean = false,
    val errorMessage: String? = null,
    /** "My location" button: camera jumps here; the token re-triggers even for the same spot. */
    val cameraFocus: GeoPoint? = null,
    val cameraFocusToken: Int = 0,
) {
    val canStart: Boolean get() = myLocation != null && route != null && !isStarting && !isLoadingRoute
}

sealed interface RideNowIntent {
    data class LocationPermissionResult(val granted: Boolean) : RideNowIntent
    data class QueryChanged(val query: String) : RideNowIntent
    data class SelectPrediction(val prediction: PlacePrediction) : RideNowIntent
    /** Tap on the map drops the destination pin there (like Google Maps). */
    data class MapTapped(val point: GeoPoint) : RideNowIntent
    data object ClearDestination : RideNowIntent
    data object StartRide : RideNowIntent
    data object DismissError : RideNowIntent
    data object LocateMe : RideNowIntent
    data class SelectMapLayer(val layer: MapLayer) : RideNowIntent
}

sealed interface RideNowEffect {
    data class OpenLiveRide(val rideId: String) : RideNowEffect
    data object RequireKycVerification : RideNowEffect
}
