package com.cmfwatch.companion.features

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.telephony.SmsManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.cmfwatch.companion.MainActivity
import com.cmfwatch.companion.R
import com.cmfwatch.companion.domain.algorithms.HeartAnomalyDetector
import com.cmfwatch.companion.domain.algorithms.HeartAnomalyEvent
import com.cmfwatch.companion.domain.algorithms.HeartAnomalyKind
import com.cmfwatch.companion.storage.LocalTelemetryStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant

data class SosCountdownState(
    val event: HeartAnomalyEvent,
    val secondsRemaining: Int,
    val totalSeconds: Int,
    val isTest: Boolean
)

/**
 * Coordinates resting heart-rate SOS alerts: runs a loud cancellable countdown first so
 * optical wrist-sensor glitches don't trigger accidental messages, then dispatches SMS alerts
 * (or a 1-tap SMS composer fallback when SEND_SMS is unavailable/disabled).
 */
object HeartSosManager {

    private const val TAG = "HeartSos"
    private const val CHANNEL_ID = "heart_sos_alerts"
    private const val NOTIFICATION_ID = 4301
    private const val RESULT_NOTIFICATION_ID = 4302
    const val ACTION_CANCEL_SOS = "com.cmfwatch.companion.action.CANCEL_HEART_SOS"
    const val ACTION_SEND_NOW = "com.cmfwatch.companion.action.SEND_HEART_SOS_NOW"

    private val main = Handler(Looper.getMainLooper())
    private val _countdown = MutableStateFlow<SosCountdownState?>(null)
    val countdown: StateFlow<SosCountdownState?> = _countdown.asStateFlow()

    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var appContext: Context? = null

    private val tickRunnable = object : Runnable {
        override fun run() {
            val cur = _countdown.value ?: return
            val ctx = appContext ?: return
            if (cur.secondsRemaining <= 1) {
                dispatchNow(ctx, cur.event, isTest = cur.isTest)
            } else {
                val next = cur.copy(secondsRemaining = cur.secondsRemaining - 1)
                _countdown.value = next
                showCountdownNotification(ctx, next)
                main.postDelayed(this, 1_000L)
            }
        }
    }

    fun evaluateLatestSync(context: Context) {
        val appCtx = context.applicationContext
        val store = EmergencySosStore.getInstance(appCtx)
        val cfg = store.config.value
        if (!cfg.enabled || cfg.contacts.isEmpty() || _countdown.value != null) return

        val telemetry = LocalTelemetryStore.getInstance(appCtx)
        val settings = WatchSettingsStore.getInstance(appCtx).settings.value
        val report = HeartAnomalyDetector.analyze(
            hrSamples = telemetry.getHeartRateSamples(),
            stepIntervals = telemetry.getStepIntervals(),
            workouts = telemetry.getSavedWorkouts(),
            sleepSessions = telemetry.getSleepSessions(),
            highThresholdBpm = settings.heartAlerts?.highBpm,
            lowThresholdBpm = settings.heartAlerts?.lowBpm,
            sensitivity = settings.heartAnomalySensitivity,
            dismissedEventKeys = settings.dismissedHeartAnomalyKeys
        )
        val triggerEvent = EmergencySosPolicy.findTriggerableEvent(report, cfg, Instant.now()) ?: return
        startCountdown(appCtx, triggerEvent, isTest = false)
    }

    fun startTestCountdown(context: Context) {
        val testEvent = HeartAnomalyEvent(
            timestamp = Instant.now(),
            bpm = 136,
            kind = HeartAnomalyKind.HIGH_AT_REST,
            detail = "Test alert simulation"
        )
        startCountdown(context.applicationContext, testEvent, isTest = true)
    }

    fun cancelCountdown(context: Context) {
        val ctx = context.applicationContext
        main.post {
            val wasTest = _countdown.value?.isTest ?: false
            stopAlertMedia(ctx)
            _countdown.value = null
            if (!wasTest) {
                EmergencySosStore.getInstance(ctx).update {
                    it.copy(lastIncidentSummary = "Alert canceled by you at ${Instant.now()}")
                }
            }
        }
    }

    fun sendNow(context: Context) {
        val ctx = context.applicationContext
        main.post {
            val cur = _countdown.value ?: return@post
            dispatchNow(ctx, cur.event, isTest = cur.isTest)
        }
    }

    private fun startCountdown(context: Context, event: HeartAnomalyEvent, isTest: Boolean) {
        main.post {
            if (_countdown.value != null) return@post
            appContext = context
            val total = EmergencySosStore.getInstance(context).config.value.countdownSeconds.coerceIn(15, 120)
            val initial = SosCountdownState(event, total, total, isTest)
            _countdown.value = initial
            startAlertMedia(context)
            showCountdownNotification(context, initial)
            main.removeCallbacks(tickRunnable)
            main.postDelayed(tickRunnable, 1_000L)
        }
    }

    private fun dispatchNow(context: Context, event: HeartAnomalyEvent, isTest: Boolean) {
        stopAlertMedia(context)
        _countdown.value = null
        val store = EmergencySosStore.getInstance(context)
        val cfg = store.config.value
        val location = if (cfg.includeLocation) lastKnownCoords(context) else null
        val message = EmergencySosPolicy.buildSmsBody(cfg, event, location, isTest = isTest)

        val smsGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
        var sentCount = 0
        if (cfg.autoSendSms && smsGranted && cfg.contacts.isNotEmpty()) {
            val smsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(SmsManager::class.java)
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            }
            cfg.contacts.forEach { contact ->
                runCatching {
                    val parts = smsManager?.divideMessage(message) ?: arrayListOf(message)
                    if (parts.size > 1) {
                        smsManager?.sendMultipartTextMessage(contact.phone, null, parts, null, null)
                    } else {
                        smsManager?.sendTextMessage(contact.phone, null, message, null, null)
                    }
                    sentCount++
                }.onFailure { Log.w(TAG, "SMS send failed for ${contact.phone}: ${it.message}") }
            }
        }

        val statusSummary = when {
            isTest && cfg.contacts.isEmpty() -> "[TEST] Add an emergency contact to send test SMS"
            isTest && sentCount > 0 -> "[TEST] Test SMS sent to $sentCount contact(s) (${event.bpm} bpm)"
            isTest -> "[TEST] Tap notification to send test SMS (${event.bpm} bpm)"
            sentCount > 0 -> "SOS sent automatically to $sentCount contact(s) (${event.bpm} bpm)"
            else -> "SOS ready to send (${event.bpm} bpm) — tap notification"
        }
        store.update {
            it.copy(
                lastTriggeredEpochMs = if (isTest) it.lastTriggeredEpochMs else System.currentTimeMillis(),
                lastIncidentSummary = statusSummary
            )
        }
        android.widget.Toast.makeText(context, statusSummary, android.widget.Toast.LENGTH_LONG).show()

        if (cfg.contacts.isNotEmpty()) {
            showResultNotification(context, cfg, message, sentCount > 0, isTest)
        }
    }

    @SuppressLint("MissingPermission")
    private fun lastKnownCoords(context: Context): Pair<Double, Double>? {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) return null
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val best = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .mapNotNull { provider -> runCatching { lm.getLastKnownLocation(provider) }.getOrNull() }
            .maxByOrNull { it.time } ?: return null
        return best.latitude to best.longitude
    }

    private fun startAlertMedia(context: Context) {
        val uri = RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_NOTIFICATION)
        if (player == null && uri != null) {
            player = runCatching {
                MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    setDataSource(context, uri)
                    isLooping = true
                    prepare()
                    start()
                }
            }.onFailure { Log.w(TAG, "SOS audio start failed", it) }.getOrNull()
        }
        vibrator = vibratorOf(context)?.also { v ->
            runCatching { v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 500, 350), 0)) }
        }
    }

    private fun stopAlertMedia(context: Context) {
        main.removeCallbacks(tickRunnable)
        player?.let { runCatching { it.stop() }; it.release() }
        player = null
        vibrator?.let { runCatching { it.cancel() } }
        vibrator = null
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }

    private fun vibratorOf(context: Context): Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }

    private fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.sos_notif_channel_name),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = context.getString(R.string.sos_notif_channel_desc)
                    setSound(null, null)
                }
            )
        }
    }

    private fun showCountdownNotification(context: Context, state: SosCountdownState) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        ensureChannel(context)

        val cancelPi = PendingIntent.getBroadcast(
            context,
            9101,
            Intent(context, HeartSosReceiver::class.java).setAction(ACTION_CANCEL_SOS),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val sendNowPi = PendingIntent.getBroadcast(
            context,
            9102,
            Intent(context, HeartSosReceiver::class.java).setAction(ACTION_SEND_NOW),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val openPi = PendingIntent.getActivity(
            context,
            9103,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val title = context.getString(
            if (state.isTest) R.string.sos_notif_title_test else R.string.sos_notif_title,
            state.event.bpm
        )
        val body = context.getString(
            if (state.isTest) R.string.sos_notif_body_test else R.string.sos_notif_body,
            state.secondsRemaining
        )

        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_watch)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPi)
            .addAction(0, context.getString(R.string.common_im_ok_cancel), cancelPi)
            .addAction(0, context.getString(R.string.common_send_now), sendNowPi)
            .build()

        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notif) }
    }

    private fun showResultNotification(
        context: Context,
        cfg: EmergencySosConfig,
        message: String,
        wasAutoSent: Boolean,
        isTest: Boolean = false
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        ensureChannel(context)

        val numbers = cfg.contacts.joinToString(";") { it.phone }
        val smsIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$numbers")).apply {
            putExtra("sms_body", message)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        val contentPi = if (wasAutoSent || cfg.contacts.isEmpty()) {
            PendingIntent.getActivity(
                context,
                9104,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        } else {
            PendingIntent.getActivity(
                context,
                9105,
                smsIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        }

        val baseTitle = context.getString(if (wasAutoSent) R.string.sos_notif_sent_title else R.string.sos_notif_tap_title)
        val title = if (isTest) "[TEST] $baseTitle" else baseTitle
        val body = if (wasAutoSent) {
            context.getString(R.string.sos_notif_sent_body, cfg.contacts.size)
        } else {
            context.getString(R.string.sos_notif_tap_body, cfg.contacts.firstOrNull()?.name ?: "contacts")
        }

        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_watch)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(contentPi)
            .build()

        runCatching { NotificationManagerCompat.from(context).notify(RESULT_NOTIFICATION_ID, notif) }
    }
}

class HeartSosReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            HeartSosManager.ACTION_CANCEL_SOS -> HeartSosManager.cancelCountdown(context)
            HeartSosManager.ACTION_SEND_NOW -> HeartSosManager.sendNow(context)
        }
    }
}
