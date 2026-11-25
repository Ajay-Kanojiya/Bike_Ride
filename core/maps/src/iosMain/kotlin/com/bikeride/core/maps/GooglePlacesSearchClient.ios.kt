package com.bikeride.core.maps

import com.bikeride.core.common.AppError
import com.bikeride.core.common.AppResult
import com.bikeride.core.model.GeoPoint
import com.bikeride.core.model.PlaceLocation
import com.bikeride.core.model.PlacePrediction
import com.bikeride.core.network.BikeRideApi
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Registered from Swift (`iOSApp.swift`) using the official GooglePlaces iOS SDK (`GMSPlacesClient`).
 */
interface IosGooglePlacesBridge {
    fun autocomplete(
        query: String,
        biasLat: Double?,
        biasLng: Double?,
        onResult: (List<PlacePrediction>?, String?) -> Unit,
    )

    fun fetchPlaceDetails(
        placeId: String,
        onResult: (PlaceLocation?, String?) -> Unit,
    )
}

object IosGooglePlacesRegistry {
    var bridge: IosGooglePlacesBridge? = null
}

private class IosGooglePlacesSearchClient(
    private val fallbackApi: BikeRideApi,
) : PlacesSearchClient {

    override suspend fun autocomplete(
        query: String,
        biasCenter: GeoPoint?,
        userState: String?,
        userCountry: String?,
    ): AppResult<List<PlacePrediction>> {
        val bridge = IosGooglePlacesRegistry.bridge
            ?: return fallbackApi.autocompletePlaces(
                query = query,
                sessionToken = null,
                lat = biasCenter?.lat,
                lng = biasCenter?.lng,
                userState = userState,
                userCountry = userCountry,
            )

        return suspendCancellableCoroutine { cont ->
            bridge.autocomplete(query, biasCenter?.lat, biasCenter?.lng) { list, err ->
                if (list != null) {
                    cont.resumeWith(Result.success(AppResult.Success(list)))
                } else {
                    cont.resumeWith(Result.success(AppResult.Error(AppError.Network(err ?: "Places error"))))
                }
            }
        }
    }

    override suspend fun fetchPlaceDetails(placeId: String): AppResult<PlaceLocation> {
        val bridge = IosGooglePlacesRegistry.bridge
            ?: return fallbackApi.getPlaceDetails(placeId, sessionToken = null)

        return suspendCancellableCoroutine { cont ->
            bridge.fetchPlaceDetails(placeId) { loc, err ->
                if (loc != null) {
                    cont.resumeWith(Result.success(AppResult.Success(loc)))
                } else {
                    cont.resumeWith(Result.success(AppResult.Error(AppError.Network(err ?: "Place details error"))))
                }
            }
        }
    }
}

actual fun createPlatformPlacesSearchClient(fallbackApi: BikeRideApi): PlacesSearchClient =
    IosGooglePlacesSearchClient(fallbackApi)
