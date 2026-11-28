package com.bikeride.feature.activeride

import com.bikeride.core.model.NetworkType
import com.bikeride.core.model.SpeedUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NavFormatTest {
    @Test
    fun formatsDistancesInBothUnits() {
        assertEquals("250 m", NavFormat.distance(247, SpeedUnit.KMH))
        assertEquals("1.2 km", NavFormat.distance(1234, SpeedUnit.KMH))
        assertEquals("400 ft", NavFormat.distance(120, SpeedUnit.MPH))
        assertEquals("1.0 mi", NavFormat.distance(1609, SpeedUnit.MPH))
        assertEquals("200 meters", NavFormat.spokenDistance(190, SpeedUnit.KMH))
        assertEquals("0.5 miles", NavFormat.spokenDistance(805, SpeedUnit.MPH))
    }

    @Test
    fun formatsSpeedDurationAndLastSeen() {
        assertEquals(54, NavFormat.speed(15.0, SpeedUnit.KMH))
        assertEquals(34, NavFormat.speed(15.0, SpeedUnit.MPH))
        assertEquals("18 min", NavFormat.duration(1080))
        assertEquals("1 h 5 min", NavFormat.duration(3900))
        assertEquals("now", NavFormat.lastSeen(2))
        assertEquals("42s ago", NavFormat.lastSeen(42))
        assertEquals("3m ago", NavFormat.lastSeen(185))
        assertNull(NavFormat.lastSeen(null))
        assertTrue(NavFormat.isStale(61))
        assertFalse(NavFormat.isStale(10))
    }

    @Test
    fun formatsNetworkAndRelativePosition() {
        assertEquals("4G · 3/4", NavFormat.network(NetworkType.CELLULAR_4G, 3))
        assertEquals("Wi-Fi", NavFormat.network(NetworkType.WIFI, null))
        assertEquals("Offline", NavFormat.network(NetworkType.OFFLINE, 0))
        assertNull(NavFormat.network(null, null))
        assertEquals("With you", NavFormat.relativePosition(40.0, null, SpeedUnit.KMH))
        assertEquals("1.5 km ahead", NavFormat.relativePosition(1500.0, null, SpeedUnit.KMH))
        assertEquals("300 m behind", NavFormat.relativePosition(-300.0, null, SpeedUnit.KMH))
        assertEquals("2.0 km away", NavFormat.relativePosition(null, 2000.0, SpeedUnit.KMH))
    }
}
