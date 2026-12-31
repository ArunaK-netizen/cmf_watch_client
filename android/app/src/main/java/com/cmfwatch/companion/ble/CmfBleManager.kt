package com.cmfwatch.companion.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import com.cmfwatch.companion.domain.models.CmfSport
import com.cmfwatch.companion.domain.models.DeviceConnectionState
import com.cmfwatch.companion.domain.models.DiscoveredDevice
import com.cmfwatch.companion.domain.models.HeartRateSample
import com.cmfwatch.companion.domain.models.SleepSession
import com.cmfwatch.companion.features.WatchWidgetConfig
import com.cmfwatch.companion.domain.models.SpO2Sample
import com.cmfwatch.companion.domain.models.StepInterval
import com.cmfwatch.companion.domain.models.StressSample
import com.cmfwatch.companion.storage.SavedWorkout
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

/**
 * Connection manager for CMF watches.
 *
 * Design:
 * - Every piece of mutable state is touched only from [ble], a single-threaded dispatcher.
 *   GATT callbacks copy their data and post onto it, so there are no races between the
 *   binder thread, coroutines and the UI.
 * - Android allows one outstanding GATT operation per connection. All operations (service
 *   discovery, MTU, descriptor and characteristic writes) go through [gattOp], which waits
 *   for the matching callback with a timeout.
 * - The authentication handshake is request/reply (like the Python reference): each step is
 *   sent only after the watch answered the previous one.
 * - Every exit path (link loss, timeout, Bluetooth off, user action) runs [teardown], which
 *   closes the GATT handle — leaked handles are the classic cause of status-133 failures.
 * - Reconnection: bounded direct retries with backoff after unexpected drops, then stops cleanly
 *   until the user taps Reconnect or Bluetooth is toggled back on.
 */
@SuppressLint("MissingPermission")
@OptIn(ExperimentalCoroutinesApi::class)
class CmfBleManager private constructor(private val context: Context) {

    companion object {
        private const val TAG = "CmfBleManager"

        @Volatile
        private var INSTANCE: CmfBleManager? = null

        fun getInstance(context: Context): CmfBleManager =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: CmfBleManager(context.applicationContext).also { INSTANCE = it }
            }

        val CMF_SERVICE_UUID: UUID = UUID.fromString("0000fff0-0000-1000-8000-00805f9b34fb")
        val CMF_CMD_CHAR_UUID: UUID = UUID.fromString("0000fff1-0000-1000-8000-00805f9b34fb")
        val CMF_CMD_WRITE_CHAR_UUID: UUID = UUID.fromString("0000fff2-0000-1000-8000-00805f9b34fb")
        val SHELL_SERVICE_UUID: UUID = UUID.fromString("77d4e67c-2fe2-2334-0d35-9ccd078f529c")
        val SHELL_WRITE_CHAR_UUID: UUID = UUID.fromString("77d4ff01-2fe2-2334-0d35-9ccd078f529c")
        val SHELL_NOTIFY_CHAR_UUID: UUID = UUID.fromString("77d4ff02-2fe2-2334-0d35-9ccd078f529c")
        val CMF_DATA_SERVICE_UUID: UUID = UUID.fromString("02f00000-0000-0000-0000-00000000ffe0")
        val CMF_DATA_WRITE_CHAR_UUID: UUID = UUID.fromString("02f00000-0000-0000-0000-00000000ffe1")
        val CMF_DATA_NOTIFY_CHAR_UUID: UUID = UUID.fromString("02f00000-0000-0000-0000-00000000ffe2")
        val CCCD_DESCRIPTOR_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

        private val A5 = byteArrayOf(0xA5.toByte())

        // Opcodes (cmd1, cmd2) — cross-checked with the Python reference and Gadgetbridge.
        private val OP_TIME = 0xFFFF to 0x8004
        private val OP_FIRMWARE_GET = 0xFFFF to 0x8006
        private val OP_FIRMWARE_RET = 0xFFFF to 0x0006
        private val OP_FETCH_1 = 0xFFFF to 0x8005
        private val OP_FETCH_ACK_1 = 0xFFFF to 0x0005
        private val OP_FETCH_2 = 0xFFFF to 0x9057
        private val OP_FETCH_ACK_2 = 0xFFFF to 0xA057
        private val OP_PAIR_REQUEST = 0xFFFF to 0x8047
        private val OP_PAIR_REPLY = 0xFFFF to 0x0048
        private val OP_PHONE_NAME = 0xFFFF to 0x8049
        private val OP_WATCH_MAC = 0xFFFF to 0x0049
        private val OP_NONCE_REQUEST = 0xFFFF to 0x804B
        private val OP_NONCE_REPLY = 0xFFFF to 0x004C
        private val OP_AUTH_CONFIRM_REQUEST = 0xFFFF to 0x804D
        private val OP_AUTH_CONFIRM_REPLY = 0xFFFF to 0x0004
        private val OP_AUTH_FAILED = 0xFFFF to 0xA061
        private val OP_BATTERY = 0x005C to 0x0001
        private val OP_BATTERY_GET = 0x005C to 0x0002
        private val OP_FIND_WATCH = 0x005D to 0x0001
        private val OP_WATCHFACE_LIST = 0xFFFF to 0x9055
        private val OP_WATCHFACE_IDS = 0xFFFF to 0xA055
        private val OP_FIND_PHONE = 0x005B to 0x0001
        private val OP_MUSIC_INFO_ACK = 0xFFFF to 0xA05C
        private val OP_MUSIC_BUTTON = 0xFFFF to 0xA05D
        private val OP_WORKOUT_GPS = 0xFFFF to 0xA05A
        /**
         * Pushed by the watch on its own right after sign-in and whenever a workout starts or
         * stops (payload 0x5A). Seen on hardware; meaning inferred from timing. We use it as a
         * "something changed, sync now" nudge.
         */
        private val OP_WORKOUT_SIGNAL = 0xFFFF to 0xA06A
        private val OP_SPORT_LINKAGE_RET = 0xFFFF to 0xA076
        private val OP_SPORT_LINKAGE_GPS_RET = 0xFFFF to 0xA077
        private val OP_SPORT_LINKAGE_DATA = 0xFFFF to 0xA078
        private val OP_QUICK_REPLY_REQUEST = 0xFFFF to 0xA06E
        private val OP_QUICK_REPLY_SYNC_RET = 0xFFFF to 0xA073
        private val OP_VITALITY_RET = 0xFFFF to 0xA079
        private val OP_QUICK_CARDS_RET = 0xFFFF to 0xA06D
        /** After a start/stop signal, a workout with no new heart rate this long has ended. */
        private val WORKOUT_END_GRACE: Duration = Duration.ofSeconds(30)
        /** Hard cap: a start marker older than this is never treated as a running workout. */
        private val WORKOUT_MAX_LENGTH: Duration = Duration.ofHours(8)

        private const val DEFAULT_MTU = 23
        private const val PREFERRED_MTU = 247
        private const val MAX_RECONNECT_ATTEMPTS = 3

        private val SYNC_INTERVAL_WORKOUT: Duration = Duration.ofSeconds(15)
        private val SYNC_INTERVAL_FOREGROUND: Duration = Duration.ofSeconds(60)
        private val SYNC_INTERVAL_BACKGROUND: Duration = Duration.ofMinutes(10)
        private val SYNC_IDLE_TIMEOUT: Duration = Duration.ofSeconds(20)
        private val WORKOUT_HR_FRESHNESS: Duration = Duration.ofSeconds(65)

        private const val PREFS = "cmf_watch_prefs"
        private const val KEY_MAC = "paired_device_mac"
        private const val KEY_NAME = "paired_device_name"
        private const val KEY_FACE_ID = "last_custom_watchface_id"
        private const val KEY_APPENDED_FACES = "app_installed_face_ids"
        private const val KEY_APPENDED_FACE_NAMES = "app_installed_face_names"
        private const val KEY_ACTIVE_FACE_ID = "active_face_id"
        private const val KEY_ACTIVE_FACE_NAME = "active_face_name"
        private const val KEY_ACTIVE_FACE_GROUP = "active_face_group"
        /** Faces the watch holds (FMC, verified on hardware; the 0xA055 header claims 7). */
        const val FACE_CAPACITY = 6
        private const val FINISH_OK = 0x01
        private const val FINISH_NOT_ACTIVATED = 0x0A
    }

    // ------------------------------------------------------------------------------------
    // Threading
    // ------------------------------------------------------------------------------------

    /** Single-threaded: all mutable state below is confined to it. */
    private val ble = Dispatchers.IO.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + ble)

    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private val adapter: BluetoothAdapter? get() = bluetoothManager.adapter
    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val pairingKeyStorage = PairingKeyStorage(prefs)

    // ------------------------------------------------------------------------------------
    // Public state
    // ------------------------------------------------------------------------------------

    private val _connectionState = MutableStateFlow(DeviceConnectionState.IDLE)
    val connectionState: StateFlow<DeviceConnectionState> = _connectionState.asStateFlow()

    /** Human-readable reason for the last failure, or a progress hint; null when all is well. */
    private val _connectionMessage = MutableStateFlow<String?>(null)
    val connectionMessage: StateFlow<String?> = _connectionMessage.asStateFlow()

    private val _isReconnecting = MutableStateFlow(false)
    val isReconnecting: StateFlow<Boolean> = _isReconnecting.asStateFlow()

    private val _bluetoothEnabled = MutableStateFlow(readBluetoothEnabled())
    val bluetoothEnabled: StateFlow<Boolean> = _bluetoothEnabled.asStateFlow()

    private val _discoveredDevices = MutableStateFlow<List<DiscoveredDevice>>(emptyList())
    val discoveredDevices: StateFlow<List<DiscoveredDevice>> = _discoveredDevices.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _batteryState = MutableStateFlow<BatteryState?>(null)
    val batteryState: StateFlow<BatteryState?> = _batteryState.asStateFlow()

    private val _firmwareVersion = MutableStateFlow<String?>(null)
    val firmwareVersion: StateFlow<String?> = _firmwareVersion.asStateFlow()

    private val _isPairedWithWatch = MutableStateFlow(hasSavedPairing())
    val isPairedWithWatch: StateFlow<Boolean> = _isPairedWithWatch.asStateFlow()

    /** Faces on the watch; null until the watch has reported its list this session. */
    private val _installedFaces = MutableStateFlow<List<InstalledFace>?>(null)
    val installedFaces: StateFlow<List<InstalledFace>?> = _installedFaces.asStateFlow()

    /** Currently active watch face (name, group, and optional cached preview PNG path). */
    private val _activeWatchface = MutableStateFlow<ActiveWatchface?>(loadSavedActiveFace())
    val activeWatchface: StateFlow<ActiveWatchface?> = _activeWatchface.asStateFlow()

    /** Total watch-face count reported in the last 0xA055 header (includes side-loaded faces). */
    private val _reportedFaceCount = MutableStateFlow<Int?>(null)
    val reportedFaceCount: StateFlow<Int?> = _reportedFaceCount.asStateFlow()

    /** True while a face is being installed or removed (one transfer at a time). */
    private val _faceTransferBusy = MutableStateFlow(false)
    val faceTransferBusy: StateFlow<Boolean> = _faceTransferBusy.asStateFlow()

    /** Requests the watch makes on its own (find phone, music buttons). */
    private val _watchEvents = MutableSharedFlow<WatchEvent>(extraBufferCapacity = 16)
    val watchEvents: SharedFlow<WatchEvent> = _watchEvents.asSharedFlow()

    /** Emits each time a session finishes signing in, so settings can be re-applied. */
    private val _sessionReady = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val sessionReady: SharedFlow<Unit> = _sessionReady.asSharedFlow()

    private val _connectedDeviceName = MutableStateFlow(prefs.getString(KEY_NAME, null))
    val connectedDeviceName: StateFlow<String?> = _connectedDeviceName.asStateFlow()

    private val _isWorkoutActive = MutableStateFlow(false)
    val isWorkoutActive: StateFlow<Boolean> = _isWorkoutActive.asStateFlow()

    private val _isWorkoutLinked = MutableStateFlow(false)
    val isWorkoutLinked: StateFlow<Boolean> = _isWorkoutLinked.asStateFlow()

    private val _activeWorkoutType = MutableStateFlow(CmfSport.UNKNOWN.displayName)
    val activeWorkoutType: StateFlow<String> = _activeWorkoutType.asStateFlow()

    private val _activeWorkoutSportCode = MutableStateFlow<Int?>(null)
    val activeWorkoutSportCode: StateFlow<Int?> = _activeWorkoutSportCode.asStateFlow()

    private val _isWorkoutPaused = MutableStateFlow(false)
    val isWorkoutPaused: StateFlow<Boolean> = _isWorkoutPaused.asStateFlow()

    /** When the watch says the current workout began (marker record or first workout HR sample). */
    private val _workoutStartedAt = MutableStateFlow<Instant?>(null)
    val workoutStartedAt: StateFlow<Instant?> = _workoutStartedAt.asStateFlow()

    private val _liveWorkoutHeartRate = MutableStateFlow<Int?>(null)
    val liveWorkoutHeartRate: StateFlow<Int?> = _liveWorkoutHeartRate.asStateFlow()

    private val _liveWorkoutCalories = MutableStateFlow<Int?>(null)
    val liveWorkoutCalories: StateFlow<Int?> = _liveWorkoutCalories.asStateFlow()

    private val _liveWorkoutDistanceMeters = MutableStateFlow<Int?>(null)
    val liveWorkoutDistanceMeters: StateFlow<Int?> = _liveWorkoutDistanceMeters.asStateFlow()

    private val _liveWorkoutSteps = MutableStateFlow<Int?>(null)
    val liveWorkoutSteps: StateFlow<Int?> = _liveWorkoutSteps.asStateFlow()

    // Telemetry batches (one emission per decoded watch message).
    private val _heartRateBatches = MutableSharedFlow<List<HeartRateSample>>(extraBufferCapacity = 64)
    val heartRateBatches: SharedFlow<List<HeartRateSample>> = _heartRateBatches.asSharedFlow()

    private val _restingHeartRate = MutableStateFlow<Int?>(null)
    val restingHeartRate: StateFlow<Int?> = _restingHeartRate.asStateFlow()

    private val _stepBatches = MutableSharedFlow<List<StepInterval>>(extraBufferCapacity = 64)
    val stepBatches: SharedFlow<List<StepInterval>> = _stepBatches.asSharedFlow()

    private val _spO2Batches = MutableSharedFlow<List<SpO2Sample>>(extraBufferCapacity = 64)
    val spO2Batches: SharedFlow<List<SpO2Sample>> = _spO2Batches.asSharedFlow()

    private val _stressBatches = MutableSharedFlow<List<StressSample>>(extraBufferCapacity = 64)
    val stressBatches: SharedFlow<List<StressSample>> = _stressBatches.asSharedFlow()

    private val _sleepSessions = MutableSharedFlow<SleepSession>(extraBufferCapacity = 64)
    val sleepSessions: SharedFlow<SleepSession> = _sleepSessions.asSharedFlow()

    private val _workouts = MutableSharedFlow<List<SavedWorkout>>(extraBufferCapacity = 64)
    val workouts: SharedFlow<List<SavedWorkout>> = _workouts.asSharedFlow()

    private val _gpsBatches = MutableSharedFlow<List<com.cmfwatch.companion.domain.models.WorkoutGpsPoint>>(extraBufferCapacity = 64)
    val gpsBatches: SharedFlow<List<com.cmfwatch.companion.domain.models.WorkoutGpsPoint>> = _gpsBatches.asSharedFlow()

    private val _vitalityReadings = MutableSharedFlow<TelemetryDecoders.WatchVitalityReading>(extraBufferCapacity = 8)
    val vitalityReadings: SharedFlow<TelemetryDecoders.WatchVitalityReading> = _vitalityReadings.asSharedFlow()

    private val _watchWidgets = MutableStateFlow<com.cmfwatch.companion.features.WatchWidgetConfig?>(null)
    val watchWidgets: StateFlow<com.cmfwatch.companion.features.WatchWidgetConfig?> = _watchWidgets.asStateFlow()

    /** Emits the completion time of each history sync with the watch. */
    private val _syncCompleted = MutableSharedFlow<Instant>(replay = 1, extraBufferCapacity = 4)
    val syncCompleted: SharedFlow<Instant> = _syncCompleted.asSharedFlow()

    // ------------------------------------------------------------------------------------
    // Connection-scoped state (confined to [ble])
    // ------------------------------------------------------------------------------------

    private var bluetoothGatt: BluetoothGatt? = null
    private var cmdNotifyChar: BluetoothGattCharacteristic? = null
    private var cmdWriteChar: BluetoothGattCharacteristic? = null
    private var shellWriteChar: BluetoothGattCharacteristic? = null
    private var shellNotifyChar: BluetoothGattCharacteristic? = null
    private var dataWriteChar: BluetoothGattCharacteristic? = null
    private var dataNotifyChar: BluetoothGattCharacteristic? = null
    private var negotiatedMtu = DEFAULT_MTU
    val currentMtu: Int get() = negotiatedMtu

    private var sessionKey: ByteArray? = null
    private val frameAssembler = FrameAssembler()
    private val dataFrameAssembler = FrameAssembler()

    private sealed class LinkEvent {
        object Connected : LinkEvent()
        data class Disconnected(val status: Int) : LinkEvent()
    }

    private var linkEvents: Channel<LinkEvent>? = null
    private val gattOpMutex = Mutex()
    private var pendingGattOp: CompletableDeferred<Int>? = null
    private val replyWaiters = mutableMapOf<Pair<Int, Int>, CompletableDeferred<ByteArray>>()
    private var shellReply: CompletableDeferred<String>? = null
    private val shellBuffer = StringBuilder()

    private var connectionJob: Job? = null
    private var reconnectJob: Job? = null
    private var targetMac: String? = null
    private var userDisconnected = false
    private var reconnectAttempt = 0
    private var autoReconnectExhausted = false

    // Sync
    private var syncIdleJob: Job? = null
    private var lastSyncStartedAt: Instant = Instant.EPOCH
    private var appInForeground = false
    private var gpsPushJob: Job? = null
    private var gpsListener: LocationListener? = null
    private var lastGpsPushMs: Long = 0L
    private var linkageDataLogCount: Int = 0
    private var linkageAccumulatedActiveMs: Long = 0L
    private var linkageActiveSince: Instant? = null
    private var lastLinkageHrSavedAt: Instant? = null
    private val linkedWorkoutHrSamples = mutableListOf<HeartRateSample>()
    private val linkedWorkoutGpsPoints = mutableListOf<com.cmfwatch.companion.domain.models.WorkoutGpsPoint>()
    @Volatile private var solicitedWatchfaceRefresh = false

    // Workout detection
    private var newestWorkoutHr: Instant? = null
    private var lastCompletedWorkoutEnd: Instant? = null
    private var workoutMarker: TelemetryDecoders.WorkoutStartMarker? = null
    /** When the watch last signalled a workout change while one was running (possible stop). */
    private var endSignalAt: Instant? = null
    /** A sync was asked for while one was running; run another as soon as it finishes. */
    private var resyncRequested = false
    private var signalSyncJob: Job? = null
    private var linkageDataPollJob: Job? = null

    // Scan
    private var scanTimeoutJob: Job? = null

    // Watch face transfer
    private data class DataTransferEvent(val cmd1: Int, val cmd2: Int, val payload: ByteArray)

    private val watchfaceEvents = Channel<DataTransferEvent>(Channel.UNLIMITED)
    private val wfListEvents = Channel<ByteArray>(Channel.CONFLATED)
    private val widgetConfigEvents = Channel<com.cmfwatch.companion.features.WatchWidgetConfig>(Channel.CONFLATED)
    private val widgetSetAckEvents = Channel<Boolean>(Channel.CONFLATED)
    private val linkageRetEvents = Channel<Triple<Int, Int, Int>>(Channel.UNLIMITED)
    @Volatile private var watchfaceTransferActive = false
    @Volatile private var linkageHandshakeInProgress = false
    private var watchfaceIdListReceived = false
    private var currentCustomWatchfaceId: Int? = prefs.getInt(KEY_FACE_ID, -1).takeIf { it >= 0 }

    // Bond
    private var bondReceiver: BroadcastReceiver? = null

    private class ConnectionFailure(message: String) : Exception(message)
    private class AuthRejected : Exception("The watch rejected the saved pairing.")

    // ------------------------------------------------------------------------------------
    // Init: Bluetooth adapter state + sync scheduler
    // ------------------------------------------------------------------------------------

    private val adapterStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action != BluetoothAdapter.ACTION_STATE_CHANGED) return
            val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
            scope.launch { onAdapterStateChanged(state) }
        }
    }

    init {
        ContextCompat.registerReceiver(
            context,
            adapterStateReceiver,
            IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        scope.launch { syncSchedulerLoop() }
        scope.launch {
            _connectionState.collect { BleDiagnosticsLog.recordState(it) }
        }
    }

    private fun readBluetoothEnabled(): Boolean = try {
        bluetoothManager.adapter?.isEnabled == true
    } catch (_: SecurityException) {
        false
    }

    private fun hasConnectPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.BLUETOOTH_CONNECT) ==
            PackageManager.PERMISSION_GRANTED

    private fun hasScanPermission(): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        ContextCompat.checkSelfPermission(context, android.Manifest.permission.BLUETOOTH_SCAN) ==
            PackageManager.PERMISSION_GRANTED
    } else {
        ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun onAdapterStateChanged(state: Int) {
        when (state) {
            BluetoothAdapter.STATE_ON -> {
                _bluetoothEnabled.value = true
                _connectionMessage.value = null
                reconnectAttempt = 0
                autoReconnectExhausted = false
                reconnectSavedWatch()
            }
            BluetoothAdapter.STATE_TURNING_OFF, BluetoothAdapter.STATE_OFF -> {
                _bluetoothEnabled.value = false
                stopScanInternal()
                reconnectJob?.cancel()
                connectionJob?.cancel()
                teardown()
                _isReconnecting.value = false
                _connectionState.value = DeviceConnectionState.DISCONNECTED
            }
        }
    }

    fun refreshBluetoothState() {
        scope.launch {
            val enabled = readBluetoothEnabled()
            if (enabled != _bluetoothEnabled.value) {
                onAdapterStateChanged(if (enabled) BluetoothAdapter.STATE_ON else BluetoothAdapter.STATE_OFF)
            }
        }
    }

    // ------------------------------------------------------------------------------------
    // Pairing persistence
    // ------------------------------------------------------------------------------------

    fun hasSavedPairing(): Boolean = pairingKeyStorage.hasSavedKey() && prefs.getString(KEY_MAC, null) != null

    fun getSavedDeviceMac(): String? = prefs.getString(KEY_MAC, null)

    private fun loadAuthKey(): ByteArray? = pairingKeyStorage.load()

    private fun savePairing(mac: String, name: String?, authKey: ByteArray) {
        pairingKeyStorage.save(authKey)
        prefs.edit()
            .putString(KEY_MAC, mac)
            .putString(KEY_NAME, name ?: "CMF Watch")
            .apply()
        _isPairedWithWatch.value = true
        _connectedDeviceName.value = name ?: "CMF Watch"
    }

    private fun clearPairing() {
        pairingKeyStorage.clear()
        prefs.edit()
            .remove(KEY_MAC)
            .remove(KEY_NAME)
            .remove(KEY_FACE_ID)
            .remove(KEY_APPENDED_FACES)
            .remove(KEY_APPENDED_FACE_NAMES)
            .remove(KEY_ACTIVE_FACE_ID)
            .remove(KEY_ACTIVE_FACE_NAME)
            .remove(KEY_ACTIVE_FACE_GROUP)
            .apply()
        runCatching { facePreviewDir().deleteRecursively() }
        currentCustomWatchfaceId = null
        reportedFaceIds = emptyList()
        _reportedFaceCount.value = null
        _installedFaces.value = null
        _activeWatchface.value = null
        _isPairedWithWatch.value = false
        _connectedDeviceName.value = null
    }

    // ------------------------------------------------------------------------------------
    // Scanning
    // ------------------------------------------------------------------------------------

    fun startScan(timeoutMs: Long = 12_000) {
        scope.launch { startScanInternal(timeoutMs) }
    }

    fun stopScan() {
        scope.launch { stopScanInternal() }
    }

    private fun startScanInternal(timeoutMs: Long) {
        val adapter = adapter
        if (adapter == null || !readBluetoothEnabled()) {
            _connectionMessage.value = "Turn on Bluetooth to find your watch."
            return
        }
        if (!hasScanPermission()) {
            _connectionMessage.value = "Allow Nearby devices permission to find your watch."
            return
        }
        val scanner = adapter.bluetoothLeScanner ?: run {
            _connectionMessage.value = "This phone does not support Bluetooth LE scanning."
            return
        }
        stopScanInternal()

        // Watches already bonded to this phone may not advertise; list them too.
        val bonded = runCatching {
            adapter.bondedDevices.orEmpty()
                .filter { isCmfName(it.name) && it.type != BluetoothDevice.DEVICE_TYPE_CLASSIC }
                .map { DiscoveredDevice(name = it.name ?: "CMF Watch", address = it.address, rssi = 0) }
        }.getOrDefault(emptyList())
        _discoveredDevices.value = bonded

        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        try {
            scanner.startScan(null, settings, scanCallback)
        } catch (e: SecurityException) {
            _connectionMessage.value = "Allow Nearby devices permission to find your watch."
            return
        }
        _isScanning.value = true
        _connectionMessage.value = null
        if (_connectionState.value.isIdleLike()) _connectionState.value = DeviceConnectionState.SCANNING
        scanTimeoutJob = scope.launch {
            delay(timeoutMs)
            stopScanInternal()
        }
    }

    private fun stopScanInternal() {
        scanTimeoutJob?.cancel()
        scanTimeoutJob = null
        if (!_isScanning.value) return
        try {
            adapter?.bluetoothLeScanner?.stopScan(scanCallback)
        } catch (_: Exception) {
        }
        _isScanning.value = false
        if (_connectionState.value == DeviceConnectionState.SCANNING ||
            _connectionState.value == DeviceConnectionState.DEVICES_FOUND
        ) {
            _connectionState.value = if (_discoveredDevices.value.isNotEmpty()) {
                DeviceConnectionState.DEVICES_FOUND
            } else DeviceConnectionState.IDLE
        }
    }

    private fun isCmfName(name: String?): Boolean {
        if (name == null) return false
        val n = name.lowercase()
        return n.contains("cmf") || n.startsWith("watch pro") || n.startsWith("nothing watch")
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val name = result.scanRecord?.deviceName ?: runCatching { result.device.name }.getOrNull()
            val uuids = result.scanRecord?.serviceUuids.orEmpty().map { it.uuid }
            if (!isCmfName(name) && CMF_SERVICE_UUID !in uuids) return
            val found = DiscoveredDevice(name = name ?: "CMF Watch", address = result.device.address, rssi = result.rssi)
            scope.launch {
                if (!_isScanning.value) return@launch
                val list = _discoveredDevices.value.filterNot { it.address == found.address } + found
                _discoveredDevices.value = list.sortedByDescending { if (it.rssi == 0) -200 else it.rssi }
                if (_connectionState.value == DeviceConnectionState.SCANNING) {
                    _connectionState.value = DeviceConnectionState.DEVICES_FOUND
                }
            }
        }

        override fun onScanFailed(errorCode: Int) {
            scope.launch {
                Log.w(TAG, "BLE scan failed: $errorCode")
                _isScanning.value = false
                _connectionMessage.value = if (errorCode == SCAN_FAILED_APPLICATION_REGISTRATION_FAILED) {
                    "Bluetooth is busy. Toggle Bluetooth off and on, then try again."
                } else "Scanning failed (code $errorCode). Try again in a few seconds."
                if (_connectionState.value == DeviceConnectionState.SCANNING) _connectionState.value = DeviceConnectionState.IDLE
            }
        }
    }

    private fun DeviceConnectionState.isIdleLike() = this == DeviceConnectionState.IDLE ||
        this == DeviceConnectionState.DISCONNECTED || this == DeviceConnectionState.ERROR ||
        this == DeviceConnectionState.DEVICES_FOUND || this == DeviceConnectionState.SCANNING

    // ------------------------------------------------------------------------------------
    // Connect / disconnect
    // ------------------------------------------------------------------------------------

    /** Connect to [macAddress]. Pairs first if this phone has no key for that watch. */
    fun connect(macAddress: String) {
        scope.launch {
            reconnectAttempt = 0
            autoReconnectExhausted = false
            startConnection(macAddress.uppercase())
        }
    }

    /**
     * Reconnect to the saved watch if we have one and are not already connected. Respects a
     * user "Disconnect" and stops after [MAX_RECONNECT_ATTEMPTS] until [reconnectNow] is invoked.
     */
    fun reconnectSavedWatch() {
        scope.launch {
            if (userDisconnected || autoReconnectExhausted) return@launch
            val mac = getSavedDeviceMac() ?: return@launch
            if (!hasSavedPairing() || !readBluetoothEnabled() || !hasConnectPermission()) return@launch
            if (connectionJob?.isActive == true || reconnectJob?.isActive == true) return@launch
            startConnection(mac)
        }
    }

    /** Forces an immediate connection attempt to the saved watch (e.g. from notification Connect action). */
    fun reconnectNow() {
        scope.launch {
            val mac = getSavedDeviceMac() ?: return@launch
            if (!hasSavedPairing() || !readBluetoothEnabled() || !hasConnectPermission()) return@launch
            reconnectAttempt = 0
            autoReconnectExhausted = false
            startConnection(mac)
        }
    }

    fun disconnect() {
        scope.launch {
            userDisconnected = true
            reconnectAttempt = 0
            autoReconnectExhausted = false
            reconnectJob?.cancel()
            connectionJob?.cancel()
            teardown()
            _isReconnecting.value = false
            _connectionMessage.value = null
            _connectionState.value = DeviceConnectionState.DISCONNECTED
        }
    }

    private fun startConnection(mac: String) {
        if (connectionJob?.isActive == true && targetMac == mac) return
        stopScanInternal()
        reconnectJob?.cancel()
        connectionJob?.cancel()
        teardown()
        userDisconnected = false
        autoReconnectExhausted = false
        targetMac = mac
        connectionJob = scope.launch { runConnection(mac) }
    }

    private suspend fun runConnection(mac: String) {
        var failure: String? = null
        var authRejected = false
        try {
            establish(mac)
            // Connected and authenticated — stay here until the link drops.
            val events = linkEvents ?: return
            while (true) {
                if (events.receive() is LinkEvent.Disconnected) break
            }
            Log.i(TAG, "BLE link disconnected.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: AuthRejected) {
            authRejected = true
            failure = "Your watch no longer recognises this phone. Pair it again from the watch's QR code."
        } catch (e: PairingKeyStorageException) {
            Log.e(TAG, "Saved watch pairing data could not be accessed.", e)
            failure = e.message
        } catch (e: ConnectionFailure) {
            failure = e.message
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected connection error", e)
            failure = "Connection error: ${e.message}"
        } finally {
            withContext(NonCancellable) { teardown() }
        }

        if (authRejected) {
            clearPairing()
            _connectionState.value = DeviceConnectionState.ERROR
            _connectionMessage.value = failure
            return
        }
        if (failure != null) Log.w(TAG, "Connection attempt failed: $failure")
        scheduleReconnectOrFail(mac, failure)
    }

    private fun scheduleReconnectOrFail(mac: String, failure: String?) {
        val isSavedWatch = hasSavedPairing() && getSavedDeviceMac().equals(mac, ignoreCase = true)
        if (userDisconnected || !isSavedWatch || !readBluetoothEnabled()) {
            // First-time pairing failed (or the user stopped): report and stop.
            _isReconnecting.value = false
            _connectionState.value = if (failure != null) DeviceConnectionState.ERROR else DeviceConnectionState.DISCONNECTED
            _connectionMessage.value = failure
            return
        }
        if (reconnectAttempt >= MAX_RECONNECT_ATTEMPTS) {
            autoReconnectExhausted = true
            _isReconnecting.value = false
            _connectionState.value = DeviceConnectionState.DISCONNECTED
            _connectionMessage.value = "Watch out of range — tap Reconnect when nearby."
            Log.i(TAG, "Auto-reconnect stopped after $MAX_RECONNECT_ATTEMPTS attempts.")
            return
        }
        reconnectAttempt++
        val delayMs = when (reconnectAttempt) {
            1 -> 3_500L // Leave a >=3s gap after teardown so watch firmware isn't wedged (fmctools/fmc ble.ts)
            2 -> 8_000L
            else -> 15_000L
        }
        _isReconnecting.value = true
        _connectionState.value = DeviceConnectionState.DISCONNECTED
        _connectionMessage.value = "Reconnecting to watch ($reconnectAttempt/$MAX_RECONNECT_ATTEMPTS)…"
        reconnectJob = scope.launch {
            delay(delayMs)
            connectionJob = scope.launch { runConnection(mac) }
        }
    }

    private suspend fun establish(mac: String) {
        val adapter = adapter ?: throw ConnectionFailure("Bluetooth is not available on this phone.")
        if (!readBluetoothEnabled()) throw ConnectionFailure("Bluetooth is off.")
        if (!hasConnectPermission()) throw ConnectionFailure("Allow Nearby devices permission to connect.")
        val device = try {
            adapter.getRemoteDevice(mac)
        } catch (e: IllegalArgumentException) {
            throw ConnectionFailure("Invalid watch address: $mac")
        }

        _connectionState.value = DeviceConnectionState.CONNECTING
        val events = Channel<LinkEvent>(Channel.UNLIMITED)
        linkEvents = events
        val gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
            ?: throw ConnectionFailure("Android refused to open a Bluetooth connection.")
        bluetoothGatt = gatt

        val first = withTimeoutOrNull(20_000) { events.receive() }
        when (first) {
            null -> throw ConnectionFailure("Couldn't reach your watch. Keep it close and make sure it isn't connected to another phone.")
            is LinkEvent.Disconnected -> throw ConnectionFailure("The watch dropped the connection (status ${first.status}).")
            LinkEvent.Connected -> Unit
        }
        _isReconnecting.value = false
        _connectionMessage.value = null
        _connectionState.value = DeviceConnectionState.CONNECTED

        // Known Android quirk: discovering services immediately on a bonded device can race the
        // encryption setup. A short delay avoids spurious failures.
        if (runCatching { device.bondState }.getOrNull() == BluetoothDevice.BOND_BONDED) delay(800)

        _connectionState.value = DeviceConnectionState.DISCOVERING_SERVICES
        val discovered = gattOp(15_000) { it.discoverServices() }
        if (discovered != BluetoothGatt.GATT_SUCCESS) throw ConnectionFailure("Service discovery failed (status $discovered).")

        val cmdService = gatt.getService(CMF_SERVICE_UUID)
            ?: throw ConnectionFailure("This device doesn't look like a CMF watch (service missing).")
        cmdNotifyChar = cmdService.getCharacteristic(CMF_CMD_CHAR_UUID)
        cmdWriteChar = cmdService.getCharacteristic(CMF_CMD_WRITE_CHAR_UUID) ?: cmdNotifyChar
        if (cmdNotifyChar == null || cmdWriteChar == null) throw ConnectionFailure("Watch command channel missing.")
        gatt.getService(CMF_DATA_SERVICE_UUID)?.let {
            dataWriteChar = it.getCharacteristic(CMF_DATA_WRITE_CHAR_UUID)
            dataNotifyChar = it.getCharacteristic(CMF_DATA_NOTIFY_CHAR_UUID)
        }
        gatt.getService(SHELL_SERVICE_UUID)?.let {
            shellWriteChar = it.getCharacteristic(SHELL_WRITE_CHAR_UUID)
            shellNotifyChar = it.getCharacteristic(SHELL_NOTIFY_CHAR_UUID)
        }

        runCatching { gatt.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH) }
        val mtuStatus = gattOp(5_000) { it.requestMtu(PREFERRED_MTU) }
        if (mtuStatus != BluetoothGatt.GATT_SUCCESS) negotiatedMtu = DEFAULT_MTU
        Log.i(TAG, "MTU = $negotiatedMtu")

        _connectionState.value = DeviceConnectionState.SUBSCRIBING
        if (!enableNotifications(cmdNotifyChar!!)) throw ConnectionFailure("Couldn't subscribe to watch notifications.")
        dataNotifyChar?.let { if (!enableNotifications(it)) Log.w(TAG, "Bulk data notifications unavailable; watch faces disabled.") }

        val savedKey = loadAuthKey()?.takeIf { getSavedDeviceMac().equals(mac, ignoreCase = true) }
        _connectionState.value = DeviceConnectionState.AUTHENTICATING
        val authKey = savedKey ?: pairFirstTime()
        authenticateSession(authKey)

        val name = runCatching { device.name }.getOrNull()
        savePairing(mac, name, authKey)
        reconnectAttempt = 0
        autoReconnectExhausted = false
        _connectionMessage.value = null
        _connectionState.value = DeviceConnectionState.CONNECTED_PAIRED
        Log.i(TAG, "Watch session authenticated.")

        postAuthInit(device)
    }

    private suspend fun enableNotifications(characteristic: BluetoothGattCharacteristic): Boolean {
        val gatt = bluetoothGatt ?: return false
        if (!gatt.setCharacteristicNotification(characteristic, true)) return false
        val cccd = characteristic.getDescriptor(CCCD_DESCRIPTOR_UUID) ?: return false
        val value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        val status = gattOp(5_000) { g ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeDescriptor(cccd, value) == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                cccd.value = value
                @Suppress("DEPRECATION")
                g.writeDescriptor(cccd)
            }
        }
        return status == BluetoothGatt.GATT_SUCCESS
    }

    // ------------------------------------------------------------------------------------
    // Authentication
    // ------------------------------------------------------------------------------------

    /** First-time pairing: shell `AT GETSECRET`, then AUTH_PAIR_REQUEST/REPLY. Returns the auth key. */
    private suspend fun pairFirstTime(): ByteArray {
        val shellNotify = shellNotifyChar
        val shellWrite = shellWriteChar
        if (shellNotify == null || shellWrite == null) {
            throw ConnectionFailure("This watch isn't in pairing mode. Reset it to show the pairing QR code, then try again.")
        }
        _connectionMessage.value = "Pairing… confirm on your watch if asked."
        if (!enableNotifications(shellNotify)) throw ConnectionFailure("Couldn't open the watch's pairing channel.")

        val reply = CompletableDeferred<String>()
        shellBuffer.setLength(0)
        shellReply = reply
        val wrote = writeRaw(shellWrite, "AT GETSECRET\r\n".toByteArray(Charsets.UTF_8))
        if (!wrote) throw ConnectionFailure("Couldn't send the pairing request.")
        val text = try {
            withTimeout(15_000) { reply.await() }
        } catch (e: TimeoutCancellationException) {
            throw ConnectionFailure("The watch didn't answer the pairing request. Make sure it's showing the pairing screen.")
        } finally {
            shellReply = null
        }
        if (!text.contains("GETSECRET:") || !text.contains(",OK")) {
            throw ConnectionFailure("The watch declined pairing. It may already be paired with another phone.")
        }
        val secret = hexToBytes(text.substringAfter("GETSECRET:").substringBefore(",OK").trim())

        val rnd1 = CryptoEngine.generateRandomBytes(16)
        val pairReply = request(OP_PAIR_REQUEST, rnd1 + sha256(rnd1, secret), OP_PAIR_REPLY, encrypted = false)
        if (pairReply.size < 48) throw ConnectionFailure("Invalid pairing reply from the watch.")
        val rnd2 = pairReply.copyOfRange(0, 16)
        val signed2 = pairReply.copyOfRange(16, 48)
        if (!signed2.contentEquals(sha256(rnd2, secret))) {
            throw ConnectionFailure("Pairing verification failed. Try again.")
        }
        return CryptoEngine.deriveAuthKey(rnd1, rnd2, secret)
    }

    private suspend fun authenticateSession(authKey: ByteArray) {
        sessionKey = authKey
        val phoneName = (Build.MODEL ?: "Android").take(32)
        request(OP_PHONE_NAME, A5 + phoneName.toByteArray(Charsets.UTF_8), OP_WATCH_MAC, authStep = true)
        val nonceReply = request(OP_NONCE_REQUEST, A5, OP_NONCE_REPLY, authStep = true)
        val nonce = if (nonceReply.size >= 16) nonceReply.copyOfRange(0, 16) else nonceReply
        sessionKey = CryptoEngine.deriveSessionKey(nonce, authKey)
        request(OP_AUTH_CONFIRM_REQUEST, A5, OP_AUTH_CONFIRM_REPLY, authStep = true)
    }

    private suspend fun postAuthInit(device: BluetoothDevice) {
        setDeviceTime()
        send(OP_FIRMWARE_GET, ByteArray(0))
        send(OP_BATTERY_GET, A5)
        runCatching { bluetoothGatt?.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_BALANCED) }
        createSystemBondIfNeeded(device)
        send(WatchCommands.SPORT_LINKAGE_SET, WatchCommands.sportLinkageQuery())
        _sessionReady.tryEmit(Unit)
        syncNow()
        scope.launch {
            delay(800)
            if (!watchfaceTransferActive && (!watchfaceIdListReceived || reportedFaceIds.isEmpty())) {
                refreshWatchfaceList(timeoutMs = 3_000)
            }
            if (!watchfaceTransferActive && reportedFaceIds.isEmpty()) {
                delay(2_000)
                if (!watchfaceTransferActive) refreshWatchfaceList(timeoutMs = 3_000)
            }
        }
    }

    private suspend fun setDeviceTime() {
        val now = Instant.now()
        val offsetMs = ZoneId.systemDefault().rules.getOffset(now).totalSeconds * 1000
        val payload = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN)
            .putInt(now.epochSecond.toInt())
            .putInt(offsetMs)
            .array()
        send(OP_TIME, payload)
    }

    // ------------------------------------------------------------------------------------
    // Framed send / request
    // ------------------------------------------------------------------------------------

    /**
     * Sends one command from outside the manager (notifications, settings, music). Returns false
     * when no authenticated session is up or the write failed; never throws.
     */
    suspend fun sendToWatch(op: Pair<Int, Int>, payload: ByteArray): Boolean = withContext(ble) {
        val state = _connectionState.value
        if (state != DeviceConnectionState.CONNECTED_PAIRED && state != DeviceConnectionState.SYNCING) return@withContext false
        if (watchfaceTransferActive) return@withContext false
        runCatching { send(op, payload) }.getOrDefault(false)
    }

    private suspend fun send(
        op: Pair<Int, Int>,
        payload: ByteArray,
        encrypted: Boolean = true,
        dataChannel: Boolean = false,
        preferNoResponse: Boolean = dataChannel
    ): Boolean {
        val target = (if (dataChannel) dataWriteChar else cmdWriteChar) ?: return false
        val key = if (encrypted) sessionKey ?: return false else null
        val frames = if (op == WatchCommands.QUICK_REPLY_SYNC && payload.isNotEmpty() && payload[0] == 0x01.toByte()) {
            ProtocolFramer.buildFrames(
                op.first,
                op.second,
                payload.copyOfRange(1, payload.size),
                key,
                negotiatedMtu,
                chunkPrefix = 0x01
            )
        } else {
            ProtocolFramer.buildFrames(op.first, op.second, payload, key, negotiatedMtu)
        }
        if (op == WatchCommands.SPORT_LINKAGE_SET || op == WatchCommands.SPORT_LINKAGE_DATA_GET || op == WatchCommands.SPORTS) {
            Log.i(
                TAG,
                "TX 0x%04X/0x%04X len=%d hex=%s".format(
                    op.first,
                    op.second,
                    payload.size,
                    payload.joinToString("") { "%02x".format(it) }
                )
            )
        }
        for (frame in frames) {
            if (!writeRaw(target, frame, preferNoResponse = preferNoResponse)) {
                Log.w(TAG, "Write failed for 0x%04X/0x%04X".format(op.first, op.second))
                BleDiagnosticsLog.recordError("Write failed 0x%04X/0x%04X".format(op.first, op.second))
                return false
            }
        }
        if (op.second != 0x9064) {
            BleDiagnosticsLog.recordTx(op.first, op.second, payload.size, dataChannel = dataChannel)
        }
        return true
    }

    /** Send [op] and wait for the [reply] opcode. Throws [ConnectionFailure] on timeout. */
    private suspend fun request(
        op: Pair<Int, Int>,
        payload: ByteArray,
        reply: Pair<Int, Int>,
        encrypted: Boolean = true,
        timeoutMs: Long = 10_000,
        authStep: Boolean = false
    ): ByteArray {
        val waiter = CompletableDeferred<ByteArray>()
        replyWaiters[reply] = waiter
        try {
            if (!send(op, payload, encrypted)) throw ConnectionFailure("Lost contact with the watch while connecting.")
            return withTimeout(timeoutMs) { waiter.await() }
        } catch (e: TimeoutCancellationException) {
            throw ConnectionFailure(
                if (authStep) "The watch didn't complete sign-in. Bring it closer and try again."
                else "The watch didn't respond."
            )
        } finally {
            if (replyWaiters[reply] === waiter) replyWaiters.remove(reply)
        }
    }

    private suspend fun writeRaw(
        characteristic: BluetoothGattCharacteristic,
        bytes: ByteArray,
        preferNoResponse: Boolean = false
    ): Boolean {
        val canNoResp = (characteristic.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
        val writeType = if (preferNoResponse && bytes.size <= negotiatedMtu - 3 && canNoResp) {
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        } else {
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        }
        repeat(3) { attempt ->
            val status = gattOp(5_000) { gatt ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    gatt.writeCharacteristic(characteristic, bytes, writeType) ==
                        BluetoothStatusCodes.SUCCESS
                } else {
                    @Suppress("DEPRECATION")
                    characteristic.writeType = writeType
                    @Suppress("DEPRECATION")
                    characteristic.value = bytes
                    @Suppress("DEPRECATION")
                    gatt.writeCharacteristic(characteristic)
                }
            }
            if (status == BluetoothGatt.GATT_SUCCESS) return true
            if (bluetoothGatt == null) return false
            delay(50L * (attempt + 1))
        }
        return false
    }

    /**
     * Run one GATT operation and wait for its completion callback. Returns the callback status,
     * or null if the operation could not be started, timed out, or the link dropped.
     */
    private suspend fun gattOp(timeoutMs: Long, start: (BluetoothGatt) -> Boolean): Int? = gattOpMutex.withLock {
        val gatt = bluetoothGatt ?: return@withLock null
        val done = CompletableDeferred<Int>()
        pendingGattOp = done
        val started = try {
            start(gatt)
        } catch (e: SecurityException) {
            false
        }
        val result = if (started) withTimeoutOrNull(timeoutMs) { runCatching { done.await() }.getOrNull() } else null
        if (pendingGattOp === done) pendingGattOp = null
        result
    }

    private fun failAllWaiters() {
        pendingGattOp?.completeExceptionally(ConnectionFailure("Link lost"))
        pendingGattOp = null
        replyWaiters.values.forEach { it.completeExceptionally(ConnectionFailure("Lost contact with the watch.")) }
        replyWaiters.clear()
        shellReply?.completeExceptionally(ConnectionFailure("Lost contact with the watch."))
        shellReply = null
    }

    private fun teardown() {
        failAllWaiters()
        stopPhoneGpsPush()
        linkageDataPollJob?.cancel()
        linkageDataPollJob = null
        syncIdleJob?.cancel()
        unregisterBondReceiver()
        bluetoothGatt?.let { gatt ->
            try {
                gatt.disconnect()
            } catch (_: Exception) {
            }
            try {
                gatt.close()
            } catch (_: Exception) {
            }
        }
        bluetoothGatt = null
        linkEvents?.close()
        linkEvents = null
        cmdNotifyChar = null
        cmdWriteChar = null
        shellNotifyChar = null
        shellWriteChar = null
        dataNotifyChar = null
        dataWriteChar = null
        sessionKey = null
        negotiatedMtu = DEFAULT_MTU
        frameAssembler.reset()
        dataFrameAssembler.reset()
        solicitedWatchfaceRefresh = false
        watchfaceIdListReceived = false
        reportedFaceIds = emptyList()
        rawListedFaceIds = emptyList()
        activeSlotIndex = 0
        _reportedFaceCount.value = null
        _installedFaces.value = null
    }

    // ------------------------------------------------------------------------------------
    // GATT callback — copies data and hops onto [ble]
    // ------------------------------------------------------------------------------------

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            scope.launch {
                if (gatt !== bluetoothGatt) {
                    // A callback from a connection we already abandoned.
                    runCatching { gatt.close() }
                    return@launch
                }
                when (newState) {
                    BluetoothProfile.STATE_CONNECTED ->
                        if (status == BluetoothGatt.GATT_SUCCESS) linkEvents?.trySend(LinkEvent.Connected)
                        else linkEvents?.trySend(LinkEvent.Disconnected(status))
                    BluetoothProfile.STATE_DISCONNECTED -> {
                        failAllWaiters()
                        linkEvents?.trySend(LinkEvent.Disconnected(status))
                    }
                }
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            pendingGattOp?.complete(status)
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            scope.launch {
                if (status == BluetoothGatt.GATT_SUCCESS) negotiatedMtu = mtu
                pendingGattOp?.complete(status)
            }
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            pendingGattOp?.complete(status)
        }

        override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            pendingGattOp?.complete(status)
        }

        @Deprecated("Deprecated in API 33")
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            val value = characteristic.value?.copyOf() ?: return
            dispatchNotification(characteristic.uuid, value)
        }

        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
            dispatchNotification(characteristic.uuid, value.copyOf())
        }
    }

    private fun dispatchNotification(uuid: UUID, value: ByteArray) {
        scope.launch {
            when (uuid) {
                SHELL_NOTIFY_CHAR_UUID -> handleShellText(value)
                CMF_DATA_NOTIFY_CHAR_UUID -> handleDataChannel(value)
                else -> handleCommandChannel(value)
            }
        }
    }

    private fun handleShellText(value: ByteArray) {
        shellBuffer.append(value.decodeToString())
        val text = shellBuffer.toString()
        if (text.contains(",OK") || text.contains("ERROR")) {
            shellReply?.complete(text.trim())
            shellBuffer.setLength(0)
        }
    }

    private fun handleCommandChannel(value: ByteArray) {
        val (opcode, payload) = frameAssembler.processRawNotification(value, sessionKey) ?: return
        handleMessage(opcode, payload)
    }

    private fun handleDataChannel(value: ByteArray) {
        val (opcode, payload) = dataFrameAssembler.processRawNotification(value, sessionKey) ?: return
        if (opcode.second != 0xA064) {
            BleDiagnosticsLog.recordRx(opcode.first, opcode.second, payload.size)
        }
        if (opcode == OP_WATCHFACE_IDS) {
            handleInstalledWatchfaceIds(payload)
            return
        }
        replyWaiters.remove(opcode)?.complete(payload)
        if (watchfaceTransferActive) watchfaceEvents.trySend(DataTransferEvent(opcode.first, opcode.second, payload))
    }

    // ------------------------------------------------------------------------------------
    // Incoming messages
    // ------------------------------------------------------------------------------------

    private fun handleMessage(opcode: Pair<Int, Int>, payload: ByteArray) {
        val (cmd1, cmd2) = opcode
        BleDiagnosticsLog.recordRx(cmd1, cmd2, payload.size, includeInFeed = (opcode != OP_BATTERY))
        // Keep payloads and decoded health data out of logs.
        if (opcode != OP_BATTERY) Log.i(TAG, "RX 0x%04X/0x%04X len=%d".format(cmd1, cmd2, payload.size))

        if (opcode == OP_AUTH_FAILED) {
            val ex = AuthRejected()
            BleDiagnosticsLog.recordError("Watch rejected saved pairing (auth failed)")
            listOf(OP_WATCH_MAC, OP_NONCE_REPLY, OP_AUTH_CONFIRM_REPLY).forEach { replyWaiters.remove(it)?.completeExceptionally(ex) }
            return
        }
        replyWaiters.remove(opcode)?.complete(payload)

        if (_connectionState.value == DeviceConnectionState.SYNCING) bumpSyncIdleTimer()

        when {
            opcode == OP_BATTERY -> TelemetryDecoders.decodeBattery(payload)?.let { _batteryState.value = it }

            opcode == OP_FIRMWARE_RET -> TelemetryDecoders.decodeFirmwareVersion(payload)?.let { _firmwareVersion.value = it }

            opcode == OP_FIND_PHONE -> payload.firstOrNull()?.let { _watchEvents.tryEmit(WatchEvent.FindPhone(start = it.toInt() == 1)) }

            opcode == OP_MUSIC_BUTTON -> if (payload.isNotEmpty()) {
                val b0 = payload[0].toInt() and 0xFF
                val b1 = if (payload.size >= 2) payload[1].toInt() and 0xFF else 0
                val code = (b1 shl 8) or b0
                Log.i(TAG, "Music button rx: ${payload.joinToString("") { "%02x".format(it) }} -> 0x%04X".format(code))
                _watchEvents.tryEmit(WatchEvent.MusicButton(code))
            }

            opcode == OP_MUSIC_INFO_ACK -> Unit

            opcode == OP_WORKOUT_SIGNAL -> onWorkoutSignal(payload)

            opcode == OP_SPORT_LINKAGE_RET -> handleSportLinkageRet(payload)

            opcode == OP_SPORT_LINKAGE_GPS_RET -> Unit

            opcode == OP_SPORT_LINKAGE_DATA -> handleSportLinkageData(payload)

            opcode == OP_QUICK_REPLY_REQUEST -> TelemetryDecoders.decodeQuickReply(payload)?.let { req ->
                _watchEvents.tryEmit(
                    WatchEvent.QuickReplyRequest(
                        msgType = req.msgType,
                        timestampSec = req.timestampSec,
                        sender = req.sender,
                        message = req.message
                    )
                )
            }

            opcode == OP_QUICK_REPLY_SYNC_RET -> Unit

            cmd1 == 0x0053 && cmd2 == 0x0001 -> {
                val samples = TelemetryDecoders.decodeHeartRateBatch(payload, "0x0053")
                if (samples.isNotEmpty()) _heartRateBatches.tryEmit(samples)
            }

            cmd1 == 0x00E0 && cmd2 == 0x0001 -> {
                val samples = TelemetryDecoders.decodeHeartRateBatch(payload, "0x00E0")
                if (samples.isNotEmpty()) {
                    _heartRateBatches.tryEmit(samples)
                    val endedCutoff = lastCompletedWorkoutEnd
                    val liveSamples = if (endedCutoff != null) {
                        samples.filter { it.timestamp.isAfter(endedCutoff) }
                    } else {
                        samples
                    }
                    val newest = liveSamples.lastOrNull()
                    val now = Instant.now()
                    val fresh = newest != null && Duration.between(newest.timestamp, now) < WORKOUT_HR_FRESHNESS
                    // Old workouts' heart rate arrives in every sync; only fresh samples after the last
                    // finished workout mean a session is still running.
                    if (fresh && (newestWorkoutHr == null || newest!!.timestamp.isAfter(newestWorkoutHr))) {
                        newestWorkoutHr = newest!!.timestamp
                        _liveWorkoutHeartRate.value = newest.bpm
                        if (_workoutStartedAt.value == null) {
                            _workoutStartedAt.value = workoutMarker?.startTime ?: liveSamples.first().timestamp
                        }
                    }
                    evaluateWorkoutState(now)
                }
            }

            cmd1 == 0x00DA && cmd2 == 0x0001 -> {
                val samples = TelemetryDecoders.decodeRestingHeartRateBatch(payload)
                samples.lastOrNull()?.let { _restingHeartRate.value = it.bpm }
            }

            cmd1 == 0x0055 && cmd2 == 0x0001 -> {
                val samples = TelemetryDecoders.decodeSpO2Batch(payload)
                if (samples.isNotEmpty()) _spO2Batches.tryEmit(samples)
            }

            cmd1 == 0x009D && cmd2 == 0x0001 -> {
                val samples = TelemetryDecoders.decodeStressBatch(payload)
                if (samples.isNotEmpty()) _stressBatches.tryEmit(samples)
            }

            cmd1 == 0x0056 && cmd2 == 0x0001 -> {
                val intervals = TelemetryDecoders.decodeStepIntervalBatch(payload)
                if (intervals.isNotEmpty()) _stepBatches.tryEmit(intervals)
            }

            cmd1 == 0x0058 && cmd2 == 0x0001 -> {
                val decoded = TelemetryDecoders.decodeSleepData(payload)
                if (decoded != null) {
                    BleDiagnosticsLog.recordInfo("Sleep RX: ${decoded.totalSleepMinutes}m (${decoded.epochs.size} stages)")
                    _sleepSessions.tryEmit(decoded)
                } else {
                    BleDiagnosticsLog.recordInfo("Sleep RX skipped (len=${payload.size})")
                }
            }

            (cmd1 == 0x0057 || cmd1 == 0x0160) && cmd2 == 0x0001 -> handleWorkoutSummary(payload, isV3 = cmd1 == 0x0160)

            opcode == OP_WORKOUT_GPS -> {
                val points = TelemetryDecoders.decodeWorkoutGpsBatch(payload)
                if (points.isNotEmpty()) _gpsBatches.tryEmit(points)
            }

            opcode == OP_FETCH_ACK_1 -> when (payload.firstOrNull()?.toInt()) {
                0x01 -> scope.launch { send(OP_FETCH_2, A5) }
                0x02 -> finishSync()
                else -> Log.w(TAG, "Unexpected fetch ACK_1 payload")
            }

            opcode == OP_FETCH_ACK_2 -> Unit // watch reports the range it is about to send

            opcode == OP_WATCHFACE_IDS -> handleInstalledWatchfaceIds(payload)

            opcode == OP_VITALITY_RET -> {
                TelemetryDecoders.decodeVitality(payload)?.let { _vitalityReadings.tryEmit(it) }
            }

            opcode == OP_QUICK_CARDS_RET -> when (val decoded = TelemetryDecoders.decodeQuickCards(payload)) {
                is TelemetryDecoders.DecodedQuickCards.SetAck -> {
                    widgetSetAckEvents.trySend(decoded.success)
                }
                is TelemetryDecoders.DecodedQuickCards.Config -> {
                    _watchWidgets.value = decoded.config
                    widgetConfigEvents.trySend(decoded.config)
                }
                null -> Log.w(TAG, "Malformed 0xA06D quick-cards payload (len=${payload.size})")
            }

            else -> Log.d(TAG, "Unhandled BLE opcode 0x%04X/0x%04X (len=%d)".format(cmd1, cmd2, payload.size))
        }
    }

    private fun handleWorkoutSummary(payload: ByteArray, isV3: Boolean) {
        if (payload.isNotEmpty()) {
            Log.i(
                TAG,
                "RX workout cmd=0x%04X len=%d hex=[%s]".format(
                    if (isV3) 0x0160 else 0x0057,
                    payload.size,
                    payload.joinToString(" ") { "%02X".format(it) }
                )
            )
        }
        val marker = TelemetryDecoders.decodeWorkoutStartMarker(payload, maxAge = WORKOUT_MAX_LENGTH, isV3 = isV3)
        if (marker != null) {
            val cutoff = lastCompletedWorkoutEnd
            if (cutoff != null && !marker.startTime.isAfter(cutoff)) {
                evaluateWorkoutState()
                return
            }
            // A marker for the same session again means it is still running.
            if (workoutMarker?.startTime != marker.startTime) Log.i(TAG, "Workout started on watch: ${marker.sport.displayName}")
            workoutMarker = marker
            endSignalAt = null
            _activeWorkoutSportCode.value = marker.sport.id
            _activeWorkoutType.value = marker.sport.displayName
            _workoutStartedAt.value = marker.startTime
            evaluateWorkoutState()
            return
        }
        val workouts = TelemetryDecoders.decodeWorkoutSummaryBatch(payload, isV3)
        if (workouts.isEmpty()) return
        _workouts.tryEmit(workouts)
        val now = Instant.now()
        val latestSummaryEnd = workouts.maxOf { it.startTime.plusSeconds(it.durationSeconds.toLong()) }
        val safeCutoff = latestSummaryEnd.plusSeconds(10)
        if (lastCompletedWorkoutEnd == null || safeCutoff.isAfter(lastCompletedWorkoutEnd)) {
            lastCompletedWorkoutEnd = safeCutoff
        }
        val started = _workoutStartedAt.value ?: workoutMarker?.startTime
        // The finished summary of the running session: it's over.
        val finished = (started != null && workouts.any {
            Duration.between(it.startTime, started).abs() < Duration.ofMinutes(5) ||
                it.startTime.plusSeconds(it.durationSeconds.toLong()).isAfter(started)
        }) || (_isWorkoutActive.value && !_isWorkoutLinked.value &&
            Duration.between(latestSummaryEnd, now).abs() < Duration.ofMinutes(2))
        if (finished) endWorkout("summary received")
        evaluateWorkoutState(now)
    }

    /**
     * The watch says something about a workout changed (started, paused, stopped). Sync right
     * away so a start shows up in seconds rather than at the next scheduled sync; if one was
     * running, remember the time so it can end if nothing confirms it's still going.
     */
    private fun onWorkoutSignal(payload: ByteArray) {
        val sigByte = payload.firstOrNull()?.toInt()?.and(0xFF)
        if (sigByte != null) Log.i(TAG, "Watch 0xA06A signal byte=0x%02X".format(sigByte))
        triggerPhoneGpsPush()
        if (_isWorkoutActive.value) endSignalAt = Instant.now()
        signalSyncJob?.cancel()
        signalSyncJob = scope.launch {
            delay(1_500) // the watch sends several frames around the change; sync once
            requestSync()
            // Re-check once the grace period has passed, even if the scheduler is asleep.
            delay(WORKOUT_END_GRACE.toMillis() + 2_000)
            evaluateWorkoutState()
            if (_isWorkoutActive.value) requestSync()
        }
    }

    @SuppressLint("MissingPermission")
    private fun triggerPhoneGpsPush() {
        if (!hasLocationPermission()) {
            Log.i(TAG, "Watch requested GPS (0xA06A), but phone location permission is not granted.")
            return
        }
        if (sessionKey == null || cmdWriteChar == null) return
        val lm = context.getSystemService(LocationManager::class.java) ?: return

        val providers = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
        }
        val bestLast = providers.mapNotNull { p ->
            runCatching { lm.getLastKnownLocation(p) }.getOrNull()
        }.filter {
            System.currentTimeMillis() - it.time <= 120_000L && (it.latitude != 0.0 || it.longitude != 0.0)
        }.maxByOrNull { it.time }

        if (bestLast != null) {
            pushLocationToWatch(bestLast)
        }

        if (gpsListener == null) {
            val listener = LocationListener { loc -> pushLocationToWatch(loc) }
            gpsListener = listener
            Handler(Looper.getMainLooper()).post {
                providers.forEach { p ->
                    runCatching {
                        if (lm.isProviderEnabled(p)) {
                            lm.requestLocationUpdates(p, 1_000L, 0f, listener, Looper.getMainLooper())
                        }
                    }
                }
            }
        }

        gpsPushJob?.cancel()
        gpsPushJob = scope.launch {
            delay(30_000L)
            if (!_isWorkoutActive.value) stopPhoneGpsPush()
        }
    }

    private fun pushLocationToWatch(loc: Location) {
        if (loc.latitude == 0.0 && loc.longitude == 0.0) return
        val nowMs = System.currentTimeMillis()
        if (nowMs - lastGpsPushMs < 850L) return
        lastGpsPushMs = nowMs
        val epochSec = (loc.time / 1000L).takeIf { it > 1_600_000_000L } ?: Instant.now().epochSecond
        val linkedSport = _activeWorkoutSportCode.value?.let { CmfSport.fromId(it) }
        val sendLinkageGps = _isWorkoutActive.value && _isWorkoutLinked.value &&
            (linkedSport?.isGpsEnabled == true || _activeWorkoutSportCode.value != null)
        scope.launch {
            if (sendLinkageGps && !_isWorkoutPaused.value) {
                val pt = com.cmfwatch.companion.domain.models.WorkoutGpsPoint(
                    timestamp = Instant.ofEpochSecond(epochSec),
                    latitude = loc.latitude,
                    longitude = loc.longitude
                )
                linkedWorkoutGpsPoints.add(pt)
                _gpsBatches.tryEmit(listOf(pt))
            }
            send(WatchCommands.GPS_PUSH, WatchCommands.gpsPush(epochSec, loc.longitude, loc.latitude))
            if (sendLinkageGps) {
                send(
                    WatchCommands.SPORT_LINKAGE_GPS,
                    WatchCommands.sportLinkageGps(
                        epochSeconds = epochSec,
                        longitude = loc.longitude,
                        latitude = loc.latitude,
                        speedCmPerSec = if (loc.hasSpeed()) Math.round(loc.speed * 100f) else 0,
                        altitudeMeters = if (loc.hasAltitude()) Math.round(loc.altitude).toInt() else 0,
                        bearingDeg = if (loc.hasBearing()) Math.round(loc.bearing) else 0
                    )
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopPhoneGpsPush() {
        gpsPushJob?.cancel()
        gpsPushJob = null
        val listener = gpsListener ?: return
        gpsListener = null
        val lm = context.getSystemService(LocationManager::class.java) ?: return
        Handler(Looper.getMainLooper()).post {
            runCatching { lm.removeUpdates(listener) }
        }
    }

    private fun pauseLinkageTimer(now: Instant = Instant.now()) {
        if (_isWorkoutPaused.value) return
        linkageActiveSince?.let { since ->
            linkageAccumulatedActiveMs += Duration.between(since, now).toMillis().coerceAtLeast(0L)
        }
        linkageActiveSince = null
        _isWorkoutPaused.value = true
    }

    private fun resumeLinkageTimer(now: Instant = Instant.now()) {
        if (!_isWorkoutPaused.value && linkageActiveSince != null) return
        linkageActiveSince = now
        _isWorkoutPaused.value = false
    }

    /** Active workout duration in seconds, freezing cleanly while paused on watch or phone. */
    fun currentWorkoutActiveSeconds(now: Instant = Instant.now()): Int {
        if (!_isWorkoutActive.value) return 0
        if (_isWorkoutLinked.value) {
            val runningMs = linkageActiveSince?.let { Duration.between(it, now).toMillis().coerceAtLeast(0L) } ?: 0L
            return ((linkageAccumulatedActiveMs + runningMs) / 1000L).toInt().coerceAtLeast(0)
        }
        val started = _workoutStartedAt.value ?: return 0
        return Duration.between(started, now).seconds.coerceAtLeast(0L).toInt()
    }

    private fun handleSportLinkageRet(payload: ByteArray) {
        val hex = payload.joinToString("") { "%02x".format(it) }
        if (payload.size < 3) {
            Log.i(TAG, "Watch 0xA076 len=${payload.size} hex=$hex")
            return
        }
        val who = payload[0].toInt() and 0xFF
        val sportCode = payload[1].toInt() and 0xFF
        val action = payload[2].toInt() and 0xFF
        val baseAction = action and 0x7F
        Log.i(TAG, "Watch 0xA076 linkage ret: who=$who sport=$sportCode action=$action hex=$hex")
        linkageRetEvents.trySend(Triple(who, sportCode, action))

        if (who == 0) {
            val ack = when (baseAction) {
                1 -> 0x82
                2, 4 -> 0x82
                3 -> 0x83
                else -> 0x80
            }
            scope.launch {
                send(WatchCommands.SPORT_LINKAGE_SET, WatchCommands.sportLinkageControl(sportCode, ack, initiator = 2))
            }
        }

        val now = Instant.now()
        val sport = CmfSport.fromId(sportCode)
        val kind = WatchCommands.LinkageAction.classifyReply(action)
        when (kind) {
            WatchCommands.LinkageReplyKind.IDLE_OR_STOPPED -> {
                // During startWatchWorkout handshake, let the caller consume 0x80/STOP replies without
                // wiping the just-populated sport metadata or firing a competing sync mid-handshake.
                if (!linkageHandshakeInProgress) {
                    endWorkout("watch linkage stopped")
                    scope.launch {
                        delay(1_500)
                        requestSync()
                    }
                }
            }
            WatchCommands.LinkageReplyKind.PAUSED -> {
                _isWorkoutLinked.value = true
                pauseLinkageTimer(now)
                newestWorkoutHr = now
            }
            WatchCommands.LinkageReplyKind.PREPARED,
            WatchCommands.LinkageReplyKind.RUNNING -> {
                val activeSport = sportCode.takeIf { it > 0 } ?: _activeWorkoutSportCode.value
                _activeWorkoutSportCode.value = activeSport
                if (sport != CmfSport.UNKNOWN) _activeWorkoutType.value = sport.displayName
                if (_workoutStartedAt.value == null) _workoutStartedAt.value = now
                _isWorkoutLinked.value = true
                resumeLinkageTimer(now)
                newestWorkoutHr = now
                _isWorkoutActive.value = true
                if (sport.isGpsEnabled) triggerPhoneGpsPush()
            }
            WatchCommands.LinkageReplyKind.OTHER -> Unit
        }
    }

    private fun ensureLinkageDataPolling() {
        if (linkageDataPollJob?.isActive == true) return
        linkageDataPollJob = scope.launch {
            while (scope.isActive && _isWorkoutActive.value) {
                val ready = _connectionState.value == DeviceConnectionState.CONNECTED_PAIRED ||
                    _connectionState.value == DeviceConnectionState.SYNCING
                if (ready && !watchfaceTransferActive && !linkageHandshakeInProgress && !_isWorkoutLinked.value) {
                    send(WatchCommands.SPORT_LINKAGE_DATA_GET, WatchCommands.sportLinkageDataQuery())
                }
                delay(2_000)
            }
        }
    }

    private fun handleSportLinkageData(payload: ByteArray) {
        val now = Instant.now()
        val isLinked = _isWorkoutLinked.value
        if (isLinked || _isWorkoutActive.value) {
            if (linkageDataLogCount < 3 || linkageDataLogCount % 15 == 0) {
                Log.i(TAG, "Watch 0xA078 len=${payload.size} hex=${payload.joinToString("") { "%02x".format(it) }}")
            }
            linkageDataLogCount++
        }
        if (!isLinked && !_isWorkoutActive.value) return
        // Only linkage-streamed packets drive active freshness; polled 0x9078 updates metrics
        // for watch-started workouts without preventing `0x00E0` / `0x0057` end detection.
        if (isLinked) newestWorkoutHr = now
        val decoded = TelemetryDecoders.decodeSportLinkageData(payload)
        if (decoded != null) {
            decoded.hr?.let { bpm ->
                _liveWorkoutHeartRate.value = bpm
                if (isLinked) {
                    val sample = HeartRateSample(timestamp = now, bpm = bpm, opcode = "0xA078")
                    linkedWorkoutHrSamples.add(sample)
                    val lastSaved = lastLinkageHrSavedAt
                    if (lastSaved == null || Duration.between(lastSaved, now).seconds >= 5) {
                        lastLinkageHrSavedAt = now
                        _heartRateBatches.tryEmit(listOf(sample))
                    }
                }
            }
            decoded.caloriesKcal?.let { kcal ->
                _liveWorkoutCalories.value = maxOf(_liveWorkoutCalories.value ?: 0, kcal)
            }
            decoded.steps?.let { steps ->
                _liveWorkoutSteps.value = maxOf(_liveWorkoutSteps.value ?: 0, steps)
            }
            decoded.distanceMeters?.let { dist ->
                val activeSport = (_activeWorkoutSportCode.value?.let(CmfSport::fromId) ?: CmfSport.UNKNOWN)
                    .takeIf { it != CmfSport.UNKNOWN } ?: CmfSport.fromName(_activeWorkoutType.value)
                if (activeSport == CmfSport.UNKNOWN || activeSport.tracksDistance) {
                    _liveWorkoutDistanceMeters.value = maxOf(_liveWorkoutDistanceMeters.value ?: 0, dist)
                }
            }
        }
        if (isLinked && !_isWorkoutActive.value) {
            if (_workoutStartedAt.value == null) _workoutStartedAt.value = now
            if (linkageActiveSince == null && !_isWorkoutPaused.value) linkageActiveSince = now
            _isWorkoutActive.value = true
        }
    }

    private fun computeGpsTrackDistanceMeters(points: List<com.cmfwatch.companion.domain.models.WorkoutGpsPoint>): Float {
        if (points.size < 2) return 0f
        var sum = 0.0
        val res = FloatArray(1)
        for (i in 1 until points.size) {
            val a = points[i - 1]
            val b = points[i]
            Location.distanceBetween(a.latitude, a.longitude, b.latitude, b.longitude, res)
            if (res[0] in 0.5f..500f) sum += res[0]
        }
        return sum.toFloat()
    }

    private fun persistLinkedWorkoutIfNeeded(now: Instant = Instant.now()) {
        if (!_isWorkoutLinked.value) return
        val started = _workoutStartedAt.value ?: return
        val durSec = currentWorkoutActiveSeconds(now)
        if (durSec < 5) return
        if (linkedWorkoutHrSamples.isNotEmpty()) {
            _heartRateBatches.tryEmit(linkedWorkoutHrSamples.toList())
        }
        val sportCode = _activeWorkoutSportCode.value ?: -1
        val sport = if (sportCode >= 0) CmfSport.fromId(sportCode) else CmfSport.fromName(_activeWorkoutType.value)
        val rawWatchMeters = (_liveWorkoutDistanceMeters.value ?: 0).toFloat()
        val gpsTrackMeters = computeGpsTrackDistanceMeters(linkedWorkoutGpsPoints)
        val distKm = if (sport.tracksDistance) {
            val bestMeters = if (rawWatchMeters > 0f) rawWatchMeters else gpsTrackMeters
            (bestMeters / 1000f).coerceAtLeast(0f)
        } else 0f
        val avgHr = linkedWorkoutHrSamples.takeIf { it.isNotEmpty() }?.map { it.bpm }?.average()?.toInt() ?: 0
        val maxHr = linkedWorkoutHrSamples.maxOfOrNull { it.bpm } ?: 0
        val avgPace = if (sport.tracksDistance && distKm >= 0.05f) (durSec / distKm).toInt() else 0
        val hasGps = linkedWorkoutGpsPoints.size >= 2
        if (linkedWorkoutGpsPoints.isNotEmpty()) {
            _gpsBatches.tryEmit(linkedWorkoutGpsPoints.toList())
        }
        val record = SavedWorkout(
            type = _activeWorkoutType.value.takeIf { it.isNotBlank() && it != CmfSport.UNKNOWN.displayName } ?: sport.displayName,
            startTime = started,
            durationMinutes = ((durSec + 30) / 60).coerceAtLeast(1),
            distanceKm = distKm,
            caloriesKcal = _liveWorkoutCalories.value ?: 0,
            avgHr = avgHr,
            maxHr = maxHr,
            avgPaceSec = avgPace,
            durationSeconds = durSec,
            sportCode = sportCode,
            hasGps = hasGps
        )
        _workouts.tryEmit(listOf(record))
        Log.i(TAG, "Saved phone-linked workout: ${record.type} ${durSec}s ${record.caloriesKcal}kcal ${distKm}km hasGps=$hasGps")
    }

    private fun endWorkout(reason: String) {
        val now = Instant.now()
        if (_isWorkoutActive.value) {
            Log.i(TAG, "Workout on watch ended ($reason).")
            persistLinkedWorkoutIfNeeded(now)
            val cutoff = maxOf(lastCompletedWorkoutEnd ?: Instant.MIN, now)
            lastCompletedWorkoutEnd = cutoff
        }
        if (!linkageHandshakeInProgress) {
            runCatching { bluetoothGatt?.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_BALANCED) }
        }
        linkageDataPollJob?.cancel()
        linkageDataPollJob = null
        stopPhoneGpsPush()
        workoutMarker = null
        newestWorkoutHr = null
        endSignalAt = null
        linkageDataLogCount = 0
        linkageAccumulatedActiveMs = 0L
        linkageActiveSince = null
        lastLinkageHrSavedAt = null
        linkedWorkoutHrSamples.clear()
        linkedWorkoutGpsPoints.clear()
        _activeWorkoutSportCode.value = null
        _activeWorkoutType.value = CmfSport.UNKNOWN.displayName
        _isWorkoutLinked.value = false
        _isWorkoutPaused.value = false
        _isWorkoutActive.value = false
        _workoutStartedAt.value = null
        _liveWorkoutHeartRate.value = null
        _liveWorkoutCalories.value = null
        _liveWorkoutDistanceMeters.value = null
        _liveWorkoutSteps.value = null
    }

    private fun evaluateWorkoutState(now: Instant = Instant.now()) {
        val marker = workoutMarker
        if (marker != null && Duration.between(marker.startTime, now) > WORKOUT_MAX_LENGTH) {
            endWorkout("too old")
            return
        }
        val hr = newestWorkoutHr
        val hrFresh = hr != null && Duration.between(hr, now) < WORKOUT_HR_FRESHNESS
        val signal = endSignalAt
        // Stopped: the watch signalled a change and no new workout HR arrived well after it.
        if (signal != null && Duration.between(signal, now) >= WORKOUT_END_GRACE &&
            (hr == null || !hr.isAfter(signal.plusSeconds(10)))
        ) {
            endWorkout("no activity after stop signal")
            return
        }
        val active = hrFresh || marker != null
        if (!active && _isWorkoutActive.value) {
            endWorkout("no recent workout data")
            return
        }
        _isWorkoutActive.value = active
        if (active && !_isWorkoutLinked.value) {
            ensureLinkageDataPolling()
        }
    }

    // ------------------------------------------------------------------------------------
    // Sync
    // ------------------------------------------------------------------------------------

    /** Ask the watch for new history now (no-op unless connected). */
    fun triggerSync() {
        scope.launch { requestSync() }
    }

    /** Sync now, or straight after the sync that is already running. */
    private suspend fun requestSync() {
        if (_connectionState.value == DeviceConnectionState.SYNCING) resyncRequested = true else syncNow()
    }

    /** Foreground apps sync every minute; background every 30 minutes. */
    fun setAppInForeground(foreground: Boolean) {
        scope.launch {
            appInForeground = foreground
            if (foreground) {
                if (Duration.between(lastSyncStartedAt, Instant.now()) > SYNC_INTERVAL_FOREGROUND) syncNow()
                reconnectSavedWatch()
            }
        }
    }

    private suspend fun syncNow() {
        if (_connectionState.value != DeviceConnectionState.CONNECTED_PAIRED) return
        if (watchfaceTransferActive) return
        lastSyncStartedAt = Instant.now()
        _connectionState.value = DeviceConnectionState.SYNCING
        bumpSyncIdleTimer()
        send(OP_BATTERY_GET, A5)
        send(WatchCommands.VITALITY_GET, WatchCommands.vitalityGet())
        send(WatchCommands.QUICK_CARDS, WatchCommands.quickCardsGet())
        if (!send(OP_FETCH_1, A5)) finishSync()
    }

    private fun bumpSyncIdleTimer() {
        syncIdleJob?.cancel()
        syncIdleJob = scope.launch {
            delay(SYNC_IDLE_TIMEOUT.toMillis())
            // The watch went quiet without the "finished" ACK; whatever arrived is saved.
            finishSync()
        }
    }

    private fun finishSync() {
        syncIdleJob?.cancel()
        syncIdleJob = null
        if (_connectionState.value == DeviceConnectionState.SYNCING) {
            _connectionState.value = DeviceConnectionState.CONNECTED_PAIRED
            _syncCompleted.tryEmit(Instant.now())
            BleDiagnosticsLog.recordSyncCompleted()
            evaluateWorkoutState()
            if (resyncRequested) {
                resyncRequested = false
                scope.launch { delay(500); syncNow() }
            }
        }
    }

    private suspend fun syncSchedulerLoop() {
        while (scope.isActive) {
            delay(15_000)
            evaluateWorkoutState()
            val interval = when {
                _isWorkoutActive.value -> SYNC_INTERVAL_WORKOUT
                appInForeground -> SYNC_INTERVAL_FOREGROUND
                else -> SYNC_INTERVAL_BACKGROUND
            }
            if (Duration.between(lastSyncStartedAt, Instant.now()) >= interval) syncNow()
        }
    }

    // ------------------------------------------------------------------------------------
    // Device actions
    // ------------------------------------------------------------------------------------

    /** Makes the watch vibrate/ring. Calls [onResult] on the main thread with whether it was sent. */
    fun findMyWatch(onResult: (Boolean) -> Unit = {}) {
        scope.launch {
            val ok = _connectionState.value.let {
                it == DeviceConnectionState.CONNECTED_PAIRED || it == DeviceConnectionState.SYNCING
            } && send(OP_FIND_WATCH, ByteArray(0))
            withContext(Dispatchers.Main) { onResult(ok) }
        }
    }

    /** Starts a linked workout on the watch (`0xFFFF / 0x9076`) and begins phone GPS streaming when GPS-enabled. */
    fun startWatchWorkout(sport: CmfSport, onResult: (Boolean) -> Unit = {}) {
        scope.launch {
            val ready = _connectionState.value == DeviceConnectionState.CONNECTED_PAIRED ||
                _connectionState.value == DeviceConnectionState.SYNCING
            if (!ready || watchfaceTransferActive || linkageHandshakeInProgress || (_isWorkoutActive.value && _isWorkoutLinked.value)) {
                withContext(Dispatchers.Main) { onResult(false) }
                return@launch
            }

            fun drainLinkageEvents() {
                while (linkageRetEvents.tryReceive().isSuccess) {
                    // Drain stale notifications before the next linkage step.
                }
            }

            suspend fun awaitLinkageKind(
                timeoutMs: Long,
                predicate: (WatchCommands.LinkageReplyKind) -> Boolean
            ): Triple<Int, Int, Int>? = withTimeoutOrNull(timeoutMs) {
                var result: Triple<Int, Int, Int>? = null
                while (result == null) {
                    val ev = linkageRetEvents.receive()
                    val kind = WatchCommands.LinkageAction.classifyReply(ev.third)
                    if (predicate(kind)) result = ev
                }
                result
            }

            suspend fun queryLinkageState(timeoutMs: Long = 1_000L): Triple<Int, Int, Int>? {
                drainLinkageEvents()
                if (!send(WatchCommands.SPORT_LINKAGE_SET, WatchCommands.sportLinkageQuery())) return null
                return awaitLinkageKind(timeoutMs) { it != WatchCommands.LinkageReplyKind.OTHER }
            }

            suspend fun stopAndDrainLinkage(sportCode: Int, preferNoResponse: Boolean = false) {
                drainLinkageEvents()
                send(
                    WatchCommands.SPORT_LINKAGE_SET,
                    WatchCommands.sportLinkageControl(sportCode, WatchCommands.LinkageAction.STOP),
                    preferNoResponse = preferNoResponse
                )
                awaitLinkageKind(800L) { it == WatchCommands.LinkageReplyKind.IDLE_OR_STOPPED }
                delay(250)
                drainLinkageEvents()
            }

            var confirmed = false
            linkageHandshakeInProgress = true
            try {
                Log.i(
                    TAG,
                    "startWatchWorkout sport=${sport.displayName}(${sport.id}) cmdWriteProps=0x%02X mtu=$negotiatedMtu"
                        .format(cmdWriteChar?.properties ?: 0)
                )

                val initialQuery = queryLinkageState()
                val initialKind = initialQuery?.let { WatchCommands.LinkageAction.classifyReply(it.third) }
                if (_isWorkoutActive.value && !_isWorkoutLinked.value) {
                    if (initialKind == WatchCommands.LinkageReplyKind.PREPARED ||
                        initialKind == WatchCommands.LinkageReplyKind.RUNNING ||
                        initialKind == WatchCommands.LinkageReplyKind.PAUSED
                    ) {
                        Log.w(TAG, "Watch reports active workout during query; cannot override with ${sport.displayName}")
                        withContext(Dispatchers.Main) { onResult(false) }
                        return@launch
                    }
                    endWorkout("cleared stale watch marker before linked start")
                }

                val now = Instant.now()
                _activeWorkoutSportCode.value = sport.id
                _activeWorkoutType.value = sport.displayName
                _workoutStartedAt.value = now
                linkageAccumulatedActiveMs = 0L
                linkageActiveSince = now
                lastLinkageHrSavedAt = null
                linkedWorkoutHrSamples.clear()
                linkedWorkoutGpsPoints.clear()
                _liveWorkoutCalories.value = 0
                _liveWorkoutDistanceMeters.value = 0
                _liveWorkoutSteps.value = 0
                _isWorkoutPaused.value = false
                linkageDataLogCount = 0

                if (initialQuery != null && initialKind != WatchCommands.LinkageReplyKind.IDLE_OR_STOPPED) {
                    val prevSport = initialQuery.second.takeIf { it > 0 } ?: sport.id
                    stopAndDrainLinkage(prevSport)
                    _activeWorkoutSportCode.value = sport.id
                    _activeWorkoutType.value = sport.displayName
                    _workoutStartedAt.value = now
                } else {
                    drainLinkageEvents()
                }

                suspend fun tryPrepareAndStart(prepDelayMs: Long): Boolean {
                    drainLinkageEvents()
                    Log.i(TAG, "Linkage PREPARE->START gap=${prepDelayMs}ms sport=${sport.id}")
                    val prepSent = send(
                        WatchCommands.SPORT_LINKAGE_SET,
                        WatchCommands.sportLinkageControl(sport.id, WatchCommands.LinkageAction.PREPARE)
                    )
                    if (!prepSent) return false

                    // Match Nothing X's pre-linkage countdown window (~2.3-2.6s) before START so the
                    // watch finishes initializing the sport/HR state and never hangs or drops START.
                    val prepReply = awaitLinkageKind(prepDelayMs) {
                        it == WatchCommands.LinkageReplyKind.PREPARED ||
                            it == WatchCommands.LinkageReplyKind.RUNNING ||
                            it == WatchCommands.LinkageReplyKind.IDLE_OR_STOPPED
                    }
                    val prepKind = prepReply?.let { WatchCommands.LinkageAction.classifyReply(it.third) }
                    when (prepKind) {
                        WatchCommands.LinkageReplyKind.RUNNING -> return true
                        WatchCommands.LinkageReplyKind.IDLE_OR_STOPPED -> return false
                        WatchCommands.LinkageReplyKind.PREPARED -> delay(200)
                        else -> Unit
                    }

                    drainLinkageEvents()
                    val startSent = send(
                        WatchCommands.SPORT_LINKAGE_SET,
                        WatchCommands.sportLinkageControl(sport.id, WatchCommands.LinkageAction.START)
                    )
                    if (!startSent) return false

                    val startReply = awaitLinkageKind(2_200L) {
                        it == WatchCommands.LinkageReplyKind.RUNNING ||
                            it == WatchCommands.LinkageReplyKind.IDLE_OR_STOPPED
                    }
                    if (startReply != null) {
                        return WatchCommands.LinkageAction.classifyReply(startReply.third) == WatchCommands.LinkageReplyKind.RUNNING
                    }
                    val polled = queryLinkageState(timeoutMs = 700L)
                    return polled != null &&
                        WatchCommands.LinkageAction.classifyReply(polled.third) == WatchCommands.LinkageReplyKind.RUNNING
                }

                confirmed = tryPrepareAndStart(prepDelayMs = 2_300L)
                if (!confirmed) {
                    Log.w(TAG, "Watch did not confirm 0x9076 PREPARE/START for ${sport.displayName}; resetting linkage and retrying")
                    stopAndDrainLinkage(sport.id)
                    delay(200)
                    _activeWorkoutSportCode.value = sport.id
                    _activeWorkoutType.value = sport.displayName
                    _workoutStartedAt.value = Instant.now()
                    confirmed = tryPrepareAndStart(prepDelayMs = 2_600L)
                }
                if (!confirmed) {
                    // Always send STOP if both attempts fail so the watch never stays frozen in PREPARE UI.
                    stopAndDrainLinkage(sport.id)
                }
            } finally {
                linkageHandshakeInProgress = false
            }

            if (confirmed) {
                _isWorkoutLinked.value = true
                _isWorkoutPaused.value = false
                newestWorkoutHr = Instant.now()
                _isWorkoutActive.value = true
                if (sport.isGpsEnabled) triggerPhoneGpsPush()
            } else {
                Log.w(TAG, "Watch did not start ${sport.displayName} after linkage retry")
                endWorkout("watch did not confirm linkage start")
            }
            withContext(Dispatchers.Main) { onResult(confirmed) }
        }
    }

    /** Pauses, resumes, or stops an active phone-linked workout on the watch (`0xFFFF / 0x9076`). */
    fun controlWatchWorkout(action: Int, onResult: (Boolean) -> Unit = {}) {
        scope.launch {
            val ready = (_connectionState.value == DeviceConnectionState.CONNECTED_PAIRED ||
                _connectionState.value == DeviceConnectionState.SYNCING) &&
                _isWorkoutActive.value && _isWorkoutLinked.value
            if (!ready) {
                withContext(Dispatchers.Main) { onResult(false) }
                return@launch
            }
            val code = _activeWorkoutSportCode.value
                ?: CmfSport.entries.firstOrNull { it.displayName == _activeWorkoutType.value }?.id
                ?: CmfSport.OUTDOOR_WALK.id
            val ok = send(
                WatchCommands.SPORT_LINKAGE_SET,
                WatchCommands.sportLinkageControl(code, action)
            )
            if (ok) {
                val now = Instant.now()
                when (action) {
                    WatchCommands.LinkageAction.PAUSE -> pauseLinkageTimer(now)
                    WatchCommands.LinkageAction.RESUME -> resumeLinkageTimer(now)
                    WatchCommands.LinkageAction.STOP -> {
                        endWorkout("stopped from phone")
                        scope.launch {
                            delay(1_500)
                            requestSync()
                        }
                    }
                }
            }
            withContext(Dispatchers.Main) { onResult(ok) }
        }
    }

    /** Removes the pairing on this phone (and the system bond). */
    fun unpair() {
        scope.launch {
            userDisconnected = true
            stopScanInternal()
            reconnectJob?.cancel()
            connectionJob?.cancel()
            val mac = getSavedDeviceMac()
            teardown()
            if (mac != null) {
                runCatching {
                    val device = adapter?.getRemoteDevice(mac)
                    if (device != null && device.bondState == BluetoothDevice.BOND_BONDED) {
                        device.javaClass.getMethod("removeBond").invoke(device)
                    }
                }.onFailure { Log.w(TAG, "Could not remove system bond: ${it.message}") }
            }
            clearPairing()
            _batteryState.value = null
            _firmwareVersion.value = null
            _discoveredDevices.value = emptyList()
            _isReconnecting.value = false
            _connectionMessage.value = null
            _connectionState.value = DeviceConnectionState.IDLE
            reconnectAttempt = 0
            autoReconnectExhausted = false
        }
    }

    private fun createSystemBondIfNeeded(device: BluetoothDevice) {
        // Bonding after authentication lets the watch appear in system Bluetooth settings and
        // enables its call/notification features. CMF watches reject bonding before auth.
        // Prefer TRANSPORT_BREDR (Classic BT) so Android configures HFP and wristwatch CoD cleanly,
        // falling back to public createBond() if hidden-API reflection is blocked.
        try {
            when (device.bondState) {
                BluetoothDevice.BOND_BONDED, BluetoothDevice.BOND_BONDING -> return
            }
            registerBondReceiver(device.address)
            val bredrStarted = runCatching {
                val method = device.javaClass.getMethod("createBond", Int::class.javaPrimitiveType)
                (method.invoke(device, BluetoothDevice.TRANSPORT_BREDR) as? Boolean) == true
            }.getOrDefault(false)
            val started = bredrStarted || device.createBond()
            if (started) {
                val mode = if (bredrStarted) "BREDR" else "AUTO"
                Log.i(TAG, "System bond requested (transport=$mode)")
                BleDiagnosticsLog.recordInfo("System bond requested (transport=$mode)")
            } else {
                unregisterBondReceiver()
            }
        } catch (e: SecurityException) {
            unregisterBondReceiver()
            Log.w(TAG, "createBond not permitted: ${e.message}")
        }
    }

    private fun registerBondReceiver(address: String) {
        unregisterBondReceiver()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action != BluetoothDevice.ACTION_BOND_STATE_CHANGED) return
                val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                }
                if (device?.address != address) return
                val state = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE)
                if (state == BluetoothDevice.BOND_BONDED || state == BluetoothDevice.BOND_NONE) {
                    Log.i(TAG, "System bond finished: state=$state")
                    scope.launch { unregisterBondReceiver() }
                }
            }
        }
        // System broadcast: must be exported to receive it on API 33+.
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED),
            ContextCompat.RECEIVER_EXPORTED
        )
        bondReceiver = receiver
    }

    private fun unregisterBondReceiver() {
        bondReceiver?.let { runCatching { context.unregisterReceiver(it) } }
        bondReceiver = null
    }

    // ------------------------------------------------------------------------------------
    // Watch faces
    // ------------------------------------------------------------------------------------

    /** Ids the watch listed in its last 0xA055 (stock and gallery faces; side-loaded ones are left out). */
    private var reportedFaceIds: List<Int> = emptyList()
    /** Full 0xA055 list including the 0xFFFFFFFF photo-face sentinel sent back on 0x9055 writes. */
    private var rawListedFaceIds: List<Int> = emptyList()
    private var activeSlotIndex: Int = 0

    private fun handleInstalledWatchfaceIds(payload: ByteArray) {
        wfListEvents.trySend(payload)
        val parsed = WatchfaceInventory.parse(payload) ?: return
        // Watch Pro 2 sometimes emits an unsolicited empty `01 00 00 07` handshake frame right
        // after auth before its dial inventory is ready. Do not overwrite/wipe saved dials on
        // that transient frame; instead schedule a solicited `0x9055` read if one isn't in flight.
        if (parsed.totalCount == 0 && parsed.ids.isEmpty() && !solicitedWatchfaceRefresh) {
            Log.i(TAG, "Watch faces transient empty push (header ${payload.copyOfRange(0, 4).joinToString(" ") { "%02x".format(it) }}) — requesting list")
            scope.launch {
                delay(600)
                if (!watchfaceTransferActive && !solicitedWatchfaceRefresh && reportedFaceIds.isEmpty()) {
                    refreshWatchfaceList(timeoutMs = 3_000)
                }
            }
            return
        }
        reportedFaceIds = parsed.ids
        rawListedFaceIds = parsed.rawIds
        activeSlotIndex = parsed.activeIndex
        _reportedFaceCount.value = parsed.totalCount
        watchfaceIdListReceived = true

        val existingAppended = appendedFaceIds()
        val reconciled = WatchfaceInventory.reconcileAppended(parsed.ids, parsed.totalCount, existingAppended)
        if (reconciled != existingAppended) {
            Log.i(TAG, "Reconciled side-loaded faces: $existingAppended -> $reconciled (watch total=${parsed.totalCount}, listed=${parsed.ids.size})")
            saveAppendedFaces(reconciled)
        }

        Log.i(TAG, "Watch faces on watch: ${parsed.ids} active=$activeSlotIndex (header ${payload.copyOfRange(0, 4).joinToString(" ") { "%02x".format(it) }})")
        publishFaces()
    }

    fun refreshKnownFaceNames() {
        scope.launch { publishFaces() }
    }

    private fun publishFaces() {
        val names = appInstalledFaceNames()
        val fmcIndex = runCatching { com.cmfwatch.companion.features.FmcCatalog.cachedDialIndex(context) }.getOrDefault(emptyMap())
        val appended = appendedFaceIds()
        val merged = reportedFaceIds + appended.filter { it !in reportedFaceIds }
        _installedFaces.value = merged.map { id ->
            val stock = StockFaces.of(id)
            val catalogFace = fmcIndex[id]
            val resolvedName = stock?.name ?: names[id] ?: catalogFace?.name
            val fromApp = id in names || id in appended
            InstalledFace(
                id = id,
                name = resolvedName ?: "Watch face #${id % 10000}",
                detail = when {
                    stock != null -> "${stock.group} face"
                    fromApp -> "Installed from this app"
                    catalogFace != null -> "Community face · ${catalogFace.creator.ifBlank { "FMC" }}"
                    else -> "Side-loaded face"
                },
                fromThisApp = fromApp
            )
        }
        resolveAndSaveActiveFace(names, fmcIndex, appended, merged)
    }

    private fun resolveAndSaveActiveFace(
        names: Map<Int, String>,
        fmcIndex: Map<Int, com.cmfwatch.companion.features.FmcFace>,
        appended: List<Int>,
        mergedIds: List<Int>
    ) {
        val rawActiveId = rawListedFaceIds.getOrNull(activeSlotIndex)
        val candidateId = when {
            rawActiveId != null && rawActiveId > 0 -> rawActiveId
            else -> {
                // Firmware sets activeIndex past reported stock/gallery faces (or at sentinel -1) for side-loaded faces.
                val listedCount = rawListedFaceIds.count { it > 0 }
                val sideLoadedOffset = (activeSlotIndex - listedCount).coerceAtLeast(0)
                val savedId = prefs.getInt(KEY_ACTIVE_FACE_ID, -1).takeIf { it > 0 && (it in appended || it in reportedFaceIds) }
                appended.getOrNull(sideLoadedOffset)
                    ?: savedId
                    ?: appended.lastOrNull()
                    ?: mergedIds.getOrNull(activeSlotIndex)
            }
        } ?: return

        val stock = StockFaces.of(candidateId)
        val catalogFace = fmcIndex[candidateId]
        val name = stock?.name ?: names[candidateId] ?: catalogFace?.name ?: return
        val group = stock?.group ?: "Custom"
        saveActiveFace(candidateId, name, group)
        if (existingPreviewPath(candidateId) == null && catalogFace?.previewUrl != null) {
            fetchAndCacheGalleryPreview(candidateId, name, group, catalogFace.previewUrl)
        }
    }

    private fun fetchAndCacheGalleryPreview(id: Int, name: String, group: String?, url: String) {
        scope.launch {
            val bmp = runCatching {
                com.cmfwatch.companion.features.FmcCatalog.getInstance(context).image(url)
            }.getOrNull() ?: return@launch
            val androidBmp = android.graphics.Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
            val buffer = IntArray(bmp.width * bmp.height)
            bmp.readPixels(buffer)
            androidBmp.setPixels(buffer, 0, bmp.width, 0, 0, bmp.width, bmp.height)
            cacheFacePreview(id, androidBmp)
            if (_activeWatchface.value?.id == id) {
                saveActiveFace(id, name, group)
            }
        }
    }

    private fun saveActiveFace(id: Int, name: String, group: String?) {
        prefs.edit()
            .putInt(KEY_ACTIVE_FACE_ID, id)
            .putString(KEY_ACTIVE_FACE_NAME, name)
            .putString(KEY_ACTIVE_FACE_GROUP, group ?: "Custom")
            .apply()
        _activeWatchface.value = ActiveWatchface(id, name, group, existingPreviewPath(id))
    }

    private fun loadSavedActiveFace(): ActiveWatchface? {
        val id = prefs.getInt(KEY_ACTIVE_FACE_ID, -1).takeIf { it > 0 } ?: return null
        val name = prefs.getString(KEY_ACTIVE_FACE_NAME, null) ?: return null
        val group = prefs.getString(KEY_ACTIVE_FACE_GROUP, null)
        return ActiveWatchface(id, name, group, existingPreviewPath(id))
    }

    private fun facePreviewDir(): File = File(context.filesDir, "face_previews").apply { mkdirs() }

    private fun existingPreviewPath(id: Int): String? =
        File(facePreviewDir(), "$id.png").takeIf { it.exists() && it.length() > 0 }?.absolutePath

    private fun cacheFacePreview(id: Int, bitmap: Bitmap?) {
        bitmap ?: return
        runCatching {
            FileOutputStream(File(facePreviewDir(), "$id.png")).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
            }
        }
    }

    /**
     * Removes a face from the watch via `0x9055` (`WF_LIST`), matching `fmctools/companion`.
     * [onDone] runs on the main thread with whether it worked and, if not, why.
     */
    fun deleteWatchface(id: Int, onDone: (Boolean, String?) -> Unit) {
        scope.launch {
            suspend fun done(ok: Boolean, why: String?) = withContext(Dispatchers.Main) { onDone(ok, why) }
            if (watchfaceTransferActive) return@launch done(false, "Another watch face change is still running.")
            if (_connectionState.value == DeviceConnectionState.SYNCING) finishSync()
            if (_connectionState.value != DeviceConnectionState.CONNECTED_PAIRED || dataWriteChar == null) {
                return@launch done(false, "Your watch isn't connected.")
            }
            while (watchfaceEvents.tryReceive().isSuccess) Unit
            watchfaceTransferActive = true
            _faceTransferBusy.value = true
            try {
                refreshWatchfaceList(timeoutMs = 3_000)
                if (id in rawListedFaceIds) {
                    val kept = rawListedFaceIds.filter { it != id }
                    val currentActive = rawListedFaceIds.getOrNull(activeSlotIndex)
                    val newActive = currentActive?.takeIf { it != id }?.let { kept.indexOf(it) }?.takeIf { it >= 0 } ?: 0
                    val updated = setDialsViaWfList(kept, newActive)
                    if (updated && id !in rawListedFaceIds) {
                        forgetAppendedFace(id)
                        publishFaces()
                        done(true, null)
                    } else {
                        done(false, "The watch wouldn't remove this face. Built-in faces can't always be removed.")
                    }
                } else {
                    if (rawListedFaceIds.isNotEmpty()) {
                        setDialsViaWfList(rawListedFaceIds, 0)
                    }
                    forgetAppendedFace(id)
                    publishFaces()
                    done(
                        false,
                        "Side-loaded custom faces aren't listed by the watch for remote delete. Long-press the watch screen and swipe up on it, or replace it when installing a new face."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Removing watch face $id failed: ${e.message}")
                done(false, "The connection dropped. Keep the watch close and try again.")
            } finally {
                watchfaceTransferActive = false
                _faceTransferBusy.value = false
            }
        }
    }

    /** Why the last watch-face install failed, worded for the user; null after a success. */
    @Volatile
    var lastWatchfaceError: String? = null
        private set

    /**
     * Install a watch-face `.bin` using the same flow as `fmctools/companion`:
     * prepare/optimize on a background dispatcher, refresh `0xA055`, hash `seed ?: name`,
     * and overwrite directly via `0x9075` (never uploading filler to `newId = 0`).
     */
    fun flashWatchface(
        binBytes: ByteArray,
        onProgress: (Float) -> Unit,
        onComplete: (Boolean) -> Unit,
        replaceFaceId: Int? = null,
        seed: String? = null,
        previewBitmap: Bitmap? = null,
        displayName: String? = null
    ) {
        scope.launch {
            suspend fun progress(p: Float) = withContext(Dispatchers.Main) { onProgress(p) }
            suspend fun complete(ok: Boolean) = withContext(Dispatchers.Main) { onComplete(ok) }
            fun fail(message: String): Nothing = throw WatchfaceFailure(message)

            lastWatchfaceError = null
            if (watchfaceTransferActive) {
                lastWatchfaceError = "Another watch face is still installing."
                return@launch complete(false)
            }
            val prepared = withContext(Dispatchers.Default) { WatchfaceFit.prepareForPro2(binBytes) }
            val fittedBytes = when (prepared) {
                is WatchfaceFit.Result.Ready -> {
                    if (prepared.convertedOpaqueCount > 0) {
                        Log.i(TAG, "Optimized ${prepared.convertedOpaqueCount} opaque cf=5 image(s) to cf=4 (${binBytes.size} -> ${prepared.bin.size} B)")
                    }
                    prepared.bin
                }
                is WatchfaceFit.Result.Refused -> {
                    lastWatchfaceError = prepared.reason
                    return@launch complete(false)
                }
            }
            val name = WatchfaceFile.nameOf(fittedBytes)
            if (name == null) {
                lastWatchfaceError = "This file isn't a watch face for the Watch Pro 2."
                return@launch complete(false)
            }
            if (_connectionState.value == DeviceConnectionState.SYNCING) finishSync()
            if (_connectionState.value != DeviceConnectionState.CONNECTED_PAIRED || dataWriteChar == null || dataNotifyChar == null) {
                lastWatchfaceError = "Your watch isn't connected."
                return@launch complete(false)
            }

            while (watchfaceEvents.tryReceive().isSuccess) Unit
            watchfaceTransferActive = true
            _faceTransferBusy.value = true
            try {
                refreshWatchfaceList(timeoutMs = 2_000)
                val newId = WatchfaceFile.dialId(seed ?: name)
                val installed = reportedFaceIds + appendedFaceIds().filter { it !in reportedFaceIds }
                var targetOldId = replaceFaceId ?: if (newId in installed) newId else 0
                Log.i(
                    TAG,
                    "Installing watch face \"$name\" (${fittedBytes.size} B) as id $newId (seed=${seed != null}, replace=$replaceFaceId, targetOld=$targetOldId, installed=$installed)"
                )

                if (targetOldId == 0) {
                    val currentCount = _reportedFaceCount.value ?: installed.size
                    if (currentCount >= FACE_CAPACITY) {
                        targetOldId = appendedFaceIds().firstOrNull()
                            ?: fail("Your watch is full. Pick a face to replace or remove one under “On your watch”, then install again.")
                    }
                }

                progress(0.05f)
                var finish = uploadFace(oldId = targetOldId, newId = newId, data = fittedBytes) { pct ->
                    progress(0.05f + 0.9f * pct / 100f)
                }
                if (finish == FINISH_NOT_ACTIVATED && replaceFaceId == null && targetOldId != 0) {
                    if (targetOldId in reportedFaceIds) {
                        fail("The watch refused to replace that face. Pick a different face to replace and try again.")
                    }
                    Log.w(TAG, "Replace of tracked id $targetOldId refused (0x0A); forgetting stale id")
                    forgetAppendedFace(targetOldId)
                    targetOldId = 0
                    val currentCount = _reportedFaceCount.value ?: reportedFaceIds.size
                    if (currentCount < FACE_CAPACITY) {
                        progress(0.05f)
                        finish = uploadFace(oldId = 0, newId = newId, data = fittedBytes) { pct ->
                            progress(0.05f + 0.9f * pct / 100f)
                        }
                    }
                }
                Log.i(TAG, "Watch face finish code 0x%02X".format(finish))
                when (finish) {
                    FINISH_OK -> {
                        val label = displayName?.takeIf { it.isNotBlank() } ?: name
                        if (targetOldId != 0) {
                            forgetAppendedFace(targetOldId)
                            reportedFaceIds = reportedFaceIds.filter { it != targetOldId }
                            rawListedFaceIds = rawListedFaceIds.filter { it != targetOldId }
                        } else {
                            _reportedFaceCount.value = (_reportedFaceCount.value ?: reportedFaceIds.size) + 1
                        }
                        rememberAppendedFace(newId, label)
                        val preview = withContext(Dispatchers.Default) {
                            previewBitmap ?: WatchfaceFit.extractPreviewBitmap(fittedBytes)
                        }
                        cacheFacePreview(newId, preview)
                        saveActiveFace(newId, label, "Custom")
                        publishFaces()
                        delay(300)
                        runCatching { refreshWatchfaceList(timeoutMs = 2_000) }
                        saveActiveFace(newId, label, "Custom")
                        progress(1f)
                        complete(true)
                    }
                    FINISH_NOT_ACTIVATED -> fail(
                        if (replaceFaceId != null) "The watch refused to replace that face. Pick a different face to replace and try again."
                        else "Your watch is full. Pick a face to replace or remove one under “On your watch”, then install again."
                    )
                    else -> fail("The watch didn't accept this face (code 0x%02X). It may not be made for the Watch Pro 2.".format(finish))
                }
            } catch (e: CancellationException) {
                lastWatchfaceError = "The install was interrupted."
                complete(false)
                throw e
            } catch (e: WatchfaceFailure) {
                Log.e(TAG, "Watch face install failed: ${e.message}")
                lastWatchfaceError = e.message
                complete(false)
            } catch (e: Exception) {
                Log.e(TAG, "Watch face install failed: ${e.message}")
                lastWatchfaceError = "The connection dropped during the install. Keep the watch close and try again."
                complete(false)
            } finally {
                watchfaceTransferActive = false
                _faceTransferBusy.value = false
            }
        }
    }

    private class WatchfaceFailure(message: String) : Exception(message)

    /** Ensures `0x8052 -> 0x0052 [01]` handshake succeeds before sending a watch face header. */
    private suspend fun awaitInit1Ready() {
        check(send(0xFFFF to 0x8052, A5, dataChannel = true)) { "init 1 write failed" }
        val init1 = awaitWatchfaceEvent(0x0052, 15_000)
        if (init1.payload.firstOrNull() != 0x01.toByte()) {
            throw WatchfaceFailure("The watch isn't ready to receive a face. Open the watch face screen on the watch and try again.")
        }
    }

    /** Shared pull loop (`0xA064`/`0x9064` + `0xA065`/`0x9065`) used by both `.bin` and photo dials. */
    private suspend fun runWatchfaceDataLoop(data: ByteArray, onPercent: suspend (Int) -> Unit): Int {
        while (true) {
            val event = withTimeout(30_000) { watchfaceEvents.receive() }
            if (event.cmd1 != 0xFFFF) continue
            when (event.cmd2) {
                0xA064 -> {
                    check(event.payload.size >= 9) { "short chunk request" }
                    val req = ByteBuffer.wrap(event.payload).order(ByteOrder.BIG_ENDIAN)
                    val offset = req.int.toLong() and 0xFFFFFFFFL
                    val length = req.int.toLong() and 0xFFFFFFFFL
                    val pct = req.get().toInt() and 0xFF
                    check(length > 0 && offset + length <= data.size) { "chunk request out of range: $offset+$length" }
                    check(send(0xFFFF to 0x9064, data.copyOfRange(offset.toInt(), (offset + length).toInt()), encrypted = false, dataChannel = true)) {
                        "chunk write failed"
                    }
                    onPercent(pct.coerceAtMost(100))
                }
                0xA065 -> {
                    runCatching { send(0xFFFF to 0x9065, A5, dataChannel = true) } // best effort
                    return event.payload.firstOrNull()?.toInt()?.and(0xFF) ?: -1
                }
            }
        }
    }

    /**
     * One upload exchange on the data channel. Returns the watch's finish code: 0x01 accepted,
     * 0x0A stored but not activated (no free slot, or [oldId] isn't installed).
     */
    private suspend fun uploadFace(oldId: Int, newId: Int, data: ByteArray, onPercent: suspend (Int) -> Unit): Int {
        awaitInit1Ready()

        // type 3 | old id | new id | size — little-endian
        val init2 = ByteBuffer.allocate(13).order(ByteOrder.LITTLE_ENDIAN)
            .put(3).putInt(oldId).putInt(newId).putInt(data.size).array()
        check(send(0xFFFF to 0x9075, init2, dataChannel = true)) { "init 2 write failed" }
        val init2Reply = awaitWatchfaceEvent(0xA075, 15_000)
        if (init2Reply.payload.firstOrNull() != 0x01.toByte()) {
            Log.w(TAG, "init 2 refused: ${init2Reply.payload.joinToString("") { "%02x".format(it) }}")
            return FINISH_NOT_ACTIVATED
        }
        return runWatchfaceDataLoop(data, onPercent)
    }

    /**
     * Installs a custom photo dial compiled via [PhotoWatchfaceEncoder] using the `0x9063` pipeline.
     */
    fun flashPhotoWatchface(
        photoBin: ByteArray,
        init2Payload: ByteArray,
        label: String,
        previewBitmap: Bitmap? = null,
        replaceFaceId: Int? = null,
        onProgress: (Float) -> Unit = {},
        onComplete: (Boolean) -> Unit = {}
    ) {
        scope.launch {
            suspend fun progress(p: Float) = withContext(Dispatchers.Main) { onProgress(p) }
            suspend fun complete(ok: Boolean) = withContext(Dispatchers.Main) { onComplete(ok) }
            fun fail(message: String): Nothing = throw WatchfaceFailure(message)

            lastWatchfaceError = null
            if (watchfaceTransferActive) {
                lastWatchfaceError = "Another watch face is still installing."
                return@launch complete(false)
            }
            if (_connectionState.value == DeviceConnectionState.SYNCING) finishSync()
            if (_connectionState.value != DeviceConnectionState.CONNECTED_PAIRED || dataWriteChar == null || dataNotifyChar == null) {
                lastWatchfaceError = "Your watch isn't connected."
                return@launch complete(false)
            }

            while (watchfaceEvents.tryReceive().isSuccess) Unit
            watchfaceTransferActive = true
            _faceTransferBusy.value = true
            try {
                refreshWatchfaceList(timeoutMs = 2_000)
                if (replaceFaceId != null && replaceFaceId in rawListedFaceIds) {
                    val kept = rawListedFaceIds.filter { it != replaceFaceId }
                    if (!setDialsViaWfList(kept, 0)) {
                        fail("The watch refused to remove that face. Pick a different slot and try again.")
                    }
                    forgetAppendedFace(replaceFaceId)
                }

                val currentCount = _reportedFaceCount.value ?: reportedFaceIds.size
                if (currentCount >= FACE_CAPACITY) {
                    fail("Your watch is full (6 slots). Remove or replace a face first, then install again.")
                }

                progress(0.05f)
                awaitInit1Ready()
                check(send(0xFFFF to 0x9063, init2Payload, dataChannel = true)) { "photo init 2 write failed" }
                val init2Reply = awaitWatchfaceEvent(0xA063, 15_000)
                if (init2Reply.payload.firstOrNull() != 0x01.toByte()) {
                    Log.w(TAG, "photo init 2 refused: ${init2Reply.payload.joinToString("") { "%02x".format(it) }}")
                    fail("The watch refused the photo dial header. Check free slots and try again.")
                }

                val finish = runWatchfaceDataLoop(photoBin) { pct ->
                    progress(0.05f + 0.9f * pct / 100f)
                }
                Log.i(TAG, "Photo watch face finish code 0x%02X".format(finish))
                when (finish) {
                    FINISH_OK -> {
                        val safeLabel = label.ifBlank { "Photo Dial" }
                        _reportedFaceCount.value = (_reportedFaceCount.value ?: reportedFaceIds.size) + 1
                        rememberAppendedFace(PhotoWatchfaceEncoder.PHOTO_WATCHFACE_ID, safeLabel)
                        cacheFacePreview(PhotoWatchfaceEncoder.PHOTO_WATCHFACE_ID, previewBitmap)
                        saveActiveFace(PhotoWatchfaceEncoder.PHOTO_WATCHFACE_ID, safeLabel, "Photo")
                        publishFaces()
                        delay(300)
                        runCatching { refreshWatchfaceList(timeoutMs = 2_000) }
                        saveActiveFace(PhotoWatchfaceEncoder.PHOTO_WATCHFACE_ID, safeLabel, "Photo")
                        progress(1f)
                        complete(true)
                    }
                    FINISH_NOT_ACTIVATED -> fail("Your watch is full or rejected the photo dial. Remove a face and try again.")
                    else -> fail("The watch didn't accept this photo dial (code 0x%02X).".format(finish))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: WatchfaceFailure) {
                lastWatchfaceError = e.message
                BleDiagnosticsLog.recordError("Photo dial: ${e.message}")
                complete(false)
            } catch (e: Exception) {
                Log.e(TAG, "Photo watch face install failed: ${e.message}")
                lastWatchfaceError = "The connection dropped during the install. Keep the watch close and try again."
                BleDiagnosticsLog.recordError("Photo dial error: ${e.message}")
                complete(false)
            } finally {
                watchfaceTransferActive = false
                _faceTransferBusy.value = false
            }
        }
    }

    fun refreshWatchfaces() {
        scope.launch {
            val ready = _connectionState.value == DeviceConnectionState.CONNECTED_PAIRED ||
                _connectionState.value == DeviceConnectionState.SYNCING
            if (ready && !watchfaceTransferActive) {
                refreshWatchfaceList(timeoutMs = 4_000)
            }
        }
    }

    /** Requests the watch's current widget screen layout (`0xFFFF / 0x906D [0x00]`). */
    fun refreshWatchWidgets(onResult: (com.cmfwatch.companion.features.WatchWidgetConfig?) -> Unit = {}) {
        scope.launch {
            val ready = _connectionState.value == DeviceConnectionState.CONNECTED_PAIRED ||
                _connectionState.value == DeviceConnectionState.SYNCING
            if (!ready || watchfaceTransferActive) {
                withContext(Dispatchers.Main) { onResult(null) }
                return@launch
            }
            while (widgetConfigEvents.tryReceive().isSuccess) Unit
            val sent = send(WatchCommands.QUICK_CARDS, WatchCommands.quickCardsGet())
            val cfg = if (sent) runCatching { withTimeout(4_000) { widgetConfigEvents.receive() } }.getOrNull() else null
            withContext(Dispatchers.Main) { onResult(cfg) }
        }
    }

    /** Sends a validated widget card configuration (`0xFFFF / 0x906D [0x01, ...]`) on the BLE dispatcher. */
    suspend fun saveWatchWidgets(config: com.cmfwatch.companion.features.WatchWidgetConfig): Boolean =
        withContext(ble) {
            val ready = _connectionState.value == DeviceConnectionState.CONNECTED_PAIRED ||
                _connectionState.value == DeviceConnectionState.SYNCING
            if (!ready || watchfaceTransferActive) return@withContext false
            while (widgetSetAckEvents.tryReceive().isSuccess) Unit
            val payload = WatchCommands.quickCardsSet(config)
            if (!send(WatchCommands.QUICK_CARDS, payload)) return@withContext false
            val ack = runCatching { withTimeout(4_000) { widgetSetAckEvents.receive() } }.getOrDefault(false)
            if (ack) {
                _watchWidgets.value = config
                while (widgetConfigEvents.tryReceive().isSuccess) Unit
                if (send(WatchCommands.QUICK_CARDS, WatchCommands.quickCardsGet())) {
                    runCatching { withTimeout(3_000) { widgetConfigEvents.receive() } }
                }
            }
            ack
        }

    /** Requests a fresh `0xA055` dial list from the watch (`StockSession.installedDials`). */
    private suspend fun refreshWatchfaceList(timeoutMs: Long = 4_000): Boolean {
        while (wfListEvents.tryReceive().isSuccess) Unit
        solicitedWatchfaceRefresh = true
        return try {
            if (!send(OP_WATCHFACE_LIST, byteArrayOf(0x00))) return false
            runCatching {
                withTimeout(timeoutMs) {
                    while (true) {
                        val p = wfListEvents.receive()
                        if (p.size >= 4) return@withTimeout true
                    }
                    @Suppress("UNREACHABLE_CODE")
                    false
                }
            }.getOrDefault(false)
        } finally {
            solicitedWatchfaceRefresh = false
        }
    }

    /**
     * Updates the watch's dial list via `0x9055` (`WF_LIST`) matching `StockSession.setDials`:
     * sends `[1, active, count, 0, ids...]` then re-reads `[0]` to confirm the updated list.
     */
    private suspend fun setDialsViaWfList(ids: List<Int>, activeIndex: Int): Boolean {
        val payload = ByteBuffer.allocate(4 + ids.size * 4).order(ByteOrder.LITTLE_ENDIAN)
            .put(1)
            .put(activeIndex.coerceIn(0, 255).toByte())
            .put(ids.size.coerceIn(0, 255).toByte())
            .put(0)
            .apply { ids.forEach { putInt(it) } }
            .array()
        while (wfListEvents.tryReceive().isSuccess) Unit
        if (!send(OP_WATCHFACE_LIST, payload)) return false
        runCatching { withTimeout(4_000) { wfListEvents.receive() } }
        return refreshWatchfaceList(timeoutMs = 4_000)
    }

    private fun appendedFaceIds(): List<Int> =
        prefs.getString(KEY_APPENDED_FACES, null)?.split(',')?.mapNotNull { it.trim().toIntOrNull() }.orEmpty()

    private fun saveAppendedFaces(ids: List<Int>) {
        val keep = ids.toSet() + reportedFaceIds.toSet()
        val names = org.json.JSONObject().apply {
            appInstalledFaceNames().forEach { (k, v) -> if (k in keep) put(k.toString(), v) }
        }
        prefs.edit().apply {
            if (ids.isEmpty()) remove(KEY_APPENDED_FACES) else putString(KEY_APPENDED_FACES, ids.joinToString(","))
            if (names.length() == 0) remove(KEY_APPENDED_FACE_NAMES) else putString(KEY_APPENDED_FACE_NAMES, names.toString())
        }.apply()
    }

    private fun rememberAppendedFace(id: Int, name: String) {
        val list = appendedFaceIds().filter { it != id } + id
        val names = org.json.JSONObject(appInstalledFaceNames().mapKeys { it.key.toString() }).put(id.toString(), name)
        prefs.edit()
            .putString(KEY_APPENDED_FACES, list.joinToString(","))
            .putString(KEY_APPENDED_FACE_NAMES, names.toString())
            .apply()
    }

    private fun appInstalledFaceNames(): Map<Int, String> = runCatching {
        val o = org.json.JSONObject(prefs.getString(KEY_APPENDED_FACE_NAMES, null) ?: "{}")
        o.keys().asSequence().mapNotNull { k -> k.toIntOrNull()?.let { it to o.getString(k) } }.toMap()
    }.getOrDefault(emptyMap())

    private fun forgetAppendedFace(id: Int) {
        saveAppendedFaces(appendedFaceIds().filter { it != id })
    }

    private suspend fun awaitWatchfaceEvent(cmd2: Int, timeoutMs: Long): DataTransferEvent = withTimeout(timeoutMs) {
        while (true) {
            val event = watchfaceEvents.receive()
            if (event.cmd1 == 0xFFFF && event.cmd2 == cmd2) return@withTimeout event
        }
        @Suppress("UNREACHABLE_CODE")
        error("unreachable")
    }

    // ------------------------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------------------------

    private fun sha256(a: ByteArray, b: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").apply { update(a); update(b) }.digest()

    private fun hexToBytes(hex: String): ByteArray {
        val clean = hex.replace(" ", "").removePrefix("0x")
        require(clean.length % 2 == 0 && clean.isNotEmpty()) { "Invalid hex" }
        return ByteArray(clean.length / 2) { clean.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }
}

/** Something the watch asked the phone to do. */
sealed interface WatchEvent {
    data class FindPhone(val start: Boolean) : WatchEvent
    /** Raw button code from the watch's music screen; see [com.cmfwatch.companion.ble.WatchCommands.MusicButton]. */
    data class MusicButton(val code: Int) : WatchEvent
    /** User tapped a preset quick reply on the watch for an incoming notification. */
    data class QuickReplyRequest(
        val msgType: Int,
        val timestampSec: Long,
        val sender: String,
        val message: String
    ) : WatchEvent
}

/** A face on the watch, as shown in the app. */
data class InstalledFace(val id: Int, val name: String, val detail: String, val fromThisApp: Boolean)

/** Currently active watch face shown in the device showcase. */
data class ActiveWatchface(val id: Int?, val name: String, val group: String?, val previewPath: String?)
