package com.bikeride.feature.ridenow

import androidx.lifecycle.viewModelScope
import com.bikeride.core.common.AppError
import com.bikeride.core.common.AppResult
import com.bikeride.core.common.MviViewModel
import com.bikeride.core.datastore.AppPreferencesRepository
import com.bikeride.core.location.LocationProvider
import com.bikeride.core.maps.PlacesSearchClient
import com.bikeride.core.maps.RouteGeometry
import com.bikeride.core.model.GeoPoint
import com.bikeride.core.model.PlaceLocation
import com.bikeride.core.model.PlacePrediction
import com.bikeride.core.network.BikeRideApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class RideNowViewModel(
    private val api: BikeRideApi,
    private val placesClient: PlacesSearchClient,
    private val locationProvider: LocationProvider,
    private val preferences: AppPreferencesRepository,
) : MviViewModel<RideNowUiState, RideNowIntent, RideNowEffect>(RideNowUiState()) {

    private var searchJob: Job? = null
    private var routeJob: Job? = null
    /** My position as a route start; the address is filled in by reverse geocoding when available. */
    private var startPlace: PlaceLocation? = null

    override fun onIntent(intent: RideNowIntent) {
        when (intent) {
            is RideNowIntent.LocationPermissionResult -> if (intent.granted) {
                locate()
            } else {
                updateState { it.copy(isLocating = false, errorMessage = "Allow location access to start a ride from here.") }
            }
            is RideNowIntent.QueryChanged -> onQueryChanged(intent.query)
            is RideNowIntent.SelectPrediction -> selectPrediction(intent.prediction)
            is RideNowIntent.MapTapped -> dropPin(intent.point)
            RideNowIntent.ClearDestination -> {
                routeJob?.cancel()
                updateState { it.copy(destination = null, route = null, query = "", predictions = emptyList()) }
            }
            RideNowIntent.StartRide -> startRide()
            RideNowIntent.DismissError -> updateState { it.copy(errorMessage = null) }
            RideNowIntent.LocateMe -> locate(focusCamera = true)
            is RideNowIntent.SelectMapLayer -> viewModelScope.launch { preferences.setMapLayer(intent.layer) }
        }
    }

    private fun locate(focusCamera: Boolean = false) {
        viewModelScope.launch {
            updateState { it.copy(isLocating = true) }
            when (val loc = locationProvider.getCurrentLocation()) {
                is AppResult.Success -> {
                    val here = loc.data
                    startPlace = PlaceLocation(CURRENT_LOCATION_ID, "Current location", here.lat, here.lng)
                    updateState {
                        it.copy(
                            myLocation = here,
                            isLocating = false,
                            cameraFocus = if (focusCamera) here else it.cameraFocus,
                            cameraFocusToken = if (focusCamera) it.cameraFocusToken + 1 else it.cameraFocusToken,
                        )
                    }
                    (api.reverseGeocode(here.lat, here.lng) as? AppResult.Success)?.data?.let { place ->
                        startPlace = place.copy(placeId = CURRENT_LOCATION_ID, lat = here.lat, lng = here.lng)
                    }
                    currentState.destination?.let(::loadRoute)
                    // A search typed before GPS answered wasn't location-biased; refresh it.
                    if (currentState.destination == null && currentState.predictions.isNotEmpty()) {
                        onQueryChanged(currentState.query)
                    }
                }
                is AppResult.Error -> updateState { it.copy(isLocating = false, errorMessage = loc.error.message) }
            }
        }
    }

    private fun onQueryChanged(query: String) {
        updateState { it.copy(query = query) }
        searchJob?.cancel()
        if (query.trim().length < MIN_QUERY_LENGTH) {
            updateState { it.copy(predictions = emptyList(), isSearching = false) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            updateState { it.copy(isSearching = true) }
            val res = placesClient.autocomplete(query.trim(), biasCenter = currentState.myLocation)
            // OSM search can return the same place twice; list keys must be unique.
            val predictions = (res as? AppResult.Success)?.data.orEmpty().distinctBy { it.placeId }
            val here = currentState.myLocation
            val distances = if (here == null) {
                emptyMap()
            } else {
                predictions.mapNotNull { p ->
                    val lat = p.lat ?: return@mapNotNull null
                    val lng = p.lng ?: return@mapNotNull null
                    p.placeId to distanceAwayText(RouteGeometry.distanceMeters(here, GeoPoint(lat, lng)))
                }.toMap()
            }
            updateState {
                it.copy(
                    isSearching = false,
                    predictions = predictions,
                    predictionDistances = distances,
                    errorMessage = (res as? AppResult.Error)?.error?.message,
                )
            }
        }
    }

    private fun selectPrediction(prediction: PlacePrediction) {
        searchJob?.cancel()
        viewModelScope.launch {
            val lat = prediction.lat
            val lng = prediction.lng
            val place = if (lat != null && lng != null) {
                PlaceLocation(prediction.placeId, prediction.fullAddress, lat, lng, prediction.stateCode)
            } else {
                when (val details = placesClient.fetchPlaceDetails(prediction.placeId)) {
                    is AppResult.Success -> details.data
                    is AppResult.Error -> {
                        updateState { it.copy(errorMessage = details.error.message) }
                        return@launch
                    }
                }
            }
            setDestination(place)
        }
    }

    private fun dropPin(point: GeoPoint) {
        if (currentState.isStarting) return
        viewModelScope.launch {
            val place = (api.reverseGeocode(point.lat, point.lng) as? AppResult.Success)?.data
                ?.copy(lat = point.lat, lng = point.lng)
                ?: PlaceLocation("pin-${point.lat}-${point.lng}", "Dropped pin", point.lat, point.lng)
            setDestination(place)
        }
    }

    private fun setDestination(place: PlaceLocation) {
        updateState {
            it.copy(
                destination = place,
                query = place.address.substringBefore(","),
                predictions = emptyList(),
                route = null,
                cameraFocus = null,
            )
        }
        loadRoute(place)
    }

    private fun loadRoute(destination: PlaceLocation) {
        val start = startPlace ?: return
        routeJob?.cancel()
        routeJob = viewModelScope.launch {
            updateState { it.copy(isLoadingRoute = true, errorMessage = null) }
            when (val res = api.previewRoute(start, destination, emptyList())) {
                is AppResult.Success -> updateState { it.copy(route = res.data, isLoadingRoute = false) }
                is AppResult.Error -> updateState { it.copy(isLoadingRoute = false, errorMessage = res.error.message) }
            }
        }
    }

    private fun startRide() {
        val start = startPlace ?: return
        val destination = currentState.destination ?: return
        if (!currentState.canStart) return
        viewModelScope.launch {
            updateState { it.copy(isStarting = true, errorMessage = null) }
            when (val res = api.startRideNow(start, destination)) {
                is AppResult.Success -> {
                    updateState { RideNowUiState(myLocation = it.myLocation, isLocating = false) }
                    sendEffect(RideNowEffect.OpenLiveRide(res.data.summary.id))
                }
                is AppResult.Error -> {
                    updateState { it.copy(isStarting = false, errorMessage = res.error.message) }
                    if (res.error is AppError.KycRequired) sendEffect(RideNowEffect.RequireKycVerification)
                }
            }
        }
    }

    private fun distanceAwayText(meters: Double): String {
        val km = meters / 1000.0
        return when {
            km < 1.0 -> "${meters.toInt()} m away"
            km < 100.0 -> "${(km * 10).toInt() / 10.0} km away"
            else -> "${km.toInt().toString().reversed().chunked(3).joinToString(",").reversed()} km away"
        }
    }

    private companion object {
        const val CURRENT_LOCATION_ID = "current-location"
        const val MIN_QUERY_LENGTH = 2
        const val SEARCH_DEBOUNCE_MS = 300L
    }
}
