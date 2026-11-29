package com.cmfwatch.companion.domain

import com.cmfwatch.companion.domain.algorithms.SleepAnalytics
import com.cmfwatch.companion.domain.models.HeartRateSample
import com.cmfwatch.companion.domain.models.SleepEpoch
import com.cmfwatch.companion.domain.models.SleepSession
import com.cmfwatch.companion.domain.models.SleepStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset
import java.time.ZonedDateTime

class SleepAnalyticsTest {

    private val utc = ZoneOffset.UTC

    private fun at(day: Int, hour: Int, minute: Int = 0): Instant =
        ZonedDateTime.of(2026, 11, day, hour, minute, 0, 0, utc).toInstant()

    private fun night(startDay: Int, startHour: Int, startMin: Int, endHour: Int, endMin: Int, asleep: Int,
                      epochs: List<SleepEpoch> = emptyList()) =
        SleepSession(at(startDay, startHour, startMin), at(startDay + 1, endHour, endMin), asleep, epochs)

    @Test
    fun summaryComputesEfficiencyStagesAndSleepingHr() {
        val start = at(10, 23)
        val session = SleepSession(
            startTime = start,
            endTime = at(11, 7), // 480 min in bed
            totalSleepMinutes = 432,
            epochs = listOf(
                SleepEpoch(SleepStage.LIGHT, start, 200),
                SleepEpoch(SleepStage.DEEP, at(11, 2, 20), 120),
                SleepEpoch(SleepStage.REM, at(11, 4, 20), 112),
                SleepEpoch(SleepStage.AWAKE, at(11, 6, 12), 48)
            )
        )
        val hr = listOf(
            HeartRateSample(at(10, 22), 80, "0x0053"), // before bed: excluded
            HeartRateSample(at(11, 1), 54, "0x0053"),
            HeartRateSample(at(11, 3), 50, "0x0053"),
            HeartRateSample(at(11, 6), 58, "0x0053"),
            HeartRateSample(at(11, 9), 90, "0x0053")  // after wake: excluded
        )

        val s = SleepAnalytics.summarize(session, hr)

        assertEquals(480, s.timeInBedMinutes)
        assertEquals(90, s.efficiencyPercent)
        assertEquals(120, s.stages!!.deepMinutes)
        assertEquals(48, s.stages!!.awakeMinutes)
        assertEquals(432, s.stages!!.asleepMinutes)
        assertEquals(54, s.avgSleepingHr)
        assertEquals(50, s.lowestSleepingHr)
        assertEquals(3, s.sleepingHrSamples.size)
        assertNull(s.stages!!.shareOfSleep(SleepStage.AWAKE))
    }

    @Test
    fun noDataYieldsNullsNotFabricatedValues() {
        val session = night(10, 23, 0, 7, 0, 400)
        val s = SleepAnalytics.summarize(session, emptyList())
        assertNull(s.stages)
        assertNull(s.avgSleepingHr)
        assertNull(s.lowestSleepingHr)

        val trend = SleepAnalytics.trend(listOf(session), utc)
        assertNull(trend.bedtimeVariabilityMinutes)
        assertEquals(0, SleepAnalytics.trend(emptyList(), utc).nights)
    }

    @Test
    fun orderedNightsSortsDedupesAndDropsInvalid() {
        val a = night(12, 23, 0, 7, 0, 420)
        val b = night(10, 23, 0, 7, 0, 400)
        val invalid = SleepSession(at(11, 5), at(11, 5), 0, emptyList())
        val nights = SleepAnalytics.orderedNights(listOf(a, b, a, invalid))
        assertEquals(listOf(b, a), nights)
    }

    @Test
    fun bedtimeVariabilityHandlesMidnightCrossing() {
        // 23:30, 00:30 and 00:00 bedtimes: spread is ~25 min, not ~11 hours.
        val nights = listOf(
            night(10, 23, 30, 7, 0, 400),
            SleepSession(at(12, 0, 30), at(12, 7, 30), 400, emptyList()),
            SleepSession(at(13, 0, 0), at(13, 7, 0), 400, emptyList())
        )
        val trend = SleepAnalytics.trend(nights, utc)
        assertEquals(24, trend.bedtimeVariabilityMinutes)
        assertEquals(400, trend.avgAsleepMinutes)
    }
}
