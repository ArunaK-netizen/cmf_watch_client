package com.cmfwatch.companion.domain.algorithms

import com.cmfwatch.companion.domain.models.StepInterval
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class StepAggregationTest {

    private val ist = ZoneId.of("Asia/Kolkata")

    @Test
    fun deduplicatesRepeatedCumulativeSyncSnapshotsAndHandlesCrashReset() {
        // Real hardware sequence captured from Watch Pro 2 on 2026-12-01 (IST):
        // multiple syncs while stationary repeated 16, 78, 107, followed by a mid-day reboot reset to 0, then 42.
        val raw = buildList {
            add(StepInterval(Instant.parse("2026-12-01T04:08:57Z"), 16, 11f, 0.0f))
            add(StepInterval(Instant.parse("2026-12-01T04:09:01Z"), 16, 11f, 0.0f))
            add(StepInterval(Instant.parse("2026-12-01T04:15:36Z"), 78, 55f, 0.03f))
            add(StepInterval(Instant.parse("2026-12-01T04:15:37Z"), 78, 55f, 0.03f))
            repeat(15) { i ->
                add(StepInterval(Instant.parse("2026-12-01T04:26:%02dZ".format(i)), 107, 75f, 0.05f + i * 0.002f))
            }
            add(StepInterval(Instant.parse("2026-12-01T05:12:14Z"), 0, 0f, 0.001f))
            add(StepInterval(Instant.parse("2026-12-01T06:00:00Z"), 42, 30f, 0.02f))
            add(StepInterval(Instant.parse("2026-12-01T06:05:00Z"), 42, 30f, 0.02f))
        }

        val totals = StepAggregation.summarizeDay(raw, ist)
        assertEquals(149, totals.steps) // 107 before reset + 42 after reset
        assertEquals(105f, totals.distanceMeters, 0.01f)
    }

    @Test
    fun isolatesDistinctCalendarDays() {
        val raw = listOf(
            StepInterval(Instant.parse("2026-11-30T15:00:00Z"), 2400, 1700f, 85f),
            StepInterval(Instant.parse("2026-11-30T16:00:00Z"), 2400, 1700f, 85f),
            StepInterval(Instant.parse("2026-12-01T04:00:00Z"), 320, 220f, 12f),
            StepInterval(Instant.parse("2026-12-01T05:00:00Z"), 500, 350f, 18f),
            StepInterval(Instant.parse("2026-12-01T06:00:00Z"), 500, 350f, 18f)
        )
        val deltas = StepAggregation.toDeltas(raw, ist)
        assertEquals(listOf(2400, 0, 320, 180, 0), deltas.map { it.steps })
    }

    @Test
    fun aggregatesWatchReportedStandHoursAndHandlesReset() {
        assertEquals(
            null,
            StepAggregation.summarizeStandHours(
                listOf(StepInterval(Instant.parse("2026-12-03T04:00:00Z"), 300, 200f, 12f)),
                ist
            )
        )
        val raw = listOf(
            StepInterval(Instant.parse("2026-12-03T04:00:00Z"), 200, 140f, 9f, standHours = 1),
            StepInterval(Instant.parse("2026-12-03T05:30:00Z"), 441, 288f, 31f, standHours = 2),
            // Watch reboot reset back to 0 then 1 stand in the afternoon:
            StepInterval(Instant.parse("2026-12-03T07:00:00Z"), 50, 35f, 3f, standHours = 1)
        )
        assertEquals(3, StepAggregation.summarizeStandHours(raw, ist))
    }

    @Test
    fun ignoresMidnightCarryoverFromYesterdayBeforeDailyReset() {
        // 2026-12-21 IST ends at 5,200 steps / 630 kcal; 00:02 IST on 2026-12-22 carries that
        // pre-reset snapshot before resetting to 0 at 00:05 IST, then accumulates 353 kcal today.
        val raw = listOf(
            StepInterval(Instant.parse("2026-12-21T18:20:00Z"), 5200, 3700f, 630f, standHours = 10),
            StepInterval(Instant.parse("2026-12-21T18:32:00Z"), 5200, 3700f, 630f, standHours = 10), // 00:02 IST Dec 22
            StepInterval(Instant.parse("2026-12-21T18:35:00Z"), 0, 0f, 0f, standHours = 0),        // 00:05 IST reset
            StepInterval(Instant.parse("2026-12-22T02:30:00Z"), 3100, 2200f, 353f, standHours = 3)  // 08:00 IST
        )
        val dec22Deltas = StepAggregation.toDeltas(raw, ist)
            .filter { it.timestamp.atZone(ist).toLocalDate().toString() == "2026-12-22" }
        assertEquals(3100, dec22Deltas.sumOf { it.steps })
        assertEquals(353f, dec22Deltas.sumOf { it.caloriesKcal.toDouble() }.toFloat(), 0.01f)
        val dec22Raw = raw.filter { it.timestamp.atZone(ist).toLocalDate().toString() == "2026-12-22" }
        assertEquals(3, StepAggregation.summarizeStandHours(dec22Raw, ist))
    }

    @Test
    fun ignoresTransientZeroAndMinorStepDipGlitchesWithoutDoubleCountingCalories() {
        val raw = listOf(
            StepInterval(Instant.parse("2026-12-22T01:30:00Z"), 2400, 1700f, 315f),
            StepInterval(Instant.parse("2026-12-22T01:35:00Z"), 0, 0f, 0f),         // transient zero glitch
            StepInterval(Instant.parse("2026-12-22T01:40:00Z"), 2450, 1740f, 320f),
            StepInterval(Instant.parse("2026-12-22T01:45:00Z"), 2420, 1740f, 320f), // minor step dip
            StepInterval(Instant.parse("2026-12-22T02:30:00Z"), 3100, 2200f, 353f)
        )
        val totals = StepAggregation.summarizeDay(raw, ist)
        assertEquals(3100, totals.steps)
        assertEquals(2200f, totals.distanceMeters, 0.01f)
        assertEquals(353f, totals.caloriesKcal, 0.01f)
    }
}
