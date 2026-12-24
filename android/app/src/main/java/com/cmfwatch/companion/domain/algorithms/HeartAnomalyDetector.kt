package com.cmfwatch.companion.domain.algorithms

import com.cmfwatch.companion.domain.models.HeartRateSample
import com.cmfwatch.companion.domain.models.SleepSession
import com.cmfwatch.companion.domain.models.StepInterval
import com.cmfwatch.companion.storage.SavedWorkout
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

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

enum class HeartAnomalyConfidence {
    MODERATE,
    HIGH
}

enum class HeartAnomalySensitivity(val code: Int) {
    CONSERVATIVE(0),
    BALANCED(1),
    SENSITIVE(2);

    companion object {
        fun fromCode(code: Int): HeartAnomalySensitivity = entries.firstOrNull { it.code == code } ?: BALANCED
    }
}

data class HeartAnomalyEvent(
    val timestamp: Instant,
    val bpm: Int,
    val kind: HeartAnomalyKind,
    val detail: String,
    val confidence: HeartAnomalyConfidence = HeartAnomalyConfidence.MODERATE,
    val duringSleep: Boolean = false,
    val durationMinutes: Int = 0,
    val key: String = "${kind.name}:${timestamp.epochSecond}"
)

data class HeartAnomalyReport(
    val status: HeartAnomalyStatus,
    val baselineBpm: Int?,
    val quietChecksCount: Int,
    val effectiveHighBpm: Int,
    val effectiveLowBpm: Int,
    val recentEvents: List<HeartAnomalyEvent>,
    val summaryLine: String,
    val awakeBaselineBpm: Int? = baselineBpm,
    val sleepBaselineBpm: Int? = null,
    val dismissedEvents: List<HeartAnomalyEvent> = emptyList(),
    val sensitivity: HeartAnomalySensitivity = HeartAnomalySensitivity.BALANCED
)

/**
 * Context-aware resting optical BPM screening:
 * - Separates awake resting baseline from sleeping baseline so low nocturnal readings don't
 *   depress daytime baselines or skew trend detection.
 * - Filters out active workouts, dynamic post-workout EPOC recovery windows, and brisk step windows.
 * - Scores sustained cluster span/confidence, supports tuning sensitivity, and allows reviewing/dismissing
 *   flagged patterns. Informational wellness screening only; watch hardware lacks ECG/IBI.
 */
object HeartAnomalyDetector {

    private const val STEP_WINDOW_SEC = 15 * 60L
    private const val ACTIVE_STEPS_THRESHOLD = 60
    private const val BRIEF_BURST_WINDOW_SEC = 5 * 60L
    private const val BRIEF_BURST_STEPS_THRESHOLD = 30
    private const val CLUSTER_GAP_SEC = 45 * 60L
    private const val DEDUP_GAP_SEC = 60 * 60L

    private data class ProfileParams(
        val defaultHighBpm: Int,
        val defaultLowBpm: Int,
        val baselineHighOffset: Int,
        val isolatedSpikeMargin: Int,
        val minClusterSamples: Int,
        val minClusterSpanSec: Long,
        val baselineJumpBpm: Int,
        val sleepLowCapBpm: Int
    )

    private fun paramsFor(sensitivity: HeartAnomalySensitivity): ProfileParams = when (sensitivity) {
        HeartAnomalySensitivity.CONSERVATIVE -> ProfileParams(
            defaultHighBpm = 112,
            defaultLowBpm = 38,
            baselineHighOffset = 35,
            isolatedSpikeMargin = 20,
            minClusterSamples = 3,
            minClusterSpanSec = 10 * 60L,
            baselineJumpBpm = 18,
            sleepLowCapBpm = 36
        )
        HeartAnomalySensitivity.BALANCED -> ProfileParams(
            defaultHighBpm = 105,
            defaultLowBpm = 42,
            baselineHighOffset = 30,
            isolatedSpikeMargin = 15,
            minClusterSamples = 2,
            minClusterSpanSec = 0L,
            baselineJumpBpm = 14,
            sleepLowCapBpm = 38
        )
        HeartAnomalySensitivity.SENSITIVE -> ProfileParams(
            defaultHighBpm = 100,
            defaultLowBpm = 45,
            baselineHighOffset = 24,
            isolatedSpikeMargin = 12,
            minClusterSamples = 2,
            minClusterSpanSec = 0L,
            baselineJumpBpm = 10,
            sleepLowCapBpm = 40
        )
    }

    fun analyze(
        hrSamples: List<HeartRateSample>,
        stepIntervals: List<StepInterval>,
        workouts: List<SavedWorkout>,
        sleepSessions: List<SleepSession> = emptyList(),
        reportedRestingBpm: Int? = null,
        highThresholdBpm: Int? = null,
        lowThresholdBpm: Int? = null,
        now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault(),
        sensitivity: HeartAnomalySensitivity = HeartAnomalySensitivity.BALANCED,
        dismissedEventKeys: Set<String> = emptySet()
    ): HeartAnomalyReport {
        val thirtyDaysAgo = now.minusSeconds(30L * 86_400L)
        val sevenDaysAgo = now.minusSeconds(7L * 86_400L)
        val profile = paramsFor(sensitivity)

        val validSamples = hrSamples
            .asSequence()
            .filter { it.bpm in 30..230 }
            .filter { !it.timestamp.isBefore(thirtyDaysAgo) && !it.timestamp.isAfter(now.plusSeconds(300L)) }
            .sortedBy { it.timestamp }
            .toList()

        val quietSamples = validSamples.filter { sample ->
            sample.opcode != "0x00E0" &&
                !isDuringOrRecoveringFromWorkout(sample.timestamp, workouts) &&
                !isActiveStepWindow(sample.timestamp, stepIntervals)
        }

        val awakeQuiet = quietSamples.filter { !isSleeping(it.timestamp, sleepSessions) }
        val sleepQuiet = quietSamples.filter { isSleeping(it.timestamp, sleepSessions) }

        val overallMedian = medianOf(quietSamples.map { it.bpm })
        val awakeMedian = medianOf(awakeQuiet.map { it.bpm }, minCount = 5)
        val sleepMedian = medianOf(sleepQuiet.map { it.bpm }, minCount = 4)

        val reportedValid = reportedRestingBpm?.takeIf { it in 35..120 }
        val baselineBpm = awakeMedian ?: overallMedian ?: reportedValid
        val awakeBaselineBpm = awakeMedian ?: reportedValid ?: overallMedian

        val configuredHigh = highThresholdBpm?.takeIf { it > 0 } ?: profile.defaultHighBpm
        val configuredLow = lowThresholdBpm?.takeIf { it > 0 } ?: profile.defaultLowBpm
        val effectiveHigh = (awakeBaselineBpm?.let { maxOf(configuredHigh, it + profile.baselineHighOffset) } ?: configuredHigh)
            .coerceIn(95, 165)
        val effectiveLow = configuredLow.coerceIn(32, 55)

        val recentQuiet = quietSamples.filter { !it.timestamp.isBefore(sevenDaysAgo) }
        val events = mutableListOf<HeartAnomalyEvent>()

        // 1. Sustained or marked high BPM while inactive
        val highCandidates = recentQuiet.filter { it.bpm >= effectiveHigh }
        events += collapseClusters(highCandidates) { cluster ->
            val peak = cluster.maxBy { it.bpm }
            val spanSec = (cluster.last().timestamp.epochSecond - cluster.first().timestamp.epochSecond).coerceAtLeast(0L)
            val spanMin = (spanSec / 60L).toInt()
            val asleep = isSleeping(peak.timestamp, sleepSessions)
            val sustainedMatch = cluster.size >= profile.minClusterSamples && spanSec >= profile.minClusterSpanSec
            val isolatedSpike = peak.bpm >= effectiveHigh + profile.isolatedSpikeMargin
            if (!sustainedMatch && !isolatedSpike) null else {
                val confidence = if (cluster.size >= 3 || spanSec >= 10 * 60L || peak.bpm >= effectiveHigh + 20) {
                    HeartAnomalyConfidence.HIGH
                } else {
                    HeartAnomalyConfidence.MODERATE
                }
                val stateLabel = if (asleep) "during sleep" else "while awake at rest"
                val detail = if (cluster.size >= 2) {
                    val spanSuffix = if (spanMin >= 1) " over ${spanMin}m" else ""
                    "${cluster.size} readings$spanSuffix $stateLabel >= $effectiveHigh bpm"
                } else {
                    "Isolated spike >= ${effectiveHigh + profile.isolatedSpikeMargin} bpm $stateLabel"
                }
                HeartAnomalyEvent(
                    timestamp = peak.timestamp,
                    bpm = peak.bpm,
                    kind = HeartAnomalyKind.HIGH_AT_REST,
                    detail = detail,
                    confidence = confidence,
                    duringSleep = asleep,
                    durationMinutes = spanMin
                )
            }
        }

        // 2. Sustained or marked low BPM while inactive (guard against normal sleep dips)
        val lowCandidates = recentQuiet.filter { sample ->
            val asleep = isSleeping(sample.timestamp, sleepSessions)
            val threshold = if (asleep && lowThresholdBpm == null) {
                minOf(effectiveLow, profile.sleepLowCapBpm)
            } else {
                effectiveLow
            }
            sample.bpm <= threshold
        }
        events += collapseClusters(lowCandidates) { cluster ->
            val trough = cluster.minBy { it.bpm }
            val spanSec = (cluster.last().timestamp.epochSecond - cluster.first().timestamp.epochSecond).coerceAtLeast(0L)
            val spanMin = (spanSec / 60L).toInt()
            val asleep = isSleeping(trough.timestamp, sleepSessions)
            val sustainedMatch = cluster.size >= profile.minClusterSamples || (cluster.size >= 2 && sensitivity != HeartAnomalySensitivity.CONSERVATIVE)
            val severeDip = trough.bpm <= 35
            if (!sustainedMatch && !severeDip) null else {
                val confidence = if (cluster.size >= 3 || spanSec >= 10 * 60L || severeDip) {
                    HeartAnomalyConfidence.HIGH
                } else {
                    HeartAnomalyConfidence.MODERATE
                }
                val stateLabel = if (asleep) "during sleep" else "while awake at rest"
                val detail = if (cluster.size >= 2) {
                    val spanSuffix = if (spanMin >= 1) " over ${spanMin}m" else ""
                    "${cluster.size} readings$spanSuffix $stateLabel <= $effectiveLow bpm"
                } else {
                    "Marked low reading ($stateLabel)"
                }
                HeartAnomalyEvent(
                    timestamp = trough.timestamp,
                    bpm = trough.bpm,
                    kind = HeartAnomalyKind.LOW_AT_REST,
                    detail = detail,
                    confidence = confidence,
                    duringSleep = asleep,
                    durationMinutes = spanMin
                )
            }
        }

        // 3. Today's awake resting trend shift relative to personal awake baseline
        val todayRefBaseline = awakeBaselineBpm
        val recentAwake = recentQuiet.filter { !isSleeping(it.timestamp, sleepSessions) }
        if (todayRefBaseline != null && recentAwake.size >= 8) {
            val today: LocalDate = now.atZone(zone).toLocalDate()
            val todayAwake = recentAwake.filter { it.timestamp.atZone(zone).toLocalDate() == today }
            if (todayAwake.size >= 4) {
                val todayMedian = medianOf(todayAwake.map { it.bpm }, minCount = 4)
                if (todayMedian != null) {
                    val jump = todayMedian - todayRefBaseline
                    if (jump >= profile.baselineJumpBpm) {
                        events += HeartAnomalyEvent(
                            timestamp = todayAwake.last().timestamp,
                            bpm = todayMedian,
                            kind = HeartAnomalyKind.BASELINE_ELEVATED,
                            detail = "+$jump bpm above your $todayRefBaseline bpm awake baseline",
                            confidence = if (jump >= profile.baselineJumpBpm + 6) HeartAnomalyConfidence.HIGH else HeartAnomalyConfidence.MODERATE,
                            duringSleep = false,
                            durationMinutes = 0
                        )
                    }
                }
            }
        }

        val deduped = deduplicateEvents(events.sortedByDescending { it.timestamp })
        val activeEvents = deduped.filter { it.key !in dismissedEventKeys }
        val dismissedEvents = deduped.filter { it.key in dismissedEventKeys }

        val status = when {
            activeEvents.isNotEmpty() -> HeartAnomalyStatus.ATTENTION
            quietSamples.size < 5 && baselineBpm == null -> HeartAnomalyStatus.COLLECTING_BASELINE
            else -> HeartAnomalyStatus.NORMAL
        }

        val summaryLine = when (status) {
            HeartAnomalyStatus.COLLECTING_BASELINE ->
                "Collecting quiet-state baseline (${quietSamples.size}/5 checks)"
            HeartAnomalyStatus.NORMAL ->
                awakeBaselineBpm?.let { "No unusual resting spikes · Awake baseline $it bpm" }
                    ?: "No unusual resting spikes in the last 7 days"
            HeartAnomalyStatus.ATTENTION -> {
                val count = activeEvents.size
                "$count unusual resting ${if (count == 1) "pattern" else "patterns"} flagged in 7d"
            }
        }

        return HeartAnomalyReport(
            status = status,
            baselineBpm = baselineBpm,
            quietChecksCount = recentQuiet.size,
            effectiveHighBpm = effectiveHigh,
            effectiveLowBpm = effectiveLow,
            recentEvents = activeEvents,
            summaryLine = summaryLine,
            awakeBaselineBpm = awakeBaselineBpm,
            sleepBaselineBpm = sleepMedian,
            dismissedEvents = dismissedEvents,
            sensitivity = sensitivity
        )
    }

    private fun medianOf(values: List<Int>, minCount: Int = 6): Int? {
        if (values.size < minCount) return null
        val sorted = values.sorted()
        return sorted[sorted.size / 2]
    }

    private fun isDuringOrRecoveringFromWorkout(ts: Instant, workouts: List<SavedWorkout>): Boolean {
        return workouts.any { workout ->
            val durSec = if (workout.durationSeconds > 0) {
                workout.durationSeconds.toLong()
            } else {
                workout.durationMinutes * 60L
            }.coerceAtLeast(60L)
            val strenuous = durSec >= 20 * 60L || workout.avgHr >= 135 || workout.maxHr >= 155
            val recoveryTailSec = if (strenuous) 25 * 60L else 12 * 60L
            val start = workout.startTime.minusSeconds(300L)
            val end = workout.startTime.plusSeconds(durSec + recoveryTailSec)
            !ts.isBefore(start) && !ts.isAfter(end)
        }
    }

    private fun isActiveStepWindow(ts: Instant, intervals: List<StepInterval>): Boolean {
        val windowStart = ts.minusSeconds(STEP_WINDOW_SEC)
        val windowEnd = ts.plusSeconds(STEP_WINDOW_SEC)
        val burstStart = ts.minusSeconds(BRIEF_BURST_WINDOW_SEC)
        val burstEnd = ts.plusSeconds(BRIEF_BURST_WINDOW_SEC)
        var nearbySteps = 0
        var burstSteps = 0
        for (interval in intervals) {
            if (!interval.timestamp.isBefore(windowStart) && !interval.timestamp.isAfter(windowEnd)) {
                nearbySteps += interval.steps
                if (!interval.timestamp.isBefore(burstStart) && !interval.timestamp.isAfter(burstEnd)) {
                    burstSteps += interval.steps
                }
            }
        }
        return nearbySteps > ACTIVE_STEPS_THRESHOLD || burstSteps > BRIEF_BURST_STEPS_THRESHOLD
    }

    private fun isSleeping(ts: Instant, sleepSessions: List<SleepSession>): Boolean {
        return sleepSessions.any { session ->
            !ts.isBefore(session.startTime) && !ts.isAfter(session.endTime)
        }
    }

    private fun collapseClusters(
        samples: List<HeartRateSample>,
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
                    abs(existing.timestamp.epochSecond - event.timestamp.epochSecond) < DEDUP_GAP_SEC
            }
            if (!duplicate) kept += event
        }
        return kept
    }
}
