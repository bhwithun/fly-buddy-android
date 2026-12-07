package com.brian.flybuddy.domain

import java.time.DateTimeException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

fun formatClock(unixSeconds: Long, timeZone: String? = null): String {
    val time = Instant.ofEpochSecond(unixSeconds).atZone(zoneOf(timeZone))
    return CLOCK.format(time)
}

fun timeZoneName(unixSeconds: Long, timeZone: String? = null): String {
    return try {
        val time = Instant.ofEpochSecond(unixSeconds).atZone(zoneOf(timeZone))
        ZONE_NAME.format(time)
    } catch (_: DateTimeException) {
        ""
    }
}

fun formatSpan(totalSeconds: Long): String {
    val minutes = maxOf(0L, kotlin.math.round(totalSeconds / 60.0).toLong())
    if (minutes < 60) return "$minutes min"
    val hours = minutes / 60
    val remainder = minutes % 60
    if (remainder == 0L) return if (hours == 1L) "1 hr" else "$hours hr"
    return "$hours hr $remainder min"
}

fun formatMiles(meters: Double): String {
    val miles = meters / 1609.344
    return if (miles < 10) String.format(Locale.US, "%.1f mi", miles)
    else "${kotlin.math.round(miles).toLong()} mi"
}

private fun zoneOf(timeZone: String?): ZoneId {
    if (timeZone.isNullOrBlank()) return ZoneId.systemDefault()
    return try {
        ZoneId.of(timeZone)
    } catch (_: DateTimeException) {
        ZoneId.systemDefault()
    }
}

private val CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
private val ZONE_NAME: DateTimeFormatter = DateTimeFormatter.ofPattern("z", Locale.US)
