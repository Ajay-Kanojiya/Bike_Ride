package com.bikeride.core.common

import kotlin.test.Test
import kotlin.test.assertEquals

class RideMathTest {
    @Test
    fun defaultEtaAddsTwentyPercentAndRoundsUp() {
        assertEquals(3600, RideMath.computeDefaultEtaSeconds(3000))
        assertEquals(122, RideMath.computeDefaultEtaSeconds(101))
    }

    @Test
    fun formatsDurationsCleanly() {
        assertEquals("1h 30m", RideMath.formatDuration(5400))
        assertEquals("2h", RideMath.formatDuration(7200))
        assertEquals("45m", RideMath.formatDuration(2700))
    }
}
