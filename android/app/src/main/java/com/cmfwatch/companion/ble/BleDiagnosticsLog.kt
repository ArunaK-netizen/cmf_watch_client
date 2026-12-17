package com.cmfwatch.companion.ble

import com.cmfwatch.companion.domain.models.DeviceConnectionState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * In-memory sanitized ring buffer of BLE connection transitions, TX/RX opcodes, sync cycles,
 * and errors so users can inspect live watch diagnostics or share a clean log for issue reports.
 */
object BleDiagnosticsLog {

    enum class Level { INFO, TX, RX, ERR }

    data class Entry(
        val timestampMs: Long,
        val level: Level,
        val summary: String
    )

    data class Snapshot(
        val entries: List<Entry> = emptyList(),
        val txCount: Int = 0,
        val rxCount: Int = 0,
        val syncCount: Int = 0,
        val errorCount: Int = 0,
        val lastError: String? = null
    )

    internal const val MAX_ENTRIES = 250

    private val lock = Any()
    private val ring = ArrayDeque<Entry>(MAX_ENTRIES)
    private var txCount = 0
    private var rxCount = 0
    private var syncCount = 0
    private var errorCount = 0
    private var lastError: String? = null

    private val _snapshot = MutableStateFlow(Snapshot())
    val snapshot: StateFlow<Snapshot> = _snapshot.asStateFlow()

    fun recordState(state: DeviceConnectionState, detail: String? = null) {
        val msg = if (detail.isNullOrBlank()) "State -> ${state.name}" else "State -> ${state.name} ($detail)"
        append(Level.INFO, msg)
    }

    fun recordTx(cmd1: Int, cmd2: Int, payloadBytes: Int, dataChannel: Boolean = false) {
        val ch = if (dataChannel) " [data]" else ""
        synchronized(lock) { txCount++ }
        append(Level.TX, "TX 0x%04X/0x%04X len=%d%s".format(Locale.US, cmd1, cmd2, payloadBytes, ch))
    }

    fun recordRx(cmd1: Int, cmd2: Int, payloadBytes: Int, includeInFeed: Boolean = true) {
        synchronized(lock) { rxCount++ }
        if (includeInFeed) {
            append(Level.RX, "RX 0x%04X/0x%04X len=%d".format(Locale.US, cmd1, cmd2, payloadBytes))
        } else {
            publishLocked()
        }
    }

    fun recordSyncCompleted() {
        synchronized(lock) { syncCount++ }
        append(Level.INFO, "Sync cycle finished")
    }

    fun recordInfo(message: String) {
        append(Level.INFO, message)
    }

    fun recordError(message: String) {
        synchronized(lock) {
            errorCount++
            lastError = message
        }
        append(Level.ERR, message)
    }

    fun clear() {
        synchronized(lock) {
            ring.clear()
            txCount = 0
            rxCount = 0
            syncCount = 0
            errorCount = 0
            lastError = null
            _snapshot.value = Snapshot()
        }
    }

    private fun append(level: Level, summary: String, timestampMs: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            if (ring.size >= MAX_ENTRIES) ring.removeFirst()
            ring.addLast(Entry(timestampMs, level, summary))
            _snapshot.value = Snapshot(
                entries = ring.toList(),
                txCount = txCount,
                rxCount = rxCount,
                syncCount = syncCount,
                errorCount = errorCount,
                lastError = lastError
            )
        }
    }

    private fun publishLocked() {
        synchronized(lock) {
            _snapshot.value = Snapshot(
                entries = ring.toList(),
                txCount = txCount,
                rxCount = rxCount,
                syncCount = syncCount,
                errorCount = errorCount,
                lastError = lastError
            )
        }
    }

    fun maskMac(mac: String?): String {
        val parts = mac?.trim()?.split(':')?.filter { it.isNotBlank() }.orEmpty()
        return if (parts.size == 6) {
            "${parts[0]}:${parts[1]}:**:**:${parts[4]}:${parts[5]}"
        } else {
            mac?.takeIf { it.isNotBlank() } ?: "--"
        }
    }

    fun formatShareReport(
        appVersion: String,
        androidRelease: String,
        phoneModel: String,
        deviceName: String?,
        maskedMac: String,
        firmware: String?,
        state: DeviceConnectionState,
        batteryLevel: Int?,
        mtu: Int,
        notificationAccessGranted: Boolean,
        notificationListenerBound: Boolean,
        lastSyncedAt: Instant?,
        lastWatchfaceError: String?,
        snap: Snapshot = _snapshot.value
    ): String {
        val fmt = DateTimeFormatter.ofPattern("HH:mm:ss.SSS", Locale.US).withZone(ZoneId.systemDefault())
        return buildString {
            appendLine("=== CMF Watch Client Diagnostics ===")
            appendLine("App: $appVersion | Android $androidRelease ($phoneModel)")
            appendLine("Watch: ${deviceName ?: "Unknown"} ($maskedMac) | FW: ${firmware ?: "--"}")
            appendLine("State: ${state.name} | Battery: ${batteryLevel?.let { "$it%" } ?: "--"} | MTU: $mtu")
            appendLine("Notification access: granted=$notificationAccessGranted, listenerBound=$notificationListenerBound")
            appendLine("Last synced: ${lastSyncedAt?.let(fmt::format) ?: "Never"}")
            appendLine("Counters: tx=${snap.txCount}, rx=${snap.rxCount}, syncs=${snap.syncCount}, errors=${snap.errorCount}")
            snap.lastError?.let { appendLine("Last BLE error: $it") }
            lastWatchfaceError?.let { appendLine("Last watchface error: $it") }
            appendLine()
            appendLine("--- Recent BLE Events (${snap.entries.size}) ---")
            snap.entries.forEach { e ->
                appendLine("${fmt.format(Instant.ofEpochMilli(e.timestampMs))} [${e.level.name}] ${e.summary}")
            }
        }.trimEnd()
    }
}
