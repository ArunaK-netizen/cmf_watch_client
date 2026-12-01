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
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.cmfwatch.companion.domain.models.CmfSport
import com.cmfwatch.companion.domain.models.DeviceConnectionState
import com.cmfwatch.companion.domain.models.DiscoveredDevice
import com.cmfwatch.companion.domain.models.HeartRateSample
import com.cmfwatch.companion.domain.models.SleepSession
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
 * - Reconnection: quick direct retries first, then Android's autoConnect, which waits for the
 *   watch to come back in range at near-zero battery cost.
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
        /**
         * Pushed by the watch on its own right after sign-in and whenever a workout starts or
         * stops (payload 0x5A). Seen on hardware; meaning inferred from timing. We use it as a
         * "something changed, sync now" nudge.
         */
        private val OP_WORKOUT_SIGNAL = 0xFFFF to 0xA06A
        /** After a start/stop signal, a workout with no new heart rate this long has ended. */
        private val WORKOUT_END_GRACE: Duration = Duration.ofMinutes(2)
        /** Hard cap: a start marker older than this is never treated as a running workout. */
        private val WORKOUT_MAX_LENGTH: Duration = Duration.ofHours(8)

        private const val DEFAULT_MTU = 23
        private const val PREFERRED_MTU = 247

        private val SYNC_INTERVAL_WORKOUT: Duration = Duration.ofSeconds(15)
        private val SYNC_INTERVAL_FOREGROUND: Duration = Duration.ofSeconds(60)
        private val SYNC_INTERVAL_BACKGROUND: Duration = Duration.ofMinutes(10)
        private val SYNC_IDLE_TIMEOUT: Duration = Duration.ofSeconds(20)
        private val WORKOUT_HR_FRESHNESS: Duration = Duration.ofMinutes(3)

        private const val PREFS = "cmf_watch_prefs"
        private const val KEY_MAC = "paired_device_mac"
        private const val KEY_NAME = "paired_device_name"
        private const val KEY_AUTH = "auth_key_hex"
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

    private val _activeWorkoutType = MutableStateFlow(CmfSport.UNKNOWN.displayName)
    val activeWorkoutType: StateFlow<String> = _activeWorkoutType.asStateFlow()

    /** When the watch says the current workout began (marker record or first workout HR sample). */
    private val _workoutStartedAt = MutableStateFlow<Instant?>(null)
    val workoutStartedAt: StateFlow<Instant?> = _workoutStartedAt.asStateFlow()

    private val _liveWorkoutHeartRate = MutableStateFlow<Int?>(null)
    val liveWorkoutHeartRate: StateFlow<Int?> = _liveWorkoutHeartRate.asStateFlow()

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

    // Sync
    private var syncIdleJob: Job? = null
    private var lastSyncStartedAt: Instant = Instant.EPOCH
    private var appInForeground = false

    // Workout detection
    private var newestWorkoutHr: Instant? = null
    private var workoutMarker: TelemetryDecoders.WorkoutStartMarker? = null
    /** When the watch last signalled a workout change while one was running (possible stop). */
    private var endSignalAt: Instant? = null
    /** A sync was asked for while one was running; run another as soon as it finishes. */
    private var resyncRequested = false
    private var signalSyncJob: Job? = null

    // Scan
    private var scanTimeoutJob: Job? = null

    // Watch face transfer
    private data class DataTransferEvent(val cmd1: Int, val cmd2: Int, val payload: ByteArray)

    private val watchfaceEvents = Channel<DataTransferEvent>(Channel.UNLIMITED)
    private val wfListEvents = Channel<ByteArray>(Channel.CONFLATED)
    @Volatile private var watchfaceTransferActive = false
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

    private fun onAdapterStateChanged(state: Int) {
        when (state) {
            BluetoothAdapter.STATE_ON -> {
                _bluetoothEnabled.value = true
                _connectionMessage.value = null
                reconnectAttempt = 0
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

    fun hasSavedPairing(): Boolean = loadAuthKey() != null && prefs.getString(KEY_MAC, null) != null

    fun getSavedDeviceMac(): String? = prefs.getString(KEY_MAC, null)

    private fun loadAuthKey(): ByteArray? {
        val hex = prefs.getString(KEY_AUTH, null) ?: return null
        return runCatching { hexToBytes(hex) }.getOrNull()?.takeIf { it.size == 16 }
    }

    private fun savePairing(mac: String, name: String?, authKey: ByteArray) {
        prefs.edit()
            .putString(KEY_MAC, mac)
            .putString(KEY_NAME, name ?: "CMF Watch")
            .putString(KEY_AUTH, authKey.joinToString("") { "%02x".format(it.toInt() and 0xFF) })
            .apply()
        _isPairedWithWatch.value = true
        _connectedDeviceName.value = name ?: "CMF Watch"
    }

    private fun clearPairing() {
        prefs.edit()
            .remove(KEY_MAC)
            .remove(KEY_NAME)
            .remove(KEY_AUTH)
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
            startConnection(macAddress.uppercase())
        }
    }

    /**
     * Reconnect to the saved watch if we have one and are not already connected. Respects a
     * user "Disconnect" until they explicitly connect again via [connect].
     */
    fun reconnectSavedWatch() {
        scope.launch {
            if (userDisconnected) return@launch
            val mac = getSavedDeviceMac() ?: return@launch
            if (!hasSavedPairing() || !readBluetoothEnabled() || !hasConnectPermission()) return@launch
            if (connectionJob?.isActive == true || reconnectJob?.isActive == true) return@launch
            startConnection(mac)
        }
    }

    fun disconnect() {
        scope.launch {
            userDisconnected = true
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
            Log.i(TAG, "Link to $mac lost.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: AuthRejected) {
            authRejected = true
            failure = "Your watch no longer recognises this phone. Pair it again from the watch's QR code."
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
        reconnectAttempt++
        val delayMs = when (reconnectAttempt) {
            1 -> 3_500L // Leave a >=3s gap after teardown so watch firmware isn't wedged (fmctools/fmc ble.ts)
            2 -> 4_000L
            3 -> 8_000L
            else -> 5_000L // autoConnect attempts wait for the watch themselves
        }
        _isReconnecting.value = true
        _connectionState.value = DeviceConnectionState.DISCONNECTED
        _connectionMessage.value = if (reconnectAttempt > 3) "Waiting for your watch to come back in range…" else null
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

        val useAutoConnect = reconnectAttempt > 3
        _connectionState.value = DeviceConnectionState.CONNECTING
        val events = Channel<LinkEvent>(Channel.UNLIMITED)
        linkEvents = events
        val gatt = device.connectGatt(context, useAutoConnect, gattCallback, BluetoothDevice.TRANSPORT_LE)
            ?: throw ConnectionFailure("Android refused to open a Bluetooth connection.")
        bluetoothGatt = gatt

        val first = if (useAutoConnect) events.receive() else withTimeoutOrNull(20_000) { events.receive() }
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
        _connectionMessage.value = null
        _connectionState.value = DeviceConnectionState.CONNECTED_PAIRED
        Log.i(TAG, "Authenticated with ${name ?: mac}.")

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
        _sessionReady.tryEmit(Unit)
        syncNow()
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
        val frames = ProtocolFramer.buildFrames(op.first, op.second, payload, key, negotiatedMtu)
        for (frame in frames) {
            if (!writeRaw(target, frame, preferNoResponse = preferNoResponse)) {
                Log.w(TAG, "Write failed for 0x%04X/0x%04X".format(op.first, op.second))
                return false
            }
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
        // Opcode-level log kept in release builds (no payload contents) so watch behaviour can be
        // traced with `adb logcat -s CmfBleManager`; the battery push every ~40 s is left out.
        if (opcode != OP_BATTERY) Log.i(TAG, "RX 0x%04X/0x%04X len=%d".format(cmd1, cmd2, payload.size))
        Log.d(TAG, "RX-HEX 0x%04X/0x%04X %s".format(cmd1, cmd2, payload.joinToString("") { "%02x".format(it) }))

        if (opcode == OP_AUTH_FAILED) {
            val ex = AuthRejected()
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

            opcode == OP_WORKOUT_SIGNAL -> onWorkoutSignal()

            cmd1 == 0x0053 && cmd2 == 0x0001 -> {
                val samples = TelemetryDecoders.decodeHeartRateBatch(payload, "0x0053")
                if (samples.isNotEmpty()) _heartRateBatches.tryEmit(samples)
            }

            cmd1 == 0x00E0 && cmd2 == 0x0001 -> {
                val samples = TelemetryDecoders.decodeHeartRateBatch(payload, "0x00E0")
                if (samples.isNotEmpty()) {
                    _heartRateBatches.tryEmit(samples)
                    val newest = samples.last()
                    val fresh = Duration.between(newest.timestamp, Instant.now()) < WORKOUT_HR_FRESHNESS
                    // Old workouts' heart rate arrives in every first sync; only fresh readings mean "live".
                    if (fresh && (newestWorkoutHr == null || newest.timestamp.isAfter(newestWorkoutHr))) {
                        newestWorkoutHr = newest.timestamp
                        _liveWorkoutHeartRate.value = newest.bpm
                        if (_workoutStartedAt.value == null) {
                            _workoutStartedAt.value = workoutMarker?.startTime ?: samples.first().timestamp
                        }
                    }
                    evaluateWorkoutState()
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
                val hexHead = payload.take(128).joinToString("") { "%02x".format(it) }
                val intervals = TelemetryDecoders.decodeStepIntervalBatch(payload)
                Log.i(TAG, "0x0056 step batch: bytes=${payload.size}, decoded=${intervals.size}, hex=$hexHead")
                intervals.take(10).forEach {
                    Log.i(TAG, "  0x0056 rec: ts=${it.timestamp} steps=${it.steps} dist=${it.distanceMeters}m cal=${it.caloriesKcal}")
                }
                if (intervals.isNotEmpty()) _stepBatches.tryEmit(intervals)
            }

            cmd1 == 0x0058 && cmd2 == 0x0001 -> {
                TelemetryDecoders.decodeSleepData(payload)?.let { _sleepSessions.tryEmit(it) }
            }

            (cmd1 == 0x0057 || cmd1 == 0x0160) && cmd2 == 0x0001 -> handleWorkoutSummary(payload, isV3 = cmd1 == 0x0160)

            opcode == OP_FETCH_ACK_1 -> when (payload.firstOrNull()?.toInt()) {
                0x01 -> scope.launch { send(OP_FETCH_2, A5) }
                0x02 -> finishSync()
                else -> Log.w(TAG, "Unexpected fetch ACK_1 payload")
            }

            opcode == OP_FETCH_ACK_2 -> Unit // watch reports the range it is about to send

            opcode == OP_WATCHFACE_IDS -> handleInstalledWatchfaceIds(payload)
        }
    }

    private fun handleWorkoutSummary(payload: ByteArray, isV3: Boolean) {
        TelemetryDecoders.decodeWorkoutStartMarker(payload, maxAge = WORKOUT_MAX_LENGTH)?.let { marker ->
            // A marker for the same session again means it is still running.
            if (workoutMarker?.startTime != marker.startTime) Log.i(TAG, "Workout started on watch: ${marker.sport.displayName}")
            workoutMarker = marker
            endSignalAt = null
            _activeWorkoutType.value = marker.sport.displayName
            _workoutStartedAt.value = marker.startTime
            evaluateWorkoutState()
            return
        }
        val workouts = TelemetryDecoders.decodeWorkoutSummaryBatch(payload, isV3)
        if (workouts.isEmpty()) return
        _workouts.tryEmit(workouts)
        val started = _workoutStartedAt.value ?: workoutMarker?.startTime
        // The finished summary of the running session: it's over.
        val finished = started != null &&
            workouts.any { Duration.between(it.startTime, started).abs() < Duration.ofMinutes(2) }
        if (finished) endWorkout("summary received")
        evaluateWorkoutState()
    }

    /**
     * The watch says something about a workout changed (started, paused, stopped). Sync right
     * away so a start shows up in seconds rather than at the next scheduled sync; if one was
     * running, remember the time so it can end if nothing confirms it's still going.
     */
    private fun onWorkoutSignal() {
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

    private fun endWorkout(reason: String) {
        if (_isWorkoutActive.value) Log.i(TAG, "Workout on watch ended ($reason).")
        workoutMarker = null
        newestWorkoutHr = null
        endSignalAt = null
        _isWorkoutActive.value = false
        _workoutStartedAt.value = null
        _liveWorkoutHeartRate.value = null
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
        // Stopped: the watch signalled a change and no workout heart rate came after it.
        if (signal != null && Duration.between(signal, now) >= WORKOUT_END_GRACE && (hr == null || !hr.isAfter(signal))) {
            endWorkout("no activity after stop signal")
            return
        }
        val active = hrFresh || marker != null
        if (!active && _isWorkoutActive.value) {
            endWorkout("no recent workout data")
            return
        }
        _isWorkoutActive.value = active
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
        }
    }

    private fun createSystemBondIfNeeded(device: BluetoothDevice) {
        // Bonding after authentication lets the watch appear in system Bluetooth settings and
        // enables its call/notification features. CMF watches reject bonding before auth.
        try {
            when (device.bondState) {
                BluetoothDevice.BOND_BONDED, BluetoothDevice.BOND_BONDING -> return
            }
            registerBondReceiver(device.address)
            if (!device.createBond()) unregisterBondReceiver()
        } catch (e: SecurityException) {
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

    /**
     * One upload exchange on the data channel. Returns the watch's finish code: 0x01 accepted,
     * 0x0A stored but not activated (no free slot, or [oldId] isn't installed).
     */
    private suspend fun uploadFace(oldId: Int, newId: Int, data: ByteArray, onPercent: suspend (Int) -> Unit): Int {
        check(send(0xFFFF to 0x8052, A5, dataChannel = true)) { "init 1 write failed" }
        val init1 = awaitWatchfaceEvent(0x0052, 15_000)
        if (init1.payload.firstOrNull() != 0x01.toByte()) {
            throw WatchfaceFailure("The watch isn't ready to receive a face. Open the watch face screen on the watch and try again.")
        }

        // type 3 | old id | new id | size — little-endian
        val init2 = ByteBuffer.allocate(13).order(ByteOrder.LITTLE_ENDIAN)
            .put(3).putInt(oldId).putInt(newId).putInt(data.size).array()
        check(send(0xFFFF to 0x9075, init2, dataChannel = true)) { "init 2 write failed" }
        val init2Reply = awaitWatchfaceEvent(0xA075, 15_000)
        if (init2Reply.payload.firstOrNull() != 0x01.toByte()) {
            Log.w(TAG, "init 2 refused: ${init2Reply.payload.joinToString("") { "%02x".format(it) }}")
            return FINISH_NOT_ACTIVATED
        }

        // The watch pulls the file: it asks for byte ranges, we answer each with that slice.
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

    /** Requests a fresh `0xA055` dial list from the watch (`StockSession.installedDials`). */
    private suspend fun refreshWatchfaceList(timeoutMs: Long = 4_000): Boolean {
        while (wfListEvents.tryReceive().isSuccess) Unit
        if (!send(OP_WATCHFACE_LIST, byteArrayOf(0x00))) return false
        return runCatching {
            withTimeout(timeoutMs) {
                while (true) {
                    val p = wfListEvents.receive()
                    if (p.size >= 4) return@withTimeout true
                }
                @Suppress("UNREACHABLE_CODE")
                false
            }
        }.getOrDefault(false)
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
}

/** A face on the watch, as shown in the app. */
data class InstalledFace(val id: Int, val name: String, val detail: String, val fromThisApp: Boolean)

/** Currently active watch face shown in the device showcase. */
data class ActiveWatchface(val id: Int?, val name: String, val group: String?, val previewPath: String?)
