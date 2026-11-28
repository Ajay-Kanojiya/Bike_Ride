package com.bikeride.core.model

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

@Serializable
data class GeoPoint(
    val lat: Double,
    val lng: Double,
)

@Serializable
data class PlaceLocation(
    val placeId: String,
    val address: String,
    val lat: Double,
    val lng: Double,
    val stateCode: String? = null,
    val country: String? = null,
)

@Serializable
data class PlacePrediction(
    val placeId: String,
    val primaryText: String,
    val secondaryText: String,
    val fullAddress: String,
    val lat: Double? = null,
    val lng: Double? = null,
    val stateCode: String? = null,
)

@Serializable
enum class RideVisibility(val label: String, val description: String) {
    PUBLIC("Public", "Anyone nearby can find and join"),
    PRIVATE("Private", "Hidden from Explore · join only with your invite QR or code"),
}

@Serializable
enum class JoinMode(val label: String) {
    INSTANT("Open Join"),
    REQUEST_REQUIRED("Request to Join"),
}

@Serializable
enum class RideStatus {
    SCHEDULED,
    IN_PROGRESS, // Prepared for MVP Part 2 (Active Ride)
    COMPLETED,
    CANCELLED,
    ;

    /** Hosts can delete (cancel for everyone) any ride that hasn't finished yet. */
    fun isDeletable(): Boolean = this == SCHEDULED || this == IN_PROGRESS
}

@Serializable
enum class ParticipantRole {
    HOST,
    RIDER,
}

@Serializable
enum class ParticipantStatus {
    APPROVED,
    PENDING,
    DECLINED,
    CANCELLED,
    INVITED,
}

/** Public info about a rider the host can invite (no phone/email). */
@Serializable
data class RiderContact(
    val id: String,
    val fullName: String,
    val markerIcon: MarkerIcon = MarkerIcon.MOTORBIKE,
    val markerColorHex: String = MarkerIcon.DEFAULT_COLOR_HEX,
)

@Serializable
enum class RideScopeFilter(val label: String) {
    ALL("All Rides"),
    IN_STATE("In-State"),
    OUT_OF_STATE("Out-of-State"),
}

data class DateRangeFilter(
    val startDate: LocalDate,
    val endDate: LocalDate,
)

@Serializable
data class GenderBreakdown(
    val male: Int = 0,
    val female: Int = 0,
    val nonBinary: Int = 0,
    val other: Int = 0,
) {
    val total: Int get() = male + female + nonBinary + other

    fun formattedSummary(): String = buildList {
        if (male > 0) add("${male}M")
        if (female > 0) add("${female}F")
        if (nonBinary > 0) add("${nonBinary}NB")
        if (other > 0) add("${other}O")
    }.joinToString(" · ").ifEmpty { "0 riders" }
}

@Serializable
data class BoardingPoint(
    val id: String = "",
    val sequenceOrder: Int,
    val placeId: String,
    val address: String,
    val lat: Double,
    val lng: Double,
    val routeProgressRatio: Double,
) {
    val isEligibleForBoarding: Boolean
        get() = routeProgressRatio <= 0.60
}

@Serializable
data class NavigationStep(
    val instruction: String,
    val maneuver: String = "STRAIGHT",
    val distanceMeters: Int = 0,
    val durationSec: Int = 0,
    val startLat: Double = 0.0,
    val startLng: Double = 0.0,
)

@Serializable
data class RoutePreview(
    val encodedPolyline: String,
    val distanceMeters: Int,
    val googleDurationSec: Int,
    val defaultEstimatedDurationSec: Int,
    val boardingPoints: List<BoardingPoint>,
    val maxAllowedProgressRatio: Double = 0.60,
    val steps: List<NavigationStep> = emptyList(),
)

@Serializable
data class RideParticipant(
    val userId: String,
    val fullName: String,
    val gender: Gender,
    val role: ParticipantRole,
    val status: ParticipantStatus,
    val boardingPointId: String? = null,
)

@Serializable
data class RideSummary(
    val id: String,
    val hostId: String,
    val hostName: String,
    val inviteCode: String = "",
    val title: String,
    val startAddress: String,
    val startLat: Double,
    val startLng: Double,
    val destAddress: String,
    val destLat: Double,
    val destLng: Double,
    val startStateCode: String? = null,
    val destStateCode: String? = null,
    val encodedPolyline: String = "",
    val distanceMeters: Int = 0,
    val googleDurationSec: Int,
    val estimatedDurationSec: Int,
    val isCustomDuration: Boolean = false,
    val scheduledAtIso: String,
    val expiresAtEpochMillis: Long,
    val maxRiders: Int,
    val currentRidersCount: Int,
    val genderBreakdown: GenderBreakdown,
    val genderPreference: GenderPreference,
    val joinMode: JoinMode,
    val status: RideStatus,
    val visibility: RideVisibility = RideVisibility.PUBLIC,
    val boardingPoints: List<BoardingPoint> = emptyList(),
    val viewerParticipationStatus: ParticipantStatus? = null,
    val isViewerHost: Boolean = false,
    val isFavorited: Boolean = false,
)

@Serializable
data class RideDetail(
    val summary: RideSummary,
    val participants: List<RideParticipant>,
)

@Serializable
data class RiderLiveLocation(
    val userId: String,
    val fullName: String,
    val role: ParticipantRole,
    val lat: Double,
    val lng: Double,
    val heading: Double? = null,
    val speedMps: Double? = null,
    val updatedAtIso: String = "",
    val batteryPct: Int? = null,
    val networkType: NetworkType? = null,
    val signalLevel: Int? = null,
    val markerIcon: MarkerIcon = MarkerIcon.MOTORBIKE,
    val markerColorHex: String = MarkerIcon.DEFAULT_COLOR_HEX,
    val isOnline: Boolean = true,
)

/** Live-map marker style each rider picks in Settings; shown to the whole group. */
@Serializable
enum class MarkerIcon(val label: String, val glyph: String) {
    MOTORBIKE("Motorbike", "\uD83C\uDFCD"),
    SCOOTER("Scooter", "\uD83D\uDEF5"),
    SPORTS_BIKE("Sports bike", "\uD83C\uDFC1"),
    HELMET("Helmet", "\uD83E\uDE96"),
    INITIALS("Initials", ""),
    ;

    companion object {
        const val DEFAULT_COLOR_HEX = "#1A73E8"

        /** Google-style marker palette offered in Settings. */
        val COLOR_PALETTE_HEX = listOf(
            "#1A73E8", "#188038", "#EA4335", "#F9AB00", "#9334E6", "#00897B", "#E8710A", "#D01884",
        )
    }
}

/** Optional device status shared with the group while riding (rider can disable it). */
data class DeviceTelemetrySnapshot(
    val batteryPct: Int?,
    val networkType: NetworkType?,
    val signalLevel: Int?,
)

@Serializable
enum class NetworkType(val label: String) {
    WIFI("Wi-Fi"),
    CELLULAR_5G("5G"),
    CELLULAR_4G("4G"),
    CELLULAR_3G("3G"),
    CELLULAR_2G("2G"),
    CELLULAR("Mobile"),
    OFFLINE("Offline"),
    UNKNOWN("Unknown"),
}

/**
 * Where a ride's live data lives in Firebase Realtime Database (issued by the backend).
 * Keys are readable: rideKey = "<title-slug>--<rideId>", riderKey = "<name-slug>--<uid>".
 */
@Serializable
data class LiveSession(
    val databaseUrl: String,
    val rideKey: String,
    val membersPath: String,
    val ridersPath: String,
    val myUid: String,
    val myRiderKey: String,
)
