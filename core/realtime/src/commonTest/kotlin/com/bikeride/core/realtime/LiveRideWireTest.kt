package com.bikeride.core.realtime

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LiveRideWireTest {
    @Test
    fun encodesCompactKeysAndClampsToRuleRanges() {
        val wire = LiveRideWire.encode(
            LiveRiderUpdate(
                lat = 18.5, lng = 73.7, headingDegrees = -30.0, speedMps = 500.0,
                batteryPct = 120, networkType = "CELLULAR_4G", signalLevel = 9,
            )
        )
        assertEquals(18.5, wire["lat"])
        assertEquals(330.0, wire["hdg"])
        assertEquals(120.0, wire["spd"])
        assertEquals(100, wire["bat"])
        assertEquals(4, wire["sig"])
        assertEquals(true, wire["online"])
        assertFalse("ts" in wire)
    }

    @Test
    fun omitsUnknownOptionalFields() {
        val wire = LiveRideWire.encode(LiveRiderUpdate(1.0, 2.0, null, null, null, null, null))
        assertEquals(setOf("lat", "lng", "online"), wire.keys)
    }

    @Test
    fun decodesRidersFromFirebaseNumberTypesAndSkipsIncompleteNodes() {
        val riders = LiveRideWire.decodeRiders(
            mapOf(
                "u1" to mapOf("lat" to 18L, "lng" to 73.5, "spd" to 12L, "bat" to 64L, "net" to "WIFI", "online" to false, "ts" to 1_700_000_000_000L),
                "u2" to mapOf("lng" to 73.0),
                "named--u3" to mapOf("name" to "Isha"),
            )
        )
        assertEquals(setOf("u1"), riders.keys)
        val u1 = riders.getValue("u1")
        assertEquals(18.0, u1.lat)
        assertEquals(12.0, u1.speedMps)
        assertEquals(64, u1.batteryPct)
        assertFalse(u1.online)
        assertEquals(1_700_000_000_000L, u1.updatedAtMillis)
        assertNull(u1.headingDegrees)
    }

    @Test
    fun decodesMembersWithDefaults() {
        val members = LiveRideWire.decodeMembers(
            mapOf(
                "h" to mapOf("name" to "Rohan", "role" to "HOST", "icon" to "SCOOTER", "color" to "#EA4335", "key" to "rohan--h"),
                "r" to mapOf<String, Any>(),
            )
        )
        assertEquals("Rohan", members.getValue("h").name)
        assertEquals("rohan--h", members.getValue("h").riderKey)
        assertEquals("r", members.getValue("r").riderKey)
        assertEquals("SCOOTER", members.getValue("h").markerIcon)
        assertEquals("Rider", members.getValue("r").name)
        assertTrue(members.getValue("r").role == "RIDER")
    }
}
