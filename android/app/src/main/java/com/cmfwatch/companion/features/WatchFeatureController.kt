package com.cmfwatch.companion.features

import android.content.Context
import android.text.format.DateFormat
import android.util.Log
import com.cmfwatch.companion.ble.CmfBleManager
import com.cmfwatch.companion.ble.WatchCommands
import com.cmfwatch.companion.ble.WatchEvent
import com.cmfwatch.companion.domain.models.isReady
import com.cmfwatch.companion.storage.UserGoalStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Glue between the watch connection and phone-side features: re-applies settings after every
 * sign-in, reacts to requests from the watch (find phone, music buttons) and sends
 * notifications / settings changes. Process-wide singleton, started by the connection service.
 */
class WatchFeatureController private constructor(context: Context) {

    private val app = context.applicationContext
    private val ble = CmfBleManager.getInstance(app)
    val store = WatchSettingsStore.getInstance(app)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val sendLock = Mutex()
    private val weatherMutex = Mutex()
    @Volatile private var started = false
    @Volatile private var cachedWeather: Pair<WeatherLocation, WeatherSnapshot>? = null

    fun start() {
        if (started) return
        started = true
        scope.launch { ble.sessionReady.collect { applyAll() } }
        scope.launch {
            ble.watchEvents.collect { event ->
                when (event) {
                    is WatchEvent.FindPhone ->
                        if (event.start) FindPhoneRinger.start(app) else FindPhoneRinger.stop(app)
                    is WatchEvent.MusicButton -> MediaBridge.onWatchButton(app, event.code)
                }
            }
        }
        scope.launch {
            while (isActive) {
                delay(WEATHER_REFRESH_MS)
                if (store.settings.value.weatherEnabled && ble.connectionState.value.isReady()) {
                    runCatching { pushWeather(forceRefresh = true) }
                }
            }
        }
        MediaBridge.start(app)
    }

    // ------------------------------------------------------------------------------------
    // Sending
    // ------------------------------------------------------------------------------------

    private suspend fun send(op: Pair<Int, Int>, payload: ByteArray, what: String): Boolean = sendLock.withLock {
        val ok = ble.sendToWatch(op, payload)
        if (!ok) Log.w(TAG, "Could not send ($what): no active session, GATT write failed, or watchface transfer active")
        ok
    }

    /** Runs [block] and reports the outcome on the main thread. */
    private fun launchSend(
        onResult: (Boolean) -> Unit,
        scheduleBackup: Boolean = true,
        block: suspend () -> Boolean
    ) {
        scope.launch {
            val ok = runCatching { block() }.getOrDefault(false)
            if (scheduleBackup) {
                com.cmfwatch.companion.backup.GoogleDriveBackupManager.getInstance(app)
                    .scheduleAutoBackup(minIntervalMs = 30_000L)
            }
            withContext(Dispatchers.Main) { onResult(ok) }
        }
    }

    fun sendNotification(icon: Int, epochSeconds: Long, title: String, body: String) {
        scope.launch {
            send(WatchCommands.NOTIFICATION, WatchCommands.notification(icon, epochSeconds, title, body), "notification")
        }
    }

    fun sendMusicInfo(payload: ByteArray) {
        scope.launch { send(WatchCommands.MUSIC_INFO, payload, "music") }
    }

    /** Re-sends everything the user set from this phone. Called after each sign-in. */
    private suspend fun applyAll() {
        val s = store.settings.value
        if (s.syncTimeFormat) send(WatchCommands.TIME_FORMAT, WatchCommands.timeFormat(DateFormat.is24HourFormat(app)), "time format")
        s.metricUnits?.let { pushUnits(it) }
        s.continuousHeartRate?.let { send(WatchCommands.MONITORING, WatchCommands.monitoring(WatchCommands.Monitor.HEART_RATE, it), "hr") }
        s.allDaySpo2?.let { send(WatchCommands.MONITORING, WatchCommands.monitoring(WatchCommands.Monitor.SPO2, it), "spo2") }
        s.stressMonitoring?.let { send(WatchCommands.MONITORING, WatchCommands.monitoring(WatchCommands.Monitor.STRESS, it), "stress") }
        s.wristRaise?.let { send(WatchCommands.WRIST_RAISE, WatchCommands.wristRaise(it), "raise") }
        s.heartAlerts?.let { pushHeartAlerts(it) }
        s.moveReminder?.let { pushReminder(WatchCommands.STANDING_REMINDER, it) }
        s.waterReminder?.let { pushReminder(WatchCommands.WATER_REMINDER, it) }
        if (s.syncGoals) pushGoals()
        if (store.alarmsManaged) send(WatchCommands.ALARMS, WatchCommands.alarms(store.alarms.value.map { it.toSpec() }), "alarms")
        if (store.contactsManaged) pushContacts()
        store.sports.value?.let { send(WatchCommands.SPORTS, WatchCommands.sports(it), "sports") }
        if (store.worldClockManaged) pushWorldClock(store.worldClockCities.value)
        store.womensHealth.value?.let { pushWomensHealth(it) }
        if (store.taskRemindersManaged) pushTaskReminders(store.taskReminders.value)
        MediaBridge.start(app)
        MediaBridge.pushCurrent(app)
        if (s.weatherEnabled) {
            scope.launch { runCatching { pushWeather(forceRefresh = false) } }
        }
    }

    private suspend fun pushUnits(metric: Boolean): Boolean {
        val a = send(WatchCommands.UNIT_LENGTH, WatchCommands.units(metric), "length unit")
        val b = send(WatchCommands.UNIT_TEMPERATURE, WatchCommands.units(metric), "temperature unit")
        return a && b
    }

    private suspend fun pushHeartAlerts(a: HeartAlerts) =
        send(WatchCommands.HEART_ALERTS, WatchCommands.heartAlerts(a.lowBpm, a.highBpm, 0, a.lowSpo2), "heart alerts")

    private suspend fun pushReminder(op: Pair<Int, Int>, r: Reminder) =
        send(op, WatchCommands.reminder(r.enabled, r.intervalMinutes, r.quietStart, r.quietEnd), "reminder")

    private suspend fun pushGoals(): Boolean {
        val g = UserGoalStore(app).getGoals()
        return send(
            WatchCommands.GOALS,
            WatchCommands.goals(g.stepGoal, (g.distanceGoalKm * 1000).toInt(), g.caloriesGoal),
            "goals"
        )
    }

    // ------------------------------------------------------------------------------------
    // Settings changes from the UI. Each saves first, then sends; onResult tells whether the
    // watch received it now (otherwise it's applied on the next connection).
    // ------------------------------------------------------------------------------------

    fun setContinuousHeartRate(on: Boolean, onResult: (Boolean) -> Unit = {}) {
        store.updateSettings { it.copy(continuousHeartRate = on) }
        launchSend(onResult) { send(WatchCommands.MONITORING, WatchCommands.monitoring(WatchCommands.Monitor.HEART_RATE, on), "hr") }
    }

    fun setAllDaySpo2(on: Boolean, onResult: (Boolean) -> Unit = {}) {
        store.updateSettings { it.copy(allDaySpo2 = on) }
        launchSend(onResult) { send(WatchCommands.MONITORING, WatchCommands.monitoring(WatchCommands.Monitor.SPO2, on), "spo2") }
    }

    fun setStressMonitoring(on: Boolean, onResult: (Boolean) -> Unit = {}) {
        store.updateSettings { it.copy(stressMonitoring = on) }
        launchSend(onResult) { send(WatchCommands.MONITORING, WatchCommands.monitoring(WatchCommands.Monitor.STRESS, on), "stress") }
    }

    fun setWristRaise(on: Boolean, onResult: (Boolean) -> Unit = {}) {
        store.updateSettings { it.copy(wristRaise = on) }
        launchSend(onResult) { send(WatchCommands.WRIST_RAISE, WatchCommands.wristRaise(on), "raise") }
    }

    fun setHeartAlerts(alerts: HeartAlerts, onResult: (Boolean) -> Unit = {}) {
        store.updateSettings { it.copy(heartAlerts = alerts) }
        launchSend(onResult) { pushHeartAlerts(alerts) }
    }

    fun setMoveReminder(r: Reminder, onResult: (Boolean) -> Unit = {}) {
        store.updateSettings { it.copy(moveReminder = r) }
        launchSend(onResult) { pushReminder(WatchCommands.STANDING_REMINDER, r) }
    }

    fun setWaterReminder(r: Reminder, onResult: (Boolean) -> Unit = {}) {
        store.updateSettings { it.copy(waterReminder = r) }
        launchSend(onResult) { pushReminder(WatchCommands.WATER_REMINDER, r) }
    }

    fun setMetricUnits(metric: Boolean, onResult: (Boolean) -> Unit = {}) {
        store.updateSettings { it.copy(metricUnits = metric) }
        launchSend(onResult) { pushUnits(metric) }
    }

    fun setSyncTimeFormat(on: Boolean, onResult: (Boolean) -> Unit = {}) {
        store.updateSettings { it.copy(syncTimeFormat = on) }
        if (on) launchSend(onResult) { send(WatchCommands.TIME_FORMAT, WatchCommands.timeFormat(DateFormat.is24HourFormat(app)), "time format") }
        else onResult(true)
    }

    fun setSyncGoals(on: Boolean, onResult: (Boolean) -> Unit = {}) {
        store.updateSettings { it.copy(syncGoals = on) }
        if (on) launchSend(onResult) { pushGoals() } else onResult(true)
    }

    /** Call after the user edits goals in the app. */
    fun onGoalsChanged(onResult: (Boolean) -> Unit = {}) {
        launchSend(onResult, scheduleBackup = false) {
            store.settings.value.syncGoals && pushGoals()
        }
    }

    fun saveAlarms(list: List<WatchAlarm>, onResult: (Boolean) -> Unit = {}) {
        store.saveAlarms(list)
        launchSend(onResult) { send(WatchCommands.ALARMS, WatchCommands.alarms(store.alarms.value.map { it.toSpec() }), "alarms") }
    }

    private suspend fun pushContacts() =
        send(WatchCommands.CONTACTS, WatchCommands.contacts(store.contacts.value.map { it.name to it.number }), "contacts")

    fun saveContacts(list: List<WatchContact>, onResult: (Boolean) -> Unit = {}) {
        store.saveContacts(list)
        launchSend(onResult) { pushContacts() }
    }

    fun saveSports(codes: List<Int>, onResult: (Boolean) -> Unit = {}) {
        store.saveSports(codes)
        launchSend(onResult) { send(WatchCommands.SPORTS, WatchCommands.sports(store.sports.value.orEmpty()), "sports") }
    }

    private suspend fun pushWorldClock(cityIds: List<Int>): Boolean {
        val listSent = send(WatchCommands.WORLD_CLOCK, WatchCommands.worldClock(cityIds), "world clock")
        val dstSpecs = cityIds.mapNotNull { WorldClockCatalog.byId(it)?.let(WorldClockCatalog::computeDstSpec) }
        val dstSent = send(WatchCommands.WORLD_CLOCK_DST, WatchCommands.worldClockDst(dstSpecs), "world clock dst")
        return listSent && dstSent
    }

    fun saveWorldClockCities(cityIds: List<Int>, onResult: (Boolean) -> Unit = {}) {
        store.saveWorldClockCities(cityIds)
        launchSend(onResult) { pushWorldClock(store.worldClockCities.value) }
    }

    private suspend fun pushWomensHealth(config: WomensHealthConfig): Boolean =
        send(WatchCommands.FEMALE_CYCLE, WatchCommands.femaleCycle(config.toSpec()), "women's health")

    fun saveWomensHealth(config: WomensHealthConfig, onResult: (Boolean) -> Unit = {}) {
        store.saveWomensHealth(config)
        launchSend(onResult) { pushWomensHealth(config) }
    }

    fun clearWomensHealth(onResult: (Boolean) -> Unit = {}) {
        val disabled = (store.womensHealth.value ?: WomensHealthConfig(enabled = false)).copy(
            enabled = false,
            notificationsEnabled = false
        )
        store.saveWomensHealth(disabled)
        launchSend(onResult) { pushWomensHealth(disabled) }
    }

    private suspend fun pushTaskReminders(list: List<WatchTaskReminder>): Boolean =
        send(WatchCommands.TASK_REMINDER, WatchCommands.taskReminders(list.map { it.toSpec() }), "task reminders")

    fun saveTaskReminders(list: List<WatchTaskReminder>, onResult: (Boolean) -> Unit = {}) {
        store.saveTaskReminders(list)
        launchSend(onResult) { pushTaskReminders(store.taskReminders.value) }
    }

    fun setWeatherEnabled(on: Boolean, onResult: (Boolean) -> Unit = {}) {
        store.updateSettings { it.copy(weatherEnabled = on) }
        if (on) launchSend(onResult) { pushWeather(forceRefresh = false) } else onResult(true)
    }

    fun setWeatherLocation(location: WeatherLocation?, onResult: (Boolean) -> Unit = {}) {
        store.saveWeatherLocation(location)
        cachedWeather = null
        if (store.settings.value.weatherEnabled) {
            launchSend(onResult) { pushWeather(forceRefresh = true) }
        } else {
            onResult(true)
        }
    }

    fun syncWeatherNow(onResult: (Boolean) -> Unit = {}) {
        launchSend(onResult) { pushWeather(forceRefresh = true) }
    }

    private suspend fun pushWeather(forceRefresh: Boolean): Boolean = weatherMutex.withLock {
        val loc = store.weatherLocation.value ?: WeatherSync.detectCityByIp()?.also {
            store.saveWeatherLocation(it)
            Log.i(TAG, "Auto-detected weather location.")
        }
        if (loc == null) {
            store.saveWeatherStatus(
                WeatherStatus(
                    locationName = "",
                    tempC = 0,
                    maxTempC = 0,
                    minTempC = 0,
                    conditionLabel = "",
                    updatedAtMs = System.currentTimeMillis(),
                    error = "Couldn't detect city automatically. Pick your city below."
                )
            )
            return@withLock false
        }

        val now = System.currentTimeMillis()
        val cached = cachedWeather?.takeIf { (cLoc, snap) ->
            !forceRefresh &&
                cLoc.latitude == loc.latitude &&
                cLoc.longitude == loc.longitude &&
                now - snap.status.updatedAtMs < WEATHER_CACHE_MS
        }?.second

        val snapshot = cached ?: runCatching { WeatherSync.fetch(loc) }.getOrElse { e ->
            Log.w(TAG, "Weather fetch failed: ${e.message}")
            val prev = store.weatherStatus.value
            store.saveWeatherStatus(
                WeatherStatus(
                    locationName = loc.name,
                    tempC = prev?.tempC ?: 0,
                    maxTempC = prev?.maxTempC ?: 0,
                    minTempC = prev?.minTempC ?: 0,
                    conditionLabel = prev?.conditionLabel ?: "",
                    updatedAtMs = now,
                    error = "Couldn't fetch weather: ${e.message ?: "check internet"}"
                )
            )
            return@withLock false
        }

        cachedWeather = loc to snapshot
        val ok = send(WatchCommands.WEATHER, snapshot.payload, "weather")
        store.saveWeatherStatus(
            if (ok) snapshot.status else snapshot.status.copy(error = "Watch isn't connected right now.")
        )
        if (ok) {
            Log.i(TAG, "Weather synced to watch.")
        }
        return@withLock ok
    }

    companion object {
        private const val TAG = "WatchFeatures"
        private const val WEATHER_CACHE_MS = 30 * 60 * 1000L
        private const val WEATHER_REFRESH_MS = 60 * 60 * 1000L

        /** Default metric/imperial guess from the phone's region, used only to pre-select the UI. */
        fun regionUsesMetric(): Boolean = Locale.getDefault().country.uppercase(Locale.ROOT) !in setOf("US", "LR", "MM")

        @Volatile private var instance: WatchFeatureController? = null
        fun getInstance(context: Context): WatchFeatureController =
            instance ?: synchronized(this) { instance ?: WatchFeatureController(context).also { instance = it } }
    }
}
