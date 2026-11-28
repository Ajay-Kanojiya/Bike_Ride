package com.bikeride.feature.activeride

import com.bikeride.core.model.MarkerIcon
import com.bikeride.core.model.NetworkType
import com.bikeride.core.model.ParticipantRole
import com.bikeride.core.realtime.LiveMember
import com.bikeride.core.realtime.LiveRiderState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class LiveGroupMapperTest {
    private fun state(riderKey: String, online: Boolean = true) =
        LiveRiderState(riderKey, 18.5, 73.7, 90.0, 12.0, 55, "CELLULAR_4G", 3, online, 1_764_316_800_000L)

    @Test
    fun mergesMemberProfileWithLiveStateAndDropsNonMembers() {
        val members = mapOf(
            "h" to LiveMember("h", "rohan--h", "Rohan", "HOST", "SCOOTER", "#EA4335"),
        )
        val merged = mergeLiveGroup(members, mapOf("rohan--h" to state("rohan--h", online = false), "gone" to state("gone")))

        assertEquals(1, merged.size)
        val host = merged.single()
        assertEquals("Rohan", host.fullName)
        assertEquals(ParticipantRole.HOST, host.role)
        assertEquals(MarkerIcon.SCOOTER, host.markerIcon)
        assertEquals(NetworkType.CELLULAR_4G, host.networkType)
        assertEquals("2025-11-28T08:00:00Z", host.updatedAtIso)
        assertFalse(host.isOnline)
    }

    @Test
    fun unknownEnumValuesFallBackSafely() {
        val members = mapOf("r" to LiveMember("r", "isha--r", "Isha", "SOMETHING", "ROCKET", "#000000"))
        val rider = mergeLiveGroup(members, mapOf("isha--r" to state("isha--r").copy(networkType = "6G"))).single()
        assertEquals(ParticipantRole.RIDER, rider.role)
        assertEquals(MarkerIcon.MOTORBIKE, rider.markerIcon)
        assertEquals(null, rider.networkType)
    }
}
