package com.cmfwatch.companion.domain.algorithms

import com.cmfwatch.companion.domain.models.HeartRateSample
import com.cmfwatch.companion.domain.models.SleepSession
import com.cmfwatch.companion.domain.models.StepInterval
import com.cmfwatch.companion.storage.SavedWorkout
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class HeartAnomalyStatus {
    COLLECTING_BASELINE,
    NORMAL,
    ATTENTION
}

enum class HeartAnomalyKind(val label: String) {
    HIGH_AT_REST("High at rest"),
    LOW_AT_REST("Low at rest"),
    BASELINE_ELEVATED("Elevated resting trend")
}

data class HeartAnomalyEvent(
    val timestamp: Instant,
    val bpm: Int,
    val kind: HeartAnomalyKind,
    val detail: String
)

data class HeartAnomalyReport(
    val status: HeartAnomalyStatus,
    val baselineBpm: Int?,
    val quietChecksCount: Int,
    val effectiveHighBpm: Int,
    val effectiveLowBpm: Int,
    val recentEvents: List<HeartAnomalyEvent>,
    val summaryLine: String
)

/**
 * Screens periodic optical BPM telemetry while the wearer is inactive or resting.
 * Computes personal resting baseline, excludes workouts and active step windows, and flags
 * sustained high/low resting readings or sharp daily resting shifts. Informational only —
 * CMF Watch Pro 2 does not expose ECG electrodes or beat-to-beat IBI telemetry for AFib screening.
 */
object HeartAnomalyDetector {

    private const val STEP_WINDOW_SEC = 15 * 60L
    private const val ACTIVE_STEPS_THRESHOLD = 60
    private const val CLUSTER_GAP_SEC = 45 * 60L
    private const val DEDUP_GAP_SEC = 60 * 60L

    fun analyze(
        hrSamples: List<HeartRateSample>,
        stepIntervals: List<StepInterval>,
        workouts: List<SavedWorkout>,
        sleepSessions: List<SleepSession> = emptyList(),
        reportedRestingBpm: Int? = null,
        highThresholdBpm: Int? = null,
        lowThresholdBpm: Int? = null,
        now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault()
    ): HeartAnomalyReport {
        val thirtyDaysAgo = now.minusSeconds(30L * 86_400L)
        val sevenDaysAgo = now.minusSeconds(7L * 86_400L)

        val validSamples = hrSamples
            .asSequence()
            .filter { it.bpm in 30..230 }
            .filter { !it.timestamp.isBefore(thirtyDaysAgo) && !it.timestamp.isAfter(now.plusSeconds(300L)) }
            .sortedBy { it.timestamp }
            .toList()

        val quietSamples = validSamples.filter { sample ->
            sample.opcode != "0x00E0" &&
                !isDuringWorkout(sample.timestamp, workouts) &&
                !isActiveStepWindow(sample.timestamp, stepIntervals)
        }

        val baselinePool = quietSamples.map { it.bpm }.sorted()
        val baselineBpm = when {
            baselinePool.size >= 6 -> baselinePool[baselinePool.size / 2]
            reportedRestingBpm != null && reportedRestingBpm in 35..120 -> reportedRestingBpm
            else -> null
        }

        val configuredHigh = highThresholdBpm?.takeIf { it > 0 } ?: 105
        val configuredLow = lowThresholdBpm?.takeIf { it > 0 } ?: 42
        val effectiveHigh = (baselineBpm?.let { maxOf(configuredHigh, it + 30) } ?: configuredHigh)
            .coerceIn(95, 160)
        val effectiveLow = configuredLow.coerceIn(32, 55)

        val recentQuiet = quietSamples.filter { !it.timestamp.isBefore(sevenDaysAgo) }
        val events = mutableListOf<HeartAnomalyEvent>()

        // 1. Sustained or marked high BPM at rest
        val highCandidates = recentQuiet.filter { it.bpm >= effectiveHigh }
        events += collapseClusters(highCandidates, pickMax = true) { cluster ->
            val peak = cluster.maxBy { it.bpm }
            val confirmed = cluster.size >= 2 || peak.bpm >= effectiveHigh + 15
            if (!confirmed) null else {
                HeartAnomalyEvent(
                    timestamp = peak.timestamp,
                    bpm = peak.bpm,
                    kind = HeartAnomalyKind.HIGH_AT_REST,
                    detail = if (cluster.size >= 2) {
                        "${cluster.size} resting readings >= $effectiveHigh bpm"
                    } else {
                        "Isolated spike >= ${effectiveHigh + 15} bpm while inactive"
                    }
                )
            }
        }

        // 2. Sustained or marked low BPM at rest (guard against normal nocturnal dips during sleep)
        val lowCandidates = recentQuiet.filter { sample ->
            val threshold = if (isSleeping(sample.timestamp, sleepSessions) && lowThresholdBpm == null) {
                minOf(effectiveLow, 38)
            } else {
                effectiveLow
            }
            sample.bpm <= threshold
        }
        events += collapseClusters(lowCandidates, pickMax = false) { cluster ->
            val trough = cluster.minBy { it.bpm }
            val confirmed = cluster.size >= 2 || trough.bpm <= 35
            if (!confirmed) null else {
                HeartAnomalyEvent(
                    timestamp = trough.timestamp,
                    bpm = trough.bpm,
                    kind = HeartAnomalyKind.LOW_AT_REST,
                    detail = if (cluster.size >= 2) {
                        "${cluster.size} resting readings <= $effectiveLow bpm"
                    } else {
                        "Marked low resting reading while inactive"
                    }
                )
            }
        }

        // 3. Today's resting trend elevation relative to personal baseline
        if (baselineBpm != null && recentQuiet.size >= 8) {
            val today: LocalDate = now.atZone(zone).toLocalDate()
            val todayQuiet = recentQuiet.filter { it.timestamp.atZone(zone).toLocalDate() == today }
            if (todayQuiet.size >= 4) {
                val sortedToday = todayQuiet.map { it.bpm }.sorted()
                val todayMedian = sortedToday[sortedToday.size / 2]
                val jump = todayMedian - baselineBpm
                if (jump >= 14) {
                    events += HeartAnomalyEvent(
                        timestamp = todayQuiet.last().timestamp,
                        bpm = todayMedian,
                        kind = HeartAnomalyKind.BASELINE_ELEVATED,
                        detail = "+$jump bpm above your $baselineBpm bpm resting baseline"
                    )
                }
            }
        }

        val deduped = deduplicateEvents(events.sortedByDescending { it.timestamp })
        val status = when {
            deduped.isNotEmpty() -> HeartAnomalyStatus.ATTENTION
            quietSamples.size < 5 && baselineBpm == null -> HeartAnomalyStatus.COLLECTING_BASELINE
            else -> HeartAnomalyStatus.NORMAL
        }

        val summaryLine = when (status) {
            HeartAnomalyStatus.COLLECTING_BASELINE ->
                "Collecting quiet-state baseline (${quietSamples.size}/5 checks)"
            HeartAnomalyStatus.NORMAL ->
                baselineBpm?.let { "No unusual resting spikes · Baseline $it bpm" }
                    ?: "No unusual resting spikes in the last 7 days"
            HeartAnomalyStatus.ATTENTION -> {
                val count = deduped.size
                "$count unusual resting ${if (count == 1) "pattern" else "patterns"} flagged in 7d"
            }
        }

        return HeartAnomalyReport(
            status = status,
            baselineBpm = baselineBpm,
            quietChecksCount = recentQuiet.size,
            effectiveHighBpm = effectiveHigh,
            effectiveLowBpm = effectiveLow,
            recentEvents = deduped,
            summaryLine = summaryLine
        )
    }

    private fun isDuringWorkout(ts: Instant, workouts: List<SavedWorkout>): Boolean {
        return workouts.any { workout ->
            val durSec = if (workout.durationSeconds > 0) {
                workout.durationSeconds.toLong()
            } else {
                workout.durationMinutes * 60L
            }.coerceAtLeast(60L)
            val start = workout.startTime.minusSeconds(300L)
            val end = workout.startTime.plusSeconds(durSec + 600L)
            !ts.isBefore(start) && !ts.isAfter(end)
        }
    }

    private fun isActiveStepWindow(ts: Instant, intervals: List<StepInterval>): Boolean {
        val windowStart = ts.minusSeconds(STEP_WINDOW_SEC)
        val windowEnd = ts.plusSeconds(STEP_WINDOW_SEC)
        val nearbySteps = intervals.sumOf { interval ->
            if (!interval.timestamp.isBefore(windowStart) && !interval.timestamp.isAfter(windowEnd)) {
                interval.steps
            } else {
                0
            }
        }
        return nearbySteps > ACTIVE_STEPS_THRESHOLD
    }

    private fun isSleeping(ts: Instant, sleepSessions: List<SleepSession>): Boolean {
        return sleepSessions.any { session ->
            !ts.isBefore(session.startTime) && !ts.isAfter(session.endTime)
        }
    }

    private fun collapseClusters(
        samples: List<HeartRateSample>,
        @Suppress("UNUSED_PARAMETER") pickMax: Boolean,
        build: (List<HeartRateSample>) -> HeartAnomalyEvent?
    ): List<HeartAnomalyEvent> {
        if (samples.isEmpty()) return emptyList()
        val result = mutableListOf<HeartAnomalyEvent>()
        var current = mutableListOf(samples.first())
        for (i in 1 until samples.size) {
            val prev = current.last()
            val sample = samples[i]
            if (sample.timestamp.epochSecond - prev.timestamp.epochSecond <= CLUSTER_GAP_SEC) {
                current += sample
            } else {
                build(current)?.let { result += it }
                current = mutableListOf(sample)
            }
        }
        build(current)?.let { result += it }
        return result
    }

    private fun deduplicateEvents(sortedDesc: List<HeartAnomalyEvent>): List<HeartAnomalyEvent> {
        val kept = mutableListOf<HeartAnomalyEvent>()
        for (event in sortedDesc) {
            val duplicate = kept.any { existing ->
                existing.kind == event.kind &&
                    kotlin.math.abs(existing.timestamp.epochSecond - event.timestamp.epochSecond) < DEDUP_GAP_SEC
            }
            if (!duplicate) kept += event
        }
        return kept
    }
}
