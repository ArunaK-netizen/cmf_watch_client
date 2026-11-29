package com.cmfwatch.companion.ble

import com.cmfwatch.companion.domain.models.CmfSport
import com.cmfwatch.companion.domain.models.HeartRateSample
import com.cmfwatch.companion.domain.models.SleepEpoch
import com.cmfwatch.companion.domain.models.SleepSession
import com.cmfwatch.companion.domain.models.SleepStage
import com.cmfwatch.companion.domain.models.SpO2Sample
import com.cmfwatch.companion.domain.models.StepInterval
import com.cmfwatch.companion.domain.models.StressSample
import com.cmfwatch.companion.storage.SavedWorkout
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Duration
import java.time.Instant

data class BatteryState(
    val level: Int,
    val isCharging: Boolean
)

/**
 * Decoders for CMF Watch telemetry payloads (after framing/decryption).
 *
 * Layouts are cross-checked against the project's Python reference (cmf_watch_client) and
 * Gadgetbridge's independent CMF Watch Pro implementation. All records are little-endian
 * with a u32 epoch-seconds timestamp.
 *
 * Zero-fabrication rule: a decoder never invents a value or a timestamp. Payloads that do
 * not match a known layout yield no samples rather than a guessed reading.
 */
object TelemetryDecoders {

    /** Earliest plausible watch timestamp (2020-09-13); rejects zeroed / garbage records. */
    private const val MIN_EPOCH = 1_600_000_000L

    /** Watch clocks can drift slightly ahead; anything further in the future is garbage. */
    private val MAX_FUTURE_SKEW: Duration = Duration.ofDays(2)

    private fun validTimestamp(epochSec: Long, now: Instant): Instant? {
        if (epochSec < MIN_EPOCH) return null
        val ts = Instant.ofEpochSecond(epochSec)
        return if (ts.isAfter(now.plus(MAX_FUTURE_SKEW))) null else ts
    }

    private fun ByteBuffer.u32(): Long = int.toLong() and 0xFFFFFFFFL
    private fun ByteBuffer.u16(): Int = short.toInt() and 0xFFFF
    private fun ByteBuffer.u8(): Int = get().toInt() and 0xFF
    private fun le(payload: ByteArray): ByteBuffer = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)

    // ---------------------------------------------------------------------------------
    // Battery — BATTERY (0x005C 0x0001): [level: u8, charging: u8]
    // ---------------------------------------------------------------------------------

    fun decodeBattery(payload: ByteArray): BatteryState? {
        if (payload.isEmpty()) return null
        val level = payload[0].toInt() and 0xFF
        if (level > 100) return null
        val charging = payload.size > 1 && payload[1].toInt() != 0
        return BatteryState(level = level, isCharging = charging)
    }

    /**
     * FIRMWARE_VERSION_RET (0xFFFF 0x0006). The Watch Pro 2 sends one byte per version part
     * (e.g. 01 02 07 → "1.2.7"); tolerate an ASCII string too.
     */
    fun decodeFirmwareVersion(payload: ByteArray): String? {
        if (payload.isEmpty()) return null
        val printable = payload.all { it in 0x20..0x7E }
        val text = if (printable && payload.size >= 3) {
            String(payload, Charsets.US_ASCII).trim()
        } else {
            payload.joinToString(".") { (it.toInt() and 0xFF).toString() }
        }
        return text.ifBlank { null }
    }

    // ---------------------------------------------------------------------------------
    // Heart rate — HEART_RATE_MANUAL_AUTO (0x0053) / HEART_RATE_WORKOUT (0x00E0):
    // N x 8 bytes (ts: u32, bpm: u32)
    // ---------------------------------------------------------------------------------

    fun decodeHeartRate(payload: ByteArray, opcode: String = "0x0053", now: Instant = Instant.now()): HeartRateSample? =
        decodeHeartRateBatch(payload, opcode, now).lastOrNull()

    fun decodeHeartRateBatch(payload: ByteArray, opcode: String = "0x0053", now: Instant = Instant.now()): List<HeartRateSample> {
        if (payload.size < 8) return emptyList()
        val buffer = le(payload)
        val samples = ArrayList<HeartRateSample>(payload.size / 8)
        repeat(payload.size / 8) {
            val epochSec = buffer.u32()
            val bpm = buffer.u32()
            val ts = validTimestamp(epochSec, now)
            if (ts != null && bpm in 30..240) {
                samples.add(HeartRateSample(timestamp = ts, bpm = bpm.toInt(), opcode = opcode))
            }
        }
        return samples.sortedBy { it.timestamp }
    }

    /**
     * HEART_RATE_RESTING (0x00DA): 5-byte records (ts: u32, hr: u8) or 8-byte records
     * (ts: u32, hr: u32). The record size is chosen by divisibility, as in the reference.
     */
    fun decodeRestingHeartRateBatch(payload: ByteArray, now: Instant = Instant.now()): List<HeartRateSample> {
        if (payload.isEmpty()) return emptyList()
        val recordSize = when {
            payload.size % 5 == 0 -> 5
            payload.size % 8 == 0 -> 8
            else -> return emptyList()
        }
        val buffer = le(payload)
        val samples = ArrayList<HeartRateSample>(payload.size / recordSize)
        repeat(payload.size / recordSize) {
            val epochSec = buffer.u32()
            val hr = if (recordSize == 5) buffer.u8().toLong() else buffer.u32()
            val ts = validTimestamp(epochSec, now)
            if (ts != null && hr in 30..200) {
                samples.add(HeartRateSample(timestamp = ts, bpm = hr.toInt(), opcode = "0x00DA"))
            }
        }
        return samples.sortedBy { it.timestamp }
    }

    // ---------------------------------------------------------------------------------
    // Activity — ACTIVITY_DATA (0x0056): N x 32 bytes
    // (ts: u32, steps: u32, distance: u32, calories: u32, 16 reserved bytes)
    // ---------------------------------------------------------------------------------

    /**
     * Distance / calorie scale for an activity payload. The protocol spec documents metres and
     * gram-calories; earlier app builds assumed millimetres and centi-kcal. The two
     * interpretations differ by 1000x / 10x, so the ratio to steps identifies the unit
     * unambiguously (a human stride is 0.3–2 m and walking burns ~0.02–0.15 kcal/step).
     */
    internal data class ActivityScale(val metersPerUnit: Float, val kcalPerUnit: Float)

    internal fun inferActivityScale(steps: Long, rawDistance: Long, rawCalories: Long): ActivityScale {
        val metersPerUnit = if (steps > 50 && rawDistance > 0) {
            val perStep = rawDistance.toDouble() / steps
            if (perStep > 50.0) 0.001f else 1f // >50 units/step can only be millimetres
        } else 1f
        val kcalPerUnit = if (steps > 50 && rawCalories > 0) {
            val perStep = rawCalories.toDouble() / steps
            // ~0.02–0.15 kcal/step: centi-kcal gives 2–15 units/step, gram-calories 20–150.
            if (perStep < 17.0) 0.01f else 0.001f
        } else 0.001f
        return ActivityScale(metersPerUnit, kcalPerUnit)
    }

    fun decodeStepInterval(payload: ByteArray, now: Instant = Instant.now()): StepInterval? =
        decodeStepIntervalBatch(payload, now).lastOrNull()

    fun decodeStepIntervalBatch(payload: ByteArray, now: Instant = Instant.now()): List<StepInterval> {
        val recordSize = 32
        if (payload.size < recordSize) return emptyList()
        data class Raw(val ts: Instant, val steps: Long, val dist: Long, val cal: Long)

        val buffer = le(payload)
        val raws = ArrayList<Raw>(payload.size / recordSize)
        repeat(payload.size / recordSize) { i ->
            buffer.position(i * recordSize)
            val epochSec = buffer.u32()
            val steps = buffer.u32()
            val dist = buffer.u32()
            val cal = buffer.u32()
            val ts = validTimestamp(epochSec, now)
            // A 15-minute interval can't plausibly exceed ~5,000 steps; larger values are corrupt.
            if (ts != null && steps <= 50_000) raws.add(Raw(ts, steps, dist, cal))
        }
        if (raws.isEmpty()) return emptyList()

        val scale = inferActivityScale(raws.sumOf { it.steps }, raws.sumOf { it.dist }, raws.sumOf { it.cal })
        return raws.map {
            StepInterval(
                timestamp = it.ts,
                steps = it.steps.toInt(),
                distanceMeters = it.dist * scale.metersPerUnit,
                caloriesKcal = it.cal * scale.kcalPerUnit
            )
        }.sortedBy { it.timestamp }
    }

    // ---------------------------------------------------------------------------------
    // Stress (0x009D) / SpO2 (0x0055): N x 8 bytes (ts: u32, value: u32)
    // ---------------------------------------------------------------------------------

    fun decodeStress(payload: ByteArray, now: Instant = Instant.now()): StressSample? =
        decodeStressBatch(payload, now).lastOrNull()

    fun decodeStressBatch(payload: ByteArray, now: Instant = Instant.now()): List<StressSample> {
        if (payload.size < 8) return emptyList()
        val buffer = le(payload)
        val samples = ArrayList<StressSample>(payload.size / 8)
        repeat(payload.size / 8) {
            val ts = validTimestamp(buffer.u32(), now)
            val score = buffer.u32()
            if (ts != null && score in 1..100) samples.add(StressSample(timestamp = ts, score = score.toInt()))
        }
        return samples.sortedBy { it.timestamp }
    }

    fun decodeSpO2(payload: ByteArray, now: Instant = Instant.now()): SpO2Sample? =
        decodeSpO2Batch(payload, now).lastOrNull()

    fun decodeSpO2Batch(payload: ByteArray, now: Instant = Instant.now()): List<SpO2Sample> {
        if (payload.size < 8) return emptyList()
        val buffer = le(payload)
        val samples = ArrayList<SpO2Sample>(payload.size / 8)
        repeat(payload.size / 8) {
            val ts = validTimestamp(buffer.u32(), now)
            val pct = buffer.u32()
            if (ts != null && pct in 70..100) samples.add(SpO2Sample(timestamp = ts, percentage = pct.toInt()))
        }
        return samples.sortedBy { it.timestamp }
    }

    // ---------------------------------------------------------------------------------
    // Sleep — SLEEP_DATA (0x0058): 18-byte header + N x 8-byte stage records
    // Header: start u32, wake u32, deep_s u16, light_s u16, rem_s u16, awake_s u16, meta u16
    // Stage:  start u32, duration_s u16, stage u16 (1=Deep 2=Light 3=REM, else Awake)
    // Stage durations are seconds (Gadgetbridge expands them in 60 s steps).
    // ---------------------------------------------------------------------------------

    fun decodeSleepData(payload: ByteArray, now: Instant = Instant.now()): SleepSession? {
        if (payload.size < 18) return null
        val buffer = le(payload)
        val start = validTimestamp(buffer.u32(), now) ?: return null
        val end = validTimestamp(buffer.u32(), now) ?: return null
        if (!end.isAfter(start) || Duration.between(start, end) > Duration.ofHours(24)) return null
        val deepSec = buffer.u16()
        val lightSec = buffer.u16()
        val remSec = buffer.u16()
        buffer.u16() // awake seconds (reported via the stage records)
        buffer.u16() // metadata

        val epochs = mutableListOf<SleepEpoch>()
        while (buffer.remaining() >= 8) {
            val stageStart = validTimestamp(buffer.u32(), now)
            val durationSec = buffer.u16()
            val stage = when (buffer.u16()) {
                1 -> SleepStage.DEEP
                2 -> SleepStage.LIGHT
                3 -> SleepStage.REM
                else -> SleepStage.AWAKE
            }
            if (stageStart == null || durationSec <= 0) continue
            epochs.add(
                SleepEpoch(
                    stage = stage,
                    startTime = stageStart,
                    // Round to the nearest minute; sub-30 s fragments round up so they stay visible.
                    durationMinutes = ((durationSec + 30) / 60).coerceAtLeast(1)
                )
            )
        }

        val headerAsleep = (deepSec + lightSec + remSec) / 60
        val stageAsleep = epochs.filter { it.stage != SleepStage.AWAKE }.sumOf { it.durationMinutes }
        val totalAsleep = if (headerAsleep > 0) headerAsleep else stageAsleep
        if (totalAsleep <= 0) return null

        return SleepSession(
            startTime = start,
            endTime = end,
            totalSleepMinutes = totalAsleep,
            epochs = epochs.sortedBy { it.startTime }
        )
    }

    // ---------------------------------------------------------------------------------
    // Workouts — WORKOUT_SUMMARY (0x0057, 32- or 54-byte records) / V3 (0x0160, one record)
    // Known layout (Gadgetbridge CmfWorkoutSummaryParser + Python reference):
    //   0  start   u32      4  duration_s u16      6  sport code u8
    //   7..25  per-model metrics (see below)       26 end u32       30 has_gps u8
    // Bytes 8..19 are read as distance(u32 m)/calories(u32)/avgHr(u8)/maxHr(u8)/pace(u16);
    // that part is not independently confirmed, so each value is range-checked and dropped
    // (reported as 0 = unavailable) when implausible.
    // ---------------------------------------------------------------------------------

    fun decodeWorkoutSummaryBatch(payload: ByteArray, isV3: Boolean = false, now: Instant = Instant.now()): List<SavedWorkout> {
        val recordSize = when {
            isV3 -> payload.size
            payload.size >= 32 && payload.size % 32 == 0 -> 32
            payload.size >= 54 && payload.size % 54 == 0 -> 54
            else -> return emptyList()
        }
        if (recordSize < 31) return emptyList()

        val list = mutableListOf<SavedWorkout>()
        repeat(payload.size / recordSize) { i ->
            decodeWorkoutRecord(payload.copyOfRange(i * recordSize, (i + 1) * recordSize), now)?.let(list::add)
        }
        return list.sortedBy { it.startTime }
    }

    private fun decodeWorkoutRecord(record: ByteArray, now: Instant): SavedWorkout? {
        val buffer = le(record)
        val start = validTimestamp(buffer.u32(), now) ?: return null
        val durationField = buffer.u16()
        val sportCode = buffer.u8()
        buffer.u8() // flags / unknown
        val rawDistanceM = buffer.u32()
        val rawCalories = buffer.u32()
        val rawAvgHr = buffer.u8()
        val rawMaxHr = buffer.u8()
        val rawPace = buffer.u16()
        buffer.position(26)
        val end = validTimestamp(buffer.u32(), now)
        val hasGps = (buffer.get().toInt() and 0xFF) == 1

        val wallSeconds = end?.takeIf { it.isAfter(start) }?.let { Duration.between(start, it).seconds }
        val durationSec = when {
            durationField > 0 -> durationField.toLong()
            wallSeconds != null -> wallSeconds
            else -> 0L
        }
        // A zero-duration record is the watch's "workout started" marker, not a completed workout.
        if (durationSec <= 0 || durationSec > 24 * 3600) return null

        val maxPlausibleMeters = durationSec * 15 // 54 km/h ceiling covers cycling
        val distanceM = rawDistanceM.takeIf { it in 1..maxPlausibleMeters } ?: 0L
        val maxPlausibleKcal = durationSec / 60.0 * 25 + 25
        val calories = rawCalories.takeIf { it in 1..maxPlausibleKcal.toLong() }?.toInt() ?: 0
        val avgHr = rawAvgHr.takeIf { it in 30..230 } ?: 0
        val maxHr = rawMaxHr.takeIf { avgHr > 0 && it in avgHr..240 } ?: 0
        val distKm = distanceM / 1000f
        val avgPace = if (distKm >= 0.1f) (durationSec / distKm).toInt() else rawPace.takeIf { it in 120..1800 } ?: 0

        val sport = CmfSport.fromId(sportCode)
        return SavedWorkout(
            type = sport.displayName,
            startTime = start,
            durationMinutes = ((durationSec + 30) / 60).toInt().coerceAtLeast(1),
            distanceKm = distKm,
            caloriesKcal = calories,
            avgHr = avgHr,
            maxHr = maxHr,
            avgPaceSec = avgPace,
            durationSeconds = durationSec.toInt(),
            sportCode = sportCode,
            hasGps = hasGps
        )
    }

    fun decodeWorkoutSummary(payload: ByteArray, isV3: Boolean = false, now: Instant = Instant.now()): SavedWorkout? =
        decodeWorkoutSummaryBatch(payload, isV3, now).lastOrNull()

    /**
     * The watch writes a WORKOUT_SUMMARY record with duration 0 when a workout begins.
     * Returns the sport and start time of such a marker if it is recent enough to still be
     * running (an old marker seen during a history sync must not resurrect a workout).
     */
    data class WorkoutStartMarker(val sport: CmfSport, val startTime: Instant)

    fun decodeWorkoutStartMarker(
        payload: ByteArray,
        now: Instant = Instant.now(),
        maxAge: Duration = Duration.ofHours(6)
    ): WorkoutStartMarker? {
        if (payload.size < 31) return null
        val buffer = le(payload)
        val start = validTimestamp(buffer.u32(), now) ?: return null
        val duration = buffer.u16()
        val sportCode = buffer.u8()
        if (duration != 0) return null
        if (start.isBefore(now.minus(maxAge))) return null
        return WorkoutStartMarker(CmfSport.fromId(sportCode), start)
    }
}
