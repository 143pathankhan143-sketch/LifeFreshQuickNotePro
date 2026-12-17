package com.example.data.calls

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** ISO-8601 instants for call history and LeadEntity.lastCall (API 24 compatible). */
object CallTimestamp {
    private val utc = TimeZone.getTimeZone("UTC")
    private val pattern = Regex("([0-9]{4})-([0-9]{2})-([0-9]{2})T([0-9]{2}):([0-9]{2}):([0-9]{2})(?:\\.([0-9]{1,3}))?(Z|[+-][0-9]{2}:?[0-9]{2})")
    private val formatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue() = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = utc
            isLenient = false
        }
    }

    fun format(millis: Long): String = formatter.get()!!.format(Date(millis))

    /**
     * An explicit zone is required. Old releases also wrote a literal Z using the device's
     * default timezone; there is no provenance/offset to correct those rows reliably. Keep
     * their original strings and interpret explicit Z as UTC consistently; never guess a
     * timezone for an unzoned value or silently rewrite historical data.
     */
    fun parse(value: String?): Long? {
        if (value.isNullOrEmpty()) return null
        val match = pattern.matchEntire(value) ?: return null
        val parts = match.groupValues
        val year = parts[1].toInt()
        val month = parts[2].toInt()
        val day = parts[3].toInt()
        val hour = parts[4].toInt()
        val minute = parts[5].toInt()
        val second = parts[6].toInt()
        if (year !in 1900..9999 || month !in 1..12 || day !in 1..31 ||
            hour !in 0..23 || minute !in 0..59 || second !in 0..59) return null
        val leap = year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)
        val days = when (month) {
            2 -> if (leap) 29 else 28
            4, 6, 9, 11 -> 30
            else -> 31
        }
        if (day > days) return null
        val fraction = parts[7].padEnd(3, '0').toIntOrNull() ?: 0
        val zone = parts[8]
        val offset = if (zone == "Z") 0 else {
            val digits = zone.substring(1).replace(":", "")
            val hours = digits.substring(0, 2).toInt()
            val minutes = digits.substring(2, 4).toInt()
            if (hours > 18 || minutes > 59 || (hours == 18 && minutes != 0)) return null
            (if (zone[0] == '-') -1 else 1) * (hours * 60 + minutes) * 60_000
        }
        return try {
            val calendar = Calendar.getInstance(utc, Locale.US)
            calendar.isLenient = false
            calendar.clear()
            calendar.set(Calendar.ERA, java.util.GregorianCalendar.AD)
            calendar.set(year, month - 1, day, hour, minute, second)
            calendar.set(Calendar.MILLISECOND, fraction)
            calendar.timeInMillis - offset
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /** Preserve original strings and IDs; use this only to compare equivalent instants. */
    fun key(value: String): String = parse(value)?.let(::format) ?: value

    /** A valid instant beats an unknown one; equal instants keep the original representation. */
    fun newer(current: String?, candidate: String?): String? {
        if (candidate.isNullOrBlank()) return current
        if (current.isNullOrBlank()) return candidate
        val currentMillis = parse(current)
        val candidateMillis = parse(candidate)
        return when {
            currentMillis == null && candidateMillis != null -> candidate
            currentMillis != null && candidateMillis != null && candidateMillis > currentMillis -> candidate
            else -> current
        }
    }
}
