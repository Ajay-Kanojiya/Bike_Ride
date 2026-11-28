package com.bikeride.core.maps

import com.bikeride.core.common.AppResult
import com.bikeride.core.model.GeoPoint
import com.bikeride.core.model.PlaceLocation
import com.bikeride.core.model.PlacePrediction
import com.bikeride.core.network.BikeRideApi

/**
 * Place search used by every search box. Implementations call our backend's `/maps` proxy, which
 * uses Google Places (location-biased) so the Google API key never ships inside the app.
 */
interface PlacesSearchClient {
    suspend fun autocomplete(
        query: String,
        biasCenter: GeoPoint? = null,
        userState: String? = null,
        userCountry: String? = null,
    ): AppResult<List<PlacePrediction>>

    suspend fun fetchPlaceDetails(placeId: String): AppResult<PlaceLocation>
}

expect fun createPlatformPlacesSearchClient(fallbackApi: BikeRideApi): PlacesSearchClient
