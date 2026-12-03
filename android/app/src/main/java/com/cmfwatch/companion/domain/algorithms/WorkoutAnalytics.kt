package com.cmfwatch.companion.domain.algorithms

import com.cmfwatch.companion.domain.models.HeartRateSample
import com.cmfwatch.companion.domain.models.WorkoutGpsPoint
import com.cmfwatch.companion.storage.SavedWorkout
import java.time.Duration
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt

enum class HrZone(val label: String) {
    LIMIT("Limit"),
    ANAEROBIC("Anaerobic Endurance"),
    AEROBIC("Aerobic Endurance"),
    FAT_BURNING("Fat Burning"),
    WARMUP("Warmup")
}

data class WorkoutPhysiology(
    val samplesInWorkout: List<HeartRateSample>,
    val zoneSeconds: Map<HrZone, Int?>,
    val trainingLoad: Int?,
    val recoveryHours: Double?,
    val activeScore: Int?,
    val warmupFromWatch: Boolean = false,
    val trainingLoadFromWatch: Boolean = false
)

/**
 * Pure analytics for recorded workouts:
 * - Resolves average and max HR from watch summary fields plus in-window HR samples.
 * - Prefers verified Watch Pro 2 54-byte 0x0057 fields (`watchTrainingLoad`, `watchWarmupMinutes`)
 *   when present, and computes remaining HR zone durations, Banister TRIMP Training Load,
 *   Recovery Hours, and Active Score strictly from recorded workout HR samples (returns `null`
 *   when neither watch fields nor HR samples exist — never fabricates telemetry).
 */
object WorkoutAnalytics {

    data class ResolvedHr(val avgHr: Int?, val maxHr: Int?)

    private const val DEFAULT_MAX_HR_BPM = 200
    private const val DEFAULT_RESTING_HR_BPM = 68
    private const val MAX_SAMPLE_SPAN_SEC = 60L

    fun resolveHr(workout: SavedWorkout, hrSamples: List<HeartRateSample>): ResolvedHr {
        val inWindow = samplesForWorkout(workout, hrSamples)
        val avg = workout.avgHr.takeIf { it > 0 }
            ?: inWindow.takeIf { it.isNotEmpty() }?.map { it.bpm }?.average()?.roundToInt()
        val max = workout.maxHr.takeIf { it > 0 }
            ?: inWindow.maxOfOrNull { it.bpm }
        return ResolvedHr(avgHr = avg, maxHr = max)
    }

    fun samplesForWorkout(
        workout: SavedWorkout,
        hrSamples: List<HeartRateSample>
    ): List<HeartRateSample> {
        val durSec = effectiveDurationSec(workout)
        val windowStart = workout.startTime.minusSeconds(10)
        val windowEnd = workout.startTime.plusSeconds(durSec + 10)
        return hrSamples
            .filter { !it.timestamp.isBefore(windowStart) && !it.timestamp.isAfter(windowEnd) }
            .distinctBy { it.timestamp }
            .sortedBy { it.timestamp }
    }

    fun gpsForWorkout(
        workout: SavedWorkout,
        gpsPoints: List<WorkoutGpsPoint>
    ): List<WorkoutGpsPoint> {
        val durSec = effectiveDurationSec(workout)
        val windowStart = workout.startTime.minusSeconds(15)
        val windowEnd = workout.startTime.plusSeconds(durSec + 15)
        return gpsPoints
            .filter { !it.timestamp.isBefore(windowStart) && !it.timestamp.isAfter(windowEnd) }
            .distinctBy { it.timestamp }
            .sortedBy { it.timestamp }
    }

    /**
     * Combines watch-reported 54-byte 0x0057 metrics (`watchWarmupMinutes`, `watchTrainingLoad`)
     * with HR zone distribution, Banister TRIMP Training Load, Recovery Time, and Active Score
     * derived from recorded HR readings during [workout]. Returns `null` when neither watch
     * metrics nor HR readings exist.
     */
    fun analyzePhysiology(
        workout: SavedWorkout,
        hrSamples: List<HeartRateSample>,
        restingHeartRate: Int? = null
    ): WorkoutPhysiology? {
        val inWindow = samplesForWorkout(workout, hrSamples)
        val hasWatchWarmup = workout.watchWarmupMinutes != null
        val hasWatchLoad = workout.watchTrainingLoad != null
        if (inWindow.isEmpty() && !hasWatchWarmup && !hasWatchLoad) return null

        val durSec = effectiveDurationSec(workout).coerceAtLeast(1L)
        var computedZones: Map<HrZone, Int>? = null
        var computedLoad: Int? = null
        var computedRecovery: Double? = null
        var computedActive: Int? = null

        if (inWindow.isNotEmpty()) {
            val maxSampleHr = max(workout.maxHr, inWindow.maxOf { it.bpm })
            val maxHrRef = max(DEFAULT_MAX_HR_BPM, maxSampleHr)
            val restHrRef = (restingHeartRate?.takeIf { it in 35..110 } ?: DEFAULT_RESTING_HR_BPM)
                .coerceAtMost(maxHrRef - 30)

            val zoneAcc = LinkedHashMap<HrZone, Long>(5).apply {
                HrZone.entries.forEach { put(it, 0L) }
            }

            var trimpSum = 0.0
            val workoutEnd = workout.startTime.plusSeconds(durSec)

            for (i in inWindow.indices) {
                val curr = inWindow[i]
                val prevMid = if (i == 0) {
                    curr.timestamp.minusSeconds(
                        Duration.between(workout.startTime, curr.timestamp).seconds.coerceIn(0L, 15L)
                    )
                } else {
                    val halfGap = (Duration.between(inWindow[i - 1].timestamp, curr.timestamp).seconds / 2L)
                        .coerceIn(0L, MAX_SAMPLE_SPAN_SEC / 2L)
                    curr.timestamp.minusSeconds(halfGap)
                }
                val nextMid = if (i == inWindow.lastIndex) {
                    val tail = Duration.between(curr.timestamp, workoutEnd).seconds.coerceIn(0L, 15L)
                    curr.timestamp.plusSeconds(if (inWindow.size == 1) durSec.coerceAtMost(MAX_SAMPLE_SPAN_SEC) else tail.coerceAtLeast(1L))
                } else {
                    val halfGap = (Duration.between(curr.timestamp, inWindow[i + 1].timestamp).seconds / 2L)
                        .coerceIn(1L, MAX_SAMPLE_SPAN_SEC / 2L)
                    curr.timestamp.plusSeconds(halfGap)
                }

                val stepSec = Duration.between(prevMid, nextMid).seconds.coerceIn(1L, MAX_SAMPLE_SPAN_SEC)

                classifyZone(curr.bpm, maxHrRef)?.let { zone ->
                    zoneAcc[zone] = (zoneAcc[zone] ?: 0L) + stepSec
                }

                val hrr = ((curr.bpm - restHrRef).toDouble() / (maxHrRef - restHrRef).toDouble())
                    .coerceIn(0.0, 1.0)
                if (hrr > 0.0) {
                    val stepMin = stepSec / 60.0
                    trimpSum += stepMin * hrr * 0.64 * exp(1.92 * hrr)
                }
            }

            val rawTotalZoneSec = zoneAcc.values.sum()
            val scale = if (rawTotalZoneSec > durSec && rawTotalZoneSec > 0L) {
                durSec.toDouble() / rawTotalZoneSec.toDouble()
            } else {
                1.0
            }

            val hrZoneMap = LinkedHashMap<HrZone, Int>(5)
            HrZone.entries.forEach { zone ->
                hrZoneMap[zone] = ((zoneAcc[zone] ?: 0L) * scale).roundToInt().coerceAtLeast(0)
            }
            computedZones = hrZoneMap

            val load = if (trimpSum < 1.0) 0 else trimpSum.roundToInt()
            computedLoad = load
            computedRecovery = if (load == 0) {
                0.0
            } else {
                ((trimpSum * 0.35 * 10.0).roundToInt() / 10.0).coerceIn(0.5, 96.0)
            }

            val weightedZoneMin =
                (hrZoneMap[HrZone.WARMUP] ?: 0) / 60.0 * 0.5 +
                    (hrZoneMap[HrZone.FAT_BURNING] ?: 0) / 60.0 * 1.0 +
                    (hrZoneMap[HrZone.AEROBIC] ?: 0) / 60.0 * 2.0 +
                    (hrZoneMap[HrZone.ANAEROBIC] ?: 0) / 60.0 * 3.0 +
                    (hrZoneMap[HrZone.LIMIT] ?: 0) / 60.0 * 4.0
            computedActive = weightedZoneMin.toInt().coerceAtLeast(0)
        }

        val mergedZones = LinkedHashMap<HrZone, Int?>(5)
        HrZone.entries.forEach { zone ->
            mergedZones[zone] = when {
                zone == HrZone.WARMUP && workout.watchWarmupMinutes != null ->
                    workout.watchWarmupMinutes * 60
                computedZones != null -> computedZones[zone]
                else -> null
            }
        }

        return WorkoutPhysiology(
            samplesInWorkout = inWindow,
            zoneSeconds = mergedZones,
            trainingLoad = workout.watchTrainingLoad ?: computedLoad,
            recoveryHours = computedRecovery,
            activeScore = computedActive,
            warmupFromWatch = hasWatchWarmup,
            trainingLoadFromWatch = hasWatchLoad
        )
    }

    fun classifyZone(bpm: Int, maxHrRef: Int = DEFAULT_MAX_HR_BPM): HrZone? {
        val warmupFloor = (maxHrRef * 0.50).roundToInt() + 1 // strictly > 50% (e.g. 101+ bpm at 200 max)
        val fatFloor = (maxHrRef * 0.60).roundToInt() + 1
        val aerobicFloor = (maxHrRef * 0.70).roundToInt() + 1
        val anaerobicFloor = (maxHrRef * 0.80).roundToInt() + 1
        val limitFloor = (maxHrRef * 0.90).roundToInt() + 1
        return when {
            bpm >= limitFloor -> HrZone.LIMIT
            bpm >= anaerobicFloor -> HrZone.ANAEROBIC
            bpm >= aerobicFloor -> HrZone.AEROBIC
            bpm >= fatFloor -> HrZone.FAT_BURNING
            bpm >= warmupFloor -> HrZone.WARMUP
            else -> null
        }
    }

    fun formatZoneDuration(seconds: Int): String {
        val clamped = seconds.coerceAtLeast(0)
        val mins = clamped / 60
        val secs = clamped % 60
        return "%02d:%02d".format(mins, secs)
    }

    private fun effectiveDurationSec(workout: SavedWorkout): Long =
        if (workout.durationSeconds > 0) workout.durationSeconds.toLong() else workout.durationMinutes * 60L
}
