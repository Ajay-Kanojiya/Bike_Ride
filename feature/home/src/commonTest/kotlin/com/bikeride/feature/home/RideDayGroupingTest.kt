package com.bikeride.feature.home

import com.bikeride.core.model.GenderBreakdown
import com.bikeride.core.model.GenderPreference
import com.bikeride.core.model.JoinMode
import com.bikeride.core.model.RideStatus
import com.bikeride.core.model.RideSummary
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class RideDayGroupingTest {
    private fun ride(id: String, scheduledAtIso: String) = RideSummary(
        id = id,
        hostId = "h",
        hostName = "Host",
        title = "Ride $id",
        startAddress = "A",
        startLat = 0.0,
        startLng = 0.0,
        destAddress = "B",
        destLat = 0.0,
        destLng = 0.0,
        googleDurationSec = 3600,
        estimatedDurationSec = 4320,
        scheduledAtIso = scheduledAtIso,
        expiresAtEpochMillis = 0L,
        maxRiders = 5,
        currentRidersCount = 1,
        genderBreakdown = GenderBreakdown(),
        genderPreference = GenderPreference.ANY,
        joinMode = JoinMode.INSTANT,
        status = RideStatus.SCHEDULED,
    )

    @Test
    fun groupsRidesIntoTodayTomorrowAndDatedSectionsInTimeOrder() {
        val sections = groupRidesByDay(
            rides = listOf(
                ride("c", "2026-11-30T06:00:00Z"),
                ride("b", "2026-11-29T05:00:00Z"),
                ride("a2", "2026-11-28T09:00:00Z"),
                ride("a1", "2026-11-28T07:00:00Z"),
            ),
            timeZone = TimeZone.UTC,
            today = LocalDate(2026, 11, 28),
        )

        assertEquals(listOf("Today", "Tomorrow", "Mon, 30 Nov"), sections.map { it.label })
        assertEquals(listOf("a1", "a2"), sections.first().rides.map { it.id })
    }

    @Test
    fun unparseableDatesFallBackToUpcomingSection() {
        val sections = groupRidesByDay(
            rides = listOf(ride("x", "not-a-date")),
            timeZone = TimeZone.UTC,
            today = LocalDate(2026, 11, 28),
        )
        assertEquals(listOf("Upcoming"), sections.map { it.label })
    }
}
