package com.brian.flybuddy.domain

/** Last successful lookup, reduced to what the home widget shows. */
data class WidgetFlight(
    val ident: String,
    val departure: TimeSet,
    val arrival: TimeSet,
    val originZone: String?,
    val destinationZone: String?,
    val terminal: String?,
    val terminalName: String?,
    val gate: String?,
    val originCode: String = "",
    val destinationCode: String = "",
)

/** Estimated when that instant exists, otherwise scheduled. */
fun expectedInstant(times: TimeSet): Long? = times.estimated ?: times.scheduled

/** The actual instant, or null when it has not happened. */
fun actualInstant(times: TimeSet): Long? = times.actual

/** One short line: `Dep  exp 3:40 PM  act —`. Missing clocks are an em dash. */
fun widgetTimeLine(label: String, times: TimeSet, zone: String?): String {
    val expected = clockOrDash(expectedInstant(times), zone)
    val actual = clockOrDash(actualInstant(times), zone)
    return "$label  exp $expected  act $actual"
}

private fun clockOrDash(unixSeconds: Long?, zone: String?): String =
    if (unixSeconds == null) "—" else formatClock(unixSeconds, zone)

/**
 * Arrival terminal and gate. Prefer [terminalName], otherwise the terminal code, then the gate.
 * Missing terminal and gate become "Gate not posted".
 */
fun arrivalPlaceLine(terminalName: String?, terminal: String?, gate: String?): String {
    val place = terminalName.posted() ?: terminal.posted()
    val postedGate = gate.posted()
    return when {
        place == null && postedGate == null -> "Gate not posted"
        place != null && postedGate != null -> "$place · $postedGate"
        place != null -> place
        else -> "Gate $postedGate"
    }
}

private fun String?.posted(): String? = this?.trim()?.takeIf { it.isNotEmpty() }

/** Five minutes or more after expected is late; five minutes or more before is early. */
enum class ActualTone {
    OnTime,
    Late,
    Early,
    Missing,
}

fun actualTone(expectedUnix: Long?, actualUnix: Long?): ActualTone {
    if (actualUnix == null) return ActualTone.Missing
    val expected = expectedUnix ?: return ActualTone.OnTime
    val delta = actualUnix - expected
    return when {
        delta >= FIVE_MINUTES_SECONDS -> ActualTone.Late
        delta <= -FIVE_MINUTES_SECONDS -> ActualTone.Early
        else -> ActualTone.OnTime
    }
}

private const val FIVE_MINUTES_SECONDS = 5L * 60L
