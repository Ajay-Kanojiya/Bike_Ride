package com.bikeride.core.maps

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import com.bikeride.core.common.AppError
import com.bikeride.core.common.AppResult
import com.bikeride.core.model.GeoPoint
import com.bikeride.core.model.PlaceLocation
import com.bikeride.core.model.PlacePrediction
import com.bikeride.core.network.BikeRideApi
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.maps.model.LatLng
import com.google.android.libraries.places.api.Places
import com.google.android.libraries.places.api.model.AutocompleteSessionToken
import com.google.android.libraries.places.api.model.Place
import com.google.android.libraries.places.api.model.RectangularBounds
import com.google.android.libraries.places.api.net.FetchPlaceRequest
import com.google.android.libraries.places.api.net.FindAutocompletePredictionsRequest
import com.google.android.libraries.places.api.net.PlacesClient
import kotlinx.coroutines.tasks.await

object AndroidMapsContextHolder {
    lateinit var appContext: Context
}

private class AndroidGooglePlacesSearchClient(
    private val fallbackApi: BikeRideApi,
) : PlacesSearchClient {

    private var sessionToken: AutocompleteSessionToken = AutocompleteSessionToken.newInstance()
    private var useClassicPlacesApi: Boolean = false

    private fun readApiKey(ctx: Context): String = runCatching {
        val appInfo = ctx.packageManager.getApplicationInfo(
            ctx.packageName,
            PackageManager.GET_META_DATA,
        )
        appInfo.metaData?.getString("com.google.android.geo.API_KEY").orEmpty()
    }.getOrDefault("")

    @Suppress("DEPRECATION")
    private fun placesClientOrNull(forceClassic: Boolean = useClassicPlacesApi): PlacesClient? = runCatching {
        val ctx = AndroidMapsContextHolder.appContext
        val apiKey = readApiKey(ctx)
        if (apiKey.isBlank()) return null

        if (forceClassic) {
            if (!useClassicPlacesApi || !Places.isInitialized()) {
                if (Places.isInitialized()) Places.deinitialize()
                Places.initialize(ctx, apiKey)
                useClassicPlacesApi = true
            }
        } else if (!Places.isInitialized()) {
            Places.initializeWithNewPlacesApiEnabled(ctx, apiKey)
        }
        Places.createClient(ctx)
    }.getOrNull()

    private fun isPermissionDeniedError(t: Throwable): Boolean {
        val apiEx = t as? ApiException
        return apiEx?.statusCode == 9011 || (t.message?.contains("9011") == true)
    }

    override suspend fun autocomplete(
        query: String,
        biasCenter: GeoPoint?,
        userState: String?,
        userCountry: String?,
    ): AppResult<List<PlacePrediction>> {
        val normalized = query.trim()
        if (normalized.length < 2) return AppResult.Success(emptyList())

        val primaryAttempt = runSdkAutocomplete(
            client = placesClientOrNull(forceClassic = useClassicPlacesApi),
            normalized = normalized,
            biasCenter = biasCenter,
            userState = userState,
            userCountry = userCountry,
        )
        if (primaryAttempt is AppResult.Success) return primaryAttempt

        val err = (primaryAttempt as? AppResult.Error)?.error
        if (!useClassicPlacesApi && err?.message?.contains("9011") == true) {
            Log.w("BikeRidePlaces", "Places API (New) returned 9011; retrying with Classic Places SDK.")
            val classicAttempt = runSdkAutocomplete(
                client = placesClientOrNull(forceClassic = true),
                normalized = normalized,
                biasCenter = biasCenter,
                userState = userState,
                userCountry = userCountry,
            )
            if (classicAttempt is AppResult.Success) return classicAttempt
        }

        Log.w("BikeRidePlaces", "Google Places SDK unavailable (${err?.message}); falling back to backend proxy.")
        return fallbackApi.autocompletePlaces(
            query = normalized,
            sessionToken = null,
            lat = biasCenter?.lat,
            lng = biasCenter?.lng,
            userState = userState,
            userCountry = userCountry,
        )
    }

    private suspend fun runSdkAutocomplete(
        client: PlacesClient?,
        normalized: String,
        biasCenter: GeoPoint?,
        userState: String?,
        userCountry: String?,
    ): AppResult<List<PlacePrediction>> {
        if (client == null) return AppResult.Error(AppError.Validation("MAPS_API_KEY not configured."))
        return try {
            val builder = FindAutocompletePredictionsRequest.builder()
                .setQuery(normalized)
                .setSessionToken(sessionToken)

            if (biasCenter != null) {
                val delta = 0.45
                val bounds = RectangularBounds.newInstance(
                    LatLng(
                        (biasCenter.lat - delta).coerceAtLeast(-89.0),
                        (biasCenter.lng - delta).coerceAtLeast(-179.0),
                    ),
                    LatLng(
                        (biasCenter.lat + delta).coerceAtMost(89.0),
                        (biasCenter.lng + delta).coerceAtMost(179.0),
                    ),
                )
                builder.setLocationBias(bounds)
            }

            val response = client.findAutocompletePredictions(builder.build()).await()
            val raw = response.autocompletePredictions.map { pred ->
                PlacePrediction(
                    placeId = pred.placeId,
                    primaryText = pred.getPrimaryText(null).toString(),
                    secondaryText = pred.getSecondaryText(null).toString(),
                    fullAddress = pred.getFullText(null).toString(),
                )
            }

            val stateKey = userState?.trim()?.lowercase().orEmpty()
            val countryKey = userCountry?.trim()?.lowercase().orEmpty()
            val ranked = if (stateKey.isNotEmpty() || countryKey.isNotEmpty()) {
                raw.sortedBy { item ->
                    val haystack = "${item.secondaryText} ${item.fullAddress}".lowercase()
                    when {
                        stateKey.isNotEmpty() && stateKey in haystack -> 0
                        countryKey.isNotEmpty() && countryKey in haystack -> 1
                        else -> 2
                    }
                }
            } else {
                raw
            }
            AppResult.Success(ranked)
        } catch (t: Throwable) {
            AppResult.Error(AppError.Network(t.message ?: "Google Places autocomplete failed."))
        }
    }

    override suspend fun fetchPlaceDetails(placeId: String): AppResult<PlaceLocation> {
        val primaryAttempt = runSdkFetchPlace(
            client = placesClientOrNull(forceClassic = useClassicPlacesApi),
            placeId = placeId,
            classic = useClassicPlacesApi,
        )
        if (primaryAttempt is AppResult.Success) return primaryAttempt

        val err = (primaryAttempt as? AppResult.Error)?.error
        if (!useClassicPlacesApi && err?.message?.contains("9011") == true) {
            Log.w("BikeRidePlaces", "FetchPlace (New) returned 9011; retrying with Classic Places SDK.")
            val classicAttempt = runSdkFetchPlace(
                client = placesClientOrNull(forceClassic = true),
                placeId = placeId,
                classic = true,
            )
            if (classicAttempt is AppResult.Success) return classicAttempt
        }

        Log.w("BikeRidePlaces", "Google FetchPlace unavailable (${err?.message}); falling back to backend proxy.")
        return fallbackApi.getPlaceDetails(placeId, sessionToken = null)
    }

    @Suppress("DEPRECATION")
    private suspend fun runSdkFetchPlace(
        client: PlacesClient?,
        placeId: String,
        classic: Boolean,
    ): AppResult<PlaceLocation> {
        if (client == null) return AppResult.Error(AppError.Validation("MAPS_API_KEY not configured."))
        return try {
            val fields = if (classic) {
                listOf(
                    Place.Field.ID,
                    Place.Field.ADDRESS,
                    Place.Field.NAME,
                    Place.Field.LAT_LNG,
                    Place.Field.ADDRESS_COMPONENTS,
                )
            } else {
                listOf(
                    Place.Field.ID,
                    Place.Field.FORMATTED_ADDRESS,
                    Place.Field.DISPLAY_NAME,
                    Place.Field.LOCATION,
                    Place.Field.ADDRESS_COMPONENTS,
                )
            }
            val request = FetchPlaceRequest.builder(placeId, fields)
                .setSessionToken(sessionToken)
                .build()

            val place = client.fetchPlace(request).await().place
            sessionToken = AutocompleteSessionToken.newInstance()

            val latLng = place.location ?: place.latLng
                ?: return AppResult.Error(AppError.Validation("Selected place has no coordinates."))

            var stateCode: String? = null
            var country: String? = null
            place.addressComponents?.asList()?.forEach { comp ->
                if ("administrative_area_level_1" in comp.types) {
                    stateCode = comp.name
                }
                if ("country" in comp.types) {
                    country = comp.name
                }
            }

            AppResult.Success(
                PlaceLocation(
                    placeId = place.id ?: placeId,
                    address = place.formattedAddress ?: place.address ?: place.displayName ?: place.name ?: placeId,
                    lat = latLng.latitude,
                    lng = latLng.longitude,
                    stateCode = stateCode,
                    country = country,
                )
            )
        } catch (t: Throwable) {
            if (isPermissionDeniedError(t)) {
                Log.w("BikeRidePlaces", "Google Places 9011 permission error: ${t.message}")
            }
            AppResult.Error(AppError.Network(t.message ?: "Failed to fetch Google Place details."))
        }
    }
}

actual fun createPlatformPlacesSearchClient(fallbackApi: BikeRideApi): PlacesSearchClient =
    AndroidGooglePlacesSearchClient(fallbackApi)
