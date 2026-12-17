package com.example.data.calls

import org.junit.Assert.*
import org.junit.Test
import java.util.TimeZone

class CallTimestampTest {
    @Test fun utcFormattingAndParsingAreIdenticalInIstUtcAndOtherZones() {
        val original = TimeZone.getDefault()
        try {
            val instant = 1_766_784_000_123L // 2025-12-26T21:20:00.123Z
            for (zone in listOf("Asia/Kolkata", "UTC", "America/New_York", "Pacific/Auckland")) {
                TimeZone.setDefault(TimeZone.getTimeZone(zone))
                val text = CallTimestamp.format(instant)
                assertTrue(text.endsWith("Z"))
                assertEquals(instant, CallTimestamp.parse(text))
                assertEquals(instant, CallTimestamp.parse("2025-12-26T21:20:00.123Z"))
                assertEquals(instant, CallTimestamp.parse("2025-12-27T02:50:00.123+05:30"))
                assertEquals(instant, CallTimestamp.parse("2025-12-26T16:20:00.123-0500"))
            }
        } finally { TimeZone.setDefault(original) }
    }

    @Test fun acceptsVariableFractionAndOffsetsButRejectsInvalidOrUnzonedLegacyValues() {
        val original = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"))
            val utc = CallTimestamp.parse("2024-02-29T12:34:56Z")!!
            assertEquals(utc + 100, CallTimestamp.parse("2024-02-29T12:34:56.1Z"))
            assertEquals(utc + 120, CallTimestamp.parse("2024-02-29T12:34:56.12Z"))
            assertEquals(utc + 123, CallTimestamp.parse("2024-02-29T18:04:56.123+0530"))
            assertEquals(utc, CallTimestamp.parse("2024-02-29T12:34:56+00:00"))
            assertEquals(utc, CallTimestamp.parse("2024-02-29T12:34:56-00:00"))
            assertEquals("2024-02-29T12:34:56.000Z", CallTimestamp.key("2024-02-29T18:04:56+05:30"))
            for (value in listOf(
                null, "", "2024-02-29T12:34:56", "2024-02-29 12:34:56Z", "2024-02-29T12:34:56Ztail",
                "2023-02-29T12:34:56Z", "2024-04-31T12:34:56Z", "2024-13-01T12:34:56Z", "2024-00-01T12:34:56Z",
                "2024-01-00T12:34:56Z", "2024-01-01T24:00:00Z", "2024-01-01T12:60:00Z", "2024-01-01T12:34:60Z",
                "2024-01-01T12:34:56.1234Z", "2024-01-01T12:34:56+18:01", "2024-01-01T12:34:56-19:00",
                "2024-01-01T12:34:56+05:60", "2024-01-01T12:34:56+5:30", "2024-01-01T12:34:56z"
            )) assertNull(value, CallTimestamp.parse(value))
        } finally { TimeZone.setDefault(original) }
    }

    @Test fun latestSummaryComparesInstantsWithoutRewritingEqualOrAmbiguousHistory() {
        val utc = "2026-12-16T08:00:00Z"
        val equivalent = "2026-12-16T13:30:00+05:30"
        val newer = "2026-12-16T07:30:00-01:00"
        assertEquals(utc, CallTimestamp.newer(utc, equivalent))
        assertEquals(newer, CallTimestamp.newer(utc, newer))
        assertEquals(newer, CallTimestamp.newer(newer, utc))
        assertEquals(utc, CallTimestamp.newer("unknown", utc))
        assertEquals("unknown", CallTimestamp.newer("unknown", "also unknown"))
        assertEquals(utc, CallTimestamp.newer(utc, "unknown"))
        assertNull(CallTimestamp.newer(null, ""))
    }
}
