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
}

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
)
