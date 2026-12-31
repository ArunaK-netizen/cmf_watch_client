package com.cmfwatch.companion.features

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.text.format.DateFormat
import android.util.Log
import com.cmfwatch.companion.ble.CmfBleManager
import com.cmfwatch.companion.ble.WatchCommands
import com.cmfwatch.companion.ble.WatchEvent
import com.cmfwatch.companion.domain.models.isReady
import com.cmfwatch.companion.storage.UserGoalStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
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
    @Volatile private var lastSentDnd: Boolean? = null
    @Volatile private var dndTimerJob: Job? = null
    private val dndBypassLock = Any()
    private val activeDndBypassCalls = mutableSetOf<String>()
    @Volatile private var dndBypassRestoreJob: Job? = null

    fun start() {
        if (started) return
        started = true
        scope.launch { ble.sessionReady.collect { applyAll() } }
        scope.launch {
            ble.watchWidgets.collect { cfg ->
                if (cfg != null) store.cacheWatchWidgetsFromWatch(cfg)
            }
        }
        scope.launch {
            ble.watchEvents.collect { event ->
                when (event) {
                    is WatchEvent.FindPhone ->
                        if (event.start) FindPhoneRinger.start(app) else FindPhoneRinger.stop(app)
                    is WatchEvent.MusicButton -> MediaBridge.onWatchButton(app, event.code)
                    is WatchEvent.QuickReplyRequest -> {
                        val sent = WatchNotificationListener.dispatchQuickReply(
                            app,
                            event.timestampSec,
                            event.sender,
                            event.message
                        )
                        send(
                            WatchCommands.QUICK_REPLY_RESULT,
                            WatchCommands.quickReplyResult(sent),
                            "quick reply result"
                        )
                    }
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
        scope.launch {
            var lastSentCallReminder: Boolean? = null
            store.notifications
                .map { it.enabled && it.calls }
                .distinctUntilChanged()
                .collect { enabled ->
                    if (lastSentCallReminder != null && ble.connectionState.value.isReady()) {
                        send(WatchCommands.CALL_REMINDER, WatchCommands.callReminder(enabled), "call reminder")
                    }
                    lastSentCallReminder = enabled
                }
        }
        rescheduleDnd()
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

    fun sendNotification(
        icon: Int,
        epochSeconds: Long,
        title: String,
        body: String,
        replyable: Boolean = false
    ) {
        scope.launch {
            send(
                WatchCommands.NOTIFICATION,
                WatchCommands.notification(icon, epochSeconds, title, body, replyable),
                "notification"
            )
        }
    }

    fun sendMusicInfo(payload: ByteArray, onResult: (Boolean) -> Unit = {}) {
        scope.launch {
            val ok = send(WatchCommands.MUSIC_INFO, payload, "music")
            onResult(ok)
        }
    }

    /** Re-sends everything the user set from this phone. Called after each sign-in. */
    private suspend fun applyAll() {
        val s = store.settings.value
        if (s.syncTimeFormat || s.timeFormatMode != TimeFormatMode.SYSTEM) {
            send(WatchCommands.TIME_FORMAT, WatchCommands.timeFormat(s.resolveIs24Hour(app)), "time format")
        }
        s.effectiveDistanceMetricSetting()?.let {
            send(WatchCommands.UNIT_LENGTH, WatchCommands.units(it), "length unit")
        }
        s.effectiveTemperatureMetricSetting()?.let {
            send(WatchCommands.UNIT_TEMPERATURE, WatchCommands.units(it), "temperature unit")
        }
        s.continuousHeartRate?.let { send(WatchCommands.MONITORING, WatchCommands.monitoring(WatchCommands.Monitor.HEART_RATE, it), "hr") }
        s.allDaySpo2?.let { send(WatchCommands.MONITORING, WatchCommands.monitoring(WatchCommands.Monitor.SPO2, it), "spo2") }
        s.stressMonitoring?.let { send(WatchCommands.MONITORING, WatchCommands.monitoring(WatchCommands.Monitor.STRESS, it), "stress") }
        s.wristRaise?.let { send(WatchCommands.WRIST_RAISE, WatchCommands.wristRaise(it), "raise") }
        s.effectiveDoNotDisturb()?.let { sendDnd(it) }
        val callReminderOn = store.notifications.value.enabled && store.notifications.value.calls
        send(WatchCommands.CALL_REMINDER, WatchCommands.callReminder(callReminderOn), "call reminder")
        rescheduleDnd()
        s.workoutDetection?.let { send(WatchCommands.SPORT_DETECTION, WatchCommands.sportDetection(it), "sport detection") }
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
        if (store.quickRepliesManaged) {
            send(WatchCommands.QUICK_REPLY_SYNC, WatchCommands.quickReplies(store.quickReplies.value), "quick replies")
        }
        val savedWidgets = store.watchWidgets.value
        if (store.watchWidgetsManaged && savedWidgets != null) {
            ble.saveWatchWidgets(savedWidgets)
        }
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
        val motionOk = send(
            WatchCommands.GOALS,
            WatchCommands.motionTargets(
                steps = g.stepGoal,
                distanceMeters = (g.distanceGoalKm * 1000).toInt(),
                calories = g.caloriesGoal,
                sleepMinutes = g.sleepGoalMinutes,
                exerciseMinutes = g.exerciseMinutesGoal,
                standHours = g.standHoursGoal
            ),
            "goals"
        )
        val sleepOk = send(WatchCommands.SLEEP_TARGET, WatchCommands.sleepTarget(g.sleepGoalMinutes), "sleep target")
        return motionOk && sleepOk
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

    private suspend fun sendDnd(enabled: Boolean): Boolean {
        val ok = send(WatchCommands.DO_NOT_DISTURB, WatchCommands.doNotDisturb(enabled), "dnd")
        if (ok) lastSentDnd = enabled
        return ok
    }

    fun isWatchDndActive(): Boolean =
        store.settings.value.effectiveDoNotDisturb() == true || lastSentDnd == true

    /**
     * Temporarily disables Watch DND and pulses call alerts periodically while an exception
     * contact's incoming call is ringing, stopping immediately when answered, declined, or ended.
     */
    fun forwardDndBypassCall(
        callKey: String,
        icon: Int,
        epochSeconds: Long,
        title: String,
        body: String
    ) {
        synchronized(dndBypassLock) {
            activeDndBypassCalls += callKey
            dndBypassRestoreJob?.cancel()
            dndBypassRestoreJob = scope.launch {
                sendDnd(false)
                delay(350L)
                for (pulse in 0 until DND_BYPASS_MAX_PULSES) {
                    val stillActive = synchronized(dndBypassLock) { callKey in activeDndBypassCalls }
                    if (!stillActive) break
                    val audioMode = app.getSystemService(android.media.AudioManager::class.java)?.mode
                    if (audioMode == android.media.AudioManager.MODE_IN_CALL ||
                        audioMode == android.media.AudioManager.MODE_IN_COMMUNICATION
                    ) {
                        break
                    }
                    val pulseTs = maxOf(epochSeconds + pulse, System.currentTimeMillis() / 1000L)
                    send(
                        WatchCommands.NOTIFICATION,
                        WatchCommands.notification(icon, pulseTs, title, body, false),
                        "dnd bypass call"
                    )
                    delay(DND_BYPASS_RING_INTERVAL_MS)
                }
                val shouldRestore = synchronized(dndBypassLock) {
                    activeDndBypassCalls.remove(callKey)
                    activeDndBypassCalls.isEmpty()
                }
                if (shouldRestore && store.settings.value.effectiveDoNotDisturb() == true) {
                    sendDnd(true)
                }
            }
        }
    }

    fun endDndBypassCall(callKey: String) {
        val shouldRestore = synchronized(dndBypassLock) {
            if (!activeDndBypassCalls.remove(callKey)) return
            if (activeDndBypassCalls.isEmpty()) {
                dndBypassRestoreJob?.cancel()
                dndBypassRestoreJob = null
                true
            } else {
                false
            }
        }
        if (shouldRestore && store.settings.value.effectiveDoNotDisturb() == true) {
            scope.launch { sendDnd(true) }
        }
    }

    fun setDoNotDisturb(on: Boolean, onResult: (Boolean) -> Unit = {}) {
        store.updateSettings { it.copy(doNotDisturb = on) }
        val effective = store.settings.value.effectiveDoNotDisturb() ?: on
        launchSend(onResult) { sendDnd(effective) }
    }

    fun setDndBypassContacts(contacts: List<WatchContact>, onResult: (Boolean) -> Unit = {}) {
        store.updateSettings { it.copy(dndBypassContacts = contacts) }
        launchSend(onResult) { true }
    }

    fun setDndSchedule(schedule: DndSchedule, onResult: (Boolean) -> Unit = {}) {
        val prev = store.settings.value
        store.updateSettings { it.copy(dndSchedule = schedule) }
        rescheduleDnd()
        val effective = store.settings.value.effectiveDoNotDisturb()
        val target = when {
            effective != null -> effective
            prev.dndSchedule.enabled && !schedule.enabled -> false
            else -> null
        }
        if (target != null) {
            launchSend(onResult) { sendDnd(target) }
        } else {
            launchSend(onResult) { true }
        }
    }

    /** Called by background timer, alarm receiver, or time-change broadcasts to sync scheduled DND. */
    fun syncScheduledDndIfNeeded(force: Boolean = false, onComplete: () -> Unit = {}) {
        if (synchronized(dndBypassLock) { activeDndBypassCalls.isNotEmpty() }) {
            onComplete()
            return
        }
        val s = store.settings.value
        if (!s.dndSchedule.enabled) {
            rescheduleDnd()
            onComplete()
            return
        }
        val effective = s.effectiveDoNotDisturb() ?: run {
            onComplete()
            return
        }
        rescheduleDnd()
        if (!force && lastSentDnd == effective) {
            onComplete()
            return
        }
        scope.launch {
            try {
                withTimeoutOrNull(4_000L) {
                    if (ble.connectionState.value.isReady()) sendDnd(effective)
                }
            } finally {
                onComplete()
            }
        }
    }

    private fun rescheduleDnd() {
        dndTimerJob?.cancel()
        val sched = store.settings.value.dndSchedule
        val am = app.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(
            app,
            DND_ALARM_REQUEST_CODE,
            Intent(app, DndScheduleReceiver::class.java).setAction(ACTION_DND_BOUNDARY),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        if (!sched.enabled) {
            am?.cancel(pi)
            dndTimerJob = null
            return
        }
        val nextMs = sched.nextTransitionMillis(System.currentTimeMillis())
        if (nextMs != null) {
            val triggerAt = nextMs + 1_000L
            runCatching {
                val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am?.canScheduleExactAlarms() == true
                if (canExact) {
                    am?.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
                } else {
                    am?.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
                }
            }.onFailure {
                runCatching { am?.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi) }
            }
            dndTimerJob = scope.launch {
                val waitMs = (triggerAt - System.currentTimeMillis()).coerceAtLeast(500L)
                delay(waitMs)
                syncScheduledDndIfNeeded(force = true)
            }
        } else {
            am?.cancel(pi)
            dndTimerJob = null
        }
    }

    fun setWorkoutDetection(on: Boolean, onResult: (Boolean) -> Unit = {}) {
        store.updateSettings { it.copy(workoutDetection = on) }
        launchSend(onResult) { send(WatchCommands.SPORT_DETECTION, WatchCommands.sportDetection(on), "sport detection") }
    }

    fun onSleepGoalChanged(minutes: Int, onResult: (Boolean) -> Unit = {}) {
        launchSend(onResult, scheduleBackup = false) {
            !store.settings.value.syncGoals || send(WatchCommands.SLEEP_TARGET, WatchCommands.sleepTarget(minutes), "sleep target")
        }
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
        store.updateSettings {
            it.copy(metricUnits = metric, distanceMetric = metric, temperatureMetric = metric)
        }
        launchSend(onResult) { pushUnits(metric) }
    }

    fun setDistanceUnit(metric: Boolean, onResult: (Boolean) -> Unit = {}) {
        store.updateSettings { it.copy(distanceMetric = metric, metricUnits = metric) }
        launchSend(onResult) { send(WatchCommands.UNIT_LENGTH, WatchCommands.units(metric), "length unit") }
    }

    fun setTemperatureUnit(metric: Boolean, onResult: (Boolean) -> Unit = {}) {
        store.updateSettings { it.copy(temperatureMetric = metric) }
        launchSend(onResult) { send(WatchCommands.UNIT_TEMPERATURE, WatchCommands.units(metric), "temperature unit") }
    }

    fun setSyncTimeFormat(on: Boolean, onResult: (Boolean) -> Unit = {}) {
        store.updateSettings { it.copy(syncTimeFormat = on) }
        if (on) launchSend(onResult) { send(WatchCommands.TIME_FORMAT, WatchCommands.timeFormat(store.settings.value.resolveIs24Hour(app)), "time format") }
        else onResult(true)
    }

    fun setTimeFormatMode(mode: TimeFormatMode, onResult: (Boolean) -> Unit = {}) {
        store.updateSettings { it.copy(timeFormatMode = mode, syncTimeFormat = true) }
        launchSend(onResult) { send(WatchCommands.TIME_FORMAT, WatchCommands.timeFormat(store.settings.value.resolveIs24Hour(app)), "time format") }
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

    fun saveQuickReplies(replies: List<String>, onResult: (Boolean) -> Unit = {}) {
        store.saveQuickReplies(replies)
        launchSend(onResult) {
            send(WatchCommands.QUICK_REPLY_SYNC, WatchCommands.quickReplies(store.quickReplies.value), "quick replies")
        }
    }

    fun refreshWatchWidgets(onResult: (WatchWidgetConfig?) -> Unit = {}) {
        ble.refreshWatchWidgets(onResult)
    }

    fun saveWatchWidgets(config: WatchWidgetConfig, onResult: (Boolean) -> Unit = {}) {
        store.saveWatchWidgets(config)
        launchSend(onResult) { ble.saveWatchWidgets(config) }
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
        private const val DND_ALARM_REQUEST_CODE = 4401
        private const val ACTION_DND_BOUNDARY = "com.cmfwatch.companion.action.DND_BOUNDARY"
        private const val DND_BYPASS_RING_INTERVAL_MS = 3_500L
        private const val DND_BYPASS_MAX_PULSES = 15

        /** Default metric/imperial guess from the phone's region, used only to pre-select the UI. */
        fun regionUsesMetric(): Boolean = Locale.getDefault().country.uppercase(Locale.ROOT) !in setOf("US", "LR", "MM")

        @Volatile private var instance: WatchFeatureController? = null
        fun getInstance(context: Context): WatchFeatureController =
            instance ?: synchronized(this) { instance ?: WatchFeatureController(context).also { instance = it } }
    }
}

/**
 * Fires at Scheduled Do Not Disturb start/end boundaries (and phone time/timezone changes) to
 * toggle `WatchCommands.DO_NOT_DISTURB` on the watch and schedule the next transition.
 */
class DndScheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val pending = goAsync()
        val controller = WatchFeatureController.getInstance(context.applicationContext)
        controller.start()
        controller.syncScheduledDndIfNeeded(force = true) { pending.finish() }
    }
}
