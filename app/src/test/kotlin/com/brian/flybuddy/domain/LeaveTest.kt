package com.brian.flybuddy.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LeaveTest {

    @Test
    fun leaveTimeIsArrivalPlusCurbBufferMinusTheDrive() {
        val plan = planLeave(
            arrivalUnix = 1_000_000,
            driveSeconds = 34 * 60L,
            bufferMinutes = 20,
            nowUnix = 900_000,
        )
        assertEquals(1_000_000L + 20 * 60, plan.readyUnix)
        assertEquals(plan.readyUnix - 34 * 60, plan.leaveUnix)
        assertFalse(plan.leaveNow)
        assertEquals(0L, plan.lateBySeconds)
    }

    @Test
    fun saysToLeaveNowOnceTheWindowHasPassed() {
        val plan = planLeave(
            arrivalUnix = 1_000_000,
            driveSeconds = 40 * 60L,
            bufferMinutes = 20,
            nowUnix = 1_000_000,
        )
        assertTrue(plan.leaveNow)
        assertEquals(20L * 60, plan.lateBySeconds)
    }

    @Test
    fun dropoffLeaveTimeIsDepartureMinusEarlyArrivalMinusTheDrive() {
        val plan = planDropoff(
            departUnix = 1_000_000,
            driveSeconds = 40 * 60L,
            earlyMinutes = 120,
            nowUnix = 900_000,
        )
        assertEquals(1_000_000L - 120 * 60, plan.readyUnix)
        assertEquals(plan.readyUnix - 40 * 60, plan.leaveUnix)
        assertFalse(plan.leaveNow)
        assertEquals(0L, plan.lateBySeconds)
    }

    @Test
    fun dropoffSaysToLeaveNowWhenTheEarlyWindowIsAlreadyOpen() {
        val plan = planDropoff(
            departUnix = 1_000_000,
            driveSeconds = 30 * 60L,
            earlyMinutes = 90,
            nowUnix = 1_000_000 - 60 * 60,
        )
        assertTrue(plan.leaveNow)
        assertEquals(60L * 60, plan.lateBySeconds)
    }

    @Test
    fun prefersTheActualArrivalThenTheEstimate() {
        assertEquals(30L, arrivalInstant(TimeSet(actual = 30, estimated = 20, scheduled = 10)))
        assertEquals(20L, arrivalInstant(TimeSet(actual = null, estimated = 20, scheduled = 10)))
        assertNull(arrivalInstant(TimeSet(actual = null, estimated = null, scheduled = null)))
    }
}
