package com.cmfwatch.companion.features

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.cmfwatch.companion.MainActivity
import com.cmfwatch.companion.R
import com.cmfwatch.companion.ble.BatteryState

enum class BatteryAlertTrigger {
    LOW_BATTERY,
    FULL_CHARGE
}

data class BatteryAlertLatchState(
    val lowNotified: Boolean = false,
    val fullNotified: Boolean = false
)

data class BatteryAlertDecision(
    val trigger: BatteryAlertTrigger?,
    val nextState: BatteryAlertLatchState
)

/**
 * Evaluates watch battery level & charging transitions with hysteresis so users get notified
 * once when the watch drops below their low-battery threshold or reaches 100% charged,
 * without repeated notification spam.
 */
object BatteryAlertPolicy {

    fun evaluate(
        level: Int,
        isCharging: Boolean,
        config: BatteryAlertConfig,
        prev: BatteryAlertLatchState
    ): BatteryAlertDecision {
        val clampedLevel = level.coerceIn(0, 100)
        val resetLowThreshold = (config.lowThresholdPct + 10).coerceAtMost(95)

        var lowNotified = prev.lowNotified
        var fullNotified = prev.fullNotified
        var trigger: BatteryAlertTrigger? = null

        if (isCharging || clampedLevel >= resetLowThreshold) {
            lowNotified = false
        }
        if ((!isCharging && clampedLevel < 98) || clampedLevel <= 94) {
            fullNotified = false
        }

        if (config.lowAlertEnabled && !isCharging && clampedLevel in 1..config.lowThresholdPct && !lowNotified) {
            lowNotified = true
            trigger = BatteryAlertTrigger.LOW_BATTERY
        } else if (config.fullChargeAlertEnabled && isCharging && clampedLevel >= 100 && !fullNotified) {
            fullNotified = true
            trigger = BatteryAlertTrigger.FULL_CHARGE
        }

        return BatteryAlertDecision(
            trigger = trigger,
            nextState = BatteryAlertLatchState(lowNotified = lowNotified, fullNotified = fullNotified)
        )
    }
}

object BatteryAlertManager {

    private const val PREFS_NAME = "cmf_battery_alert_state"
    private const val KEY_LOW_SENT = "low_sent"
    private const val KEY_FULL_SENT = "full_sent"
    private const val CHANNEL_ID = "cmf_watch_battery_alerts"
    private const val NOTIF_ID_LOW = 4401
    private const val NOTIF_ID_FULL = 4402

    fun onBatteryUpdate(context: Context, battery: BatteryState?, watchName: String? = null) {
        if (battery == null) return
        val appCtx = context.applicationContext
        val config = WatchSettingsStore.getInstance(appCtx).batteryAlerts.value
        val statePrefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val prev = BatteryAlertLatchState(
            lowNotified = statePrefs.getBoolean(KEY_LOW_SENT, false),
            fullNotified = statePrefs.getBoolean(KEY_FULL_SENT, false)
        )
        val decision = BatteryAlertPolicy.evaluate(battery.level, battery.isCharging, config, prev)
        if (decision.nextState != prev) {
            statePrefs.edit()
                .putBoolean(KEY_LOW_SENT, decision.nextState.lowNotified)
                .putBoolean(KEY_FULL_SENT, decision.nextState.fullNotified)
                .apply()
        }
        val trigger = decision.trigger ?: return
        postNotification(appCtx, trigger, battery.level, watchName ?: appCtx.getString(R.string.app_name))
    }

    @SuppressLint("MissingPermission")
    private fun postNotification(context: Context, trigger: BatteryAlertTrigger, level: Int, watchName: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ensureChannel(context)
        val openIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val (notifId, title, body) = when (trigger) {
            BatteryAlertTrigger.LOW_BATTERY -> Triple(
                NOTIF_ID_LOW,
                context.getString(R.string.battery_alert_low_notif_title, watchName),
                context.getString(R.string.battery_alert_low_notif_body, level)
            )
            BatteryAlertTrigger.FULL_CHARGE -> Triple(
                NOTIF_ID_FULL,
                context.getString(R.string.battery_alert_full_notif_title, watchName),
                context.getString(R.string.battery_alert_full_notif_body)
            )
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_watch)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(notifId, notification) }
    }

    private fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val existing = nm.getNotificationChannel(CHANNEL_ID)
        if (existing != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.battery_alert_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.battery_alert_channel_desc)
        }
        nm.createNotificationChannel(channel)
    }
}
