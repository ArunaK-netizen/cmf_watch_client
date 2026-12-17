package com.cmfwatch.companion.ui.home

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cmfwatch.companion.ble.CmfBleManager
import com.cmfwatch.companion.ble.CmfBleService
import com.cmfwatch.companion.ble.WatchCommands
import com.cmfwatch.companion.domain.algorithms.PairingQr
import com.cmfwatch.companion.domain.algorithms.SleepAnalytics
import com.cmfwatch.companion.domain.models.CmfSport
import com.cmfwatch.companion.domain.models.DashboardSummary
import com.cmfwatch.companion.domain.models.DeviceConnectionState
import com.cmfwatch.companion.domain.models.isReady
import com.cmfwatch.companion.storage.HealthSnapshotStore
import com.cmfwatch.companion.storage.LocalTelemetryStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * Bridges [CmfBleManager] (live link + decoded telemetry) and [LocalTelemetryStore]
 * (history) into one [DashboardSummary] for the UI.
 *
 * Telemetry is persisted on a background dispatcher; the UI state is rebuilt from the store
 * so every screen shows the same, de-duplicated history.
 */
private const val REFRESH_DEBOUNCE_MS = 400L

private data class WorkoutRefreshResult(
    val workouts: List<com.cmfwatch.companion.storage.SavedWorkout>,
    val gpsPoints: List<com.cmfwatch.companion.domain.models.WorkoutGpsPoint>,
    val vitalityDays: List<com.cmfwatch.companion.ble.TelemetryDecoders.WatchVitalityReading>,
    val fitnessOverview: com.cmfwatch.companion.domain.algorithms.FitnessLoadOverview?
)

class HomeViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application
    private val snapshotStore = HealthSnapshotStore(application)
    private val store = LocalTelemetryStore.getInstance(application)
    private val ble = CmfBleManager.getInstance(application)

    private val _uiState = MutableStateFlow(initialState())
    val uiState: StateFlow<DashboardSummary> = _uiState.asStateFlow()

    // Initialized before `init` so synchronous StateFlow collectors during startup never see null.
    private enum class Refresh { HEART_RATE, ACTIVITY, SLEEP, WORKOUTS, VITALS }
    private val pendingRefresh = mutableSetOf<Refresh>()
    private var refreshJob: kotlinx.coroutines.Job? = null
    private var refreshRunning = false

    // Timestamps of the newest point readings, so a late-arriving older batch can't overwrite them.

    init {
        com.cmfwatch.companion.features.WatchFeatureController.getInstance(application).start()
        observeConnection()
        observeTelemetry()
        startWorkoutTicker()
        if (ble.hasSavedPairing()) startBackgroundService()
    }

    private fun initialState(): DashboardSummary {
        val cached = snapshotStore.load()
        return cached.copy(
            connectionState = ble.connectionState.value,
            bluetoothEnabled = ble.bluetoothEnabled.value,
            isPairedWithWatch = ble.hasSavedPairing(),
            deviceName = ble.connectedDeviceName.value
        )
    }

    // ------------------------------------------------------------------------------------
    // Connection
    // ------------------------------------------------------------------------------------

    private fun observeConnection() {
        viewModelScope.launch {
            ble.connectionState.collect { s ->
                _uiState.update { it.copy(connectionState = s) }
                com.cmfwatch.companion.widgets.CmfWidgetsUpdater.scheduleRefresh(app)
            }
        }
        viewModelScope.launch { ble.connectionMessage.collect { m -> _uiState.update { it.copy(connectionMessage = m) } } }
        viewModelScope.launch { ble.isReconnecting.collect { r -> _uiState.update { it.copy(isReconnecting = r) } } }
        viewModelScope.launch { ble.isScanning.collect { s -> _uiState.update { it.copy(isScanning = s) } } }
        viewModelScope.launch { ble.discoveredDevices.collect { d -> _uiState.update { it.copy(discoveredDevices = d) } } }
        viewModelScope.launch { ble.bluetoothEnabled.collect { e -> _uiState.update { it.copy(bluetoothEnabled = e) } } }
        viewModelScope.launch { ble.connectedDeviceName.collect { n -> _uiState.update { it.copy(deviceName = n) } } }
        viewModelScope.launch { ble.firmwareVersion.collect { v -> _uiState.update { it.copy(firmwareVersion = v) } } }
        viewModelScope.launch {
            ble.activeWatchface.collect { face ->
                _uiState.update {
                    it.copy(
                        activeWatchfaceName = face?.name,
                        activeWatchfaceGroup = face?.group,
                        activeWatchfacePreviewPath = face?.previewPath
                    )
                }
            }
        }
        viewModelScope.launch {
            ble.isPairedWithWatch.collect { paired ->
                _uiState.update { it.copy(isPairedWithWatch = paired) }
                if (paired) startBackgroundService()
            }
        }
        viewModelScope.launch {
            ble.batteryState.collect { battery ->
                if (battery != null) {
                    _uiState.update { it.copy(deviceBatteryLevel = battery.level, isDeviceCharging = battery.isCharging) }
                    persistSnapshot()
                }
            }
        }
        viewModelScope.launch {
            ble.syncCompleted.collect { at ->
                _uiState.update { it.copy(lastSyncedAt = at) }
                persistSnapshot()
                com.cmfwatch.companion.backup.GoogleDriveBackupManager.getInstance(app)
                    .scheduleAutoBackup(minIntervalMs = 10 * 60 * 1000L)
                com.cmfwatch.companion.health.HealthConnectSyncManager.getInstance(app)
                    .scheduleAutoSync()
            }
        }
    }

    // ------------------------------------------------------------------------------------
    // Telemetry
    // ------------------------------------------------------------------------------------

    private fun observeTelemetry() {
        // Load history from disk off the main thread, then publish it.
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.getHeartRateSamples() } // forces store init on IO
            refreshFromStore()
        }

        viewModelScope.launch {
            ble.heartRateBatches.collect { batch ->
                withContext(Dispatchers.Default) { store.saveHeartRateSamples(batch) }
                scheduleRefresh(Refresh.HEART_RATE)
            }
        }
        viewModelScope.launch { ble.restingHeartRate.collect { r ->
            if (r != null) {
                _uiState.update { it.copy(restingHeartRate = r) }
                scheduleRefresh(Refresh.WORKOUTS)
            }
        } }
        viewModelScope.launch {
            ble.stepBatches.collect { batch ->
                withContext(Dispatchers.Default) { store.saveStepIntervals(batch) }
                scheduleRefresh(Refresh.ACTIVITY)
            }
        }
        viewModelScope.launch {
            ble.spO2Batches.collect { batch ->
                withContext(Dispatchers.Default) { store.saveSpO2Samples(batch) }
                scheduleRefresh(Refresh.VITALS)
            }
        }
        viewModelScope.launch {
            ble.stressBatches.collect { batch ->
                withContext(Dispatchers.Default) { store.saveStressSamples(batch) }
                scheduleRefresh(Refresh.VITALS)
            }
        }
        viewModelScope.launch {
            ble.sleepSessions.collect { session ->
                withContext(Dispatchers.Default) { store.saveSleepSession(session) }
                scheduleRefresh(Refresh.SLEEP)
            }
        }
        viewModelScope.launch {
            ble.workouts.collect { list ->
                withContext(Dispatchers.Default) { store.saveWorkouts(list) }
                scheduleRefresh(Refresh.WORKOUTS)
            }
        }
        viewModelScope.launch {
            ble.gpsBatches.collect { pts ->
                withContext(Dispatchers.Default) { store.saveGpsPoints(pts) }
                scheduleRefresh(Refresh.WORKOUTS)
            }
        }
        viewModelScope.launch {
            ble.vitalityReadings.collect { reading ->
                withContext(Dispatchers.Default) { store.saveVitalityDay(reading) }
                scheduleRefresh(Refresh.WORKOUTS)
            }
        }

        // Live workout on the watch.
        viewModelScope.launch {
            ble.isWorkoutActive.collect { a ->
                _uiState.update { it.copy(isWorkoutActive = a) }
                com.cmfwatch.companion.widgets.CmfWidgetsUpdater.scheduleRefresh(app)
            }
        }
        viewModelScope.launch { ble.isWorkoutLinked.collect { l -> _uiState.update { it.copy(isWorkoutLinked = l) } } }
        viewModelScope.launch { ble.isWorkoutPaused.collect { p -> _uiState.update { it.copy(isWorkoutPaused = p) } } }
        viewModelScope.launch { ble.activeWorkoutType.collect { t -> _uiState.update { it.copy(activeWorkoutType = t) } } }
        viewModelScope.launch { ble.liveWorkoutHeartRate.collect { bpm -> _uiState.update { it.copy(liveWorkoutBpm = bpm) } } }
        viewModelScope.launch { ble.liveWorkoutCalories.collect { kcal -> _uiState.update { it.copy(liveWorkoutCaloriesKcal = kcal) } } }
        viewModelScope.launch { ble.liveWorkoutDistanceMeters.collect { dist -> _uiState.update { it.copy(liveWorkoutDistanceMeters = dist) } } }
        viewModelScope.launch { ble.liveWorkoutSteps.collect { steps -> _uiState.update { it.copy(liveWorkoutSteps = steps) } } }
    }

    // A sync delivers dozens of batches within a second. Re-reading history and republishing the
    // whole dashboard for each one makes every screen recompute its charts on the main thread, so
    // refreshes are coalesced and run once the burst settles.
    // Runs on the main thread (viewModelScope), so the set and flags need no locking.
    private fun scheduleRefresh(kind: Refresh) {
        pendingRefresh += kind
        if (refreshRunning) return // the running pass loops until nothing is pending
        refreshJob?.cancel() // still waiting: restart the quiet period
        refreshJob = viewModelScope.launch {
            kotlinx.coroutines.delay(REFRESH_DEBOUNCE_MS)
            refreshRunning = true
            try {
                while (pendingRefresh.isNotEmpty()) {
                    val kinds = pendingRefresh.toSet()
                    pendingRefresh.clear()
                    if (Refresh.HEART_RATE in kinds) refreshHeartRate()
                    if (Refresh.ACTIVITY in kinds) refreshActivity()
                    if (Refresh.SLEEP in kinds) refreshSleep()
                    if (Refresh.WORKOUTS in kinds) refreshWorkouts()
                    if (Refresh.VITALS in kinds) refreshVitals()
                }
            } finally {
                refreshRunning = false
            }
        }
    }

    private suspend fun refreshFromStore() {
        refreshHeartRate()
        refreshActivity()
        refreshSleep()
        refreshWorkouts()
        refreshVitals()
    }

    private suspend fun refreshVitals() {
        val (spo2, stress) = withContext(Dispatchers.Default) { store.getSpO2Samples() to store.getStressSamples() }
        _uiState.update {
            it.copy(
                spo2All = spo2,
                stressAll = stress,
                latestSpO2 = spo2.lastOrNull { s -> s.timestamp.isToday() }?.percentage,
                latestStressScore = stress.lastOrNull { s -> s.timestamp.isToday() }?.score
            )
        }
        persistSnapshot()
    }

    private suspend fun refreshHeartRate() {
        val (all, today) = withContext(Dispatchers.Default) {
            val all = store.getHeartRateSamples()
            all to all.filter { it.timestamp.isToday() }
        }
        _uiState.update {
            it.copy(
                hrSamplesAll = all,
                hrSamplesToday = today,
                // The newest reading taken today — never an older one that happened to arrive last.
                latestHeartRate = today.maxByOrNull { s -> s.timestamp }?.bpm
            )
        }
        persistSnapshot()
        withContext(Dispatchers.Default) {
            com.cmfwatch.companion.features.HeartSosManager.evaluateLatestSync(app)
        }
    }

    private suspend fun refreshActivity() {
        val result = withContext(Dispatchers.Default) {
            val zone = ZoneId.systemDefault()
            val all = com.cmfwatch.companion.domain.algorithms.StepAggregation.toDeltas(store.getStepIntervals(), zone)
            val today = all.filter { it.timestamp.isToday() }
            ActivityTotals(
                all = all,
                today = today,
                steps = today.sumOf { it.steps },
                km = today.sumOf { it.distanceMeters.toDouble() }.toFloat() / 1000f,
                kcal = today.sumOf { it.caloriesKcal.toDouble() }.roundToInt(),
                stand = store.computeStandHoursToday()
            )
        }
        _uiState.update {
            it.copy(
                stepIntervalsAll = result.all,
                stepIntervalsToday = result.today,
                todaySteps = result.steps.takeIf { _ -> result.today.isNotEmpty() },
                todayDistanceKm = result.km.takeIf { _ -> result.today.isNotEmpty() },
                todayCaloriesKcal = result.kcal.takeIf { _ -> result.today.isNotEmpty() },
                activeStandHours = result.stand
            )
        }
        persistSnapshot()
    }

    private data class ActivityTotals(
        val all: List<com.cmfwatch.companion.domain.models.StepInterval>,
        val today: List<com.cmfwatch.companion.domain.models.StepInterval>,
        val steps: Int,
        val km: Float,
        val kcal: Int,
        val stand: Int
    )

    private suspend fun refreshSleep() {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val all = withContext(Dispatchers.Default) { store.getSleepSessions() }
        // Today dashboard metrics sum all sleep (night sleep + naps) whose wake-up ended today;
        // latestSleepSession holds the primary session, while older nights stay in sleepSessionsAll.
        val todaySleep = SleepAnalytics.sessionForWakeDate(all, today, zone)
        val todaySleepMinutes = SleepAnalytics.totalSleepMinutesForWakeDate(all, today, zone)
        _uiState.update {
            it.copy(
                sleepSessionsAll = all,
                latestSleepSession = todaySleep,
                lastSleepMinutes = todaySleepMinutes
            )
        }
        persistSnapshot()
    }

    private suspend fun refreshWorkouts() {
        val refreshed = withContext(Dispatchers.Default) {
            val w = store.getSavedWorkouts()
            val g = store.getGpsPoints()
            val vitality = store.getVitalityDays()
            val ov = com.cmfwatch.companion.domain.algorithms.WorkoutAnalytics.buildWatchOnlyFitnessOverview(
                workouts = w,
                vitalityDays = vitality
            )
            WorkoutRefreshResult(w, g, vitality, ov)
        }
        _uiState.update {
            it.copy(
                workoutsAll = refreshed.workouts,
                workoutsToday = refreshed.workouts.filter { w -> w.startTime.isToday() },
                gpsPointsAll = refreshed.gpsPoints,
                watchVitalityDays = refreshed.vitalityDays,
                fitnessOverview = refreshed.fitnessOverview
            )
        }
    }

    private fun startWorkoutTicker() {
        viewModelScope.launch {
            while (true) {
                val seconds = if (_uiState.value.isWorkoutActive) ble.currentWorkoutActiveSeconds() else 0
                if (seconds != _uiState.value.liveWorkoutDurationSec) {
                    _uiState.update { it.copy(liveWorkoutDurationSec = seconds) }
                }
                delay(1_000)
            }
        }
    }

    private fun persistSnapshot() {
        val s = _uiState.value
        viewModelScope.launch(Dispatchers.IO) {
            snapshotStore.save(s)
            com.cmfwatch.companion.widgets.CmfWidgetsUpdater.scheduleRefresh(app)
        }
    }

    private fun Instant.isToday(): Boolean {
        val zone = ZoneId.systemDefault()
        return atZone(zone).toLocalDate() == LocalDate.now(zone)
    }

    private fun startBackgroundService() {
        if (!ble.hasSavedPairing() || !hasConnectPermission()) return
        try {
            CmfBleService.start(app)
        } catch (e: Exception) {
            // Starting a foreground service can be refused (e.g. from the background on Android 12+);
            // the connection still works while the app is open.
            android.util.Log.w("HomeViewModel", "Could not start background service: ${e.message}")
        }
    }

    // ------------------------------------------------------------------------------------
    // UI actions
    // ------------------------------------------------------------------------------------

    fun setAppInForeground(foreground: Boolean) = ble.setAppInForeground(foreground)

    fun refreshBluetoothState() = ble.refreshBluetoothState()

    /** Called whenever permissions and Bluetooth are available: reconnect the saved watch. */
    fun onBluetoothReady() {
        if (ble.hasSavedPairing()) {
            startBackgroundService()
            ble.reconnectSavedWatch()
        }
    }

    private fun hasConnectPermission(): Boolean =
        android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S ||
            androidx.core.content.ContextCompat.checkSelfPermission(app, android.Manifest.permission.BLUETOOTH_CONNECT) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED

    fun startScan() = ble.startScan()

    fun stopScan() = ble.stopScan()

    fun connectToWatch(macAddress: String) {
        snapshotStore.savePreferredDevice(macAddress)
        ble.connect(macAddress)
    }

    /**
     * Handle the text of a QR code scanned from the watch's pairing screen.
     * Returns false if no watch address could be found in it.
     */
    fun onPairingQrScanned(text: String): Boolean {
        val mac = PairingQr.extractMac(text) ?: return false
        connectToWatch(mac)
        return true
    }

    fun disconnect() = ble.disconnect()

    fun retryConnection() {
        val mac = ble.getSavedDeviceMac() ?: return
        ble.connect(mac)
    }

    fun unpairWatch() {
        runCatching { CmfBleService.stop(app) }
        ble.unpair()
        store.clearAll()
        com.cmfwatch.companion.features.WatchSettingsStore.getInstance(app).clear()
        _uiState.value = DashboardSummary(
            latestHeartRate = null,
            restingHeartRate = null,
            latestSpO2 = null,
            todaySteps = null,
            todayDistanceKm = null,
            todayCaloriesKcal = null,
            lastSleepMinutes = null,
            latestStressScore = null,
            deviceBatteryLevel = null,
            connectionState = DeviceConnectionState.IDLE,
            lastSyncedAt = null,
            isPairedWithWatch = false,
            bluetoothEnabled = ble.bluetoothEnabled.value
        )
        viewModelScope.launch(Dispatchers.IO) { snapshotStore.clear() }
    }

    fun triggerSync() = ble.triggerSync()

    fun refreshAfterRestore() {
        viewModelScope.launch {
            refreshFromStore()
        }
    }

    fun findMyWatch(onResult: (Boolean) -> Unit) = ble.findMyWatch(onResult)

    fun startWatchWorkout(sport: CmfSport, onResult: (Boolean) -> Unit = {}) =
        ble.startWatchWorkout(sport, onResult)

    fun pauseWatchWorkout(onResult: (Boolean) -> Unit = {}) =
        ble.controlWatchWorkout(WatchCommands.LinkageAction.PAUSE, onResult)

    fun resumeWatchWorkout(onResult: (Boolean) -> Unit = {}) =
        ble.controlWatchWorkout(WatchCommands.LinkageAction.RESUME, onResult)

    fun stopWatchWorkout(onResult: (Boolean) -> Unit = {}) =
        ble.controlWatchWorkout(WatchCommands.LinkageAction.STOP, onResult)

    fun canSync(): Boolean = _uiState.value.connectionState.isReady()

    fun flashWatchface(binBytes: ByteArray, onProgress: (Float) -> Unit, onComplete: (Boolean) -> Unit) =
        ble.flashWatchface(binBytes, onProgress, onComplete)

    fun setStandHours(stands: Int) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.setStandHoursToday(stands) }
            refreshActivity()
            com.cmfwatch.companion.backup.GoogleDriveBackupManager.getInstance(app)
                .scheduleAutoBackup(minIntervalMs = 30_000L)
        }
    }
}
