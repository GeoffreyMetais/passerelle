package fr.passerelle.client.feature.files.ui

import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class FileItemTimestampTest {
    @Test
    fun `formatModifiedTimestamp formats instant in provided time zone with zero padding`() {
        val instant = Instant.parse("2026-01-05T08:04:59Z")
        assertEquals("2026-01-05 08:04", formatModifiedTimestamp(instant, TimeZone.UTC))
        assertEquals("2026-01-05 09:04", formatModifiedTimestamp(instant, TimeZone.of("UTC+1")))

        val yearRollover = Instant.parse("2026-12-31T23:30:00Z")
        assertEquals("2027-01-01 00:30", formatModifiedTimestamp(yearRollover, TimeZone.of("UTC+1")))
    }
}
