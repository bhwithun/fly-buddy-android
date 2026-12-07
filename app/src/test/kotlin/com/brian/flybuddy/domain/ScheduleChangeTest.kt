package com.brian.flybuddy.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduleChangeTest {

    private val base = ScheduleSnapshot(
        ident = "WN4546",
        legId = "leg-1",
        status = "scheduled",
        originTerminal = "A",
        originTerminalName = "North",
        originGate = "A1",
        destinationTerminal = "B",
        destinationTerminalName = "South",
        destinationGate = "B4",
        departureExpected = 1_000_000L,
        arrivalExpected = 1_010_000L,
    )

    @Test
    fun firstSnapshotIsTheBaseline() {
        assertNull(scheduleChange(previous = null, next = base.copy(status = "cancelled")))
    }

    @Test
    fun differentLegIsANewBaseline() {
        assertNull(scheduleChange(base, base.copy(legId = "leg-2", status = "cancelled")))
    }

    @Test
    fun differentIdentIsANewBaseline() {
        assertNull(scheduleChange(base, base.copy(ident = "DL100", status = "diverted")))
    }

    @Test
    fun cancelledStatusIsAChange() {
        val key = scheduleChange(base, base.copy(status = "cancelled"))
        assertEquals("status:cancelled", key)
    }

    @Test
    fun stillCancelledIsNotANewChange() {
        val cancelled = base.copy(status = "cancelled")
        assertNull(scheduleChange(cancelled, cancelled.copy()))
    }

    @Test
    fun divertedStatusIsAChange() {
        assertEquals("status:diverted", scheduleChange(base, base.copy(status = "diverted")))
    }

    @Test
    fun gateChangeIsAChange() {
        val key = scheduleChange(base, base.copy(destinationGate = "B8"))
        assertEquals("dest:B/South/B8", key)
    }

    @Test
    fun terminalChangeIsAChange() {
        val key = scheduleChange(base, base.copy(originTerminal = "C"))
        assertEquals("origin:C/North/A1", key)
    }

    @Test
    fun blankAndMissingGateAreTheSamePlace() {
        assertNull(scheduleChange(base.copy(destinationGate = null), base.copy(destinationGate = "  ")))
    }

    @Test
    fun arrivalMovedByFiveMinutesIsAChange() {
        val key = scheduleChange(base, base.copy(arrivalExpected = base.arrivalExpected!! + 300L))
        assertEquals("arr:${base.arrivalExpected!! + 300L}", key)
    }

    @Test
    fun departureMovedByFiveMinutesIsAChange() {
        val moved = base.departureExpected!! - 300L
        assertEquals("dep:$moved", scheduleChange(base, base.copy(departureExpected = moved)))
    }

    @Test
    fun moveUnderFiveMinutesIsNotAChange() {
        assertNull(scheduleChange(base, base.copy(departureExpected = base.departureExpected!! + 299L)))
        assertNull(scheduleChange(base, base.copy(arrivalExpected = base.arrivalExpected!! - 240L)))
    }

    @Test
    fun missingExpectedTimeIsNotAMove() {
        assertNull(scheduleChange(base, base.copy(departureExpected = null)))
        assertNull(scheduleChange(base.copy(arrivalExpected = null), base))
    }

    @Test
    fun unchangedSnapshotIsNotAChange() {
        assertNull(scheduleChange(base, base.copy()))
    }

    @Test
    fun sameChangeProducesTheSameKey() {
        val next = base.copy(status = "cancelled", destinationGate = "B9")
        assertEquals(scheduleChange(base, next), scheduleChange(base, next))
    }

    @Test
    fun newerUpdatedAtComparesInstantsAndIgnoresBlanks() {
        assertTrue(!isNewerUpdatedAt(null, null))
        assertTrue(!isNewerUpdatedAt("  ", "2024-01-01T00:00:00Z"))
        assertTrue(isNewerUpdatedAt("2024-01-01T00:00:00Z", null))
        assertTrue(isNewerUpdatedAt("2024-01-01T00:00:00Z", ""))
        assertTrue(!isNewerUpdatedAt("2024-01-01T00:00:00Z", "2024-01-01T00:00:00Z"))
        assertTrue(isNewerUpdatedAt("2024-01-02T00:00:00Z", "2024-01-01T00:00:00Z"))
        assertTrue(!isNewerUpdatedAt("2024-01-01T00:00:00Z", "2024-01-02T00:00:00Z"))
        assertTrue(isNewerUpdatedAt("beta", "alpha"))
        assertTrue(!isNewerUpdatedAt("alpha", "alpha"))
    }

    @Test
    fun leaveWindowPostsSoonInsideThirtyMinutesAndSkipsStale() {
        val now = 1_000_000L
        assertEquals(LeaveWindow.Schedule, leaveWindow(now + LEAVE_WINDOW_SECONDS + 1, now))
        assertEquals(LeaveWindow.PostSoon, leaveWindow(now + LEAVE_WINDOW_SECONDS, now))
        assertEquals(LeaveWindow.PostSoon, leaveWindow(now, now))
        assertEquals(LeaveWindow.PostSoon, leaveWindow(now - LEAVE_WINDOW_SECONDS, now))
        assertEquals(LeaveWindow.SkipStale, leaveWindow(now - LEAVE_WINDOW_SECONDS - 1, now))
    }
}
