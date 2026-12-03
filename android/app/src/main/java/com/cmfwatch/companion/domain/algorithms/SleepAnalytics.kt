package com.cmfwatch.companion.domain.algorithms

import com.cmfwatch.companion.domain.models.HeartRateSample
import com.cmfwatch.companion.domain.models.SleepSession
import com.cmfwatch.companion.domain.models.SleepStage
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pure, deterministic sleep analytics derived only from watch-reported sessions and
 * stored heart-rate samples. Nothing here invents values: when the inputs cannot
 * support a metric it is returned as null so the UI renders "--".
 */
object SleepAnalytics {

    data class StageTotals(
        val deepMinutes: Int,
        val lightMinutes: Int,
        val remMinutes: Int,
        val awakeMinutes: Int
    ) {
        val asleepMinutes: Int get() = deepMinutes + lightMinutes + remMinutes

        fun minutesFor(stage: SleepStage): Int = when (stage) {
            SleepStage.DEEP -> deepMinutes
            SleepStage.LIGHT -> lightMinutes
            SleepStage.REM -> remMinutes
            SleepStage.AWAKE -> awakeMinutes
        }

        /** Share of total asleep time (awake is reported against time in bed instead). */
        fun shareOfSleep(stage: SleepStage): Float? {
            if (stage == SleepStage.AWAKE) return null
            val asleep = asleepMinutes
            return if (asleep > 0) minutesFor(stage).toFloat() / asleep else null
        }
    }

    data class NightSummary(
        val asleepMinutes: Int,
        val timeInBedMinutes: Int,
        /** Asleep / time in bed, 0..100. Null when the session window is invalid. */
        val efficiencyPercent: Int?,
        val stages: StageTotals?,
        val avgSleepingHr: Int?,
        val lowestSleepingHr: Int?,
        val sleepingHrSamples: List<HeartRateSample>
    )

    data class Trend(
        val nights: Int,
        val avgAsleepMinutes: Int?,
        /** Std-dev of bedtimes in minutes; needs >= 3 nights. */
        val bedtimeVariabilityMinutes: Int?,
        /** Std-dev of wake times in minutes; needs >= 3 nights. */
        val wakeVariabilityMinutes: Int?
    )

    fun stageTotals(session: SleepSession): StageTotals? {
        if (session.epochs.isEmpty()) return null
        var deep = 0
        var light = 0
        var rem = 0
        var awake = 0
        session.epochs.forEach { epoch ->
            when (epoch.stage) {
                SleepStage.DEEP -> deep += epoch.durationMinutes
                SleepStage.LIGHT -> light += epoch.durationMinutes
                SleepStage.REM -> rem += epoch.durationMinutes
                SleepStage.AWAKE -> awake += epoch.durationMinutes
            }
        }
        return StageTotals(deep, light, rem, awake)
    }

    fun timeInBedMinutes(session: SleepSession): Int {
        val minutes = Duration.between(session.startTime, session.endTime).toMinutes()
        return minutes.coerceIn(0, 24 * 60L).toInt()
    }

    fun summarize(session: SleepSession, hrSamples: List<HeartRateSample>): NightSummary {
        val inBed = timeInBedMinutes(session)
        val asleep = session.totalSleepMinutes
        val efficiency = if (inBed > 0 && asleep > 0) {
            ((asleep.toFloat() / inBed) * 100f).roundToInt().coerceIn(0, 100)
        } else null

        val sleepingHr = hrSamples
            .filter { !it.timestamp.isBefore(session.startTime) && !it.timestamp.isAfter(session.endTime) }
            .sortedBy { it.timestamp }

        return NightSummary(
            asleepMinutes = asleep,
            timeInBedMinutes = inBed,
            efficiencyPercent = efficiency,
            stages = stageTotals(session),
            avgSleepingHr = sleepingHr.takeIf { it.isNotEmpty() }?.map { it.bpm }?.average()?.roundToInt(),
            lowestSleepingHr = sleepingHr.minOfOrNull { it.bpm },
            sleepingHrSamples = sleepingHr
        )
    }

    /**
     * Chronological, de-duplicated nights (oldest wake-up first). Sessions with a non-positive
     * window or no sleep are dropped since they cannot be rendered meaningfully.
     */
    fun orderedNights(sessions: List<SleepSession>): List<SleepSession> =
        sessions
            .filter { it.endTime.isAfter(it.startTime) && it.totalSleepMinutes > 0 }
            .distinctBy { it.startTime }
            .sortedBy { it.endTime }

    /** Latest valid sleep session regardless of calendar date. */
    fun latestNight(sessions: List<SleepSession>): SleepSession? =
        orderedNights(sessions).lastOrNull()

    /** Latest valid sleep session whose wake-up date equals [date] in [zone]. */
    fun sessionForWakeDate(
        sessions: List<SleepSession>,
        date: LocalDate,
        zone: ZoneId = ZoneId.systemDefault()
    ): SleepSession? = orderedNights(sessions)
        .filter { it.endTime.atZone(zone).toLocalDate() == date }
        .maxWithOrNull(compareBy<SleepSession> { it.endTime }.thenBy { it.totalSleepMinutes })

    /** Latest valid sleep session whose wake-up date is on or after [sinceDate]. */
    fun latestNightSince(
        sessions: List<SleepSession>,
        sinceDate: LocalDate,
        zone: ZoneId = ZoneId.systemDefault()
    ): SleepSession? = orderedNights(sessions)
        .lastOrNull { !it.endTime.atZone(zone).toLocalDate().isBefore(sinceDate) }

    fun shortNightLabel(
        night: SleepSession,
        today: LocalDate = LocalDate.now(ZoneId.systemDefault()),
        zone: ZoneId = ZoneId.systemDefault()
    ): String {
        val wakeDate = night.endTime.atZone(zone).toLocalDate()
        return when (wakeDate) {
            today -> "Today"
            today.minusDays(1) -> "Yesterday"
            else -> wakeDate.format(DateTimeFormatter.ofPattern("MMM d", Locale.getDefault()))
        }
    }

    fun relativeNightLabel(
        night: SleepSession,
        today: LocalDate = LocalDate.now(ZoneId.systemDefault()),
        zone: ZoneId = ZoneId.systemDefault()
    ): String {
        val wakeDate = night.endTime.atZone(zone).toLocalDate()
        return when (wakeDate) {
            today -> "Last night · Today"
            today.minusDays(1) -> "Yesterday · " + wakeDate.format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault()))
            else -> wakeDate.format(DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.getDefault()))
        }
    }

    fun trend(nights: List<SleepSession>, zone: ZoneId = ZoneId.systemDefault()): Trend {
        if (nights.isEmpty()) return Trend(0, null, null, null)
        val avg = nights.map { it.totalSleepMinutes }.average().roundToInt()
        val bedtimeSd = if (nights.size >= 3) {
            stdDev(nights.map { noonAnchoredMinutes(it.startTime.atZone(zone).toLocalTime().toSecondOfDay() / 60) })
        } else null
        val wakeSd = if (nights.size >= 3) {
            stdDev(nights.map { (it.endTime.atZone(zone).toLocalTime().toSecondOfDay() / 60).toDouble() })
        } else null
        return Trend(nights.size, avg, bedtimeSd, wakeSd)
    }

    /**
     * Bedtimes straddle midnight (23:30 vs 00:30 are one hour apart, not 23). Anchoring the
     * clock at noon makes the evening→morning span continuous for the std-dev.
     */
    internal fun noonAnchoredMinutes(minuteOfDay: Int): Double =
        ((minuteOfDay + 12 * 60) % (24 * 60)).toDouble()

    private fun stdDev(values: List<Double>): Int {
        val mean = values.average()
        val variance = values.sumOf { (it - mean) * (it - mean) } / values.size
        return sqrt(variance).roundToInt()
    }
}
