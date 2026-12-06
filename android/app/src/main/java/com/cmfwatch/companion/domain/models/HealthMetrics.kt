package com.cmfwatch.companion.domain.models

import com.cmfwatch.companion.storage.SavedWorkout
import java.time.Instant

enum class DeviceConnectionState {
    IDLE,
    SCANNING,
    DEVICES_FOUND,
    CONNECTING,
    CONNECTED,
    BONDING,
    DISCOVERING_SERVICES,
    SUBSCRIBING,
    AUTHENTICATING,
    CONNECTED_PAIRED, // READY
    SYNCING,
    DISCONNECTING,
    DISCONNECTED,
    ERROR
}

data class DiscoveredDevice(
    val name: String,
    val address: String,
    val rssi: Int
)

data class HeartRateSample(
    val timestamp: Instant,
    val bpm: Int,
    val opcode: String
)

data class StepInterval(
    val timestamp: Instant,
    val steps: Int,
    val distanceMeters: Float,
    val caloriesKcal: Float,
    val standHours: Int? = null
)

enum class SleepStage {
    DEEP,
    LIGHT,
    REM,
    AWAKE
}

data class SleepEpoch(
    val stage: SleepStage,
    val startTime: Instant,
    val durationMinutes: Int
)

data class SleepSession(
    val startTime: Instant,
    val endTime: Instant,
    val totalSleepMinutes: Int,
    val epochs: List<SleepEpoch>
)

data class StressSample(
    val timestamp: Instant,
    val score: Int
)

data class SpO2Sample(
    val timestamp: Instant,
    val percentage: Int
)

data class WorkoutGpsPoint(
    val timestamp: Instant,
    val latitude: Double,
    val longitude: Double
)

data class DashboardSummary(
    val latestHeartRate: Int?,
    val restingHeartRate: Int?,
    val latestSpO2: Int?,
    val todaySteps: Int?,
    val todayDistanceKm: Float?,
    val todayCaloriesKcal: Int?,
    val lastSleepMinutes: Int?,
    val latestStressScore: Int?,
    val deviceBatteryLevel: Int?,
    val connectionState: DeviceConnectionState,
    val lastSyncedAt: Instant?,
    val discoveredDevices: List<DiscoveredDevice> = emptyList(),
    val hrSamplesToday: List<HeartRateSample> = emptyList(),
    val hrSamplesAll: List<HeartRateSample> = emptyList(),
    val stepIntervalsToday: List<StepInterval> = emptyList(),
    val stepIntervalsAll: List<StepInterval> = emptyList(),
    val workoutsToday: List<SavedWorkout> = emptyList(),
    val workoutsAll: List<SavedWorkout> = emptyList(),
    val gpsPointsAll: List<WorkoutGpsPoint> = emptyList(),
    val activeStandHours: Int = 0,
    val latestSleepSession: SleepSession? = null,
    val sleepSessionsAll: List<SleepSession> = emptyList(),
    val spo2All: List<SpO2Sample> = emptyList(),
    val stressAll: List<StressSample> = emptyList(),
    val isPairedWithWatch: Boolean = false,
    val bluetoothEnabled: Boolean = true,
    val isWorkoutActive: Boolean = false,
    val isWorkoutLinked: Boolean = false,
    val isWorkoutPaused: Boolean = false,
    val liveWorkoutBpm: Int? = null,
    val liveWorkoutDurationSec: Int = 0,
    val liveWorkoutCaloriesKcal: Int? = null,
    val liveWorkoutDistanceMeters: Int? = null,
    val liveWorkoutSteps: Int? = null,
    val activeWorkoutType: String = "Workout",
    /** Why the last connection attempt failed, or a progress hint; null when nothing to say. */
    val connectionMessage: String? = null,
    /** The saved watch dropped and the app is trying to get it back. */
    val isReconnecting: Boolean = false,
    val isScanning: Boolean = false,
    val deviceName: String? = null,
    val firmwareVersion: String? = null,
    val isDeviceCharging: Boolean = false,
    val activeWatchfaceName: String? = null,
    val activeWatchfaceGroup: String? = null,
    val activeWatchfacePreviewPath: String? = null,
    val watchVitalityDays: List<com.cmfwatch.companion.ble.TelemetryDecoders.WatchVitalityReading> = emptyList(),
    val fitnessOverview: com.cmfwatch.companion.domain.algorithms.FitnessLoadOverview? = null
)

/** True while the link is up and authenticated (including while a sync is running). */
fun DeviceConnectionState.isReady(): Boolean =
    this == DeviceConnectionState.CONNECTED_PAIRED || this == DeviceConnectionState.SYNCING

/** True while a connection is being set up (link, discovery, subscribe, sign-in). */
fun DeviceConnectionState.isConnecting(): Boolean = this in setOf(
    DeviceConnectionState.CONNECTING,
    DeviceConnectionState.CONNECTED,
    DeviceConnectionState.BONDING,
    DeviceConnectionState.DISCOVERING_SERVICES,
    DeviceConnectionState.SUBSCRIBING,
    DeviceConnectionState.AUTHENTICATING
)
