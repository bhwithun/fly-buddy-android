package com.brian.flybuddy.domain

/** Curb wait after arrival. Matches web `MEET_BUFFERS`. */
val MEET_BUFFERS: List<Int> = listOf(10, 20, 30, 45)

const val DEFAULT_MEET_MINUTES = 20

/** Minutes at the airport before departure. Matches web `EARLY_BUFFERS`. */
val EARLY_BUFFERS: List<Int> = listOf(60, 90, 120, 180)

const val DEFAULT_EARLY_MINUTES = 120

fun normalizeBuffer(value: Int): Int =
    if (value in MEET_BUFFERS) value else DEFAULT_MEET_MINUTES

fun normalizeEarly(value: Int): Int =
    if (value in EARLY_BUFFERS) value else DEFAULT_EARLY_MINUTES

data class TimeSet(
    val scheduled: Long? = null,
    val estimated: Long? = null,
    val actual: Long? = null,
)

data class LeavePlan(
    val arrivalUnix: Long,
    val readyUnix: Long,
    val leaveUnix: Long,
    val driveSeconds: Long,
    val bufferMinutes: Int,
    val leaveNow: Boolean,
    /** How late the curb arrival is if you leave immediately. Zero when there is still time. */
    val lateBySeconds: Long,
)

fun planLeave(
    arrivalUnix: Long,
    driveSeconds: Long,
    bufferMinutes: Int,
    nowUnix: Long = System.currentTimeMillis() / 1000L,
): LeavePlan {
    val drive = roundedDriveSeconds(driveSeconds)
    val buffer = normalizeBuffer(bufferMinutes)
    val readyUnix = arrivalUnix + buffer * 60L
    val leaveUnix = readyUnix - drive
    val leaveNow = leaveUnix <= nowUnix
    val lateBySeconds = if (leaveNow) maxOf(0L, nowUnix + drive - readyUnix) else 0L
    return LeavePlan(
        arrivalUnix = arrivalUnix,
        readyUnix = readyUnix,
        leaveUnix = leaveUnix,
        driveSeconds = drive,
        bufferMinutes = buffer,
        leaveNow = leaveNow,
        lateBySeconds = lateBySeconds,
    )
}

fun planDropoff(
    departUnix: Long,
    driveSeconds: Long,
    earlyMinutes: Int,
    nowUnix: Long = System.currentTimeMillis() / 1000L,
): LeavePlan {
    val drive = roundedDriveSeconds(driveSeconds)
    val buffer = normalizeEarly(earlyMinutes)
    val readyUnix = departUnix - buffer * 60L
    val leaveUnix = readyUnix - drive
    val leaveNow = leaveUnix <= nowUnix
    val lateBySeconds = if (leaveNow) maxOf(0L, nowUnix + drive - readyUnix) else 0L
    return LeavePlan(
        arrivalUnix = departUnix,
        readyUnix = readyUnix,
        leaveUnix = leaveUnix,
        driveSeconds = drive,
        bufferMinutes = buffer,
        leaveNow = leaveNow,
        lateBySeconds = lateBySeconds,
    )
}

/** Actual, else estimated, else scheduled. */
fun arrivalInstant(times: TimeSet): Long? =
    times.actual ?: times.estimated ?: times.scheduled

/** Estimated departure, else scheduled. Actual is not the planning instant. */
fun departureInstant(times: TimeSet): Long? =
    times.estimated ?: times.scheduled

fun hasDeparted(status: String, departureActual: Long?): Boolean =
    status == "enroute" || status == "taxiing" || status == "arrived" || departureActual != null

/** No dropoff plan once the flight has left, is cancelled, or is diverted. */
fun dropoffBlocked(status: String, departureActual: Long?): Boolean =
    hasDeparted(status, departureActual) || status == "cancelled" || status == "diverted"

fun formatLead(minutes: Int): String {
    if (minutes % 60 == 0) {
        val hours = minutes / 60
        return if (hours == 1) "1 hr" else "$hours hr"
    }
    val hours = minutes / 60.0
    return "$hours hr"
}

private fun roundedDriveSeconds(driveSeconds: Long): Long =
    maxOf(0L, kotlin.math.round(driveSeconds.toDouble()).toLong())

/**
 * Leave instant for a published watch, or null when there is no drive or no usable plan.
 * [nowUnix] is not part of the instant. The caller decides whether to alarm or post.
 */
fun watchLeaveUnix(
    mode: TripMode,
    status: String,
    departure: TimeSet,
    arrival: TimeSet,
    driveSeconds: Long?,
    bufferMinutes: Int,
    earlyMinutes: Int,
): Long? {
    val drive = driveSeconds ?: return null
    return if (mode == TripMode.Dropoff) {
        if (dropoffBlocked(status, departure.actual)) return null
        val departAt = departureInstant(departure) ?: return null
        planDropoff(departAt, drive, earlyMinutes, nowUnix = 0L).leaveUnix
    } else {
        if (status == "cancelled") return null
        val arrivalAt = arrivalInstant(arrival) ?: return null
        planLeave(arrivalAt, drive, bufferMinutes, nowUnix = 0L).leaveUnix
    }
}
