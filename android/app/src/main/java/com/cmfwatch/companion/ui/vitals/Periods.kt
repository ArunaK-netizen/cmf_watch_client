package com.cmfwatch.companion.ui.vitals

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

enum class Period(val short: String) { DAY("D"), WEEK("W"), MONTH("M") }

/**
 * One time window shown on a detail chart: [start, end) split into [buckets] equal slots
 * (hours for a day, days for a week or month). [offset] 0 is the current window, -1 the one
 * before, and so on.
 */
data class Window(
    val period: Period,
    val start: Instant,
    val end: Instant,
    val days: List<LocalDate>,
    val title: String,
    val labels: List<String?>
) {
    val buckets: Int get() = if (period == Period.DAY) 24 else days.size

    fun bucketOf(t: Instant, zone: ZoneId): Int? {
        if (t.isBefore(start) || !t.isBefore(end)) return null
        val z = t.atZone(zone)
        return if (period == Period.DAY) z.hour else days.indexOf(z.toLocalDate()).takeIf { it >= 0 }
    }

    companion object {
        private val dayTitle = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.getDefault())
        private val shortDay = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())

        fun of(period: Period, offset: Int, zone: ZoneId = ZoneId.systemDefault(), today: LocalDate = LocalDate.now(zone), is24h: Boolean = false): Window =
            when (period) {
                Period.DAY -> {
                    val day = today.plusDays(offset.toLong())
                    Window(
                        period,
                        day.atStartOfDay(zone).toInstant(),
                        day.plusDays(1).atStartOfDay(zone).toInstant(),
                        listOf(day),
                        when (offset) { 0 -> "Today"; -1 -> "Yesterday"; else -> day.format(dayTitle) },
                        (0 until 24).map { h -> if (h % 6 == 0) hourLabel(h, is24h) else null }
                    )
                }
                Period.WEEK -> {
                    val last = today.plusDays(7L * offset)
                    val days = (6 downTo 0).map { last.minusDays(it.toLong()) }
                    Window(
                        period,
                        days.first().atStartOfDay(zone).toInstant(),
                        last.plusDays(1).atStartOfDay(zone).toInstant(),
                        days,
                        rangeTitle(days.first(), days.last()),
                        days.map { it.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()) }
                    )
                }
                Period.MONTH -> {
                    val last = today.plusDays(30L * offset)
                    val days = (29 downTo 0).map { last.minusDays(it.toLong()) }
                    Window(
                        period,
                        days.first().atStartOfDay(zone).toInstant(),
                        last.plusDays(1).atStartOfDay(zone).toInstant(),
                        days,
                        rangeTitle(days.first(), days.last()),
                        // A label every 7 days, counted back from the newest so the latest day is always marked.
                        days.mapIndexed { i, d -> if ((days.lastIndex - i) % 7 == 0) d.dayOfMonth.toString() else null }
                    )
                }
            }

        fun hourLabel(h: Int, is24h: Boolean): String = when {
            is24h -> "%02d".format(h)
            h == 0 -> "12 AM"
            h == 12 -> "12 PM"
            h < 12 -> "$h AM"
            else -> "${h - 12} PM"
        }

        private fun rangeTitle(a: LocalDate, b: LocalDate): String =
            if (a.year == b.year) "${a.format(shortDay)} – ${b.format(shortDay)} ${b.year}"
            else "${a.format(shortDay)} ${a.year} – ${b.format(shortDay)} ${b.year}"
    }
}

/** Per-bucket aggregate of a numeric series. */
data class Agg(val min: Float, val max: Float, val sum: Float, val count: Int) {
    val avg: Float get() = if (count == 0) 0f else sum / count
}

fun <T> Window.aggregate(items: List<T>, zone: ZoneId, time: (T) -> Instant, value: (T) -> Float): List<Agg?> {
    val out = arrayOfNulls<Agg>(buckets)
    items.forEach { item ->
        val b = bucketOf(time(item), zone) ?: return@forEach
        val v = value(item)
        val a = out[b]
        out[b] = if (a == null) Agg(v, v, v, 1) else Agg(minOf(a.min, v), maxOf(a.max, v), a.sum + v, a.count + 1)
    }
    return out.toList()
}
