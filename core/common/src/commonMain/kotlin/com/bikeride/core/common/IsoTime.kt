package com.bikeride.core.common

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

object IsoTime {
    /**
     * Parses an ISO-8601 timestamp. Values without a zone offset (e.g. from the SQLite dev
     * database) are treated as UTC, matching how the backend stores ride times.
     */
    fun parseInstantOrNull(iso: String): Instant? =
        runCatching { Instant.parse(iso) }.getOrNull()
            ?: runCatching { LocalDateTime.parse(iso).toInstant(TimeZone.UTC) }.getOrNull()

    /** Formats the timestamp as a 12-hour device-local clock time, e.g. "5:25 PM"; null if unparseable. */
    fun formatLocalClockTime(iso: String): String? = formatLocalTime(iso, TimeZone.currentSystemDefault())

    /** Formats an epoch-millis instant as a 12-hour device-local clock time, e.g. "3:45 PM". */
    fun formatLocalClockTimeAt(epochMillis: Long): String =
        formatClock(Instant.fromEpochMilliseconds(epochMillis), TimeZone.currentSystemDefault())

    internal fun formatLocalTime(iso: String, timeZone: TimeZone): String? =
        parseInstantOrNull(iso)?.let { formatClock(it, timeZone) }

    private fun formatClock(instant: Instant, timeZone: TimeZone): String {
        val local = instant.toLocalDateTime(timeZone)
        val hour12 = (local.hour % 12).let { if (it == 0) 12 else it }
        val minute = local.minute.toString().padStart(2, '0')
        val period = if (local.hour < 12) "AM" else "PM"
        return "$hour12:$minute $period"
    }
}
