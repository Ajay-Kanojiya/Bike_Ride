package com.bikeride.core.network

import com.bikeride.core.common.IsoTime
import com.bikeride.core.model.BoardingPoint
import com.bikeride.core.model.Gender
import com.bikeride.core.model.GenderBreakdown
import com.bikeride.core.model.GenderPreference
import com.bikeride.core.model.JoinMode
import com.bikeride.core.model.KycAccessStatus
import com.bikeride.core.model.KycStatus
import com.bikeride.core.model.MarkerIcon
import com.bikeride.core.model.NavigationStep
import com.bikeride.core.model.ParticipantRole
import com.bikeride.core.model.ParticipantStatus
import com.bikeride.core.model.PlaceLocation
import com.bikeride.core.model.PlacePrediction
import com.bikeride.core.model.RideDetail
import com.bikeride.core.model.RideNotification
import com.bikeride.core.model.RideParticipant
import com.bikeride.core.model.RiderContact
import com.bikeride.core.model.LiveSession
import com.bikeride.core.model.RideStatus
import com.bikeride.core.model.RideSummary
import com.bikeride.core.model.RideVisibility
import com.bikeride.core.model.RoutePreview
import com.bikeride.core.model.UserBike
import com.bikeride.core.model.UserProfile
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class BikeDto(
    val id: String = "",
    val make: String,
    val model: String,
    val year: Int? = null,
    @SerialName("engine_cc") val engineCc: Int? = null,
    @SerialName("registration_plate") val registrationPlate: String? = null,
    @SerialName("is_primary") val isPrimary: Boolean = false,
) {
    fun toDomain() = UserBike(id, make, model, year, engineCc, registrationPlate, isPrimary)
}

@Serializable
data class UserProfileDto(
    val id: String,
    @SerialName("firebase_uid") val firebaseUid: String,
    @SerialName("phone_number") val phoneNumber: String? = null,
    val email: String? = null,
    @SerialName("full_name") val fullName: String? = null,
    val age: Int? = null,
    val gender: Gender? = null,
    @SerialName("kyc_status") val kycStatus: KycStatus,
    @SerialName("kyc_required") val kycRequired: Boolean,
    @SerialName("is_profile_complete") val isProfileComplete: Boolean,
    val bikes: List<BikeDto> = emptyList(),
    @SerialName("marker_icon") val markerIcon: MarkerIcon = MarkerIcon.MOTORBIKE,
    @SerialName("marker_color") val markerColor: String = MarkerIcon.DEFAULT_COLOR_HEX,
) {
    fun toDomain() = UserProfile(
        id = id,
        firebaseUid = firebaseUid,
        phoneNumber = phoneNumber,
        email = email,
        fullName = fullName,
        age = age,
        gender = gender,
        kycStatus = kycStatus,
        kycRequired = kycRequired,
        isProfileComplete = isProfileComplete,
        bikes = bikes.map { it.toDomain() },
        markerIcon = markerIcon,
        markerColorHex = markerColor,
    )
}

@Serializable
data class UserProfileUpsertDto(
    @SerialName("phone_number") val phoneNumber: String,
    val email: String? = null,
    @SerialName("full_name") val fullName: String,
    val age: Int,
    val gender: Gender,
)

@Serializable
data class DeviceTokenDto(
    @SerialName("fcm_token") val fcmToken: String,
    val platform: String,
)

@Serializable
data class KycStatusDto(
    @SerialName("kyc_status") val kycStatus: KycStatus,
    @SerialName("kyc_required") val kycRequired: Boolean,
    @SerialName("is_eligible_to_ride") val isEligibleToRide: Boolean,
) {
    fun toDomain() = KycAccessStatus(kycStatus, kycRequired, isEligibleToRide)
}

@Serializable
data class KycSubmissionDto(
    @SerialName("document_type") val documentType: String,
    @SerialName("document_reference") val documentReference: String,
)

@Serializable
data class PlaceInputDto(
    @SerialName("place_id") val placeId: String,
    val address: String,
    val lat: Double,
    val lng: Double,
    @SerialName("state_code") val stateCode: String? = null,
    val country: String? = null,
) {
    fun toDomain() = PlaceLocation(placeId, address, lat, lng, stateCode, country)
}

fun PlaceLocation.toDto() = PlaceInputDto(placeId, address, lat, lng, stateCode, country)

@Serializable
data class PlacePredictionDto(
    @SerialName("place_id") val placeId: String,
    @SerialName("primary_text") val primaryText: String,
    @SerialName("secondary_text") val secondaryText: String,
    @SerialName("full_address") val fullAddress: String,
    val lat: Double? = null,
    val lng: Double? = null,
    @SerialName("state_code") val stateCode: String? = null,
) {
    fun toDomain() = PlacePrediction(placeId, primaryText, secondaryText, fullAddress, lat, lng, stateCode)
}

@Serializable
data class PlacesAutocompleteResponseDto(
    val predictions: List<PlacePredictionDto> = emptyList(),
)

@Serializable
data class RoutePreviewRequestDto(
    val start: PlaceInputDto,
    val destination: PlaceInputDto,
    @SerialName("boarding_points") val boardingPoints: List<PlaceInputDto> = emptyList(),
)

@Serializable
data class BoardingPointProgressDto(
    @SerialName("place_id") val placeId: String,
    val address: String,
    val lat: Double,
    val lng: Double,
    @SerialName("route_progress_ratio") val routeProgressRatio: Double,
)

@Serializable
data class NavigationStepDto(
    val instruction: String,
    val maneuver: String = "STRAIGHT",
    @SerialName("distance_meters") val distanceMeters: Int = 0,
    @SerialName("duration_sec") val durationSec: Int = 0,
    @SerialName("start_lat") val startLat: Double = 0.0,
    @SerialName("start_lng") val startLng: Double = 0.0,
) {
    fun toDomain() = NavigationStep(instruction, maneuver, distanceMeters, durationSec, startLat, startLng)
}

@Serializable
data class RoutePreviewResponseDto(
    @SerialName("encoded_polyline") val encodedPolyline: String,
    @SerialName("distance_meters") val distanceMeters: Int,
    @SerialName("google_duration_sec") val googleDurationSec: Int,
    @SerialName("default_estimated_duration_sec") val defaultEstimatedDurationSec: Int,
    @SerialName("boarding_points") val boardingPoints: List<BoardingPointProgressDto> = emptyList(),
    @SerialName("max_allowed_progress_ratio") val maxAllowedProgressRatio: Double = 0.60,
    val steps: List<NavigationStepDto> = emptyList(),
) {
    fun toDomain() = RoutePreview(
        encodedPolyline = encodedPolyline,
        distanceMeters = distanceMeters,
        googleDurationSec = googleDurationSec,
        defaultEstimatedDurationSec = defaultEstimatedDurationSec,
        boardingPoints = boardingPoints.mapIndexed { idx, bp ->
            BoardingPoint(
                sequenceOrder = idx,
                placeId = bp.placeId,
                address = bp.address,
                lat = bp.lat,
                lng = bp.lng,
                routeProgressRatio = bp.routeProgressRatio,
            )
        },
        maxAllowedProgressRatio = maxAllowedProgressRatio,
        steps = steps.map { it.toDomain() },
    )
}

@Serializable
data class BoardingPointDto(
    val id: String,
    @SerialName("sequence_order") val sequenceOrder: Int,
    @SerialName("place_id") val placeId: String,
    val address: String,
    val lat: Double,
    val lng: Double,
    @SerialName("route_progress_ratio") val routeProgressRatio: Double,
) {
    fun toDomain() = BoardingPoint(id, sequenceOrder, placeId, address, lat, lng, routeProgressRatio)
}

@Serializable
data class GenderBreakdownDto(
    val male: Int = 0,
    val female: Int = 0,
    @SerialName("non_binary") val nonBinary: Int = 0,
    val other: Int = 0,
) {
    fun toDomain() = GenderBreakdown(male, female, nonBinary, other)
}

@Serializable
data class RideParticipantDto(
    @SerialName("user_id") val userId: String,
    @SerialName("full_name") val fullName: String,
    val gender: Gender,
    val role: ParticipantRole,
    val status: ParticipantStatus,
    @SerialName("boarding_point_id") val boardingPointId: String? = null,
) {
    fun toDomain() = RideParticipant(userId, fullName, gender, role, status, boardingPointId)
}

@Serializable
data class RideSummaryDto(
    val id: String,
    @SerialName("host_id") val hostId: String,
    @SerialName("host_name") val hostName: String,
    @SerialName("invite_code") val inviteCode: String = "",
    val visibility: RideVisibility = RideVisibility.PUBLIC,
    val title: String,
    @SerialName("start_address") val startAddress: String,
    @SerialName("start_lat") val startLat: Double,
    @SerialName("start_lng") val startLng: Double,
    @SerialName("dest_address") val destAddress: String,
    @SerialName("dest_lat") val destLat: Double,
    @SerialName("dest_lng") val destLng: Double,
    @SerialName("start_state_code") val startStateCode: String? = null,
    @SerialName("dest_state_code") val destStateCode: String? = null,
    @SerialName("encoded_polyline") val encodedPolyline: String = "",
    @SerialName("distance_meters") val distanceMeters: Int = 0,
    @SerialName("google_duration_sec") val googleDurationSec: Int,
    @SerialName("estimated_duration_sec") val estimatedDurationSec: Int,
    @SerialName("is_custom_duration") val isCustomDuration: Boolean = false,
    @SerialName("scheduled_at") val scheduledAt: String,
    @SerialName("expires_at") val expiresAt: String,
    @SerialName("max_riders") val maxRiders: Int,
    @SerialName("current_riders_count") val currentRidersCount: Int,
    @SerialName("gender_breakdown") val genderBreakdown: GenderBreakdownDto,
    @SerialName("gender_preference") val genderPreference: GenderPreference,
    @SerialName("join_mode") val joinMode: JoinMode,
    val status: RideStatus,
    @SerialName("boarding_points") val boardingPoints: List<BoardingPointDto> = emptyList(),
    @SerialName("viewer_participation_status") val viewerParticipationStatus: ParticipantStatus? = null,
    @SerialName("is_viewer_host") val isViewerHost: Boolean = false,
    @SerialName("is_favorited") val isFavorited: Boolean = false,
    val participants: List<RideParticipantDto> = emptyList(),
) {
    fun toSummaryDomain(): RideSummary = RideSummary(
        id = id,
        hostId = hostId,
        hostName = hostName,
        inviteCode = inviteCode,
        title = title,
        startAddress = startAddress,
        startLat = startLat,
        startLng = startLng,
        destAddress = destAddress,
        destLat = destLat,
        destLng = destLng,
        startStateCode = startStateCode,
        destStateCode = destStateCode,
        encodedPolyline = encodedPolyline,
        distanceMeters = distanceMeters,
        googleDurationSec = googleDurationSec,
        estimatedDurationSec = estimatedDurationSec,
        isCustomDuration = isCustomDuration,
        scheduledAtIso = scheduledAt,
        expiresAtEpochMillis = IsoTime.parseInstantOrNull(expiresAt)?.toEpochMilliseconds() ?: 0L,
        maxRiders = maxRiders,
        currentRidersCount = currentRidersCount,
        genderBreakdown = genderBreakdown.toDomain(),
        genderPreference = genderPreference,
        joinMode = joinMode,
        status = status,
        boardingPoints = boardingPoints.map { it.toDomain() },
        viewerParticipationStatus = viewerParticipationStatus,
        isViewerHost = isViewerHost,
        isFavorited = isFavorited,
        visibility = visibility,
    )

    fun toDetailDomain(): RideDetail = RideDetail(
        summary = toSummaryDomain(),
        participants = participants.map { it.toDomain() },
    )
}

@Serializable
data class PasswordResetRequestDto(val email: String)

/** "Ride now": private ride that starts immediately; others join with its QR/code. */
@Serializable
data class RideNowRequestDto(
    val start: PlaceInputDto,
    val destination: PlaceInputDto,
)

@Serializable
data class CreateRideRequestDto(
    val title: String,
    val start: PlaceInputDto,
    val destination: PlaceInputDto,
    @SerialName("boarding_points") val boardingPoints: List<PlaceInputDto> = emptyList(),
    @SerialName("scheduled_at") val scheduledAt: String,
    @SerialName("max_riders") val maxRiders: Int,
    @SerialName("gender_preference") val genderPreference: GenderPreference,
    @SerialName("join_mode") val joinMode: JoinMode,
    val visibility: RideVisibility = RideVisibility.PUBLIC,
    @SerialName("invite_user_ids") val inviteUserIds: List<String> = emptyList(),
    @SerialName("custom_estimated_duration_sec") val customEstimatedDurationSec: Int? = null,
)

@Serializable
data class InviteRidersDto(@SerialName("user_ids") val userIds: List<String>)

@Serializable
data class RiderContactDto(
    val id: String,
    @SerialName("full_name") val fullName: String,
    @SerialName("marker_icon") val markerIcon: MarkerIcon = MarkerIcon.MOTORBIKE,
    @SerialName("marker_color") val markerColor: String = MarkerIcon.DEFAULT_COLOR_HEX,
) {
    fun toDomain() = RiderContact(id = id, fullName = fullName, markerIcon = markerIcon, markerColorHex = markerColor)
}

@Serializable
data class JoinRideRequestDto(
    @SerialName("boarding_point_id") val boardingPointId: String? = null,
)

@Serializable
data class JoinByInviteRequestDto(
    @SerialName("invite_code") val inviteCode: String,
    @SerialName("boarding_point_id") val boardingPointId: String? = null,
)

@Serializable
data class MapPreferencesDto(
    @SerialName("marker_icon") val markerIcon: MarkerIcon,
    @SerialName("marker_color") val markerColor: String,
)

@Serializable
data class LiveSessionDto(
    @SerialName("database_url") val databaseUrl: String,
    @SerialName("ride_key") val rideKey: String,
    @SerialName("members_path") val membersPath: String,
    @SerialName("riders_path") val ridersPath: String,
    @SerialName("my_uid") val myUid: String,
    @SerialName("my_rider_key") val myRiderKey: String,
) {
    fun toDomain() = LiveSession(
        databaseUrl = databaseUrl,
        rideKey = rideKey,
        membersPath = membersPath,
        ridersPath = ridersPath,
        myUid = myUid,
        myRiderKey = myRiderKey,
    )
}

@Serializable
data class FavoriteToggleDto(
    @SerialName("ride_id") val rideId: String,
    @SerialName("is_favorited") val isFavorited: Boolean,
)

@Serializable
data class NotificationDto(
    val id: String,
    @SerialName("ride_id") val rideId: String? = null,
    @SerialName("event_type") val eventType: String,
    val title: String,
    val body: String,
    @SerialName("is_read") val isRead: Boolean,
    @SerialName("created_at") val createdAt: String,
) {
    fun toDomain() = RideNotification(id, rideId, eventType, title, body, isRead, createdAt)
}
