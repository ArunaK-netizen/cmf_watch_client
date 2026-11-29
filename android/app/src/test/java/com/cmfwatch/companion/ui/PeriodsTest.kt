package com.cmfwatch.companion.ui

import com.cmfwatch.companion.ui.vitals.Period
import com.cmfwatch.companion.ui.vitals.Window
import com.cmfwatch.companion.ui.vitals.aggregate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class PeriodsTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 11, 29)

    @Test
    fun dayWindowHasHourlyBuckets() {
        val w = Window.of(Period.DAY, 0, zone, today)
        assertEquals(24, w.buckets)
        assertEquals("Today", w.title)
        val t = today.atTime(14, 30).atZone(zone).toInstant()
        assertEquals(14, w.bucketOf(t, zone))
        assertNull(w.bucketOf(today.minusDays(1).atTime(23, 0).atZone(zone).toInstant(), zone))
        assertEquals("12 AM", w.labels[0])
        assertEquals("6 PM", w.labels[18])
        assertEquals("18", Window.of(Period.DAY, 0, zone, today, is24h = true).labels[18])
    }

    @Test
    fun weekEndsTodayAndSteppingBackMovesSevenDays() {
        val w = Window.of(Period.WEEK, 0, zone, today)
        assertEquals(7, w.buckets)
        assertEquals(today, w.days.last())
        assertEquals(today.minusDays(6), w.days.first())
        val prev = Window.of(Period.WEEK, -1, zone, today)
        assertEquals(today.minusDays(7), prev.days.last())
    }

    @Test
    fun monthLabelsMarkTheNewestDay() {
        val w = Window.of(Period.MONTH, 0, zone, today)
        assertEquals(30, w.buckets)
        assertEquals("29", w.labels.last())
        assertEquals(5, w.labels.count { it != null }) // indices 29, 22, 15, 8, 1
    }

    @Test
    fun aggregateTracksMinMaxAndSum() {
        val w = Window.of(Period.DAY, 0, zone, today)
        val at = { h: Int, m: Int -> today.atTime(h, m).atZone(zone).toInstant() }
        val data = listOf(at(9, 0) to 60f, at(9, 30) to 80f, at(10, 0) to 70f)
        val agg = w.aggregate(data, zone, { it.first }, { it.second })
        assertEquals(60f, agg[9]!!.min)
        assertEquals(80f, agg[9]!!.max)
        assertEquals(70f, agg[9]!!.avg)
        assertEquals(1, agg[10]!!.count)
        assertNull(agg[11])
    }
}
