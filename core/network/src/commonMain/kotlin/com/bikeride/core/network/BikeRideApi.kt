package com.bikeride.core.network

import com.bikeride.core.auth.AuthService
import com.bikeride.core.common.AppError
import com.bikeride.core.common.AppResult
import com.bikeride.core.model.KycAccessStatus
import com.bikeride.core.model.MarkerIcon
import com.bikeride.core.model.PlaceLocation
import com.bikeride.core.model.PlacePrediction
import com.bikeride.core.model.RideDetail
import com.bikeride.core.model.RideNotification
import com.bikeride.core.model.RiderContact
import com.bikeride.core.model.LiveSession
import com.bikeride.core.model.RideSummary
import com.bikeride.core.model.RoutePreview
import com.bikeride.core.model.UserBike
import com.bikeride.core.model.UserProfile
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.ResponseException
import kotlinx.coroutines.CancellationException
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

interface BikeRideApi {
    suspend fun getMyProfile(): AppResult<UserProfile>
    suspend fun upsertProfile(request: UserProfileUpsertDto): AppResult<UserProfile>
    suspend fun addBike(bike: BikeDto): AppResult<UserBike>
    suspend fun deleteBike(bikeId: String): AppResult<Unit>
    suspend fun registerDeviceToken(token: String, platform: String): AppResult<Unit>
    suspend fun getNotifications(): AppResult<List<RideNotification>>

    suspend fun getKycStatus(): AppResult<KycAccessStatus>
    suspend fun submitKyc(documentType: String, documentReference: String): AppResult<KycAccessStatus>

    suspend fun autocompletePlaces(
        query: String,
        sessionToken: String?,
        lat: Double? = null,
        lng: Double? = null,
        userState: String? = null,
        userCountry: String? = null,
    ): AppResult<List<PlacePrediction>>

    suspend fun getPlaceDetails(placeId: String, sessionToken: String?): AppResult<PlaceLocation>
    suspend fun reverseGeocode(lat: Double, lng: Double): AppResult<PlaceLocation>

    suspend fun previewRoute(
        start: PlaceLocation,
        destination: PlaceLocation,
        boardingPoints: List<PlaceLocation>,
    ): AppResult<RoutePreview>

    suspend fun discoverNearbyRides(
        lat: Double,
        lng: Double,
        radiusKm: Int = 30,
        startDateIso: String? = null,
        endDateIso: String? = null,
    ): AppResult<List<RideSummary>>

    /** Public rides already in progress near the point (the "Live" tab). */
    suspend fun discoverLiveRides(lat: Double, lng: Double, radiusKm: Int = 30): AppResult<List<RideSummary>>

    /** Branded verification email for the signed-in, not-yet-verified account (503 = use Firebase's default). */
    suspend fun requestVerificationEmail(): AppResult<Unit>

    /** Branded password-reset email; same answer whether or not the account exists. */
    suspend fun requestPasswordReset(email: String): AppResult<Unit>

    suspend fun getRideDetail(rideId: String): AppResult<RideDetail>
    suspend fun createRide(request: CreateRideRequestDto): AppResult<RideDetail>

    /** Starts an on-the-spot trip from [start] to [destination]; the ride is live immediately. */
    suspend fun startRideNow(start: PlaceLocation, destination: PlaceLocation): AppResult<RideDetail>
    suspend fun joinOrRequestRide(rideId: String, boardingPointId: String? = null): AppResult<RideDetail>
    suspend fun joinRideByInvite(inviteCode: String, boardingPointId: String? = null): AppResult<RideDetail>
    suspend fun startRide(rideId: String): AppResult<RideDetail>
    suspend fun completeRide(rideId: String): AppResult<RideDetail>
    /** Approved members only: syncs live-map access and returns the Realtime Database paths. */
    suspend fun openLiveSession(rideId: String): AppResult<LiveSession>
    suspend fun updateMapPreferences(markerIcon: MarkerIcon, markerColorHex: String): AppResult<UserProfile>
    suspend fun approveJoinRequest(rideId: String, riderUserId: String): AppResult<RideDetail>
    suspend fun declineJoinRequest(rideId: String, riderUserId: String): AppResult<RideDetail>
    suspend fun cancelParticipation(rideId: String): AppResult<RideDetail>
    suspend fun toggleFavorite(rideId: String): AppResult<Boolean>
    suspend fun getFavoriteRides(): AppResult<List<RideSummary>>
    suspend fun getMyActiveRides(): AppResult<List<RideSummary>>
    /** Host-only: cancels (soft-deletes) a ride that hasn't started; riders are alerted. */
    suspend fun deleteRide(rideId: String): AppResult<Unit>

    // Rider invitations
    suspend fun getRecentRiders(): AppResult<List<RiderContact>>
    suspend fun searchRidersByPhone(phone: String): AppResult<List<RiderContact>>
    suspend fun inviteRiders(rideId: String, userIds: List<String>): AppResult<RideDetail>
    suspend fun getMyInvitations(): AppResult<List<RideSummary>>
    suspend fun respondToInvitation(rideId: String, accept: Boolean): AppResult<RideDetail>
}

class KtorBikeRideApi(
    private val baseUrl: String,
    private val authService: AuthService,
) : BikeRideApi {

    private val jsonConfig = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    private val client = HttpClient {
        expectSuccess = true
        install(ContentNegotiation) {
            json(jsonConfig)
        }
        defaultRequest {
            url(baseUrl.trimEnd('/') + "/api/v1/")
            contentType(ContentType.Application.Json)
        }
    }

    private suspend inline fun <T> safeCall(crossinline block: suspend (String?) -> T): AppResult<T> {
        return try {
            val token = authService.getIdToken(forceRefresh = false)
            AppResult.Success(block(token))
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: ResponseException) {
            // 4xx and 5xx: prefer the server's human `detail`, never show raw JSON.
            val bodyText = runCatching { ex.response.bodyAsText() }.getOrDefault("")
            AppResult.Error(ApiErrorMapper.fromHttp(ex.response.status.value, bodyText))
        } catch (t: Throwable) {
            AppResult.Error(ApiErrorMapper.fromThrowable(t))
        }
    }

    private fun io.ktor.client.request.HttpRequestBuilder.attachAuth(token: String?) {
        if (!token.isNullOrBlank()) {
            header(HttpHeaders.Authorization, "Bearer $token")
        }
    }

    override suspend fun getMyProfile(): AppResult<UserProfile> = safeCall { token ->
        client.get("users/me") { attachAuth(token) }.body<UserProfileDto>().toDomain()
    }

    override suspend fun upsertProfile(request: UserProfileUpsertDto): AppResult<UserProfile> = safeCall { token ->
        client.put("users/me/profile") {
            attachAuth(token)
            setBody(request)
        }.body<UserProfileDto>().toDomain()
    }

    override suspend fun addBike(bike: BikeDto): AppResult<UserBike> = safeCall { token ->
        client.post("users/me/bikes") {
            attachAuth(token)
            setBody(bike)
        }.body<BikeDto>().toDomain()
    }

    override suspend fun deleteBike(bikeId: String): AppResult<Unit> = safeCall { token ->
        client.delete("users/me/bikes/$bikeId") { attachAuth(token) }
        Unit
    }

    override suspend fun registerDeviceToken(token: String, platform: String): AppResult<Unit> = safeCall { idToken ->
        client.post("users/me/device-token") {
            attachAuth(idToken)
            setBody(DeviceTokenDto(fcmToken = token, platform = platform))
        }
        Unit
    }

    override suspend fun getNotifications(): AppResult<List<RideNotification>> = safeCall { token ->
        client.get("users/me/notifications") { attachAuth(token) }
            .body<List<NotificationDto>>()
            .map { it.toDomain() }
    }

    override suspend fun getKycStatus(): AppResult<KycAccessStatus> = safeCall { token ->
        client.get("kyc/status") { attachAuth(token) }.body<KycStatusDto>().toDomain()
    }

    override suspend fun submitKyc(documentType: String, documentReference: String): AppResult<KycAccessStatus> =
        safeCall { token ->
            client.post("kyc/submit") {
                attachAuth(token)
                setBody(KycSubmissionDto(documentType, documentReference))
            }.body<KycStatusDto>().toDomain()
        }

    override suspend fun autocompletePlaces(
        query: String,
        sessionToken: String?,
        lat: Double?,
        lng: Double?,
        userState: String?,
        userCountry: String?,
    ): AppResult<List<PlacePrediction>> = safeCall { token ->
        client.get("maps/autocomplete") {
            attachAuth(token)
            parameter("query", query)
            sessionToken?.let { parameter("session_token", it) }
            lat?.let { parameter("lat", it) }
            lng?.let { parameter("lng", it) }
            userState?.let { parameter("user_state", it) }
            userCountry?.let { parameter("user_country", it) }
        }.body<PlacesAutocompleteResponseDto>().predictions.map { it.toDomain() }
    }

    override suspend fun getPlaceDetails(placeId: String, sessionToken: String?): AppResult<PlaceLocation> =
        safeCall { token ->
            client.get("maps/place/$placeId") {
                attachAuth(token)
                sessionToken?.let { parameter("session_token", it) }
            }.body<PlaceInputDto>().toDomain()
        }

    override suspend fun reverseGeocode(lat: Double, lng: Double): AppResult<PlaceLocation> =
        safeCall { token ->
            client.get("maps/reverse") {
                attachAuth(token)
                parameter("lat", lat)
                parameter("lng", lng)
            }.body<PlaceInputDto>().toDomain()
        }

    override suspend fun previewRoute(
        start: PlaceLocation,
        destination: PlaceLocation,
        boardingPoints: List<PlaceLocation>,
    ): AppResult<RoutePreview> = safeCall { token ->
        client.post("maps/route-preview") {
            attachAuth(token)
            setBody(
                RoutePreviewRequestDto(
                    start = start.toDto(),
                    destination = destination.toDto(),
                    boardingPoints = boardingPoints.map { it.toDto() },
                )
            )
        }.body<RoutePreviewResponseDto>().toDomain()
    }

    override suspend fun discoverNearbyRides(
        lat: Double,
        lng: Double,
        radiusKm: Int,
        startDateIso: String?,
        endDateIso: String?,
    ): AppResult<List<RideSummary>> = safeCall { token ->
        client.get("rides/nearby") {
            attachAuth(token)
            parameter("lat", lat)
            parameter("lng", lng)
            parameter("radius_km", radiusKm)
            startDateIso?.let { parameter("start_date", it) }
            endDateIso?.let { parameter("end_date", it) }
        }.body<List<RideSummaryDto>>().map { it.toSummaryDomain() }
    }

    override suspend fun discoverLiveRides(lat: Double, lng: Double, radiusKm: Int): AppResult<List<RideSummary>> =
        safeCall { token ->
            client.get("rides/live-nearby") {
                attachAuth(token)
                parameter("lat", lat)
                parameter("lng", lng)
                parameter("radius_km", radiusKm)
            }.body<List<RideSummaryDto>>().map { it.toSummaryDomain() }
        }

    override suspend fun requestVerificationEmail(): AppResult<Unit> = safeCall { token ->
        client.post("auth/verification-email") { attachAuth(token) }
        Unit
    }

    override suspend fun requestPasswordReset(email: String): AppResult<Unit> = safeCall { _ ->
        client.post("auth/password-reset") { setBody(PasswordResetRequestDto(email.trim())) }
        Unit
    }

    override suspend fun getRideDetail(rideId: String): AppResult<RideDetail> = safeCall { token ->
        client.get("rides/$rideId") { attachAuth(token) }.body<RideSummaryDto>().toDetailDomain()
    }

    override suspend fun startRideNow(start: PlaceLocation, destination: PlaceLocation): AppResult<RideDetail> =
        safeCall { token ->
            client.post("rides/now") {
                attachAuth(token)
                setBody(RideNowRequestDto(start = start.toDto(), destination = destination.toDto()))
            }.body<RideSummaryDto>().toDetailDomain()
        }

    override suspend fun createRide(request: CreateRideRequestDto): AppResult<RideDetail> = safeCall { token ->
        client.post("rides") {
            attachAuth(token)
            setBody(request)
        }.body<RideSummaryDto>().toDetailDomain()
    }

    override suspend fun joinOrRequestRide(rideId: String, boardingPointId: String?): AppResult<RideDetail> =
        safeCall { token ->
            client.post("rides/$rideId/join") {
                attachAuth(token)
                setBody(JoinRideRequestDto(boardingPointId = boardingPointId))
            }.body<RideSummaryDto>().toDetailDomain()
        }

    override suspend fun joinRideByInvite(
        inviteCode: String,
        boardingPointId: String?,
    ): AppResult<RideDetail> = safeCall { token ->
        client.post("rides/join-by-invite") {
            attachAuth(token)
            setBody(JoinByInviteRequestDto(inviteCode = inviteCode, boardingPointId = boardingPointId))
        }.body<RideSummaryDto>().toDetailDomain()
    }

    override suspend fun startRide(rideId: String): AppResult<RideDetail> = safeCall { token ->
        client.post("rides/$rideId/start") { attachAuth(token) }
            .body<RideSummaryDto>()
            .toDetailDomain()
    }

    override suspend fun completeRide(rideId: String): AppResult<RideDetail> = safeCall { token ->
        client.post("rides/$rideId/complete") { attachAuth(token) }
            .body<RideSummaryDto>()
            .toDetailDomain()
    }

    override suspend fun openLiveSession(rideId: String): AppResult<LiveSession> = safeCall { token ->
        client.post("rides/$rideId/live-session") { attachAuth(token) }.body<LiveSessionDto>().toDomain()
    }

    override suspend fun updateMapPreferences(markerIcon: MarkerIcon, markerColorHex: String): AppResult<UserProfile> =
        safeCall { token ->
            client.put("users/me/map-preferences") {
                attachAuth(token)
                setBody(MapPreferencesDto(markerIcon = markerIcon, markerColor = markerColorHex))
            }.body<UserProfileDto>().toDomain()
        }

    override suspend fun approveJoinRequest(rideId: String, riderUserId: String): AppResult<RideDetail> =
        safeCall { token ->
            client.post("rides/$rideId/requests/$riderUserId/approve") { attachAuth(token) }
                .body<RideSummaryDto>()
                .toDetailDomain()
        }

    override suspend fun declineJoinRequest(rideId: String, riderUserId: String): AppResult<RideDetail> =
        safeCall { token ->
            client.post("rides/$rideId/requests/$riderUserId/decline") { attachAuth(token) }
                .body<RideSummaryDto>()
                .toDetailDomain()
        }

    override suspend fun cancelParticipation(rideId: String): AppResult<RideDetail> = safeCall { token ->
        client.post("rides/$rideId/cancel") { attachAuth(token) }
            .body<RideSummaryDto>()
            .toDetailDomain()
    }

    override suspend fun toggleFavorite(rideId: String): AppResult<Boolean> = safeCall { token ->
        client.post("rides/$rideId/favorite") { attachAuth(token) }
            .body<FavoriteToggleDto>()
            .isFavorited
    }

    override suspend fun getFavoriteRides(): AppResult<List<RideSummary>> = safeCall { token ->
        client.get("rides/favorites") { attachAuth(token) }
            .body<List<RideSummaryDto>>()
            .map { it.toSummaryDomain() }
    }

    override suspend fun getRecentRiders(): AppResult<List<RiderContact>> = safeCall { token ->
        client.get("users/me/recent-riders") { attachAuth(token) }.body<List<RiderContactDto>>().map { it.toDomain() }
    }

    override suspend fun searchRidersByPhone(phone: String): AppResult<List<RiderContact>> = safeCall { token ->
        client.get("users/search") {
            attachAuth(token)
            parameter("phone", phone)
        }.body<List<RiderContactDto>>().map { it.toDomain() }
    }

    override suspend fun inviteRiders(rideId: String, userIds: List<String>): AppResult<RideDetail> = safeCall { token ->
        client.post("rides/$rideId/invites") {
            attachAuth(token)
            setBody(InviteRidersDto(userIds))
        }.body<RideSummaryDto>().toDetailDomain()
    }

    override suspend fun getMyInvitations(): AppResult<List<RideSummary>> = safeCall { token ->
        client.get("rides/invitations") { attachAuth(token) }.body<List<RideSummaryDto>>().map { it.toSummaryDomain() }
    }

    override suspend fun respondToInvitation(rideId: String, accept: Boolean): AppResult<RideDetail> = safeCall { token ->
        val action = if (accept) "accept" else "decline"
        client.post("rides/$rideId/invitation/$action") { attachAuth(token) }.body<RideSummaryDto>().toDetailDomain()
    }

    override suspend fun deleteRide(rideId: String): AppResult<Unit> = safeCall { token ->
        client.delete("rides/$rideId") { attachAuth(token) }
        Unit
    }

    override suspend fun getMyActiveRides(): AppResult<List<RideSummary>> = safeCall { token ->
        client.get("rides/active") { attachAuth(token) }
            .body<List<RideSummaryDto>>()
            .map { it.toSummaryDomain() }
    }
}
