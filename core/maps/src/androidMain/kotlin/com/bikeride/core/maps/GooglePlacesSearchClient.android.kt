package com.bikeride.core.maps

import android.content.Context
import com.bikeride.core.common.AppResult
import com.bikeride.core.model.GeoPoint
import com.bikeride.core.model.PlaceLocation
import com.bikeride.core.model.PlacePrediction
import com.bikeride.core.network.BikeRideApi

object AndroidMapsContextHolder {
    lateinit var appContext: Context
}

/**
 * Place search through our backend, which calls Google Places (keeps the API key off the phone,
 * adds caching) and falls back to OpenStreetMap search if Google is unavailable.
 */
private class BackendPlacesSearchClient(
    private val backendApi: BikeRideApi,
) : PlacesSearchClient {

    override suspend fun autocomplete(
        query: String,
        biasCenter: GeoPoint?,
        userState: String?,
        userCountry: String?,
    ): AppResult<List<PlacePrediction>> {
        val normalized = query.trim()
        if (normalized.length < 2) return AppResult.Success(emptyList())
        return backendApi.autocompletePlaces(
            query = normalized,
            sessionToken = null,
            lat = biasCenter?.lat,
            lng = biasCenter?.lng,
            userState = userState,
            userCountry = userCountry,
        )
    }

    override suspend fun fetchPlaceDetails(placeId: String): AppResult<PlaceLocation> =
        backendApi.getPlaceDetails(placeId, sessionToken = null)
}

actual fun createPlatformPlacesSearchClient(fallbackApi: BikeRideApi): PlacesSearchClient =
    BackendPlacesSearchClient(fallbackApi)
