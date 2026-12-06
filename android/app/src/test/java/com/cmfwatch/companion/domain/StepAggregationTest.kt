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
}
