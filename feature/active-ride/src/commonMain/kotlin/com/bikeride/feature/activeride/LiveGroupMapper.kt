package com.bikeride.feature.activeride

import com.bikeride.core.model.MarkerIcon
import com.bikeride.core.model.NetworkType
import com.bikeride.core.model.ParticipantRole
import com.bikeride.core.model.RiderLiveLocation
import com.bikeride.core.realtime.LiveMember
import com.bikeride.core.realtime.LiveRiderState
import kotlinx.datetime.Instant

/**
 * Joins Realtime Database member profiles with live rider states (matched on the rider key). Riders
 * who are no longer members (e.g. left the ride) are dropped even if their last state is cached.
 */
internal fun mergeLiveGroup(
    members: Map<String, LiveMember>,
    riders: Map<String, LiveRiderState>,
): List<RiderLiveLocation> {
    val membersByKey = members.values.associateBy { it.riderKey }
    return riders.values.mapNotNull { state -> membersByKey[state.riderKey]?.let { state.toRider(it) } }
}

private fun LiveRiderState.toRider(member: LiveMember): RiderLiveLocation {
    val state = this
    return RiderLiveLocation(
        userId = state.riderKey,
        fullName = member.name,
        role = ParticipantRole.entries.firstOrNull { it.name == member.role } ?: ParticipantRole.RIDER,
        lat = state.lat,
        lng = state.lng,
        heading = state.headingDegrees,
        speedMps = state.speedMps,
        updatedAtIso = state.updatedAtMillis?.let { Instant.fromEpochMilliseconds(it).toString() }.orEmpty(),
        batteryPct = state.batteryPct,
        networkType = NetworkType.entries.firstOrNull { it.name == state.networkType },
        signalLevel = state.signalLevel,
        markerIcon = MarkerIcon.entries.firstOrNull { it.name == member.markerIcon } ?: MarkerIcon.MOTORBIKE,
        markerColorHex = member.markerColorHex,
        isOnline = state.online,
    )
}
