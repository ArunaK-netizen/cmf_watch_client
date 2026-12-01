package com.cmfwatch.companion.features

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.cmfwatch.companion.MainActivity
import com.cmfwatch.companion.R

/**
 * Rings the phone when the watch's "Find phone" is used. Plays the alarm sound on the alarm
 * stream (so it is audible in silent mode), vibrates, and shows a notification with Stop.
 * Stops on its own after [MAX_RING_MS], when the watch cancels, or when the user taps Stop.
 */
object FindPhoneRinger {

    private const val TAG = "FindPhone"
    private const val CHANNEL_ID = "find_phone"
    private const val NOTIFICATION_ID = 4201
    private const val MAX_RING_MS = 30_000L
    const val ACTION_STOP = "com.cmfwatch.companion.action.STOP_FIND_PHONE"

    private val main = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private val autoStop = Runnable { stopNow(appContext ?: return@Runnable) }
    private var appContext: Context? = null

    fun start(context: Context) = main.post { startNow(context.applicationContext) }

    fun stop(context: Context) = main.post { stopNow(context.applicationContext) }

    private fun startNow(context: Context) {
        appContext = context
        if (player != null) {
            // Already ringing: just extend.
            main.removeCallbacks(autoStop)
            main.postDelayed(autoStop, MAX_RING_MS)
            return
        }
        val uri = RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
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
        }.onFailure { Log.w(TAG, "Couldn't play the find-phone sound", it) }.getOrNull()

        vibrator = vibratorOf(context)?.also { v ->
            runCatching { v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 600, 400), 0)) }
        }
        showNotification(context)
        main.postDelayed(autoStop, MAX_RING_MS)
    }

    private fun stopNow(context: Context) {
        main.removeCallbacks(autoStop)
        player?.let { p -> runCatching { p.stop() }; p.release() }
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

    private fun showNotification(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Find my phone", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Shown while your watch is ringing this phone"
                    setSound(null, null) // the ringer plays its own sound
                }
            )
        }
        val stopIntent = PendingIntent.getBroadcast(
            context, 0,
            Intent(context, FindPhoneStopReceiver::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val openIntent = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_watch)
            .setContentTitle("Your watch is looking for this phone")
            .setContentText("Tap Stop to silence it.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .setDeleteIntent(stopIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification) }
    }
}

class FindPhoneStopReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == FindPhoneRinger.ACTION_STOP) FindPhoneRinger.stop(context)
    }
}
