package com.example.audio

import java.security.MessageDigest
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Pure, unit-testable reminder scheduling policy. No Android framework
 * dependencies so the rules can be verified on plain JVM tests.
 *
 * Covers:
 *  - strict `yyyy-MM-dd HH:mm` parsing (lenient=false + full consumption),
 *  - safe recurring-occurrence arithmetic (daily/weekly/monthly) that always
 *    lands on a valid, strictly-future occurrence, preserving local wall-clock
 *    time and anchoring month-end/leap-day semantics to the stored anchor,
 *  - stable, owner+lead+action scoped request codes for PendingIntents
 *    (SHA-256 derived, so unrelated identities cannot collide in practice),
 *  - the legacy request-code formula so alarms scheduled by older builds can
 *    still be located and cancelled.
 */
object ReminderPolicy {

    private const val DATE_PATTERN = "yyyy-MM-dd"
    private const val TIME_PATTERN = "HH:mm"
    private const val DATE_TIME_PATTERN = "$DATE_PATTERN $TIME_PATTERN"
    private val DATE_REGEX = Regex("""\d{4}-\d{2}-\d{2}""")
    private val TIME_REGEX = Regex("""\d{2}:\d{2}""")
    private const val DAY_MILLIS = 86_400_000L
    private const val MAX_INTERVALS = 100_000 // >250 years of daily repeats
    private const val MAX_ADJUST_ITERATIONS = 64

    /** Normalizes a repeat value to one of none|daily|weekly|monthly. */
    fun normalizeRepeat(repeat: String?): String = when (repeat?.trim()?.lowercase(Locale.ROOT)) {
        "daily" -> "daily"
        "weekly" -> "weekly"
        "monthly" -> "monthly"
        else -> "none"
    }

    fun isValidReminderDate(date: String?): Boolean = parseDateTime(date, "00:00") != null

    fun isValidReminderTime(time: String?): Boolean {
        if (time == null || !TIME_REGEX.matches(time.trim())) return false
        val hour = time.trim().substring(0, 2).toIntOrNull() ?: return false
        val minute = time.trim().substring(3, 5).toIntOrNull() ?: return false
        return hour in 0..23 && minute in 0..59
    }

    /**
     * Strictly parses a stored reminder (`yyyy-MM-dd` + `HH:mm`, 24h) into
     * epoch milliseconds. Returns null for any input that is not a valid,
     * fully-consumed local date-time (lenient parsing is rejected).
     */
    fun parseReminderDateTime(date: String?, time: String?): Long? = parseDateTime(date, time)

    private fun parseDateTime(date: String?, time: String?): Long? {
        val d = date?.trim() ?: return null
        val t = time?.trim() ?: return null
        if (!DATE_REGEX.matches(d) || !TIME_REGEX.matches(t)) return null
        val hour = t.substring(0, 2).toIntOrNull() ?: return null
        val minute = t.substring(3, 5).toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null

        val value = "$d $t"
        val formatter = SimpleDateFormat(DATE_TIME_PATTERN, Locale.US).apply { isLenient = false }
        return try {
            val position = ParsePosition(0)
            val parsed = formatter.parse(value, position) ?: return null
            if (position.index != value.length) return null
            // Round-trip guard: a parsed value must reformat to exactly "$d $t".
            if (formatter.format(parsed) != value) return null
            parsed.time
        } catch (e: Exception) {
            null
        }
    }

    private data class RepeatSpec(val unit: Int, val approxMillisPerUnit: Long)

    private fun repeatSpec(repeat: String?): RepeatSpec? = when (normalizeRepeat(repeat)) {
        "daily" -> RepeatSpec(Calendar.DAY_OF_MONTH, DAY_MILLIS)
        "weekly" -> RepeatSpec(Calendar.WEEK_OF_YEAR, 7L * DAY_MILLIS)
        "monthly" -> RepeatSpec(Calendar.MONTH, 28L * DAY_MILLIS) // lower bound: shortest month
        else -> null
    }

    /**
     * Anchor-based occurrence computation. The anchor stays the stored
     * `date time`; occurrence k is `anchor + k units`, so clamping semantics
     * (Jan 31 -> Feb 28/29 -> Mar 31) never drift across iterations.
     */
    private fun occurrenceAt(anchorMillis: Long, spec: RepeatSpec, intervals: Int): Calendar {
        val calendar = Calendar.getInstance()
        calendar.timeInMillis = anchorMillis
        calendar.add(spec.unit, intervals)
        return calendar
    }

    /**
     * Returns the first occurrence that is strictly after [nowMillis], counted
     * in whole repeat intervals from the stored anchor (at least one interval
     * is applied, so a pending reminder is never re-anchored to its own past
     * time). Handles reminders overdue by any realistic amount of time,
     * month-end clamping, leap days and clock/timezone changes (local time of
     * day is preserved via [Calendar.add]).
     *
     * Returns null when the stored date/time or repeat value is invalid.
     */
    fun nextRecurringOccurrence(
        date: String?,
        time: String?,
        repeat: String?,
        nowMillis: Long
    ): Pair<String, String>? {
        val anchorMillis = parseReminderDateTime(date, time) ?: return null
        val spec = repeatSpec(repeat) ?: return null

        var k = 1
        if (anchorMillis < nowMillis) {
            val elapsed = nowMillis - anchorMillis
            val estimate = (elapsed / spec.approxMillisPerUnit).toInt().coerceAtLeast(1)
            k = estimate
        }

        var iterations = 0
        while (iterations++ < MAX_ADJUST_ITERATIONS) {
            if (k > MAX_INTERVALS) return null
            val candidate = occurrenceAt(anchorMillis, spec, k)
            val candidateMillis = candidate.timeInMillis
            if (candidateMillis > nowMillis) {
                // Minimise k: earlier intervals may already be in the future
                // (monthly spec uses a 28-day lower bound, which overshoots).
                var minIterations = 0
                while (k > 1 && minIterations++ < MAX_INTERVALS) {
                    val prev = occurrenceAt(anchorMillis, spec, k - 1)
                    if (prev.timeInMillis > nowMillis) k -= 1 else break
                }
                val result = occurrenceAt(anchorMillis, spec, k)
                val outDate = SimpleDateFormat(DATE_PATTERN, Locale.US).format(result.time)
                val outTime = SimpleDateFormat(TIME_PATTERN, Locale.US).format(result.time)
                return outDate to outTime
            }
            // Still in the past: jump forward in bulk, at least one interval.
            val elapsed = nowMillis - candidateMillis
            val jump = (elapsed / spec.approxMillisPerUnit).toInt().coerceAtLeast(0)
            k += if (jump > 0) jump + 1 else 1
        }
        return null
    }

    /**
     * Stable, non-colliding request code derived from SHA-256 of the
     * owner+lead+action identity. Length-prefixed fields keep the digest
     * unambiguous even if an identity contains separator characters.
     */
    fun alarmRequestCode(ownerUid: String, leadId: String, action: String): Int {
        val material = buildString {
            append(ownerUid.length).append(':').append(ownerUid)
            append('|')
            append(leadId.length).append(':').append(leadId)
            append('|')
            append(action)
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(material.toByteArray(Charsets.UTF_8))
        val raw = ((digest[0].toInt() and 0xFF) shl 24) or
            ((digest[1].toInt() and 0xFF) shl 16) or
            ((digest[2].toInt() and 0xFF) shl 8) or
            (digest[3].toInt() and 0xFF)
        return raw and 0x7FFF_FFFF // keep non-negative, matching legacy API expectations
    }

    /** Pre-A4-01 request code formula, kept only so old alarms can be cancelled. */
    internal fun legacyAlarmRequestCode(ownerUid: String, leadId: String, action: String): Int =
        "$ownerUid:$leadId:$action".hashCode()
}
