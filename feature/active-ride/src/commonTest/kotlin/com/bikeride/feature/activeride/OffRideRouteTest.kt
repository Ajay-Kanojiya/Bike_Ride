package com.bikeride.feature.activeride

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OffRideRouteTest {
    private fun off(offset: Double?, wasOff: Boolean) = ActiveRideViewModel.isOffRideRoute(offset, wasOff)

    @Test
    fun onTheRideRouteIsNotOff() = assertFalse(off(50.0, wasOff = false))

    @Test
    fun fartherThan300mIsOff() = assertTrue(off(301.0, wasOff = false))

    @Test
    fun staysOffUntilWellBackOnRoute() {
        assertTrue(off(250.0, wasOff = true))
        assertFalse(off(150.0, wasOff = true))
    }

    @Test
    fun unknownRouteNeverWarns() = assertFalse(off(null, wasOff = true))
}
