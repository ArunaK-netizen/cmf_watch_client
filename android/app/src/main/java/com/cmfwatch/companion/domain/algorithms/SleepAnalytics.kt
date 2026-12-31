package com.cmfwatch.companion.domain.algorithms

import com.cmfwatch.companion.domain.models.HeartRateSample
import com.cmfwatch.companion.domain.models.SleepSession
import com.cmfwatch.companion.domain.models.SleepStage
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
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

    data class DaySleepSummary(
        val date: LocalDate,
        val sessions: List<SleepSession>,
        val mainSession: SleepSession?,
        val naps: List<SleepSession>,
        val totalSleepMinutes: Int,
        val mainSleepMinutes: Int,
        val napMinutes: Int,
        val totalTimeInBedMinutes: Int,
        val stages: StageTotals?,
        val efficiencyPercent: Int?,
        val avgSleepingHr: Int?,
        val lowestSleepingHr: Int?,
        val sleepingHrSamples: List<HeartRateSample>
    )

    private const val MAX_NAP_MINUTES = 180
    private val NAP_WINDOW_START: LocalTime = LocalTime.of(9, 0)
    private val NAP_WINDOW_END: LocalTime = LocalTime.of(22, 0)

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
            .sortedWith(
                compareBy<SleepSession> { it.startTime }
                    .thenByDescending { it.endTime }
                    .thenByDescending { it.totalSleepMinutes }
            )
            .distinctBy { it.startTime }
            .sortedBy { it.endTime }

    /** Latest valid sleep session regardless of calendar date. */
    fun latestNight(sessions: List<SleepSession>): SleepSession? =
        orderedNights(sessions).lastOrNull()

    /**
     * Primary (longest, tie-broken by latest wake) valid sleep session whose wake-up date equals [date] in [zone].
     */
    fun sessionForWakeDate(
        sessions: List<SleepSession>,
        date: LocalDate,
        zone: ZoneId = ZoneId.systemDefault()
    ): SleepSession? = sessionsForWakeDate(sessions, date, zone)
        .maxWithOrNull(compareBy<SleepSession> { it.totalSleepMinutes }.thenBy { it.endTime })

    /** All valid sleep sessions whose wake-up date equals [date] in [zone], chronological. */
    fun sessionsForWakeDate(
        sessions: List<SleepSession>,
        date: LocalDate,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<SleepSession> = orderedNights(sessions)
        .filter { it.endTime.atZone(zone).toLocalDate() == date }
        .sortedBy { it.startTime }

    /** Combined asleep minutes across all sessions (night sleep + naps) waking up on [date]. */
    fun totalSleepMinutesForWakeDate(
        sessions: List<SleepSession>,
        date: LocalDate,
        zone: ZoneId = ZoneId.systemDefault()
    ): Int? {
        val daySessions = sessionsForWakeDate(sessions, date, zone)
        if (daySessions.isEmpty()) return null
        return daySessions.sumOf { it.totalSleepMinutes }
    }

    /**
     * Sums stage totals across multiple sessions on the same day. Returns null when none of the
     * sessions carry stage breakdowns.
     */
    fun combinedStageTotals(sessions: List<SleepSession>): StageTotals? {
        val perSession = sessions.mapNotNull(::stageTotals)
        if (perSession.isEmpty()) return null
        return StageTotals(
            deepMinutes = perSession.sumOf { it.deepMinutes },
            lightMinutes = perSession.sumOf { it.lightMinutes },
            remMinutes = perSession.sumOf { it.remMinutes },
            awakeMinutes = perSession.sumOf { it.awakeMinutes }
        )
    }

    /**
     * Classifies a short (< 3h) daytime rest or secondary short rest alongside a full night's sleep
     * on the same wake day as a nap.
     */
    fun isNap(
        session: SleepSession,
        sameDaySessions: List<SleepSession> = emptyList(),
        zone: ZoneId = ZoneId.systemDefault()
    ): Boolean {
        if (session.totalSleepMinutes <= 0 || session.totalSleepMinutes >= MAX_NAP_MINUTES) return false
        val startZoned = session.startTime.atZone(zone)
        val endZoned = session.endTime.atZone(zone)
        val sameDay = startZoned.toLocalDate() == endZoned.toLocalDate()
        val isDaytime = sameDay &&
            !startZoned.toLocalTime().isBefore(NAP_WINDOW_START) &&
            !endZoned.toLocalTime().isAfter(NAP_WINDOW_END)
        if (isDaytime) return true
        val primary = sameDaySessions.maxWithOrNull(compareBy<SleepSession> { it.totalSleepMinutes }.thenBy { it.endTime })
        return primary != null &&
            primary.startTime != session.startTime &&
            primary.totalSleepMinutes >= MAX_NAP_MINUTES &&
            (sameDay || !startZoned.toLocalTime().isBefore(LocalTime.of(6, 0)))
    }

    fun summarizeDay(
        sessionsOnDate: List<SleepSession>,
        date: LocalDate,
        hrSamples: List<HeartRateSample>,
        zone: ZoneId = ZoneId.systemDefault()
    ): DaySleepSummary? {
        val ordered = sessionsOnDate
            .filter { it.endTime.isAfter(it.startTime) && it.totalSleepMinutes > 0 }
            .distinctBy { it.startTime }
            .sortedBy { it.startTime }
        if (ordered.isEmpty()) return null

        val naps = ordered.filter { isNap(it, ordered, zone) }
        val nonNaps = ordered.filterNot { isNap(it, ordered, zone) }
        val mainSession = nonNaps.maxWithOrNull(compareBy<SleepSession> { it.totalSleepMinutes }.thenBy { it.endTime })
        val totalAsleep = ordered.sumOf { it.totalSleepMinutes }
        val napMinutes = naps.sumOf { it.totalSleepMinutes }
        val mainSleepMinutes = totalAsleep - napMinutes
        val totalInBed = ordered.sumOf(::timeInBedMinutes)
        val efficiency = if (totalInBed > 0 && totalAsleep > 0) {
            ((totalAsleep.toFloat() / totalInBed) * 100f).roundToInt().coerceIn(0, 100)
        } else null

        val sleepingHr = hrSamples
            .filter { s -> ordered.any { !s.timestamp.isBefore(it.startTime) && !s.timestamp.isAfter(it.endTime) } }
            .distinctBy { it.timestamp }
            .sortedBy { it.timestamp }

        return DaySleepSummary(
            date = date,
            sessions = ordered,
            mainSession = mainSession,
            naps = naps,
            totalSleepMinutes = totalAsleep,
            mainSleepMinutes = mainSleepMinutes,
            napMinutes = napMinutes,
            totalTimeInBedMinutes = totalInBed,
            stages = combinedStageTotals(ordered),
            efficiencyPercent = efficiency,
            avgSleepingHr = sleepingHr.takeIf { it.isNotEmpty() }?.map { it.bpm }?.average()?.roundToInt(),
            lowestSleepingHr = sleepingHr.minOfOrNull { it.bpm },
            sleepingHrSamples = sleepingHr
        )
    }

    /** Daily sleep summaries (night sleep + naps summed per wake date), chronological oldest-first. */
    fun daySummaries(
        sessions: List<SleepSession>,
        hrSamples: List<HeartRateSample> = emptyList(),
        zone: ZoneId = ZoneId.systemDefault()
    ): List<DaySleepSummary> = orderedNights(sessions)
        .groupBy { it.endTime.atZone(zone).toLocalDate() }
        .toSortedMap()
        .mapNotNull { (date, list) -> summarizeDay(list, date, hrSamples, zone) }

    fun dailyTrend(days: List<DaySleepSummary>, zone: ZoneId = ZoneId.systemDefault()): Trend {
        if (days.isEmpty()) return Trend(0, null, null, null)
        val avg = days.map { it.totalSleepMinutes }.average().roundToInt()
        val mainNights = days.mapNotNull { it.mainSession }
        val bedtimeSd = if (mainNights.size >= 3) {
            stdDev(mainNights.map { noonAnchoredMinutes(it.startTime.atZone(zone).toLocalTime().toSecondOfDay() / 60) })
        } else null
        val wakeSd = if (mainNights.size >= 3) {
            stdDev(mainNights.map { (it.endTime.atZone(zone).toLocalTime().toSecondOfDay() / 60).toDouble() })
        } else null
        return Trend(days.size, avg, bedtimeSd, wakeSd)
    }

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
