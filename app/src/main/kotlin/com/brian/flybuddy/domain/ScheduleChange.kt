package com.brian.flybuddy.domain

import java.time.Instant

/** Enough of a flight to decide whether a later fetch should notify. */
data class ScheduleSnapshot(
    val ident: String,
    val legId: String,
    val status: String,
    val originTerminal: String?,
    val originTerminalName: String?,
    val originGate: String?,
    val destinationTerminal: String?,
    val destinationTerminalName: String?,
    val destinationGate: String?,
    val departureExpected: Long?,
    val arrivalExpected: Long?,
)

private const val FIVE_MINUTES_SECONDS = 5L * 60L

const val LEAVE_WINDOW_SECONDS = 30L * 60L

enum class LeaveWindow {
    /** Leave is more than 30 minutes away. Schedule the alarm. */
    Schedule,

    /** Leave is within the next 30 minutes, or up to 30 minutes ago. */
    PostSoon,

    /** Leave is more than 30 minutes in the past. */
    SkipStale,
}

/**
 * Key for a schedule change, or null when [next] is the baseline.
 * A null [previous], or a different ident or leg, is a new watch: no notification.
 * The same snapshot compared again returns the same key.
 */
fun scheduleChange(previous: ScheduleSnapshot?, next: ScheduleSnapshot): String? {
    if (previous == null) return null
    if (previous.ident != next.ident || previous.legId != next.legId) return null
    val parts = ArrayList<String>(4)
    if (becameCancelledOrDiverted(previous.status, next.status)) {
        parts += "status:${next.status}"
    }
    val originWas = placeKey(previous.originTerminal, previous.originTerminalName, previous.originGate)
    val originNow = placeKey(next.originTerminal, next.originTerminalName, next.originGate)
    if (originWas != originNow) parts += "origin:$originNow"
    val destinationWas = placeKey(
        previous.destinationTerminal,
        previous.destinationTerminalName,
        previous.destinationGate,
    )
    val destinationNow = placeKey(
        next.destinationTerminal,
        next.destinationTerminalName,
        next.destinationGate,
    )
    if (destinationWas != destinationNow) parts += "dest:$destinationNow"
    if (movedByFiveMinutes(previous.departureExpected, next.departureExpected)) {
        parts += "dep:${next.departureExpected}"
    }
    if (movedByFiveMinutes(previous.arrivalExpected, next.arrivalExpected)) {
        parts += "arr:${next.arrivalExpected}"
    }
    if (parts.isEmpty()) return null
    return parts.joinToString("|")
}

fun leaveWindow(leaveUnix: Long, nowUnix: Long): LeaveWindow {
    val delta = leaveUnix - nowUnix
    return when {
        delta > LEAVE_WINDOW_SECONDS -> LeaveWindow.Schedule
        delta >= -LEAVE_WINDOW_SECONDS -> LeaveWindow.PostSoon
        else -> LeaveWindow.SkipStale
    }
}

/**
 * True when [candidate] should replace a watch already applied at [applied].
 * A blank candidate is never newer. A blank applied time accepts any candidate.
 * Equal instants are not newer. Unparsable strings count only when they differ.
 */
fun isNewerUpdatedAt(candidate: String?, applied: String?): Boolean {
    val next = candidate?.trim().orEmpty()
    if (next.isEmpty()) return false
    val previous = applied?.trim().orEmpty()
    if (previous.isEmpty()) return true
    val nextInstant = parseInstant(next)
    val previousInstant = parseInstant(previous)
    return if (nextInstant != null && previousInstant != null) {
        nextInstant.isAfter(previousInstant)
    } else {
        next != previous
    }
}

private fun becameCancelledOrDiverted(previous: String, next: String): Boolean {
    val bad = next == "cancelled" || next == "diverted"
    return bad && next != previous
}

private fun movedByFiveMinutes(previous: Long?, next: Long?): Boolean {
    if (previous == null || next == null) return false
    return kotlin.math.abs(next - previous) >= FIVE_MINUTES_SECONDS
}

private fun placeKey(terminal: String?, terminalName: String?, gate: String?): String =
    "${posted(terminal).orEmpty()}/${posted(terminalName).orEmpty()}/${posted(gate).orEmpty()}"

private fun posted(value: String?): String? = value?.trim()?.takeIf { it.isNotEmpty() }

private fun parseInstant(value: String): Instant? =
    try {
        Instant.parse(value)
    } catch (_: Exception) {
        null
    }
