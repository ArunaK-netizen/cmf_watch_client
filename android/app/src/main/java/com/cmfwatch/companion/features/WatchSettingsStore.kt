package com.cmfwatch.companion.features

import android.content.Context
import com.cmfwatch.companion.ble.WatchCommands
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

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
    val syncGoals: Boolean = false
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
        _settings.value = WatchSettings()
        _alarms.value = emptyList()
        _notifications.value = NotificationPrefs()
        _contacts.value = emptyList()
        _sports.value = null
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
            syncGoals = o.optBoolean("goals", false)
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

    companion object {
        private const val KEY_SETTINGS = "settings"
        private const val KEY_ALARMS = "alarms"
        private const val KEY_NOTIFICATIONS = "notifications"
        private const val KEY_CONTACTS = "contacts"
        private const val KEY_SPORTS = "sports"

        @Volatile private var instance: WatchSettingsStore? = null
        fun getInstance(context: Context): WatchSettingsStore =
            instance ?: synchronized(this) { instance ?: WatchSettingsStore(context).also { instance = it } }
    }
}
