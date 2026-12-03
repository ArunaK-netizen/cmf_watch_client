package com.cmfwatch.companion.features

import android.content.Context
import com.cmfwatch.companion.ble.WatchCommands
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * Settings this app sends to the watch. The watch can't report its current values, so every
 * field is nullable: null means "never set from this phone" and is never sent, so the watch keeps
 * whatever it already has.
 */
data class WatchSettings(
    val continuousHeartRate: Boolean? = null,
    val allDaySpo2: Boolean? = null,
    val stressMonitoring: Boolean? = null,
    val wristRaise: Boolean? = null,
    val heartAlerts: HeartAlerts? = null,
    val moveReminder: Reminder? = null,
    val waterReminder: Reminder? = null,
    val metricUnits: Boolean? = null,
    val syncTimeFormat: Boolean = true,
    val syncGoals: Boolean = false,
    val weatherEnabled: Boolean = true
)

data class HeartAlerts(val highBpm: Int = 0, val lowBpm: Int = 0, val lowSpo2: Int = 0) {
    val anyOn get() = highBpm != 0 || lowBpm != 0 || lowSpo2 != 0
}

/** Times are minutes after midnight. */
data class Reminder(
    val enabled: Boolean,
    val intervalMinutes: Int = 60,
    val quietStart: Int? = null,
    val quietEnd: Int? = null
)

data class WatchAlarm(val hour: Int, val minute: Int, val enabled: Boolean = true, val repeatDays: Int = 0) {
    fun toSpec() = WatchCommands.AlarmSpec(hour, minute, enabled, repeatDays)
}

data class NotificationPrefs(
    val enabled: Boolean = true,
    val calls: Boolean = true,
    /** Packages the user switched off. Every other app is forwarded. */
    val mutedPackages: Set<String> = emptySet(),
    /** Package → last time (epoch ms) it posted a notification, for the per-app list. */
    val seenPackages: Map<String, Long> = emptyMap(),
    val skipWhenPhoneInUse: Boolean = false
)

data class WatchContact(val name: String, val number: String)

data class WomensHealthConfig(
    val enabled: Boolean = true,
    /** Epoch day (`LocalDate.toEpochDay()`) of the most recent period start date. */
    val lastPeriodStartEpochDay: Long = LocalDate.now().toEpochDay(),
    /** Optional epoch day when the latest logged period ended (null if ongoing / unspecified). */
    val markEndEpochDay: Long? = null,
    val periodLengthDays: Int = 5,
    val cycleLengthDays: Int = 28,
    val notificationsEnabled: Boolean = true,
    val periodStartAlert: Boolean = true,
    val periodStartDaysBefore: Int = 1,
    val ovulationAlert: Boolean = false,
    val ovulationDaysBefore: Int = 1,
    val fertileWindowAlert: Boolean = false,
    val fertileWindowDaysBefore: Int = 1
) {
    fun toSpec(zone: ZoneId = ZoneId.systemDefault()): WatchCommands.FemaleCycleSpec {
        val startDate = LocalDate.ofEpochDay(lastPeriodStartEpochDay)
        val startSec = startDate.atStartOfDay(zone).toEpochSecond()
        val endSec = markEndEpochDay?.takeIf { it >= lastPeriodStartEpochDay }?.let {
            LocalDate.ofEpochDay(it).atStartOfDay(zone).toEpochSecond()
        } ?: 0L
        return WatchCommands.FemaleCycleSpec(
            predictionEnabled = enabled,
            notificationsEnabled = notificationsEnabled,
            periodStartAlert = periodStartAlert,
            periodStartNotifyDaysBefore = periodStartDaysBefore,
            ovulationAlert = ovulationAlert,
            ovulationNotifyDaysBefore = ovulationDaysBefore,
            fertileWindowAlert = fertileWindowAlert,
            fertileWindowNotifyDaysBefore = fertileWindowDaysBefore,
            periodLengthDays = periodLengthDays,
            cycleLengthDays = cycleLengthDays,
            cycleStartEpochSec = startSec,
            markStartEpochSec = if (endSec > 0L) startSec else 0L,
            markEndEpochSec = endSec
        )
    }

    fun nextPeriodStartDate(today: LocalDate = LocalDate.now()): LocalDate {
        val safeCycle = cycleLengthDays.coerceIn(15, 90).toLong()
        var next = LocalDate.ofEpochDay(lastPeriodStartEpochDay).plusDays(safeCycle)
        while (next.isBefore(today)) {
            next = next.plusDays(safeCycle)
        }
        return next
    }

    fun currentCycleDay(today: LocalDate = LocalDate.now()): Int {
        val safeCycle = cycleLengthDays.coerceIn(15, 90)
        val diff = today.toEpochDay() - lastPeriodStartEpochDay
        if (diff < 0) return 1
        return ((diff % safeCycle).toInt()) + 1
    }

    fun currentPhaseLabel(today: LocalDate = LocalDate.now()): String {
        val day = currentCycleDay(today)
        val safePeriod = periodLengthDays.coerceIn(2, 15)
        val safeCycle = cycleLengthDays.coerceIn(15, 90)
        val ovulationDay = (safeCycle - 14).coerceAtLeast(safePeriod + 1)
        val fertileStart = (ovulationDay - 5).coerceAtLeast(safePeriod + 1)
        val fertileEnd = (ovulationDay + 1).coerceAtMost(safeCycle)
        return when {
            markEndEpochDay != null && today.toEpochDay() in lastPeriodStartEpochDay..markEndEpochDay -> "Period day $day"
            day <= safePeriod -> "Period day $day"
            day == ovulationDay -> "Ovulation day"
            day in fertileStart..fertileEnd -> "Fertile window"
            day < fertileStart -> "Follicular phase"
            else -> "Luteal phase"
        }
    }
}

data class WatchTaskReminder(
    val id: Int,
    val title: String,
    val epochDay: Long = LocalDate.now().toEpochDay(),
    val hour: Int = 9,
    val minute: Int = 0,
    val enabled: Boolean = true,
    val repeatMode: Int = WatchCommands.ReminderRepeat.ONCE,
    val repeatDaysMask: Int = 0,
    val completed: Boolean = false
) {
    fun toSpec(zone: ZoneId = ZoneId.systemDefault()): WatchCommands.TaskReminderSpec {
        val dt = LocalDateTime.of(LocalDate.ofEpochDay(epochDay), LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59)))
        val epochSec = dt.atZone(zone).toEpochSecond()
        return WatchCommands.TaskReminderSpec(
            id = id,
            enabled = enabled,
            remindEpochSec = epochSec,
            completed = completed,
            repeatDaysMask = repeatDaysMask,
            repeatMode = repeatMode,
            title = title
        )
    }
}

class WatchSettingsStore private constructor(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("watch_settings", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(readSettings())
    val settings: StateFlow<WatchSettings> = _settings.asStateFlow()

    private val _alarms = MutableStateFlow(readAlarms())
    val alarms: StateFlow<List<WatchAlarm>> = _alarms.asStateFlow()

    /** Whether [alarms] was ever saved from this phone (only then is it sent on reconnect). */
    val alarmsManaged: Boolean get() = prefs.contains(KEY_ALARMS)

    private val _contacts = MutableStateFlow(readContacts())
    val contacts: StateFlow<List<WatchContact>> = _contacts.asStateFlow()
    val contactsManaged: Boolean get() = prefs.contains(KEY_CONTACTS)

    /** Sport codes for the watch's workout list; null until the user arranges it here. */
    private val _sports = MutableStateFlow(readSports())
    val sports: StateFlow<List<Int>?> = _sports.asStateFlow()

    fun saveContacts(list: List<WatchContact>) {
        val trimmed = list.take(WatchCommands.MAX_CONTACTS)
        _contacts.value = trimmed
        val arr = JSONArray()
        trimmed.forEach { arr.put(JSONObject().put("n", it.name).put("p", it.number)) }
        prefs.edit().putString(KEY_CONTACTS, arr.toString()).apply()
    }

    fun saveSports(codes: List<Int>) {
        val list = codes.distinct().take(WatchCommands.MAX_SPORTS)
        _sports.value = list
        prefs.edit().putString(KEY_SPORTS, JSONArray(list).toString()).apply()
    }

    private fun readContacts(): List<WatchContact> {
        val arr = prefs.getString(KEY_CONTACTS, null)?.let { runCatching { JSONArray(it) }.getOrNull() } ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { WatchContact(it.optString("n"), it.optString("p")) } }
    }

    private fun readSports(): List<Int>? {
        val arr = prefs.getString(KEY_SPORTS, null)?.let { runCatching { JSONArray(it) }.getOrNull() } ?: return null
        return (0 until arr.length()).map { arr.optInt(it) }
    }

    private val _notifications = MutableStateFlow(readNotificationPrefs())
    val notifications: StateFlow<NotificationPrefs> = _notifications.asStateFlow()

    private val _weatherLocation = MutableStateFlow(readWeatherLocation())
    val weatherLocation: StateFlow<WeatherLocation?> = _weatherLocation.asStateFlow()

    private val _weatherStatus = MutableStateFlow(readWeatherStatus())
    val weatherStatus: StateFlow<WeatherStatus?> = _weatherStatus.asStateFlow()

    private val _worldClockCities = MutableStateFlow(readWorldClockCities())
    val worldClockCities: StateFlow<List<Int>> = _worldClockCities.asStateFlow()
    val worldClockManaged: Boolean get() = prefs.contains(KEY_WORLD_CLOCK)

    private val _womensHealth = MutableStateFlow(readWomensHealth())
    val womensHealth: StateFlow<WomensHealthConfig?> = _womensHealth.asStateFlow()

    private val _taskReminders = MutableStateFlow(readTaskReminders())
    val taskReminders: StateFlow<List<WatchTaskReminder>> = _taskReminders.asStateFlow()
    val taskRemindersManaged: Boolean get() = prefs.contains(KEY_TASK_REMINDERS)

    fun saveWorldClockCities(ids: List<Int>) {
        val clean = ids.filter { it in 1..WatchCommands.MAX_CITY_ID }.distinct().take(WatchCommands.MAX_WORLD_CLOCK_CITIES)
        _worldClockCities.value = clean
        prefs.edit().putString(KEY_WORLD_CLOCK, JSONArray(clean).toString()).apply()
    }

    fun saveWomensHealth(config: WomensHealthConfig?) {
        _womensHealth.value = config
        if (config == null) {
            prefs.edit().remove(KEY_WOMENS_HEALTH).apply()
        } else {
            val j = JSONObject()
                .put("on", config.enabled)
                .put("start", config.lastPeriodStartEpochDay)
                .put("periodDays", config.periodLengthDays)
                .put("cycleDays", config.cycleLengthDays)
                .put("notify", config.notificationsEnabled)
                .put("pAlert", config.periodStartAlert)
                .put("pBefore", config.periodStartDaysBefore)
                .put("oAlert", config.ovulationAlert)
                .put("oBefore", config.ovulationDaysBefore)
                .put("fAlert", config.fertileWindowAlert)
                .put("fBefore", config.fertileWindowDaysBefore)
            config.markEndEpochDay?.let { j.put("end", it) }
            prefs.edit().putString(KEY_WOMENS_HEALTH, j.toString()).apply()
        }
    }

    fun saveTaskReminders(list: List<WatchTaskReminder>) {
        val trimmed = list.take(WatchCommands.MAX_TASK_REMINDERS).mapIndexed { idx, r ->
            if (r.id in 1..255) r else r.copy(id = idx + 1)
        }
        _taskReminders.value = trimmed
        val arr = JSONArray()
        trimmed.forEach { r ->
            arr.put(
                JSONObject()
                    .put("id", r.id)
                    .put("title", r.title)
                    .put("day", r.epochDay)
                    .put("h", r.hour)
                    .put("m", r.minute)
                    .put("on", r.enabled)
                    .put("mode", r.repeatMode)
                    .put("days", r.repeatDaysMask)
                    .put("done", r.completed)
            )
        }
        prefs.edit().putString(KEY_TASK_REMINDERS, arr.toString()).apply()
    }

    fun saveWeatherLocation(location: WeatherLocation?) {
        _weatherLocation.value = location
        if (location == null) {
            prefs.edit().remove(KEY_WEATHER_LOC).apply()
        } else {
            val j = JSONObject()
                .put("name", location.name)
                .put("lat", location.latitude)
                .put("lon", location.longitude)
                .put("sub", location.subtitle)
                .put("auto", location.autoDetected)
            prefs.edit().putString(KEY_WEATHER_LOC, j.toString()).apply()
        }
    }

    fun saveWeatherStatus(status: WeatherStatus?) {
        _weatherStatus.value = status
        if (status == null) {
            prefs.edit().remove(KEY_WEATHER_STATUS).apply()
        } else {
            val j = JSONObject()
                .put("loc", status.locationName)
                .put("temp", status.tempC)
                .put("max", status.maxTempC)
                .put("min", status.minTempC)
                .put("cond", status.conditionLabel)
                .put("at", status.updatedAtMs)
                .apply { status.error?.let { put("err", it) } }
            prefs.edit().putString(KEY_WEATHER_STATUS, j.toString()).apply()
        }
    }

    fun updateSettings(transform: (WatchSettings) -> WatchSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        prefs.edit().putString(KEY_SETTINGS, settingsToJson(next).toString()).apply()
    }

    fun saveAlarms(list: List<WatchAlarm>) {
        val sorted = list.take(WatchCommands.MAX_ALARMS).sortedWith(compareBy({ it.hour }, { it.minute }))
        _alarms.value = sorted
        val arr = JSONArray()
        sorted.forEach { a ->
            arr.put(JSONObject().put("h", a.hour).put("m", a.minute).put("on", a.enabled).put("days", a.repeatDays))
        }
        prefs.edit().putString(KEY_ALARMS, arr.toString()).apply()
    }

    fun updateNotifications(transform: (NotificationPrefs) -> NotificationPrefs) {
        val next = transform(_notifications.value)
        _notifications.value = next
        prefs.edit().putString(KEY_NOTIFICATIONS, notificationsToJson(next).toString()).apply()
    }

    /** Records that [packageName] posted a notification; cheap enough to call per notification. */
    fun markSeen(packageName: String, now: Long = System.currentTimeMillis()) {
        val current = _notifications.value
        val last = current.seenPackages[packageName]
        // Only persist when the list changes meaningfully, not on every message.
        if (last != null && now - last < 6 * 60 * 60 * 1000L) return
        updateNotifications { p ->
            val pruned = p.seenPackages.filterValues { now - it < 30L * 24 * 60 * 60 * 1000 }
            p.copy(seenPackages = pruned + (packageName to now))
        }
    }

    fun clear() {
        prefs.edit().clear().apply()
        reloadFlows()
    }

    fun exportToJson(): JSONObject = JSONObject().apply {
        listOf(
            KEY_SETTINGS, KEY_ALARMS, KEY_NOTIFICATIONS, KEY_CONTACTS, KEY_SPORTS,
            KEY_WEATHER_LOC, KEY_WEATHER_STATUS, KEY_WORLD_CLOCK, KEY_WOMENS_HEALTH, KEY_TASK_REMINDERS
        ).forEach { key ->
            prefs.getString(key, null)?.let { put(key, it) }
        }
    }

    fun hasCustomConfig(): Boolean = listOf(
        KEY_SETTINGS, KEY_ALARMS, KEY_CONTACTS, KEY_SPORTS,
        KEY_WEATHER_LOC, KEY_WORLD_CLOCK, KEY_WOMENS_HEALTH, KEY_TASK_REMINDERS
    ).any { prefs.contains(it) }

    fun importFromJson(o: JSONObject, onlyIfMissing: Boolean = false) {
        val edit = prefs.edit()
        val keys = listOf(
            KEY_SETTINGS, KEY_ALARMS, KEY_NOTIFICATIONS, KEY_CONTACTS, KEY_SPORTS,
            KEY_WEATHER_LOC, KEY_WEATHER_STATUS, KEY_WORLD_CLOCK, KEY_WOMENS_HEALTH, KEY_TASK_REMINDERS
        )
        keys.forEach { key ->
            if (o.has(key) && (!onlyIfMissing || !prefs.contains(key))) {
                edit.putString(key, o.getString(key))
            }
        }
        edit.apply()
        reloadFlows()
    }

    private fun reloadFlows() {
        _settings.value = readSettings()
        _alarms.value = readAlarms()
        _notifications.value = readNotificationPrefs()
        _contacts.value = readContacts()
        _sports.value = readSports()
        _weatherLocation.value = readWeatherLocation()
        _weatherStatus.value = readWeatherStatus()
        _worldClockCities.value = readWorldClockCities()
        _womensHealth.value = readWomensHealth()
        _taskReminders.value = readTaskReminders()
    }

    // ------------------------------------------------------------------------------------

    private fun readSettings(): WatchSettings {
        val o = prefs.getString(KEY_SETTINGS, null)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return WatchSettings()
        fun bool(k: String) = if (o.has(k)) o.optBoolean(k) else null
        fun reminder(k: String) = o.optJSONObject(k)?.let {
            Reminder(
                enabled = it.optBoolean("on"),
                intervalMinutes = it.optInt("interval", 60),
                quietStart = if (it.has("qs")) it.optInt("qs") else null,
                quietEnd = if (it.has("qe")) it.optInt("qe") else null
            )
        }
        return WatchSettings(
            continuousHeartRate = bool("hr"),
            allDaySpo2 = bool("spo2"),
            stressMonitoring = bool("stress"),
            wristRaise = bool("raise"),
            heartAlerts = o.optJSONObject("alerts")?.let { HeartAlerts(it.optInt("high"), it.optInt("low"), it.optInt("spo2")) },
            moveReminder = reminder("move"),
            waterReminder = reminder("water"),
            metricUnits = bool("metric"),
            syncTimeFormat = o.optBoolean("timefmt", true),
            syncGoals = o.optBoolean("goals", false),
            weatherEnabled = o.optBoolean("weatherOn", true)
        )
    }

    private fun settingsToJson(s: WatchSettings): JSONObject {
        val o = JSONObject()
        s.continuousHeartRate?.let { o.put("hr", it) }
        s.allDaySpo2?.let { o.put("spo2", it) }
        s.stressMonitoring?.let { o.put("stress", it) }
        s.wristRaise?.let { o.put("raise", it) }
        s.heartAlerts?.let { o.put("alerts", JSONObject().put("high", it.highBpm).put("low", it.lowBpm).put("spo2", it.lowSpo2)) }
        fun put(k: String, r: Reminder?) = r?.let {
            val j = JSONObject().put("on", it.enabled).put("interval", it.intervalMinutes)
            it.quietStart?.let { v -> j.put("qs", v) }
            it.quietEnd?.let { v -> j.put("qe", v) }
            o.put(k, j)
        }
        put("move", s.moveReminder)
        put("water", s.waterReminder)
        s.metricUnits?.let { o.put("metric", it) }
        o.put("timefmt", s.syncTimeFormat)
        o.put("goals", s.syncGoals)
        o.put("weatherOn", s.weatherEnabled)
        return o
    }

    private fun readAlarms(): List<WatchAlarm> {
        val arr = prefs.getString(KEY_ALARMS, null)?.let { runCatching { JSONArray(it) }.getOrNull() } ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            WatchAlarm(o.optInt("h"), o.optInt("m"), o.optBoolean("on", true), o.optInt("days"))
        }
    }

    private fun readNotificationPrefs(): NotificationPrefs {
        val o = prefs.getString(KEY_NOTIFICATIONS, null)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return NotificationPrefs()
        val muted = o.optJSONArray("muted")?.let { a -> (0 until a.length()).map { a.optString(it) }.toSet() } ?: emptySet()
        val seen = o.optJSONObject("seen")?.let { j -> j.keys().asSequence().associateWith { j.optLong(it) } } ?: emptyMap()
        return NotificationPrefs(
            enabled = o.optBoolean("on", true),
            calls = o.optBoolean("calls", true),
            mutedPackages = muted,
            seenPackages = seen,
            skipWhenPhoneInUse = o.optBoolean("skipInUse", false)
        )
    }

    private fun notificationsToJson(p: NotificationPrefs): JSONObject = JSONObject()
        .put("on", p.enabled)
        .put("calls", p.calls)
        .put("muted", JSONArray(p.mutedPackages.toList()))
        .put("seen", JSONObject().apply { p.seenPackages.forEach { (k, v) -> put(k, v) } })
        .put("skipInUse", p.skipWhenPhoneInUse)

    private fun readWeatherLocation(): WeatherLocation? {
        val o = prefs.getString(KEY_WEATHER_LOC, null)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return null
        val name = o.optString("name").ifBlank { return null }
        val lat = o.optDouble("lat", Double.NaN)
        val lon = o.optDouble("lon", Double.NaN)
        if (lat.isNaN() || lon.isNaN()) return null
        return WeatherLocation(name, lat, lon, o.optString("sub"), o.optBoolean("auto", false))
    }

    private fun readWeatherStatus(): WeatherStatus? {
        val o = prefs.getString(KEY_WEATHER_STATUS, null)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return null
        return WeatherStatus(
            locationName = o.optString("loc"),
            tempC = o.optInt("temp"),
            maxTempC = o.optInt("max"),
            minTempC = o.optInt("min"),
            conditionLabel = o.optString("cond"),
            updatedAtMs = o.optLong("at"),
            error = o.optString("err").ifBlank { null }
        )
    }

    private fun readWorldClockCities(): List<Int> {
        val arr = prefs.getString(KEY_WORLD_CLOCK, null)?.let { runCatching { JSONArray(it) }.getOrNull() } ?: return emptyList()
        return (0 until arr.length()).map { arr.optInt(it) }.filter { it in 1..WatchCommands.MAX_CITY_ID }
    }

    private fun readWomensHealth(): WomensHealthConfig? {
        val o = prefs.getString(KEY_WOMENS_HEALTH, null)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return null
        return WomensHealthConfig(
            enabled = o.optBoolean("on", true),
            lastPeriodStartEpochDay = o.optLong("start", LocalDate.now().toEpochDay()),
            markEndEpochDay = if (o.has("end")) o.optLong("end") else null,
            periodLengthDays = o.optInt("periodDays", 5),
            cycleLengthDays = o.optInt("cycleDays", 28),
            notificationsEnabled = o.optBoolean("notify", true),
            periodStartAlert = o.optBoolean("pAlert", true),
            periodStartDaysBefore = o.optInt("pBefore", 1),
            ovulationAlert = o.optBoolean("oAlert", false),
            ovulationDaysBefore = o.optInt("oBefore", 1),
            fertileWindowAlert = o.optBoolean("fAlert", false),
            fertileWindowDaysBefore = o.optInt("fBefore", 1)
        )
    }

    private fun readTaskReminders(): List<WatchTaskReminder> {
        val arr = prefs.getString(KEY_TASK_REMINDERS, null)?.let { runCatching { JSONArray(it) }.getOrNull() } ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            WatchTaskReminder(
                id = o.optInt("id", i + 1),
                title = o.optString("title", "Reminder"),
                epochDay = o.optLong("day", LocalDate.now().toEpochDay()),
                hour = o.optInt("h", 9),
                minute = o.optInt("m", 0),
                enabled = o.optBoolean("on", true),
                repeatMode = o.optInt("mode", WatchCommands.ReminderRepeat.ONCE),
                repeatDaysMask = o.optInt("days", 0),
                completed = o.optBoolean("done", false)
            )
        }
    }

    companion object {
        private const val KEY_SETTINGS = "settings"
        private const val KEY_ALARMS = "alarms"
        private const val KEY_NOTIFICATIONS = "notifications"
        private const val KEY_CONTACTS = "contacts"
        private const val KEY_SPORTS = "sports"
        private const val KEY_WEATHER_LOC = "weather_loc"
        private const val KEY_WEATHER_STATUS = "weather_status"
        private const val KEY_WORLD_CLOCK = "world_clock"
        private const val KEY_WOMENS_HEALTH = "womens_health"
        private const val KEY_TASK_REMINDERS = "task_reminders"

        @Volatile private var instance: WatchSettingsStore? = null
        fun getInstance(context: Context): WatchSettingsStore =
            instance ?: synchronized(this) { instance ?: WatchSettingsStore(context).also { instance = it } }
    }
}
