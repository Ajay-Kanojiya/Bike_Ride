package com.bikeride.core.common

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone

class IsoTimeTest {
    @Test
    fun parsesOffsetAndNaiveTimestampsAsTheSameUtcInstant() {
        val expected = Instant.parse("2026-11-28T11:55:12.420331Z")
        assertEquals(expected, IsoTime.parseInstantOrNull("2026-11-28T11:55:12.420331Z"))
        assertEquals(expected, IsoTime.parseInstantOrNull("2026-11-28T11:55:12.420331+00:00"))
        assertEquals(expected, IsoTime.parseInstantOrNull("2026-11-28T11:55:12.420331"))
    }

    @Test
    fun formatsLocalTimeIn12HourClock() {
        assertEquals("5:25 PM", IsoTime.formatLocalTime("2026-11-28T17:25:00Z", TimeZone.UTC))
        assertEquals("12:05 AM", IsoTime.formatLocalTime("2026-11-28T00:05:00", TimeZone.UTC))
        assertEquals("12:00 PM", IsoTime.formatLocalTime("2026-11-28T12:00:00Z", TimeZone.UTC))
        assertNull(IsoTime.formatLocalTime("bad", TimeZone.UTC))
    }

    @Test
    fun returnsNullForGarbage() {
        assertNull(IsoTime.parseInstantOrNull("not-a-date"))
    }
}
