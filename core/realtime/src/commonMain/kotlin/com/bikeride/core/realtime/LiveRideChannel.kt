package com.bikeride.core.realtime

import com.bikeride.core.common.AppResult
import com.bikeride.core.model.LiveSession
import kotlinx.coroutines.flow.Flow

/** Public profile of an approved ride member, mirrored by the backend into `rideMembers/{rideId}`. */
data class LiveMember(
    val uid: String,
    /** This member's node key under the ride's `riders` (readable "<name>--<uid>"). */
    val riderKey: String,
    val name: String,
    val role: String,
    val markerIcon: String,
    val markerColorHex: String,
)

/** Latest state a rider shares while riding (`liveRides/{rideKey}/riders/{riderKey}`). */
data class LiveRiderState(
    val riderKey: String,
    val lat: Double,
    val lng: Double,
    val headingDegrees: Double?,
    val speedMps: Double?,
    val batteryPct: Int?,
    val networkType: String?,
    val signalLevel: Int?,
    val online: Boolean,
    val updatedAtMillis: Long?,
)

/** What this device publishes; the server timestamp is added by the platform implementation. */
data class LiveRiderUpdate(
    val lat: Double,
    val lng: Double,
    val headingDegrees: Double?,
    val speedMps: Double?,
    val batteryPct: Int?,
    val networkType: String?,
    val signalLevel: Int?,
)

/**
 * Real-time group location channel. Each rider overwrites only their own node, so the database
 * always holds just the latest state; nothing is stored in the backend or Postgres.
 */
interface LiveRideChannel {
    fun observeMembers(session: LiveSession): Flow<Map<String, LiveMember>>
    fun observeRiders(session: LiveSession): Flow<Map<String, LiveRiderState>>
    /**
     * Writes my latest state. Returns an error if the server hasn't acknowledged it within a few
     * seconds (e.g. no network) so callers never block on a queued offline write.
     */
    suspend fun publish(session: LiveSession, update: LiveRiderUpdate): AppResult<Unit>
    suspend fun goOffline(session: LiveSession)

    /** Emits whether this device currently has a live connection to the realtime database. */
    fun observeConnected(databaseUrl: String): Flow<Boolean>

    /**
     * Call after reconnecting: the server consumed my "go offline on disconnect" marker when the
     * connection dropped, so it is re-armed with the next successful publish.
     */
    fun resetPresence(session: LiveSession)
}

/** How long a publish waits for the server before treating the device as offline. */
const val PUBLISH_ACK_TIMEOUT_MS: Long = 8_000L

expect fun createPlatformLiveRideChannel(): LiveRideChannel
