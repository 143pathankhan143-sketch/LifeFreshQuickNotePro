package com.example.data.calls

import com.example.data.database.CallLogEntity
import org.junit.Assert.*
import org.junit.Test
import java.util.TimeZone

class CallStatisticsTest {
    private val now = 1_766_784_000_123L

    @Test fun rollingWeekIsInclusiveAtCutoffAndNowButExcludesFutureAndInvalid() {
        val cutoff = now - CallStatistics.WEEK_MILLIS
        val logs = listOf(
            log("owner", "cutoff", CallTimestamp.format(cutoff), "answered"),
            log("owner", "now", CallTimestamp.format(now), "no_answer"),
            log("owner", "before", CallTimestamp.format(cutoff - 1), "callback"),
            log("owner", "future", CallTimestamp.format(now + 1), "answered"),
            log("owner", "invalid", "2025-02-30T12:00:00Z", "callback"),
            log("owner", "unzoned", "2025-12-26T21:20:00", "answered"),
            log("foreign", "foreign", CallTimestamp.format(now), "callback")
        )
        val stats = CallStatistics.aggregate(logs, "owner", now)
        assertEquals(mapOf("lead" to CallCounts(6, 2, 1, 1, 0)), stats)
        assertTrue(CallStatistics.aggregate(logs, "", now).isEmpty())
        assertEquals(CallCounts(1, 1, 0, 0, 1), CallStatistics.aggregate(logs, "foreign", now)["lead"])
    }

    @Test fun offsetsAreCountedByInstantAndOutcomesAreNormalized() {
        val original = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"))
            val logs = listOf(
                log("owner", "utc", "2025-12-26T21:20:00.123Z", "ANSWERED"),
                log("owner", "ist", "2025-12-27T02:50:00.123+05:30", "callback"),
                log("owner", "ny", "2025-12-26T16:20:00.123-05:00", " NO_ANSWER "),
                log("owner", "other", "2025-12-26T21:20:00.123Z", "unknown").copy(leadId = "other")
            )
            assertEquals(CallCounts(3, 3, 1, 1, 1), CallStatistics.aggregate(logs, "owner", now)["lead"])
            assertEquals(CallCounts(1, 1, 0, 0, 0), CallStatistics.aggregate(logs, "owner", now)["other"])
        } finally { TimeZone.setDefault(original) }
    }

    @Test fun movingAcrossMidnightUsesElapsedDaysNotCalendarWeek() {
        val midnight = CallTimestamp.parse("2026-12-21T00:00:00Z")!!
        val logs = listOf(
            log("owner", "old", "2026-12-13T23:59:59.999Z", "answered"),
            log("owner", "boundary", "2026-12-14T00:00:00Z", "callback")
        )
        assertEquals(CallCounts(2, 1, 0, 0, 1), CallStatistics.aggregate(logs, "owner", midnight)["lead"])
    }

    private fun log(owner: String, id: String, time: String, outcome: String) =
        CallLogEntity(owner, id, "lead", time, outcome)
}
