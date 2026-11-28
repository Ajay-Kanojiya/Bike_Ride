package com.bikeride.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class Gender(val displayName: String) {
    MALE("Male"),
    FEMALE("Female"),
    NON_BINARY("Non-Binary"),
    OTHER("Other"),
}

@Serializable
enum class GenderPreference(val displayName: String) {
    ANY("All Genders"),
    MALE_ONLY("Male Only"),
    FEMALE_ONLY("Female Only"),
    NON_BINARY_ONLY("Non-Binary Only"),
}

@Serializable
enum class KycStatus {
    UNVERIFIED,
    PENDING,
    VERIFIED,
}

@Serializable
data class UserBike(
    val id: String = "",
    val make: String,
    val model: String,
    val year: Int? = null,
    val engineCc: Int? = null,
    val registrationPlate: String? = null,
    val isPrimary: Boolean = false,
)

@Serializable
data class UserProfile(
    val id: String,
    val firebaseUid: String,
    val phoneNumber: String?,
    val email: String?,
    val fullName: String?,
    val age: Int?,
    val gender: Gender?,
    val kycStatus: KycStatus,
    val kycRequired: Boolean,
    val isProfileComplete: Boolean,
    val bikes: List<UserBike>,
    val markerIcon: MarkerIcon = MarkerIcon.MOTORBIKE,
    val markerColorHex: String = MarkerIcon.DEFAULT_COLOR_HEX,
)

enum class SpeedUnit(val label: String) { KMH("km/h"), MPH("mph") }

enum class AppearanceMode(val label: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark") }

/** Base map style each rider picks for themselves (stored on the device). */
enum class MapLayer(val label: String) { STANDARD("Standard"), SATELLITE("Satellite"), TERRAIN("Terrain") }

@Serializable
data class KycAccessStatus(
    val kycStatus: KycStatus,
    val kycRequired: Boolean,
    val isEligibleToRide: Boolean,
)

@Serializable
data class RideNotification(
    val id: String,
    val rideId: String?,
    val eventType: String,
    val title: String,
    val body: String,
    val isRead: Boolean,
    val createdAtIso: String,
)
