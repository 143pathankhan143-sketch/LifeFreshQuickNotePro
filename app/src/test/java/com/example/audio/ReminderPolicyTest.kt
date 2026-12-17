package com.example.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Pure policy tests for reminder strict parsing, recurring occurrence
 * arithmetic and request-code identity. No Android runtime required.
 */
class ReminderPolicyTest {

    private fun millis(value: String): Long =
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply { isLenient = false }
            .parse(value)!!.time

    // ---------- strict parsing ----------

    @Test
    fun parseReminderDateTime_acceptsValidInput() {
        assertNotNull(ReminderPolicy.parseReminderDateTime("2026-12-16", "09:30"))
    }

    @Test
    fun parseReminderDateTime_rejectsLenientOnlyDates() {
        assertNull(ReminderPolicy.parseReminderDateTime("2023-02-29", "09:30")) // not a leap year
        assertNull(ReminderPolicy.parseReminderDateTime("2024-02-30", "09:30"))
        assertNull(ReminderPolicy.parseReminderDateTime("2024-13-01", "09:30"))
        assertNull(ReminderPolicy.parseReminderDateTime("2024-00-10", "09:30"))
        assertNull(ReminderPolicy.parseReminderDateTime("2024-04-31", "09:30"))
    }

    @Test
    fun parseReminderDateTime_acceptsLeapDay() {
        assertNotNull(ReminderPolicy.parseReminderDateTime("2024-02-29", "09:30"))
    }

    @Test
    fun parseReminderDateTime_rejectsInvalidTimes() {
        assertNull(ReminderPolicy.parseReminderDateTime("2024-02-29", "24:00"))
        assertNull(ReminderPolicy.parseReminderDateTime("2024-02-29", "09:60"))
        assertNull(ReminderPolicy.parseReminderDateTime("2024-02-29", "9:30"))
        assertNull(ReminderPolicy.parseReminderDateTime("2024-02-29", "0930"))
    }

    @Test
    fun parseReminderDateTime_rejectsTrailingAndLeadingGarbage() {
        assertNull(ReminderPolicy.parseReminderDateTime("2024-02-29 extra", "09:30"))
        assertNull(ReminderPolicy.parseReminderDateTime("2024-02-29", "09:30 extra"))
        assertNull(ReminderPolicy.parseReminderDateTime("", "09:30"))
        assertNull(ReminderPolicy.parseReminderDateTime("2024-2-29", "09:30"))
    }

    @Test
    fun isValidReminderTime_and_isValidReminderDate() {
        assertTrue(ReminderPolicy.isValidReminderTime("00:00"))
        assertTrue(ReminderPolicy.isValidReminderTime("23:59"))
        assertTrue(!ReminderPolicy.isValidReminderTime("24:00"))
        assertTrue(!ReminderPolicy.isValidReminderTime("12:60"))
        assertTrue(ReminderPolicy.isValidReminderDate("2024-02-29"))
        assertTrue(!ReminderPolicy.isValidReminderDate("2024-02-30"))
    }

    // ---------- recurring occurrence arithmetic ----------

    @Test
    fun dailyRoll_forwardFromRecentAnchor() {
        val now = millis("2026-12-16 10:00")
        val next = ReminderPolicy.nextRecurringOccurrence("2026-12-15 09:30", "09:30", "daily", now)
        // Anchor 09:30 daily; occurrences 15th, 16th (09:30 <= now) -> 17th is first strictly future.
        assertEquals("2026-12-17" to "09:30", next)
    }

    @Test
    fun dailyRoll_forwardFromLongOverdueAnchor() {
        val now = millis("2026-12-16 10:00")
        val next = ReminderPolicy.nextRecurringOccurrence("2024-01-01 09:00", "09:00", "daily", now)
        assertEquals("2026-12-17" to "09:00", next)
    }

    @Test
    fun weeklyRoll_forwardFromLongOverdueAnchor() {
        val now = millis("2026-12-16 10:00")
        val next = ReminderPolicy.nextRecurringOccurrence("2024-01-03 08:00", "08:00", "weekly", now)
        // 2024-01-03 was a Wednesday; the next Wednesday 08:00 after 2026-12-16 10:00.
        assertEquals("2026-12-23" to "08:00", next)
    }

    @Test
    fun monthlyRoll_monthEndAnchorDoesNotDrift() {
        val now = millis("2026-03-30 10:00")
        val next = ReminderPolicy.nextRecurringOccurrence("2026-01-31 08:00", "08:00", "monthly", now)
        // Clamped occurrences: Feb 28 -> Mar 31. Mar 31 is strictly after now.
        assertEquals("2026-03-31" to "08:00", next)
    }

    @Test
    fun monthlyRoll_leapAnchorClampsWithoutDrift() {
        val now = millis("2025-02-27 10:00")
        val next = ReminderPolicy.nextRecurringOccurrence("2024-02-29 10:00", "10:00", "monthly", now)
        // Anchor-based: anchor + 12 months = 2025-02-28 10:00 (Feb 29 does not exist in 2025).
        assertEquals("2025-02-28" to "10:00", next)
    }

    @Test
    fun recurring_futureAnchorAdvancesOneFullCycle() {
        val now = millis("2026-12-16 10:00")
        // Stored occurrence next week; dismiss advances by one full interval, never to the past.
        assertEquals(
            "2026-12-19" to "09:00",
            ReminderPolicy.nextRecurringOccurrence("2026-12-18", "09:00", "daily", now)
        )
        assertEquals(
            "2026-12-30" to "09:00",
            ReminderPolicy.nextRecurringOccurrence("2026-12-23", "09:00", "weekly", now)
        )
        assertEquals(
            "2027-03-15" to "09:00",
            ReminderPolicy.nextRecurringOccurrence("2027-02-15", "09:00", "monthly", now)
        )
    }

    @Test
    fun recurring_sameDayFutureTimeStillAdvancesGracefully() {
        val now = millis("2026-12-16 10:00")
        // Anchor earlier today is already past -> roll to tomorrow, not today.
        assertEquals(
            "2026-12-17" to "09:30",
            ReminderPolicy.nextRecurringOccurrence("2026-12-16", "09:30", "daily", now)
        )
    }

    @Test
    fun recurring_rejectsUnknownOrMissingRepeat() {
        val now = millis("2026-12-16 10:00")
        assertNull(ReminderPolicy.nextRecurringOccurrence("2026-12-15", "09:30", "none", now))
        assertNull(ReminderPolicy.nextRecurringOccurrence("2026-12-15", "09:30", "yearly", now))
        assertNull(ReminderPolicy.nextRecurringOccurrence("2026-12-15", "09:30", "", now))
    }

    @Test
    fun recurring_rejectsInvalidStoredInput() {
        val now = millis("2026-12-16 10:00")
        assertNull(ReminderPolicy.nextRecurringOccurrence("2024-02-30", "09:30", "daily", now))
        assertNull(ReminderPolicy.nextRecurringOccurrence("not-a-date", "09:30", "daily", now))
        assertNull(ReminderPolicy.nextRecurringOccurrence("2024-02-29", "25:00", "daily", now))
    }

    @Test
    fun normalizeRepeat_mapsKnownValuesOnly() {
        assertEquals("daily", ReminderPolicy.normalizeRepeat(" daily "))
        assertEquals("weekly", ReminderPolicy.normalizeRepeat("WEEKLY"))
        assertEquals("monthly", ReminderPolicy.normalizeRepeat("Monthly"))
        assertEquals("none", ReminderPolicy.normalizeRepeat("yearly"))
        assertEquals("none", ReminderPolicy.normalizeRepeat(null))
    }

    // ---------- request codes ----------

    @Test
    fun alarmRequestCode_isStableAndNonNegative() {
        val a = ReminderPolicy.alarmRequestCode("owner1", "lead1", "action")
        val b = ReminderPolicy.alarmRequestCode("owner1", "lead1", "action")
        assertEquals(a, b)
        assertTrue("request code must be non-negative", a >= 0)
    }

    @Test
    fun alarmRequestCode_differsByOwnerLeadAndAction() {
        val base = ReminderPolicy.alarmRequestCode("owner1", "lead1", "action")
        assertNotEquals(base, ReminderPolicy.alarmRequestCode("owner2", "lead1", "action"))
        assertNotEquals(base, ReminderPolicy.alarmRequestCode("owner1", "lead2", "action"))
        assertNotEquals(base, ReminderPolicy.alarmRequestCode("owner1", "lead1", "otherAction"))
    }

    @Test
    fun legacyAlarmRequestCode_matchesPreA401Formula() {
        val legacy = ReminderPolicy.legacyAlarmRequestCode("owner1", "lead1", "action")
        assertEquals("owner1:lead1:action".hashCode(), legacy)
    }
}
