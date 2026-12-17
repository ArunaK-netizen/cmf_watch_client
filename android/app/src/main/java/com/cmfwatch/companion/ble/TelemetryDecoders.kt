package com.cmfwatch.companion.ble

import com.cmfwatch.companion.domain.models.CmfSport
import com.cmfwatch.companion.domain.models.HeartRateSample
import com.cmfwatch.companion.domain.models.SleepEpoch
import com.cmfwatch.companion.domain.models.SleepSession
import com.cmfwatch.companion.domain.models.SleepStage
import com.cmfwatch.companion.domain.models.SpO2Sample
import com.cmfwatch.companion.domain.models.StepInterval
import com.cmfwatch.companion.domain.models.StressSample
import com.cmfwatch.companion.domain.models.WorkoutGpsPoint
import com.cmfwatch.companion.features.WatchWidgetCard
import com.cmfwatch.companion.features.WatchWidgetCatalog
import com.cmfwatch.companion.features.WatchWidgetConfig
import com.cmfwatch.companion.features.WatchWidgetItem
import com.cmfwatch.companion.storage.SavedWorkout
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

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
    // (ts: u32, steps: u32, distance: u32, calories: u32, standHours: u32, 12 reserved bytes)
    // ---------------------------------------------------------------------------------

    /**
     * Distance / calorie scale for an activity payload. Known firmware variants emit metres or
     * millimetres for distance, and gram-calories (20–150/step), centi-kcal (2–15/step), or
     * whole kcal (<1.7/step, verified on Watch Pro 2 hardware: cal=31 at 441 steps) for calories.
     */
    internal data class ActivityScale(val metersPerUnit: Float, val kcalPerUnit: Float)

    internal fun inferActivityScale(steps: Long, rawDistance: Long, rawCalories: Long): ActivityScale {
        val metersPerUnit = if (steps >= 10 && rawDistance > 0) {
            val perStep = rawDistance.toDouble() / steps
            if (perStep > 50.0) 0.001f else 1f // >50 units/step can only be millimetres
        } else 1f
        val kcalPerUnit = when {
            steps >= 10 && rawCalories > 0 -> {
                val perStep = rawCalories.toDouble() / steps
                when {
                    perStep >= 17.0 -> 0.001f // gram-calories (~20–150 units/step)
                    perStep >= 1.7 -> 0.01f   // centi-kcal (~2–15 units/step)
                    else -> 1f                // whole kcal (Watch Pro 2 hardware reports integer kcal)
                }
            }
            rawCalories in 1..200 -> 1f // small stationary burn before many steps are accumulated
            else -> 0.001f
        }
        return ActivityScale(metersPerUnit, kcalPerUnit)
    }

    fun decodeStepInterval(payload: ByteArray, now: Instant = Instant.now()): StepInterval? =
        decodeStepIntervalBatch(payload, now).lastOrNull()

    fun decodeStepIntervalBatch(payload: ByteArray, now: Instant = Instant.now()): List<StepInterval> {
        val recordSize = 32
        if (payload.size < recordSize) return emptyList()
        data class Raw(val ts: Instant, val steps: Long, val dist: Long, val cal: Long, val stand: Int?)

        val buffer = le(payload)
        val raws = ArrayList<Raw>(payload.size / recordSize)
        repeat(payload.size / recordSize) { i ->
            buffer.position(i * recordSize)
            val epochSec = buffer.u32()
            val steps = buffer.u32()
            val dist = buffer.u32()
            val cal = buffer.u32()
            val rawStand = buffer.u32()
            val stand = rawStand.toInt().takeIf { it in 0..24 }
            val ts = validTimestamp(epochSec, now)
            // A 15-minute interval can't plausibly exceed ~5,000 steps; larger values are corrupt.
            if (ts != null && steps <= 50_000) raws.add(Raw(ts, steps, dist, cal, stand))
        }
        if (raws.isEmpty()) return emptyList()

        val scale = inferActivityScale(raws.sumOf { it.steps }, raws.sumOf { it.dist }, raws.sumOf { it.cal })
        return raws.map {
            StepInterval(
                timestamp = it.ts,
                steps = it.steps.toInt(),
                distanceMeters = it.dist * scale.metersPerUnit,
                caloriesKcal = it.cal * scale.kcalPerUnit,
                standHours = it.stand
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
    //
    // 54-byte Watch Pro 2 0x0057 format (verified against fw 1.0.0.73 + Nothing X):
    //   0..3   u32 startTimestamp, 4..5 u16 durationSeconds, 6 u8 sportCode, 7 u8 avgHr
    //   8..9   u16 calories_kcal, 10..13 u32 metricA (steps, or 10..11 u16 avgSpeed m/h for Outdoor Cycling),
    //   14..17 u32 distance_m, 18..21 u32 metricB (18..19 u16 avgPace s/km or avgSpeed m/h for Hiking),
    //   26..29 u32 endTimestamp, 30 u8 hasGps (1..2), 32..33 u16 trainingLoad,
    //   34..35 u16 aerobicTE*100, 36..37 u16 anaerobicTE*100, 38..39 u16 recoveryMinutes,
    //   40..49 5x u16 hrZoneMinutes (Warmup, FatBurn, Aerobic, Anaerobic, Limit).
    //
    // 32-byte legacy/Pro 0x0057 format:
    //   8..11 distance_m u32 LE, 12..15 calories_kcal u32 LE, 16 avgHr u8, 17 maxHr u8.
    //
    // 0x0160 WORKOUT_SUMMARY_V3 format (42+ bytes header + extCount x u32 at 43..):
    //   0..3 start, 4..7 end, 8..11 duration_s u32, 12 sportCode, 13 avgHr, 14..15 kcal u16,
    //   16 hasGps, 18..19 TL, 20..21 aerobic*100, 22..23 anaerobic*100, 24..25 recoveryMin,
    //   26..35 5x u16 hrZoneMinutes, 42 extCount u8, 43.. ext[] u32 (cycling: avgSpeed, distance).
    // ---------------------------------------------------------------------------------

    private val RUNNING_STEP_SPORT_CODES = setOf(1, 2, 3, 25, 26, 27)
    private val RUNNING_V3_SPORT_CODES = setOf(1, 2, 3, 25, 26, 27, 39)

    fun decodeWorkoutSummaryBatch(payload: ByteArray, isV3: Boolean = false, now: Instant = Instant.now()): List<SavedWorkout> {
        if (isV3) {
            return listOfNotNull(decodeWorkoutV3Record(payload, now))
        }
        val recordSize = when {
            payload.size >= 54 && payload.size % 54 == 0 -> 54
            payload.size >= 32 && payload.size % 32 == 0 -> 32
            else -> return emptyList()
        }

        val list = mutableListOf<SavedWorkout>()
        repeat(payload.size / recordSize) { i ->
            decodeWorkoutRecord(payload.copyOfRange(i * recordSize, (i + 1) * recordSize), now)?.let(list::add)
        }
        return list.sortedBy { it.startTime }
    }

    private fun decodeWorkoutRecord(record: ByteArray, now: Instant): SavedWorkout? {
        val buffer = le(record)
        val start = validTimestamp(buffer.u32(), now) ?: return null
        val durationField = buffer.u16().toLong()
        val sportCode = buffer.u8()
        val sport = CmfSport.fromId(sportCode)
        val byte7 = buffer.u8()

        val isExtended54 = record.size >= 54
        val rawDistanceM: Long
        val rawCalories: Long
        val rawAvgHr: Int
        val rawMaxHr: Int
        var rawAvgSpeedMmh: Long? = null
        var rawSteps: Long? = null
        var rawAvgPaceSec: Int? = null

        if (isExtended54) {
            rawCalories = buffer.u16().toLong()
            val slotA = buffer.u32()
            rawDistanceM = buffer.u32()
            val slotB = buffer.u32()
            rawAvgHr = byte7
            rawMaxHr = 0
            when {
                sportCode == CmfSport.OUTDOOR_CYCLE.id -> rawAvgSpeedMmh = slotA and 0xFFFFL
                sportCode == CmfSport.MOUNTAIN_HIKE.id -> {
                    rawSteps = slotA
                    rawAvgSpeedMmh = slotB and 0xFFFFL
                }
                sportCode in RUNNING_STEP_SPORT_CODES -> {
                    rawSteps = slotA
                    rawAvgPaceSec = (slotB and 0xFFFFL).toInt()
                }
            }
        } else {
            rawDistanceM = buffer.u32()
            rawCalories = buffer.u32()
            rawAvgHr = buffer.u8()
            rawMaxHr = buffer.u8()
        }

        buffer.position(26)
        val end = validTimestamp(buffer.u32(), now)
        val hasGps = buffer.u8() in 1..2

        var rawTrainingLoad: Int? = null
        var rawAerobicX100: Int? = null
        var rawAnaerobicX100: Int? = null
        var rawRecoveryMin: Int? = null
        var rawZones: List<Int> = emptyList()
        if (isExtended54) {
            buffer.position(32)
            rawTrainingLoad = buffer.u16()
            rawAerobicX100 = buffer.u16()
            rawAnaerobicX100 = buffer.u16()
            rawRecoveryMin = buffer.u16()
            rawZones = List(5) { buffer.u16() }
        }

        return buildSavedWorkout(
            start = start,
            end = end,
            durationFieldSec = durationField,
            sportCode = sportCode,
            sport = sport,
            rawDistanceM = rawDistanceM,
            rawCalories = rawCalories,
            rawAvgHr = rawAvgHr,
            rawMaxHr = rawMaxHr,
            rawAvgSpeedMmh = rawAvgSpeedMmh,
            rawSteps = rawSteps,
            rawAvgPaceSec = rawAvgPaceSec,
            hasGps = hasGps,
            rawTrainingLoad = rawTrainingLoad,
            rawAerobicX100 = rawAerobicX100,
            rawAnaerobicX100 = rawAnaerobicX100,
            rawRecoveryMin = rawRecoveryMin,
            rawZones = rawZones
        )
    }

    private fun decodeWorkoutV3Record(record: ByteArray, now: Instant): SavedWorkout? {
        if (record.size < 42) return null
        val buffer = le(record)
        val start = validTimestamp(buffer.u32(), now) ?: return null
        val end = validTimestamp(buffer.u32(), now)
        val durationField = buffer.u32()
        val sportCode = buffer.u8()
        val sport = CmfSport.fromId(sportCode)
        val rawAvgHr = buffer.u8()
        val rawCalories = buffer.u16().toLong()
        val hasGps = buffer.u8() in 1..2
        buffer.u8() // flag byte at offset 17
        val rawTrainingLoad = buffer.u16()
        val rawAerobicX100 = buffer.u16()
        val rawAnaerobicX100 = buffer.u16()
        val rawRecoveryMin = buffer.u16()
        val rawZones = List(5) { buffer.u16() }

        val extCount = if (record.size >= 43) (record[42].toInt() and 0xFF) else 0
        val availableExt = ((record.size - 43).coerceAtLeast(0)) / 4
        val ext = if (extCount > 0 && availableExt > 0) {
            buffer.position(43)
            List(minOf(extCount, availableExt)) { buffer.u32() }
        } else {
            emptyList()
        }

        var rawDistanceM = 0L
        var rawAvgSpeedMmh: Long? = null
        var rawSteps: Long? = null
        var rawAvgPaceSec: Int? = null
        when {
            sportCode == CmfSport.OUTDOOR_CYCLE.id -> {
                rawAvgSpeedMmh = ext.getOrNull(0)
                rawDistanceM = ext.getOrNull(1) ?: 0L
            }
            sportCode in RUNNING_V3_SPORT_CODES -> {
                rawSteps = ext.getOrNull(0)
                rawDistanceM = ext.getOrNull(1) ?: 0L
                rawAvgPaceSec = ext.getOrNull(2)?.toInt()
            }
            sport.tracksDistance -> {
                rawDistanceM = ext.getOrNull(1) ?: 0L
            }
        }

        return buildSavedWorkout(
            start = start,
            end = end,
            durationFieldSec = durationField,
            sportCode = sportCode,
            sport = sport,
            rawDistanceM = rawDistanceM,
            rawCalories = rawCalories,
            rawAvgHr = rawAvgHr,
            rawMaxHr = 0,
            rawAvgSpeedMmh = rawAvgSpeedMmh,
            rawSteps = rawSteps,
            rawAvgPaceSec = rawAvgPaceSec,
            hasGps = hasGps,
            rawTrainingLoad = rawTrainingLoad,
            rawAerobicX100 = rawAerobicX100,
            rawAnaerobicX100 = rawAnaerobicX100,
            rawRecoveryMin = rawRecoveryMin,
            rawZones = rawZones
        )
    }

    private fun buildSavedWorkout(
        start: Instant,
        end: Instant?,
        durationFieldSec: Long,
        sportCode: Int,
        sport: CmfSport,
        rawDistanceM: Long,
        rawCalories: Long,
        rawAvgHr: Int,
        rawMaxHr: Int,
        rawAvgSpeedMmh: Long?,
        rawSteps: Long?,
        rawAvgPaceSec: Int?,
        hasGps: Boolean,
        rawTrainingLoad: Int?,
        rawAerobicX100: Int?,
        rawAnaerobicX100: Int?,
        rawRecoveryMin: Int?,
        rawZones: List<Int>
    ): SavedWorkout? {
        val wallSeconds = end?.takeIf { it.isAfter(start) }?.let { Duration.between(start, it).seconds }
        val durationSec = when {
            durationFieldSec > 0 -> durationFieldSec
            wallSeconds != null -> wallSeconds
            else -> 0L
        }
        // A zero-duration record is the watch's "workout started" marker, not a completed workout.
        if (durationSec <= 0 || durationSec > 24 * 3600) return null

        val maxPlausibleMeters = durationSec * 25 // 90 km/h ceiling covers fast downhill cycling
        val distanceM = if (sport.tracksDistance) {
            rawDistanceM.takeIf { it in 1..maxPlausibleMeters } ?: 0L
        } else {
            0L
        }
        val maxPlausibleKcal = durationSec / 60.0 * 25 + 25
        val calories = rawCalories.takeIf { it in 1..maxPlausibleKcal.toLong() }?.toInt() ?: 0
        val avgHr = rawAvgHr.takeIf { it in 30..230 } ?: 0
        val maxHr = rawMaxHr.takeIf { avgHr > 0 && it in avgHr..240 } ?: 0
        val distKm = distanceM / 1000f
        val watchAvgSpeedKmh = if (sport.tracksDistance) {
            rawAvgSpeedMmh?.takeIf { it in 100L..120_000L }?.let { it / 1000f }
        } else {
            null
        }
        val avgPace = when {
            !sport.tracksDistance -> 0
            rawAvgPaceSec != null && rawAvgPaceSec in 30..3600 -> rawAvgPaceSec
            watchAvgSpeedKmh != null && watchAvgSpeedKmh > 0f -> (3600.0 / watchAvgSpeedKmh).toInt().takeIf { it in 30..3600 } ?: 0
            distKm >= 0.1f -> (durationSec / distKm).toInt()
            else -> 0
        }
        val watchSteps = rawSteps?.takeIf { it in 1..200_000L }?.toInt()
        val watchTrainingLoad = rawTrainingLoad?.takeIf { it in 0..2000 }
        val watchAerobicEffect = rawAerobicX100?.takeIf { it in 0..500 }?.let { it / 100f }
        val watchAnaerobicEffect = rawAnaerobicX100?.takeIf { it in 0..500 }?.let { it / 100f }
        val watchRecoveryMinutes = rawRecoveryMin?.takeIf { it in 0..6000 }
        val maxZoneMin = (durationSec + 60L) / 60L + 1L
        val watchHrZoneMinutes = if (rawZones.size == 5 && rawZones.all { it >= 0 && it <= maxZoneMin }) {
            rawZones
        } else {
            emptyList()
        }
        val watchWarmupMin = watchHrZoneMinutes.firstOrNull()
            ?: rawZones.firstOrNull()?.takeIf { it >= 0 && it * 60L <= durationSec + 60L }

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
            hasGps = hasGps,
            watchTrainingLoad = watchTrainingLoad,
            watchWarmupMinutes = watchWarmupMin,
            watchAvgSpeedKmh = watchAvgSpeedKmh,
            watchSteps = watchSteps,
            watchAerobicEffect = watchAerobicEffect,
            watchAnaerobicEffect = watchAnaerobicEffect,
            watchRecoveryMinutes = watchRecoveryMinutes,
            watchHrZoneMinutes = watchHrZoneMinutes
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
        maxAge: Duration = Duration.ofHours(6),
        isV3: Boolean = false
    ): WorkoutStartMarker? {
        if (payload.size < 31) return null
        val buffer = le(payload)
        val start = validTimestamp(buffer.u32(), now) ?: return null
        val duration: Long
        val sportCode: Int
        if (isV3) {
            if (payload.size < 13) return null
            buffer.u32() // end
            duration = buffer.u32()
            sportCode = buffer.u8()
        } else {
            duration = buffer.u16().toLong()
            sportCode = buffer.u8()
        }
        if (duration != 0L) return null
        if (start.isBefore(now.minus(maxAge))) return null
        return WorkoutStartMarker(CmfSport.fromId(sportCode), start)
    }

    // ---------------------------------------------------------------------------------
    // Workout GPS — WORKOUT_GPS (0xFFFF / 0xA05A): N x 12-byte LE records
    // Layout: ts i32/u32 LE, lon_1e7 i32 LE (longitude first!), lat_1e7 i32 LE.
    // ---------------------------------------------------------------------------------

    fun decodeWorkoutGpsBatch(payload: ByteArray, now: Instant = Instant.now()): List<WorkoutGpsPoint> {
        if (payload.size < 12) return emptyList()
        val buffer = le(payload)
        val points = ArrayList<WorkoutGpsPoint>(payload.size / 12)
        repeat(payload.size / 12) {
            val ts = validTimestamp(buffer.u32(), now)
            val lonRaw = buffer.int
            val latRaw = buffer.int
            val lon = lonRaw / 1e7
            val lat = latRaw / 1e7
            if (
                ts != null &&
                (lonRaw != 0 || latRaw != 0) &&
                lat in -90.0..90.0 &&
                lon in -180.0..180.0
            ) {
                points.add(WorkoutGpsPoint(timestamp = ts, latitude = lat, longitude = lon))
            }
        }
        return points.sortedBy { it.timestamp }
    }

    // ---------------------------------------------------------------------------------
    // Phone-watch sport linkage live stream — 0xFFFF / 0xA078 (Big-Endian)
    // Verified on Watch Pro 2 hardware (`len=19`) + Nothing X `libapp.so`:
    //   [0]      u8  live heart rate (bpm, 0 before lock)
    //   [1..2]   u16 BE calories burned (kcal)
    //   [3..6]   u32 BE steps
    //   [7..10]  u32 BE distance (meters)
    //   [11..14] u32 BE live pace / cadence (optional)
    //   [15..18] u32 BE speed (optional)
    // ---------------------------------------------------------------------------------

    data class SportLinkageLiveSample(
        val hr: Int?,
        val caloriesKcal: Int?,
        val steps: Int?,
        val distanceMeters: Int?
    )

    fun decodeSportLinkageData(payload: ByteArray): SportLinkageLiveSample? {
        if (payload.isEmpty()) return null
        val hr = (payload[0].toInt() and 0xFF).takeIf { it in 30..230 }
        val calories = if (payload.size >= 3) {
            u16Be(payload, 1).takeIf { it in 0..10_000 }
        } else null
        val steps = if (payload.size >= 7) {
            u32Be(payload, 3).takeIf { it in 0L..250_000L }?.toInt()
        } else null
        val distance = if (payload.size >= 11) {
            u32Be(payload, 7).takeIf { it in 0L..500_000L }?.toInt()
        } else null
        return SportLinkageLiveSample(
            hr = hr,
            caloriesKcal = calories,
            steps = steps,
            distanceMeters = distance
        )
    }

    // ---------------------------------------------------------------------------------
    // Watch quick reply request — 0xFFFF / 0xA06E (verified in fw 1.0.0.73 `0x100d1980`)
    // Layout: [0x01][msgType u8][segFlag u8][timestamp u32 BE][senderLen u8][sender UTF-8][reply UTF-8]
    // ---------------------------------------------------------------------------------

    data class DecodedQuickReply(
        val msgType: Int,
        val timestampSec: Long,
        val sender: String,
        val message: String
    )

    fun decodeQuickReply(payload: ByteArray): DecodedQuickReply? {
        if (payload.size < 9 || (payload[0].toInt() and 0xFF) != 0x01) return null
        val msgType = payload[1].toInt() and 0xFF
        val timestampSec = u32Be(payload, 3)
        val senderLen = payload[7].toInt() and 0xFF
        val textStart = 8 + senderLen
        if (textStart > payload.size) return null
        val sender = String(payload, 8, senderLen, Charsets.UTF_8).trimEnd('\u0000')
        val message = String(payload, textStart, payload.size - textStart, Charsets.UTF_8).trimEnd('\u0000')
        if (message.isBlank()) return null
        return DecodedQuickReply(
            msgType = msgType,
            timestampSec = timestampSec,
            sender = sender,
            message = message
        )
    }

    // ---------------------------------------------------------------------------------
    // Watch Vitality / Active Score — 0xFFFF / 0xA079 (verified in fw 1.0.0.73 0x100cda3c)
    // Layout: [status=0x01][dayTsSec u32 LE][todayMilli u32 LE][lowMilli u32 LE]
    //         [midMilli u32 LE][highMilli u32 LE][lowMin u16 LE][midMin u16 LE][highMin u16 LE]
    // ---------------------------------------------------------------------------------

    data class WatchVitalityReading(
        val date: LocalDate,
        val totalScore: Int,
        val lowScore: Int,
        val moderateScore: Int,
        val highScore: Int,
        val lowMinutes: Int,
        val moderateMinutes: Int,
        val highMinutes: Int
    )

    fun decodeVitality(
        payload: ByteArray,
        now: Instant = Instant.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): WatchVitalityReading? {
        if (payload.size < 9 || (payload[0].toInt() and 0xFF) != 0x01) return null
        val buf = le(payload)
        buf.position(1)
        val dayTsSec = buf.u32()
        val ts = validTimestamp(dayTsSec, now) ?: return null
        val date = ts.atZone(zoneId).toLocalDate()
        val totalScore = (buf.u32() / 1000L).toInt().coerceIn(0, 1000)
        if (payload.size < 27) {
            return WatchVitalityReading(
                date = date,
                totalScore = totalScore,
                lowScore = 0,
                moderateScore = 0,
                highScore = 0,
                lowMinutes = 0,
                moderateMinutes = 0,
                highMinutes = 0
            )
        }
        val lowScore = (buf.u32() / 1000L).toInt().coerceIn(0, 1000)
        val midScore = (buf.u32() / 1000L).toInt().coerceIn(0, 1000)
        val highScore = (buf.u32() / 1000L).toInt().coerceIn(0, 1000)
        val lowMin = buf.u16().coerceIn(0, 1440)
        val midMin = buf.u16().coerceIn(0, 1440)
        val highMin = buf.u16().coerceIn(0, 1440)
        return WatchVitalityReading(
            date = date,
            totalScore = totalScore,
            lowScore = lowScore,
            moderateScore = midScore,
            highScore = highScore,
            lowMinutes = lowMin,
            moderateMinutes = midMin,
            highMinutes = highMin
        )
    }

    // ---------------------------------------------------------------------------------
    // Watch Widgets / Quick Cards — 0xFFFF / 0xA06D (verified in fw 1.0.0.73 0x100d0594)
    // GET reply: [0x01][cycleScrolling 0/1][count N][N * card...]
    //   card type=0x01: [0x01][widgetCnt K][K * (widgetId u8, paramId u8)]
    //   card type=0x02: [0x02][viewId u16 LE]
    // SET reply: [0x00] (1 byte)
    // ---------------------------------------------------------------------------------

    sealed interface DecodedQuickCards {
        data class SetAck(val success: Boolean) : DecodedQuickCards
        data class Config(val config: WatchWidgetConfig) : DecodedQuickCards
    }

    fun decodeQuickCards(payload: ByteArray): DecodedQuickCards? {
        if (payload.isEmpty()) return null
        val status = payload[0].toInt() and 0xFF
        if (payload.size == 1) {
            return DecodedQuickCards.SetAck(status == 0x00)
        }
        if (status != 0x01 || payload.size < 3) return null
        val cycleScrolling = (payload[1].toInt() and 0xFF) != 0
        val count = (payload[2].toInt() and 0xFF).coerceAtMost(8)
        var pos = 3
        val cards = ArrayList<WatchWidgetCard>(count)
        repeat(count) {
            if (pos >= payload.size) return@repeat
            val type = payload[pos++].toInt() and 0xFF
            when (type) {
                0x02 -> {
                    if (pos + 2 > payload.size) return null
                    val viewId = (payload[pos].toInt() and 0xFF) or ((payload[pos + 1].toInt() and 0xFF) shl 8)
                    pos += 2
                    cards += WatchWidgetCard.FullView(viewId)
                }
                0x01 -> {
                    if (pos >= payload.size) return null
                    val widgetCnt = (payload[pos++].toInt() and 0xFF).coerceAtMost(4)
                    if (pos + widgetCnt * 2 > payload.size) return null
                    val items = ArrayList<WatchWidgetItem>(widgetCnt)
                    repeat(widgetCnt) {
                        val wid = payload[pos++].toInt() and 0xFF
                        val pid = payload[pos++].toInt() and 0xFF
                        if (wid in WatchWidgetCatalog.VALID_WIDGET_IDS) {
                            items += WatchWidgetItem(wid, pid)
                        }
                    }
                    if (items.isNotEmpty()) cards += WatchWidgetCard.Composite(items)
                }
                else -> return null
            }
        }
        return DecodedQuickCards.Config(WatchWidgetConfig(cycleScrolling = cycleScrolling, cards = cards))
    }

    private fun u16Be(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)

    private fun u32Be(data: ByteArray, offset: Int): Long =
        ((data[offset].toLong() and 0xFF) shl 24) or
            ((data[offset + 1].toLong() and 0xFF) shl 16) or
            ((data[offset + 2].toLong() and 0xFF) shl 8) or
            (data[offset + 3].toLong() and 0xFF)
}
