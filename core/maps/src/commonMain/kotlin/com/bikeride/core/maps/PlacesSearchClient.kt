package com.bikeride.core.maps

import com.bikeride.core.common.AppResult
import com.bikeride.core.model.GeoPoint
import com.bikeride.core.model.PlaceLocation
import com.bikeride.core.model.PlacePrediction
import com.bikeride.core.network.BikeRideApi

/**
 * Multiplatform Places Search client backed directly by the native Google Places SDK
 * on Android (`com.google.android.libraries.places:places`) and iOS (`GMSPlacesClient` bridge).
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
