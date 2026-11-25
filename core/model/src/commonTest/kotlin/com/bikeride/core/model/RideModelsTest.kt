package com.bikeride.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RideModelsTest {
    @Test
    fun boardingPointEnforcesSixtyPercentCutoff() {
        val eligible = BoardingPoint(
            sequenceOrder = 0,
            placeId = "bp1",
            address = "Midpoint",
            lat = 12.97,
            lng = 77.60,
            routeProgressRatio = 0.60,
        )
        val tooLate = eligible.copy(routeProgressRatio = 0.61)

        assertTrue(eligible.isEligibleForBoarding)
        assertFalse(tooLate.isEligibleForBoarding)
    }

    @Test
    fun genderBreakdownIncludesNonBinaryInSummaryAndTotal() {
        val breakdown = GenderBreakdown(male = 2, female = 3, nonBinary = 1, other = 0)
        assertEquals(6, breakdown.total)
        assertEquals("2M · 3F · 1NB", breakdown.formattedSummary())
    }
}
