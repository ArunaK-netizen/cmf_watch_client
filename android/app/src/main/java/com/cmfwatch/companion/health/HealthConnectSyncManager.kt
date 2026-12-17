package com.cmfwatch.companion.health

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import com.cmfwatch.companion.ble.CmfBleManager
import com.cmfwatch.companion.storage.LocalTelemetryStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant

enum class HealthConnectAvailability {
    AVAILABLE,
    UPDATE_REQUIRED,
    UNAVAILABLE
}

data class HealthConnectUiState(
    val availability: HealthConnectAvailability = HealthConnectAvailability.UNAVAILABLE,
    val grantedPermissions: Set<String> = emptySet(),
    val autoSyncEnabled: Boolean = true,
    val isSyncing: Boolean = false,
    val lastSyncedAt: Instant? = null,
    val lastRecordCount: Int = 0,
    val lastError: String? = null
) {
    val allPermissionsGranted: Boolean
        get() = grantedPermissions.containsAll(HealthConnectSyncManager.WRITE_PERMISSIONS)
}

class HealthConnectSyncManager private constructor(context: Context) {

    companion object {
        private const val TAG = "HealthConnectSync"
        private const val PREFS = "cmf_health_connect"
        private const val KEY_AUTO_SYNC = "auto_sync_enabled"
        private const val KEY_LAST_SYNC_MS = "last_sync_ms"
        private const val KEY_LAST_COUNT = "last_count"
        private const val MIN_AUTO_SYNC_INTERVAL_MS = 3 * 60 * 1000L
        private const val CHUNK_SIZE = 100

        val WRITE_PERMISSIONS: Set<String> = setOf(
            HealthPermission.getWritePermission(StepsRecord::class),
            HealthPermission.getWritePermission(HeartRateRecord::class),
            HealthPermission.getWritePermission(OxygenSaturationRecord::class),
            HealthPermission.getWritePermission(SleepSessionRecord::class),
            HealthPermission.getWritePermission(ExerciseSessionRecord::class),
            HealthPermission.getWritePermission(TotalCaloriesBurnedRecord::class),
            HealthPermission.getWritePermission(DistanceRecord::class)
        )

        @Volatile
        private var instance: HealthConnectSyncManager? = null

        fun getInstance(context: Context): HealthConnectSyncManager =
            instance ?: synchronized(this) {
                instance ?: HealthConnectSyncManager(context.applicationContext).also { instance = it }
            }
    }

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncMutex = Mutex()
    private var lastAutoAttemptMs = 0L

    private val _state = MutableStateFlow(
        HealthConnectUiState(
            autoSyncEnabled = prefs.getBoolean(KEY_AUTO_SYNC, true),
            lastSyncedAt = prefs.getLong(KEY_LAST_SYNC_MS, 0L).takeIf { it > 0L }?.let(Instant::ofEpochMilli),
            lastRecordCount = prefs.getInt(KEY_LAST_COUNT, 0)
        )
    )
    val state: StateFlow<HealthConnectUiState> = _state.asStateFlow()

    fun refreshStatus() {
        scope.launch {
            val availability = readAvailability()
            val granted = if (availability == HealthConnectAvailability.AVAILABLE) {
                runCatching {
                    HealthConnectClient.getOrCreate(appContext)
                        .permissionController
                        .getGrantedPermissions()
                }.getOrDefault(emptySet())
            } else {
                emptySet()
            }
            _state.value = _state.value.copy(
                availability = availability,
                grantedPermissions = granted
            )
        }
    }

    fun setAutoSyncEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_SYNC, enabled).apply()
        _state.value = _state.value.copy(autoSyncEnabled = enabled)
        if (enabled) scheduleAutoSync()
    }

    fun scheduleAutoSync() {
        if (!prefs.getBoolean(KEY_AUTO_SYNC, true)) return
        val now = System.currentTimeMillis()
        if (now - lastAutoAttemptMs < MIN_AUTO_SYNC_INTERVAL_MS) return
        lastAutoAttemptMs = now
        scope.launch {
            if (readAvailability() != HealthConnectAvailability.AVAILABLE) return@launch
            val client = runCatching { HealthConnectClient.getOrCreate(appContext) }.getOrNull() ?: return@launch
            val granted = runCatching { client.permissionController.getGrantedPermissions() }.getOrDefault(emptySet())
            if (granted.intersect(WRITE_PERMISSIONS).isEmpty()) return@launch
            performSync(client, granted)
        }
    }

    fun syncNow() {
        scope.launch {
            val availability = readAvailability()
            if (availability != HealthConnectAvailability.AVAILABLE) {
                _state.value = _state.value.copy(
                    availability = availability,
                    lastError = "Health Connect is not available on this device."
                )
                return@launch
            }
            val client = runCatching { HealthConnectClient.getOrCreate(appContext) }.getOrElse {
                _state.value = _state.value.copy(lastError = it.message ?: "Unable to open Health Connect.")
                return@launch
            }
            val granted = runCatching { client.permissionController.getGrantedPermissions() }.getOrDefault(emptySet())
            if (granted.intersect(WRITE_PERMISSIONS).isEmpty()) {
                _state.value = _state.value.copy(
                    availability = availability,
                    grantedPermissions = granted,
                    lastError = "Grant at least one Health Connect write permission first."
                )
                return@launch
            }
            performSync(client, granted)
        }
    }

    fun openHealthConnectPlayStore(context: Context) {
        val pkg = "com.google.android.apps.healthdata"
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(market) }.onFailure { runCatching { context.startActivity(web) } }
    }

    private fun readAvailability(): HealthConnectAvailability =
        when (HealthConnectClient.getSdkStatus(appContext)) {
            HealthConnectClient.SDK_AVAILABLE -> HealthConnectAvailability.AVAILABLE
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HealthConnectAvailability.UPDATE_REQUIRED
            else -> HealthConnectAvailability.UNAVAILABLE
        }

    private suspend fun performSync(client: HealthConnectClient, granted: Set<String>) {
        syncMutex.withLock {
            _state.value = _state.value.copy(
                availability = HealthConnectAvailability.AVAILABLE,
                grantedPermissions = granted,
                isSyncing = true,
                lastError = null
            )
            try {
                val store = LocalTelemetryStore.getInstance(appContext)
                val modelName = CmfBleManager.getInstance(appContext).connectedDeviceName.value
                val all = HealthConnectMapper.buildAllRecords(
                    stepIntervals = store.getStepIntervals(),
                    hrSamples = store.getHeartRateSamples(),
                    spo2Samples = store.getSpO2Samples(),
                    sleepSessions = store.getSleepSessions(),
                    workouts = store.getSavedWorkouts(),
                    modelName = modelName
                ).filter { rec ->
                    when (rec) {
                        is StepsRecord -> HealthPermission.getWritePermission(StepsRecord::class) in granted
                        is HeartRateRecord -> HealthPermission.getWritePermission(HeartRateRecord::class) in granted
                        is OxygenSaturationRecord -> HealthPermission.getWritePermission(OxygenSaturationRecord::class) in granted
                        is SleepSessionRecord -> HealthPermission.getWritePermission(SleepSessionRecord::class) in granted
                        is ExerciseSessionRecord -> HealthPermission.getWritePermission(ExerciseSessionRecord::class) in granted
                        is TotalCaloriesBurnedRecord -> HealthPermission.getWritePermission(TotalCaloriesBurnedRecord::class) in granted
                        is DistanceRecord -> HealthPermission.getWritePermission(DistanceRecord::class) in granted
                        else -> false
                    }
                }

                for (chunk in all.chunked(CHUNK_SIZE)) {
                    client.insertRecords(chunk)
                }

                val now = Instant.now()
                prefs.edit()
                    .putLong(KEY_LAST_SYNC_MS, now.toEpochMilli())
                    .putInt(KEY_LAST_COUNT, all.size)
                    .apply()
                _state.value = _state.value.copy(
                    isSyncing = false,
                    lastSyncedAt = now,
                    lastRecordCount = all.size,
                    lastError = null
                )
            } catch (e: Exception) {
                Log.w(TAG, "Health Connect sync failed", e)
                _state.value = _state.value.copy(
                    isSyncing = false,
                    lastError = e.message ?: "Health Connect sync failed"
                )
            }
        }
    }
}
