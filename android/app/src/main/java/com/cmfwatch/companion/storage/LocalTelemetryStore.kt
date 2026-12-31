package com.cmfwatch.companion.storage

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import com.cmfwatch.companion.ble.TelemetryDecoders
import com.cmfwatch.companion.domain.models.CmfSport
import com.cmfwatch.companion.domain.models.HeartRateSample
import kotlin.math.roundToInt
import com.cmfwatch.companion.domain.models.SleepEpoch
import com.cmfwatch.companion.domain.models.SleepSession
import com.cmfwatch.companion.domain.models.SleepStage
import com.cmfwatch.companion.domain.models.SpO2Sample
import com.cmfwatch.companion.domain.models.StressSample
import com.cmfwatch.companion.domain.models.StepInterval
import com.cmfwatch.companion.domain.models.WorkoutGpsPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class SavedWorkout(
    val type: String,
    val startTime: Instant,
    val durationMinutes: Int,
    val distanceKm: Float,
    val caloriesKcal: Int,
    val avgHr: Int = 0,
    val maxHr: Int = 0,
    val avgPaceSec: Int = 0,
    val durationSeconds: Int = durationMinutes * 60,
    /** Raw sport code from the watch (-1 when unknown, e.g. records saved by older builds). */
    val sportCode: Int = -1,
    val hasGps: Boolean = false,
    /** Watch-reported Training Load from 54-byte 0x0057 (32..33) / 0x0160 (18..19), null when absent. */
    val watchTrainingLoad: Int? = null,
    /** Watch-reported Warmup zone minutes from 54-byte 0x0057 (40..41) / 0x0160 (26..27), null when absent. */
    val watchWarmupMinutes: Int? = null,
    /** Watch-reported average speed in km/h (0.001 km/h raw units), e.g. 0x0057 bytes 10..11 for cycling. */
    val watchAvgSpeedKmh: Float? = null,
    /** Watch-reported step count during running/walking/hiking workouts, null when absent. */
    val watchSteps: Int? = null,
    /** Watch-reported Aerobic Training Effect (0.0..5.0), null when absent. */
    val watchAerobicEffect: Float? = null,
    /** Watch-reported Anaerobic Training Effect (0.0..5.0), null when absent. */
    val watchAnaerobicEffect: Float? = null,
    /** Watch-reported recovery time in minutes (display hours = min / 60f), null when absent. */
    val watchRecoveryMinutes: Int? = null,
    /** Watch-reported 5 HR zone durations in minutes: [Warmup, FatBurn, Aerobic, Anaerobic, Limit]. */
    val watchHrZoneMinutes: List<Int> = emptyList()
)

/**
 * Repairs workouts saved by pre-fix 54-byte 0x0057 decoders where raw calories
 * (bytes 8..11) for non-distance sports were stored into `distanceKm` as meters
 * (`kcal / 1000f`) while `caloriesKcal` stayed `0`.
 */
internal fun repairLegacyWorkout(w: SavedWorkout): SavedWorkout {
    val sport = if (w.sportCode >= 0) CmfSport.fromId(w.sportCode) else CmfSport.fromName(w.type)
    if (sport == CmfSport.UNKNOWN || sport.tracksDistance) return w
    val recoveredKcal = if (w.caloriesKcal == 0 && w.distanceKm in 0.001f..5.0f) {
        (w.distanceKm * 1000f).roundToInt()
    } else {
        w.caloriesKcal
    }
    return if (recoveredKcal != w.caloriesKcal || w.distanceKm != 0f || w.avgPaceSec != 0 || w.watchAvgSpeedKmh != null) {
        w.copy(caloriesKcal = recoveredKcal, distanceKm = 0f, avgPaceSec = 0, watchAvgSpeedKmh = null)
    } else {
        w
    }
}

/**
 * Local, on-device telemetry history.
 *
 * - One process-wide instance ([getInstance]) with an in-memory cache, so every screen sees
 *   the same data and reads never touch disk.
 * - Writes are upserts (a re-sent record replaces the old one: the watch re-sends the current
 *   activity interval as it accumulates) and are persisted with [AtomicFile] on a background
 *   thread, coalesced so a burst of sync batches results in one write per file.
 * - History is bounded by age, not by a small record count, so week/month views have data.
 * - Methods are thread-safe; call them off the main thread when they mutate.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LocalTelemetryStore private constructor(context: Context) {

    companion object {
        private const val TAG = "LocalTelemetryStore"

        @Volatile
        private var INSTANCE: LocalTelemetryStore? = null

        fun getInstance(context: Context): LocalTelemetryStore =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: LocalTelemetryStore(context.applicationContext).also { INSTANCE = it }
            }

        private val HR_RETENTION: Duration = Duration.ofDays(120)
        private val STEP_RETENTION: Duration = Duration.ofDays(400)
        private val SLEEP_RETENTION: Duration = Duration.ofDays(400)
        private val WORKOUT_RETENTION: Duration = Duration.ofDays(3 * 365)
        private val VITALS_RETENTION: Duration = Duration.ofDays(400)

        // Legacy SharedPreferences keys (pre-file storage) — migrated once, then removed.
        private const val LEGACY_PREFS = "cmf_telemetry_store"
        private const val KEY_HR_SAMPLES = "hr_samples_list"
        private const val KEY_STEP_INTERVALS = "step_intervals_list"
        private const val KEY_WORKOUTS = "saved_workouts_list"
        private const val KEY_SLEEP_SESSIONS = "sleep_sessions_list"
        private const val KEY_STAND_PREFIX = "override_stand_hours_"
    }

    private val dir = File(context.filesDir, "telemetry").apply { mkdirs() }
    private val prefs = context.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val lock = Any()
    private val pendingWrites = mutableMapOf<String, Job>()

    // Caches (guarded by [lock]); kept sorted by time.
    private var heartRate: List<HeartRateSample>
    private var steps: List<StepInterval>
    private var workouts: List<SavedWorkout>
    private var sleep: List<SleepSession>
    private var spo2: List<SpO2Sample>
    private var stress: List<StressSample>
    private var gpsPoints: List<WorkoutGpsPoint>
    private var vitalityDays: List<TelemetryDecoders.WatchVitalityReading>

    init {
        heartRate = load("heart_rate.json", ::parseHr) { legacyArray(KEY_HR_SAMPLES)?.let(::parseLegacyHr) }
        steps = load("steps.json", ::parseSteps) { legacyArray(KEY_STEP_INTERVALS)?.let(::parseLegacySteps) }
        workouts = load("workouts.json", ::parseWorkoutsAndHeal) { legacyArray(KEY_WORKOUTS)?.let(::parseWorkouts) }
        sleep = load("sleep.json", ::parseSleep) { legacyArray(KEY_SLEEP_SESSIONS)?.let(::parseSleep) }
        spo2 = load("spo2.json", { a -> parsePairs(a).map { SpO2Sample(it.first, it.second) } }) { null }
        stress = load("stress.json", { a -> parsePairs(a).map { StressSample(it.first, it.second) } }) { null }
        gpsPoints = load("gps_tracks.json", ::parseGps) { null }
        vitalityDays = load("vitality_days.json", ::parseVitalityDays) { null }
        prefs.edit()
            .remove(KEY_HR_SAMPLES).remove(KEY_STEP_INTERVALS).remove(KEY_WORKOUTS).remove(KEY_SLEEP_SESSIONS)
            .remove("stand_healed_oct25_v2")
            .apply()
    }

    // ------------------------------------------------------------------------------------
    // Heart rate
    // ------------------------------------------------------------------------------------

    fun getHeartRateSamples(): List<HeartRateSample> = synchronized(lock) { heartRate }

    fun getHeartRateSamplesToday(): List<HeartRateSample> = getHeartRateSamples().filter { it.timestamp.isToday() }

    fun saveHeartRateSamples(newSamples: List<HeartRateSample>) {
        val valid = newSamples.filter { it.bpm in 30..240 }
        if (valid.isEmpty()) return
        synchronized(lock) {
            val cutoff = Instant.now().minus(HR_RETENTION)
            val merged = LinkedHashMap<Instant, HeartRateSample>(heartRate.size + valid.size)
            heartRate.forEach { merged[it.timestamp] = it }
            valid.forEach { merged[it.timestamp] = it }
            heartRate = merged.values.filter { it.timestamp.isAfter(cutoff) }.sortedBy { it.timestamp }
            schedule("heart_rate.json") { serializeHr(heartRate) }
        }
    }

    // ------------------------------------------------------------------------------------
    // Activity intervals
    // ------------------------------------------------------------------------------------

    fun getStepIntervals(): List<StepInterval> = synchronized(lock) { steps }

    fun getStepIntervalsToday(): List<StepInterval> = getStepIntervals().filter { it.timestamp.isToday() }

    /** Upsert by timestamp: the latest report for an interval wins (it may have grown). */
    fun saveStepIntervals(newIntervals: List<StepInterval>) {
        if (newIntervals.isEmpty()) return
        synchronized(lock) {
            val cutoff = Instant.now().minus(STEP_RETENTION)
            val merged = LinkedHashMap<Instant, StepInterval>(steps.size + newIntervals.size)
            steps.forEach { merged[it.timestamp] = it }
            newIntervals.forEach { merged[it.timestamp] = it }
            steps = merged.values.filter { it.timestamp.isAfter(cutoff) }.sortedBy { it.timestamp }
            schedule("steps.json") { serializeSteps(steps) }
        }
    }

    fun setStandHoursToday(count: Int) {
        prefs.edit().putInt(KEY_STAND_PREFIX + LocalDate.now(), count.coerceIn(0, 24)).apply()
    }

    fun getStandHoursToday(): Int? {
        val key = KEY_STAND_PREFIX + LocalDate.now()
        return if (prefs.contains(key)) prefs.getInt(key, 0) else null
    }

    /**
     * Stand hours today: uses the watch-reported stand count (`0x0056` offset `16..19`) when synced,
     * falling back to manual calibration or >=250-step hours only when no watch stand data exists.
     */
    fun computeStandHoursToday(): Int {
        val today = getStepIntervalsToday()
        com.cmfwatch.companion.domain.algorithms.StepAggregation
            .summarizeStandHours(today, ZoneId.systemDefault())
            ?.let { return it }
        getStandHoursToday()?.let { return it }
        val zone = ZoneId.systemDefault()
        val hourly = IntArray(24)
        com.cmfwatch.companion.domain.algorithms.StepAggregation
            .toDeltas(today, zone)
            .forEach { hourly[it.timestamp.atZone(zone).hour] += it.steps }
        return hourly.count { it >= 250 }
    }

    // ------------------------------------------------------------------------------------
    // Workouts
    // ------------------------------------------------------------------------------------

    fun getSavedWorkouts(): List<SavedWorkout> = synchronized(lock) { workouts }

    fun getSavedWorkoutsToday(): List<SavedWorkout> = getSavedWorkouts().filter { it.startTime.isToday() }

    /** Upsert: records starting within 10 s of an existing one replace it. */
    fun saveWorkouts(newWorkouts: List<SavedWorkout>) {
        if (newWorkouts.isEmpty()) return
        synchronized(lock) {
            val list = workouts.toMutableList()
            newWorkouts.map(::repairLegacyWorkout).forEach { w ->
                val idx = list.indexOfFirst { Duration.between(it.startTime, w.startTime).abs().seconds < 10 }
                if (idx >= 0) {
                    val existing = list[idx]
                    list[idx] = w.copy(
                        hasGps = existing.hasGps || w.hasGps,
                        maxHr = if (w.maxHr > 0) w.maxHr else existing.maxHr
                    )
                } else {
                    list.add(w)
                }
            }
            val cutoff = Instant.now().minus(WORKOUT_RETENTION)
            workouts = list.filter { it.startTime.isAfter(cutoff) }.sortedBy { it.startTime }
            schedule("workouts.json") { serializeWorkouts(workouts) }
        }
    }

    fun saveWorkout(workout: SavedWorkout) = saveWorkouts(listOf(workout))

    // ------------------------------------------------------------------------------------
    // Workout GPS Tracks
    // ------------------------------------------------------------------------------------

    fun getGpsPoints(): List<WorkoutGpsPoint> = synchronized(lock) { gpsPoints }

    fun saveGpsPoints(newPoints: List<WorkoutGpsPoint>) {
        if (newPoints.isEmpty()) return
        synchronized(lock) {
            val cutoff = Instant.now().minus(WORKOUT_RETENTION)
            val merged = LinkedHashMap<Instant, WorkoutGpsPoint>(gpsPoints.size + newPoints.size)
            gpsPoints.forEach { merged[it.timestamp] = it }
            newPoints.forEach { merged[it.timestamp] = it }
            gpsPoints = merged.values.filter { it.timestamp.isAfter(cutoff) }.sortedBy { it.timestamp }
            schedule("gps_tracks.json") { serializeGps(gpsPoints) }
        }
    }

    private fun serializeGps(list: List<WorkoutGpsPoint>): String {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(JSONArray().put(p.timestamp.epochSecond).put(p.latitude).put(p.longitude))
        }
        return arr.toString()
    }

    private fun parseGps(arr: JSONArray): List<WorkoutGpsPoint> = (0 until arr.length()).mapNotNull { i ->
        val r = arr.optJSONArray(i) ?: return@mapNotNull null
        WorkoutGpsPoint(Instant.ofEpochSecond(r.getLong(0)), r.getDouble(1), r.getDouble(2))
    }.sortedBy { it.timestamp }

    // ------------------------------------------------------------------------------------
    // Sleep
    // ------------------------------------------------------------------------------------

    fun getSleepSessions(): List<SleepSession> = synchronized(lock) { sleep }

    fun getLatestSleepSession(): SleepSession? = getSleepSessions().maxByOrNull { it.endTime }

    /** Upsert by start time: a re-synced night (possibly with more stages) replaces the old copy without shrinking an existing session. */
    fun saveSleepSession(session: SleepSession) {
        synchronized(lock) {
            val cutoff = Instant.now().minus(SLEEP_RETENTION)
            val existing = sleep.firstOrNull { it.startTime == session.startTime }
            val chosen = if (existing != null &&
                !session.endTime.isAfter(existing.endTime) &&
                existing.totalSleepMinutes > session.totalSleepMinutes
            ) {
                existing
            } else {
                session
            }
            sleep = (sleep.filterNot { it.startTime == session.startTime } + chosen)
                .filter { it.endTime.isAfter(cutoff) }
                .sortedBy { it.startTime }
            schedule("sleep.json") { serializeSleep(sleep) }
        }
    }

    // ------------------------------------------------------------------------------------
    // SpO2 and stress (one value per timestamp, upserted)
    // ------------------------------------------------------------------------------------

    fun getSpO2Samples(): List<SpO2Sample> = synchronized(lock) { spo2 }

    fun saveSpO2Samples(newSamples: List<SpO2Sample>) {
        val valid = newSamples.filter { it.percentage in 70..100 }
        if (valid.isEmpty()) return
        synchronized(lock) {
            spo2 = upsert(spo2, valid, { it.timestamp })
            schedule("spo2.json") { serializePairs(spo2.map { it.timestamp to it.percentage }) }
        }
    }

    fun getStressSamples(): List<StressSample> = synchronized(lock) { stress }

    fun saveStressSamples(newSamples: List<StressSample>) {
        val valid = newSamples.filter { it.score in 1..100 }
        if (valid.isEmpty()) return
        synchronized(lock) {
            stress = upsert(stress, valid, { it.timestamp })
            schedule("stress.json") { serializePairs(stress.map { it.timestamp to it.score }) }
        }
    }

    // ------------------------------------------------------------------------------------
    // Watch Vitality / Active Score (0xFFFF / 0xA079, one snapshot per local day)
    // ------------------------------------------------------------------------------------

    fun getVitalityDays(): List<TelemetryDecoders.WatchVitalityReading> = synchronized(lock) { vitalityDays }

    fun saveVitalityDay(reading: TelemetryDecoders.WatchVitalityReading) {
        synchronized(lock) {
            val cutoffDate = LocalDate.now().minusDays(45)
            val merged = LinkedHashMap<LocalDate, TelemetryDecoders.WatchVitalityReading>(vitalityDays.size + 1)
            vitalityDays.forEach { merged[it.date] = it }
            val existing = merged[reading.date]
            merged[reading.date] = if (existing != null && reading.totalScore < existing.totalScore) existing else reading
            vitalityDays = merged.values.filter { !it.date.isBefore(cutoffDate) }.sortedBy { it.date }
            schedule("vitality_days.json") { serializeVitalityDays(vitalityDays) }
        }
    }

    private fun <T> upsert(old: List<T>, new: List<T>, time: (T) -> Instant): List<T> {
        val cutoff = Instant.now().minus(VITALS_RETENTION)
        val merged = LinkedHashMap<Instant, T>(old.size + new.size)
        old.forEach { merged[time(it)] = it }
        new.forEach { merged[time(it)] = it }
        return merged.values.filter { time(it).isAfter(cutoff) }.sortedBy(time)
    }

    // [[epochSec, value], ...]
    private fun serializePairs(list: List<Pair<Instant, Int>>): String {
        val arr = JSONArray()
        list.forEach { arr.put(JSONArray().put(it.first.epochSecond).put(it.second)) }
        return arr.toString()
    }

    private fun parsePairs(arr: JSONArray): List<Pair<Instant, Int>> = (0 until arr.length()).mapNotNull { i ->
        val r = arr.optJSONArray(i) ?: return@mapNotNull null
        Instant.ofEpochSecond(r.getLong(0)) to r.getInt(1)
    }.sortedBy { it.first }

    // ------------------------------------------------------------------------------------
    // Housekeeping
    // ------------------------------------------------------------------------------------

    fun clearAll() {
        synchronized(lock) {
            heartRate = emptyList()
            steps = emptyList()
            workouts = emptyList()
            sleep = emptyList()
            spo2 = emptyList()
            stress = emptyList()
            gpsPoints = emptyList()
            vitalityDays = emptyList()
            pendingWrites.values.forEach { it.cancel() }
            pendingWrites.clear()
            io.launch { dir.listFiles()?.forEach { it.delete() } }
        }
        prefs.edit().clear().apply()
    }

    /** Serializes all persisted telemetry collections for Google Drive / local backup. */
    fun exportBackupJson(): org.json.JSONObject = synchronized(lock) {
        org.json.JSONObject().apply {
            put("heartRate", JSONArray(serializeHr(heartRate)))
            put("steps", JSONArray(serializeSteps(steps)))
            put("workouts", JSONArray(serializeWorkouts(workouts)))
            put("sleep", JSONArray(serializeSleep(sleep)))
            put("spo2", JSONArray(serializePairs(spo2.map { it.timestamp to it.percentage })))
            put("stress", JSONArray(serializePairs(stress.map { it.timestamp to it.score })))
            put("gpsTracks", JSONArray(serializeGps(gpsPoints)))
            put("vitalityDays", JSONArray(serializeVitalityDays(vitalityDays)))
            getStandHoursToday()?.let { put("standHoursToday", it) }
        }
    }

    /** Merges restored telemetry records into local storage and schedules disk persistence. */
    fun importBackupJson(root: org.json.JSONObject) {
        root.optJSONArray("heartRate")?.let { saveHeartRateSamples(parseHr(it)) }
        root.optJSONArray("steps")?.let { saveStepIntervals(parseSteps(it)) }
        root.optJSONArray("workouts")?.let { saveWorkouts(parseWorkouts(it)) }
        root.optJSONArray("sleep")?.let { arr ->
            parseSleep(arr).forEach { saveSleepSession(it) }
        }
        root.optJSONArray("spo2")?.let { arr ->
            saveSpO2Samples(parsePairs(arr).map { SpO2Sample(it.first, it.second) })
        }
        root.optJSONArray("stress")?.let { arr ->
            saveStressSamples(parsePairs(arr).map { StressSample(it.first, it.second) })
        }
        root.optJSONArray("gpsTracks")?.let { saveGpsPoints(parseGps(it)) }
        root.optJSONArray("vitalityDays")?.let { arr ->
            parseVitalityDays(arr).forEach { saveVitalityDay(it) }
        }
        if (root.has("standHoursToday")) {
            setStandHoursToday(root.optInt("standHoursToday"))
        }
    }

    private fun Instant.isToday(): Boolean {
        val zone = ZoneId.systemDefault()
        return atZone(zone).toLocalDate() == LocalDate.now(zone)
    }

    // ------------------------------------------------------------------------------------
    // Persistence
    // ------------------------------------------------------------------------------------

    /** Coalesce writes: the newest snapshot of a file is written ~400 ms after the last change. */
    private fun schedule(fileName: String, serialize: () -> String) {
        pendingWrites[fileName]?.cancel()
        pendingWrites[fileName] = io.launch {
            delay(400)
            val text = synchronized(lock) { serialize() }
            writeAtomic(fileName, text)
        }
    }

    private fun writeAtomic(fileName: String, text: String) {
        val file = AtomicFile(File(dir, fileName))
        val out = try {
            file.startWrite()
        } catch (e: Exception) {
            Log.e(TAG, "Cannot open $fileName for writing", e)
            return
        }
        try {
            out.write(text.toByteArray(Charsets.UTF_8))
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            Log.e(TAG, "Failed writing $fileName", e)
        }
    }

    private fun <T> load(fileName: String, parse: (JSONArray) -> List<T>, legacy: () -> List<T>?): List<T> {
        val file = File(dir, fileName)
        if (file.exists()) {
            return try {
                parse(JSONArray(AtomicFile(file).readFully().toString(Charsets.UTF_8)))
            } catch (e: Exception) {
                Log.e(TAG, "Corrupt $fileName; starting empty", e)
                emptyList()
            }
        }
        val migrated = runCatching { legacy() }.getOrNull().orEmpty()
        if (migrated.isNotEmpty()) {
            when (fileName) {
                "heart_rate.json" -> writeAtomic(fileName, serializeHr(@Suppress("UNCHECKED_CAST") (migrated as List<HeartRateSample>)))
                "steps.json" -> writeAtomic(fileName, serializeSteps(@Suppress("UNCHECKED_CAST") (migrated as List<StepInterval>)))
                "workouts.json" -> writeAtomic(fileName, serializeWorkouts(@Suppress("UNCHECKED_CAST") (migrated as List<SavedWorkout>)))
                "sleep.json" -> writeAtomic(fileName, serializeSleep(@Suppress("UNCHECKED_CAST") (migrated as List<SleepSession>)))
            }
        }
        return migrated
    }

    private fun legacyArray(key: String): JSONArray? = prefs.getString(key, null)?.let { runCatching { JSONArray(it) }.getOrNull() }

    // Heart rate: [[epochSec, bpm, "opcode"], ...]
    private fun serializeHr(list: List<HeartRateSample>): String {
        val arr = JSONArray()
        list.forEach { arr.put(JSONArray().put(it.timestamp.epochSecond).put(it.bpm).put(it.opcode)) }
        return arr.toString()
    }

    private fun parseHr(arr: JSONArray): List<HeartRateSample> = (0 until arr.length()).mapNotNull { i ->
        val r = arr.optJSONArray(i) ?: return@mapNotNull null
        HeartRateSample(Instant.ofEpochSecond(r.getLong(0)), r.getInt(1), r.optString(2, "0x0053"))
    }.sortedBy { it.timestamp }

    private fun parseLegacyHr(arr: JSONArray): List<HeartRateSample> = (0 until arr.length()).mapNotNull { i ->
        val o = arr.optJSONObject(i) ?: return@mapNotNull null
        HeartRateSample(Instant.parse(o.getString("timestamp")), o.getInt("bpm"), o.optString("opcode", "0x0053"))
    }.filter { it.bpm in 30..240 }.distinctBy { it.timestamp }.sortedBy { it.timestamp }

    // Steps: [[epochSec, steps, meters, kcal, standHours?], ...]
    private fun serializeSteps(list: List<StepInterval>): String {
        val arr = JSONArray()
        list.forEach {
            val item = JSONArray()
                .put(it.timestamp.epochSecond)
                .put(it.steps)
                .put(it.distanceMeters.toDouble())
                .put(it.caloriesKcal.toDouble())
            it.standHours?.let { stand -> item.put(stand) }
            arr.put(item)
        }
        return arr.toString()
    }

    private fun parseSteps(arr: JSONArray): List<StepInterval> = (0 until arr.length()).mapNotNull { i ->
        val r = arr.optJSONArray(i) ?: return@mapNotNull null
        val stand = if (r.length() >= 5 && !r.isNull(4)) r.optInt(4, -1).takeIf { v -> v in 0..24 } else null
        StepInterval(
            timestamp = Instant.ofEpochSecond(r.getLong(0)),
            steps = r.getInt(1),
            distanceMeters = r.getDouble(2).toFloat(),
            caloriesKcal = r.getDouble(3).toFloat(),
            standHours = stand
        )
    }.sortedBy { it.timestamp }

    /**
     * Older builds divided the watch's distance by 1000 and its calories by 100 regardless of
     * unit. Repair that on migration using the same plausibility test as the decoder: a stride
     * below 5 cm or more than 0.3 kcal per step cannot be real.
     */
    private fun parseLegacySteps(arr: JSONArray): List<StepInterval> {
        val raw = (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            StepInterval(
                Instant.parse(o.getString("timestamp")),
                o.getInt("steps"),
                o.getDouble("distanceMeters").toFloat(),
                o.getDouble("caloriesKcal").toFloat()
            )
        }.distinctBy { it.timestamp }.sortedBy { it.timestamp }
        val totalSteps = raw.sumOf { it.steps.toLong() }
        if (totalSteps < 100) return raw
        val metersPerStep = raw.sumOf { it.distanceMeters.toDouble() } / totalSteps
        val kcalPerStep = raw.sumOf { it.caloriesKcal.toDouble() } / totalSteps
        val distFix = if (metersPerStep in 1e-6..0.05) 1000f else 1f
        val kcalFix = if (kcalPerStep > 0.3) 0.1f else 1f
        if (distFix == 1f && kcalFix == 1f) return raw
        Log.i(TAG, "Repairing legacy activity units (distance x$distFix, calories x$kcalFix)")
        return raw.map { it.copy(distanceMeters = it.distanceMeters * distFix, caloriesKcal = it.caloriesKcal * kcalFix) }
    }

    private fun serializeWorkouts(list: List<SavedWorkout>): String {
        val arr = JSONArray()
        list.forEach { w ->
            val obj = JSONObject()
                .put("type", w.type)
                .put("startTime", w.startTime.toString())
                .put("durationMinutes", w.durationMinutes)
                .put("durationSeconds", w.durationSeconds)
                .put("distanceKm", w.distanceKm.toDouble())
                .put("caloriesKcal", w.caloriesKcal)
                .put("avgHr", w.avgHr)
                .put("maxHr", w.maxHr)
                .put("avgPaceSec", w.avgPaceSec)
                .put("sportCode", w.sportCode)
                .put("hasGps", w.hasGps)
            w.watchTrainingLoad?.let { obj.put("watchTrainingLoad", it) }
            w.watchWarmupMinutes?.let { obj.put("watchWarmupMinutes", it) }
            w.watchAvgSpeedKmh?.let { obj.put("watchAvgSpeedKmh", it.toDouble()) }
            w.watchSteps?.let { obj.put("watchSteps", it) }
            w.watchAerobicEffect?.let { obj.put("watchAerobicEffect", it.toDouble()) }
            w.watchAnaerobicEffect?.let { obj.put("watchAnaerobicEffect", it.toDouble()) }
            w.watchRecoveryMinutes?.let { obj.put("watchRecoveryMinutes", it) }
            if (w.watchHrZoneMinutes.isNotEmpty()) {
                obj.put("watchHrZoneMinutes", JSONArray(w.watchHrZoneMinutes))
            }
            arr.put(obj)
        }
        return arr.toString()
    }

    private fun parseWorkoutsAndHeal(arr: JSONArray): List<SavedWorkout> {
        val raw = parseWorkoutsRaw(arr)
        val healed = raw.map(::repairLegacyWorkout)
        if (raw != healed) {
            schedule("workouts.json") { serializeWorkouts(healed) }
        }
        return healed
    }

    private fun parseWorkouts(arr: JSONArray): List<SavedWorkout> =
        parseWorkoutsRaw(arr).map(::repairLegacyWorkout)

    private fun parseWorkoutsRaw(arr: JSONArray): List<SavedWorkout> = (0 until arr.length()).mapNotNull { i ->
        val o = arr.optJSONObject(i) ?: return@mapNotNull null
        val durMin = o.optInt("durationMinutes", 0)
        val durSec = o.optInt("durationSeconds", durMin * 60)
        // Records corrupted by an old 32-bit unpack bug have absurd durations; drop them rather than invent one.
        if (durSec <= 0 || durSec > 24 * 3600) return@mapNotNull null
        val zoneArr = o.optJSONArray("watchHrZoneMinutes")
        val zones = if (zoneArr != null) {
            (0 until zoneArr.length()).map { idx -> zoneArr.optInt(idx, 0).coerceAtLeast(0) }
        } else {
            emptyList()
        }
        SavedWorkout(
            type = o.optString("type", "Workout"),
            startTime = Instant.parse(o.getString("startTime")),
            durationMinutes = (durSec / 60).coerceAtLeast(1),
            distanceKm = o.optDouble("distanceKm", 0.0).toFloat(),
            caloriesKcal = o.optInt("caloriesKcal", 0),
            avgHr = o.optInt("avgHr", 0),
            maxHr = o.optInt("maxHr", 0),
            avgPaceSec = o.optInt("avgPaceSec", 0),
            durationSeconds = durSec,
            sportCode = o.optInt("sportCode", -1),
            hasGps = o.optBoolean("hasGps", false),
            watchTrainingLoad = o.optNullableInt("watchTrainingLoad"),
            watchWarmupMinutes = o.optNullableInt("watchWarmupMinutes") ?: zones.firstOrNull(),
            watchAvgSpeedKmh = o.optNullableFloat("watchAvgSpeedKmh"),
            watchSteps = o.optNullableInt("watchSteps"),
            watchAerobicEffect = o.optNullableFloat("watchAerobicEffect"),
            watchAnaerobicEffect = o.optNullableFloat("watchAnaerobicEffect"),
            watchRecoveryMinutes = o.optNullableInt("watchRecoveryMinutes"),
            watchHrZoneMinutes = zones
        )
    }.sortedBy { it.startTime }

    private fun JSONObject.optNullableInt(key: String): Int? =
        if (has(key) && !isNull(key)) optInt(key) else null

    private fun JSONObject.optNullableFloat(key: String): Float? =
        if (has(key) && !isNull(key)) optDouble(key).toFloat() else null

    private fun serializeSleep(list: List<SleepSession>): String {
        val arr = JSONArray()
        list.forEach { s ->
            val epochs = JSONArray()
            s.epochs.forEach { e ->
                epochs.put(JSONObject().put("stage", e.stage.name).put("startTime", e.startTime.toString()).put("durationMinutes", e.durationMinutes))
            }
            arr.put(
                JSONObject()
                    .put("startTime", s.startTime.toString())
                    .put("endTime", s.endTime.toString())
                    .put("totalSleepMinutes", s.totalSleepMinutes)
                    .put("epochs", epochs)
            )
        }
        return arr.toString()
    }

    private fun parseSleep(arr: JSONArray): List<SleepSession> = (0 until arr.length()).mapNotNull { i ->
        val o = arr.optJSONObject(i) ?: return@mapNotNull null
        val epochsJson = o.optJSONArray("epochs") ?: JSONArray()
        val epochs = (0 until epochsJson.length()).mapNotNull { j ->
            val e = epochsJson.optJSONObject(j) ?: return@mapNotNull null
            val stage = runCatching { SleepStage.valueOf(e.getString("stage")) }.getOrNull() ?: return@mapNotNull null
            SleepEpoch(stage, Instant.parse(e.getString("startTime")), e.getInt("durationMinutes"))
        }
        SleepSession(Instant.parse(o.getString("startTime")), Instant.parse(o.getString("endTime")), o.getInt("totalSleepMinutes"), epochs)
    }.distinctBy { it.startTime }.sortedBy { it.startTime }

    private fun serializeVitalityDays(list: List<TelemetryDecoders.WatchVitalityReading>): String {
        val arr = JSONArray()
        list.forEach { v ->
            arr.put(
                JSONObject()
                    .put("day", v.date.toEpochDay())
                    .put("total", v.totalScore)
                    .put("low", v.lowScore)
                    .put("mid", v.moderateScore)
                    .put("high", v.highScore)
                    .put("lowMin", v.lowMinutes)
                    .put("midMin", v.moderateMinutes)
                    .put("highMin", v.highMinutes)
            )
        }
        return arr.toString()
    }

    private fun parseVitalityDays(arr: JSONArray): List<TelemetryDecoders.WatchVitalityReading> = (0 until arr.length()).mapNotNull { i ->
        val o = arr.optJSONObject(i) ?: return@mapNotNull null
        if (!o.has("day")) return@mapNotNull null
        TelemetryDecoders.WatchVitalityReading(
            date = LocalDate.ofEpochDay(o.getLong("day")),
            totalScore = o.optInt("total", 0),
            lowScore = o.optInt("low", 0),
            moderateScore = o.optInt("mid", 0),
            highScore = o.optInt("high", 0),
            lowMinutes = o.optInt("lowMin", 0),
            moderateMinutes = o.optInt("midMin", 0),
            highMinutes = o.optInt("highMin", 0)
        )
    }.distinctBy { it.date }.sortedBy { it.date }
}
