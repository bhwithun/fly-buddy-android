package com.brian.flybuddy.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WidgetLinesTest {

    @Test
    fun expectedIsEstimatedWhenEstimatedExistsOtherwiseScheduled() {
        assertEquals(20L, expectedInstant(TimeSet(scheduled = 10, estimated = 20, actual = 30)))
        assertEquals(10L, expectedInstant(TimeSet(scheduled = 10, estimated = null, actual = null)))
    }

    @Test
    fun expectedIsNullWhenBothAreNull() {
        assertNull(expectedInstant(TimeSet(scheduled = null, estimated = null, actual = 30)))
    }

    @Test
    fun timeLineNamesExpectedAndActualClocks() {
        val departure = TimeSet(scheduled = 56_400, estimated = null, actual = null)
        assertEquals("Dep  exp 3:40 PM  act —", widgetTimeLine("Dep", departure, "UTC"))

        val arrival = TimeSet(scheduled = 1, estimated = 65_700, actual = 65_280)
        assertEquals("Arr  exp 6:15 PM  act 6:08 PM", widgetTimeLine("Arr", arrival, "UTC"))
    }

    @Test
    fun actualIsNullWhenItHasNotHappened() {
        assertNull(actualInstant(TimeSet(scheduled = 10, estimated = 20, actual = null)))
        assertEquals(30L, actualInstant(TimeSet(scheduled = 10, estimated = 20, actual = 30)))
    }

    @Test
    fun terminalLineUsesTerminalNameElseTerminalCodePlusGate() {
        assertEquals("Evans Terminal · B12", arrivalPlaceLine("Evans Terminal", "A", "B12"))
        assertEquals("A · B12", arrivalPlaceLine(null, "A", "B12"))
        assertEquals("A · B12", arrivalPlaceLine("  ", "A", "B12"))
        assertEquals("Gate B12", arrivalPlaceLine(null, null, "B12"))
        assertEquals("A", arrivalPlaceLine(null, "A", null))
    }

    @Test
    fun actualClockToneIsOnTimeLateEarlyOrMissing() {
        val expected = 1_000_000L
        assertEquals(ActualTone.OnTime, actualTone(expected, expected))
        assertEquals(ActualTone.Late, actualTone(expected, expected + 5 * 60))
        assertEquals(ActualTone.Early, actualTone(expected, expected - 5 * 60))
        assertEquals(ActualTone.Missing, actualTone(expected, null))
    }

    @Test
    fun terminalLineSaysTheGateIsNotPostedWhenTerminalAndGateAreMissing() {
        assertEquals("Gate not posted", arrivalPlaceLine(null, null, null))
        assertEquals("Gate not posted", arrivalPlaceLine("", "  ", ""))
    }
}
