package com.cmfwatch.companion.features

import android.content.Context
import com.cmfwatch.companion.domain.algorithms.HeartAnomalyEvent
import com.cmfwatch.companion.domain.algorithms.HeartAnomalyKind
import com.cmfwatch.companion.domain.algorithms.HeartAnomalyReport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.Locale
import java.util.UUID

data class EmergencyContact(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val phone: String
)

data class EmergencySosConfig(
    val enabled: Boolean = false,
    val autoSendSms: Boolean = false,
    val includeLocation: Boolean = true,
    val countdownSeconds: Int = 45,
    val cooldownHours: Int = 6,
    val highThresholdBpm: Int = 130,
    val lowThresholdBpm: Int = 38,
    val wearerName: String = "",
    val contacts: List<EmergencyContact> = emptyList(),
    val lastTriggeredEpochMs: Long = 0L,
    val lastIncidentSummary: String? = null
)

object EmergencySosPolicy {
    private const val RECENT_WINDOW_SEC = 30 * 60L

    fun findTriggerableEvent(
        report: HeartAnomalyReport,
        config: EmergencySosConfig,
        now: Instant = Instant.now()
    ): HeartAnomalyEvent? {
        if (!config.enabled || config.contacts.isEmpty()) return null
        val cooldownMs = config.cooldownHours.coerceAtLeast(1) * 3_600_000L
        val nowMs = now.toEpochMilli()
        if (config.lastTriggeredEpochMs > 0L && nowMs - config.lastTriggeredEpochMs < cooldownMs) {
            return null
        }
        val windowStart = now.minusSeconds(RECENT_WINDOW_SEC)
        val windowEnd = now.plusSeconds(300L)
        return report.recentEvents
            .asSequence()
            .filter { !it.timestamp.isBefore(windowStart) && !it.timestamp.isAfter(windowEnd) }
            .firstOrNull { event ->
                when (event.kind) {
                    HeartAnomalyKind.HIGH_AT_REST -> event.bpm >= config.highThresholdBpm
                    HeartAnomalyKind.LOW_AT_REST -> event.bpm <= config.lowThresholdBpm
                    HeartAnomalyKind.BASELINE_ELEVATED -> false
                }
            }
    }

    fun buildSmsBody(
        config: EmergencySosConfig,
        event: HeartAnomalyEvent,
        location: Pair<Double, Double>? = null,
        isTest: Boolean = false
    ): String {
        val wearer = config.wearerName.trim()
        val who = if (wearer.isNotEmpty()) " for $wearer" else ""
        val kindTag = if (event.kind == HeartAnomalyKind.HIGH_AT_REST) "high resting heart rate" else "low resting heart rate"
        val base = if (isTest) {
            "[TEST - NOT A REAL EMERGENCY] Test SOS alert from CMF Companion ($kindTag ${event.bpm} bpm simulation$who). Ignore this message; no action needed."
        } else {
            "CMF Companion Alert (BETA): Unusual $kindTag (${event.bpm} bpm) detected$who while resting. Please check on them."
        }
        if (location == null) return base
        val lat = String.format(Locale.US, "%.5f", location.first)
        val lon = String.format(Locale.US, "%.5f", location.second)
        return "$base Last location: https://maps.google.com/?q=$lat,$lon"
    }
}

class EmergencySosStore private constructor(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _config = MutableStateFlow(load())
    val config: StateFlow<EmergencySosConfig> = _config.asStateFlow()

    @Synchronized
    fun update(transform: (EmergencySosConfig) -> EmergencySosConfig) {
        val updated = transform(_config.value)
        _config.value = updated
        persist(updated)
    }

    private fun load(): EmergencySosConfig {
        val raw = prefs.getString(KEY_JSON, null) ?: return EmergencySosConfig()
        return runCatching {
            val o = JSONObject(raw)
            val arr = o.optJSONArray("contacts") ?: JSONArray()
            val contacts = (0 until arr.length()).mapNotNull { i ->
                val c = arr.optJSONObject(i) ?: return@mapNotNull null
                val phone = c.optString("phone", "").trim()
                val name = c.optString("name", "").trim()
                if (phone.isEmpty()) null else EmergencyContact(
                    id = c.optString("id", UUID.randomUUID().toString()),
                    name = name.ifEmpty { phone },
                    phone = phone
                )
            }
            EmergencySosConfig(
                enabled = o.optBoolean("enabled", false),
                autoSendSms = o.optBoolean("autoSendSms", false),
                includeLocation = o.optBoolean("includeLocation", true),
                countdownSeconds = o.optInt("countdownSeconds", 45).coerceIn(15, 120),
                cooldownHours = o.optInt("cooldownHours", 6).coerceIn(1, 24),
                highThresholdBpm = o.optInt("highThresholdBpm", 130).coerceIn(100, 180),
                lowThresholdBpm = o.optInt("lowThresholdBpm", 38).coerceIn(30, 50),
                wearerName = o.optString("wearerName", ""),
                contacts = contacts,
                lastTriggeredEpochMs = o.optLong("lastTriggeredEpochMs", 0L),
                lastIncidentSummary = o.optString("lastIncidentSummary", "").ifBlank { null }
            )
        }.getOrDefault(EmergencySosConfig())
    }

    private fun persist(cfg: EmergencySosConfig) {
        val arr = JSONArray()
        cfg.contacts.forEach { c ->
            arr.put(
                JSONObject()
                    .put("id", c.id)
                    .put("name", c.name)
                    .put("phone", c.phone)
            )
        }
        val o = JSONObject()
            .put("enabled", cfg.enabled)
            .put("autoSendSms", cfg.autoSendSms)
            .put("includeLocation", cfg.includeLocation)
            .put("countdownSeconds", cfg.countdownSeconds)
            .put("cooldownHours", cfg.cooldownHours)
            .put("highThresholdBpm", cfg.highThresholdBpm)
            .put("lowThresholdBpm", cfg.lowThresholdBpm)
            .put("wearerName", cfg.wearerName)
            .put("contacts", arr)
            .put("lastTriggeredEpochMs", cfg.lastTriggeredEpochMs)
        cfg.lastIncidentSummary?.let { o.put("lastIncidentSummary", it) }
        prefs.edit().putString(KEY_JSON, o.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "cmf_emergency_sos"
        private const val KEY_JSON = "config_v1"

        @Volatile
        private var instance: EmergencySosStore? = null

        fun getInstance(context: Context): EmergencySosStore =
            instance ?: synchronized(this) {
                instance ?: EmergencySosStore(context.applicationContext).also { instance = it }
            }
    }
}
