package com.cmfwatch.companion.features

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.ZonedDateTime

class DndScheduleTest {

    @Test
    fun overnightScheduleCoversMidnightAndRespectsHalfOpenEnd() {
        val sched = DndSchedule(enabled = true, startHour = 22, startMinute = 0, endHour = 7, endMinute = 0)
        assertFalse(sched.isActiveAt(21, 59))
        assertTrue(sched.isActiveAt(22, 0))
        assertTrue(sched.isActiveAt(23, 45))
        assertTrue(sched.isActiveAt(0, 0))
        assertTrue(sched.isActiveAt(6, 59))
        assertFalse(sched.isActiveAt(7, 0))
        assertFalse(sched.isActiveAt(14, 0))
    }

    @Test
    fun sameDayScheduleHandlesHalfOpenInterval() {
        val sched = DndSchedule(enabled = true, startHour = 13, startMinute = 15, endHour = 15, endMinute = 30)
        assertFalse(sched.isActiveAt(13, 14))
        assertTrue(sched.isActiveAt(13, 15))
        assertTrue(sched.isActiveAt(14, 0))
        assertTrue(sched.isActiveAt(15, 29))
        assertFalse(sched.isActiveAt(15, 30))
    }

    @Test
    fun disabledAndEqualTimesBehaveAsExpected() {
        val disabled = DndSchedule(enabled = false, startHour = 22, startMinute = 0, endHour = 7, endMinute = 0)
        assertFalse(disabled.isActiveAt(23, 0))
        assertNull(disabled.nextTransitionMillis(1_700_000_000_000L, ZoneOffset.UTC))

        val allDay = DndSchedule(enabled = true, startHour = 9, startMinute = 0, endHour = 9, endMinute = 0)
        assertTrue(allDay.isActiveAt(0, 0))
        assertTrue(allDay.isActiveAt(9, 0))
        assertTrue(allDay.isActiveAt(23, 59))
        assertNull(allDay.nextTransitionMillis(1_700_000_000_000L, ZoneOffset.UTC))
    }

    @Test
    fun effectiveDoNotDisturbCombinesManualAndSchedule() {
        val schedule = DndSchedule(enabled = true, startHour = 22, startMinute = 0, endHour = 7, endMinute = 0)

        assertNull(WatchSettings(doNotDisturb = null, dndSchedule = DndSchedule(enabled = false)).effectiveDoNotDisturb(LocalTime.of(23, 0)))
        assertEquals(false, WatchSettings(doNotDisturb = false, dndSchedule = DndSchedule(enabled = false)).effectiveDoNotDisturb(LocalTime.of(23, 0)))

        val schedOnly = WatchSettings(doNotDisturb = null, dndSchedule = schedule)
        assertEquals(true, schedOnly.effectiveDoNotDisturb(LocalTime.of(23, 0)))
        assertEquals(false, schedOnly.effectiveDoNotDisturb(LocalTime.of(12, 0)))

        val manualOverrideOn = WatchSettings(doNotDisturb = true, dndSchedule = schedule)
        assertEquals(true, manualOverrideOn.effectiveDoNotDisturb(LocalTime.of(12, 0)))
    }

    @Test
    fun nextTransitionMillisPicksNearestFutureBoundary() {
        val sched = DndSchedule(enabled = true, startHour = 22, startMinute = 0, endHour = 7, endMinute = 0)
        val utc = ZoneOffset.UTC

        val morning = ZonedDateTime.of(2026, 5, 10, 6, 30, 0, 0, utc)
        val expectedEnd = ZonedDateTime.of(2026, 5, 10, 7, 0, 0, 0, utc)
        assertEquals(expectedEnd.toInstant().toEpochMilli(), sched.nextTransitionMillis(morning.toInstant().toEpochMilli(), utc))

        val atExactEnd = ZonedDateTime.of(2026, 5, 10, 7, 0, 0, 0, utc)
        val expectedStart = ZonedDateTime.of(2026, 5, 10, 22, 0, 0, 0, utc)
        assertEquals(expectedStart.toInstant().toEpochMilli(), sched.nextTransitionMillis(atExactEnd.toInstant().toEpochMilli(), utc))

        val lateNight = ZonedDateTime.of(2026, 5, 10, 23, 15, 0, 0, utc)
        val expectedNextMorning = ZonedDateTime.of(2026, 5, 11, 7, 0, 0, 0, utc)
        assertEquals(expectedNextMorning.toInstant().toEpochMilli(), sched.nextTransitionMillis(lateNight.toInstant().toEpochMilli(), utc))
    }
}
