package com.cmfwatch.companion.ble

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.cmfwatch.companion.MainActivity
import com.cmfwatch.companion.R
import com.cmfwatch.companion.domain.models.DeviceConnectionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Keeps the process alive so [CmfBleManager] can hold the watch connection and run its
 * background sync schedule while the app is closed. All connection logic lives in the manager.
 */
class CmfBleService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var ble: CmfBleManager

    override fun onCreate() {
        super.onCreate()
        ble = CmfBleManager.getInstance(applicationContext)
        com.cmfwatch.companion.features.WatchFeatureController.getInstance(applicationContext).start()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // startForeground must come first: a service started with startForegroundService()
        // that stops without it can crash the app on newer Android versions.
        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(ble.connectionState.value, ble.isReconnecting.value),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0
            )
        } catch (e: Exception) {
            // Missing Bluetooth permission or a background-start restriction: run without it.
            Log.w(TAG, "Unable to enter foreground: ${e.message}")
            stopSelf()
            return START_NOT_STICKY
        }
        if (!ble.hasSavedPairing()) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!observing) {
            observing = true
            scope.launch {
                combine(ble.connectionState, ble.isReconnecting) { s, r -> s to r }
                    .distinctUntilChanged()
                    .collect { (state, reconnecting) ->
                        notify(buildNotification(state, reconnecting))
                        com.cmfwatch.companion.widgets.CmfWidgetsUpdater.scheduleRefresh(applicationContext)
                    }
            }
            scope.launch {
                ble.batteryState.collect { bat ->
                    com.cmfwatch.companion.features.BatteryAlertManager.onBatteryUpdate(
                        applicationContext,
                        bat,
                        ble.connectedDeviceName.value
                    )
                    com.cmfwatch.companion.widgets.CmfWidgetsUpdater.scheduleRefresh(applicationContext)
                }
            }
            scope.launch {
                ble.syncCompleted.collect {
                    com.cmfwatch.companion.widgets.CmfWidgetsUpdater.scheduleRefresh(applicationContext)
                }
            }
            scope.launch {
                ble.isWorkoutActive.collect {
                    com.cmfwatch.companion.widgets.CmfWidgetsUpdater.scheduleRefresh(applicationContext)
                }
            }
        }
        if (intent?.action == ACTION_CONNECT) {
            ble.reconnectNow()
        } else {
            ble.reconnectSavedWatch()
        }
        return START_STICKY
    }

    private var observing = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun createChannel() {
        val channel = NotificationChannel(CHANNEL_ID, "Watch connection", NotificationManager.IMPORTANCE_MIN).apply {
            description = "Keeps your CMF watch connected and syncing in the background"
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun notify(notification: Notification) {
        runCatching { getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification) }
    }

    private fun buildNotification(state: DeviceConnectionState, reconnecting: Boolean): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val text = when {
            state == DeviceConnectionState.SYNCING -> "Syncing…"
            state == DeviceConnectionState.CONNECTED_PAIRED -> "Connected"
            state == DeviceConnectionState.CONNECTING || state == DeviceConnectionState.DISCOVERING_SERVICES ||
                state == DeviceConnectionState.SUBSCRIBING || state == DeviceConnectionState.AUTHENTICATING ||
                state == DeviceConnectionState.CONNECTED -> "Connecting…"
            reconnecting -> "Watch out of range — tap Connect to retry"
            else -> "Disconnected — tap Connect to reconnect"
        }
        val showConnectAction = state == DeviceConnectionState.DISCONNECTED ||
            state == DeviceConnectionState.IDLE ||
            state == DeviceConnectionState.ERROR

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_watch)
            .setContentTitle(ble.connectedDeviceName.value ?: "CMF Watch")
            .setContentText(text)
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)

        if (showConnectAction) {
            val connectIntent = Intent(this, CmfBleService::class.java).setAction(ACTION_CONNECT)
            val pendingConnect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                PendingIntent.getForegroundService(
                    this,
                    1,
                    connectIntent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            } else {
                PendingIntent.getService(
                    this,
                    1,
                    connectIntent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            }
            builder.addAction(0, "Connect", pendingConnect)
        }
        return builder.build()
    }

    companion object {
        private const val TAG = "CmfBleService"
        private const val CHANNEL_ID = "cmf_watch_connection"
        private const val NOTIFICATION_ID = 9981
        private const val ACTION_CONNECT = "com.cmfwatch.companion.action.CONNECT_WATCH"

        fun start(context: Context) {
            androidx.core.content.ContextCompat.startForegroundService(context, Intent(context, CmfBleService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, CmfBleService::class.java))
        }
    }
}

