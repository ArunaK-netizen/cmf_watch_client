package com.cmfwatch.companion.tiles

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import com.cmfwatch.companion.MainActivity
import com.cmfwatch.companion.R
import com.cmfwatch.companion.ble.CmfBleManager
import com.cmfwatch.companion.ble.CmfBleService
import com.cmfwatch.companion.domain.models.DeviceConnectionState
import com.cmfwatch.companion.domain.models.isConnecting
import com.cmfwatch.companion.domain.models.isReady
import com.cmfwatch.companion.features.WatchFeatureController
import com.cmfwatch.companion.features.WatchSettingsStore
import java.time.LocalTime

/**
 * Android Quick Settings tile to sync the CMF watch (or reconnect when disconnected).
 */
class SyncWatchTileService : TileService() {

    override fun onStartListening() {
        refreshTile()
    }

    override fun onClick() {
        val ble = CmfBleManager.getInstance(applicationContext)
        if (!ble.hasSavedPairing()) {
            openMainApp()
            return
        }
        runCatching { CmfBleService.start(applicationContext) }
        if (ble.connectionState.value.isReady()) {
            ble.triggerSync()
        } else {
            ble.reconnectNow()
        }
        qsTile?.apply {
            state = Tile.STATE_ACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = getString(R.string.tile_syncing)
            }
            updateTile()
        }
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        val ble = CmfBleManager.getInstance(applicationContext)
        val conn = ble.connectionState.value
        val bat = ble.batteryState.value
        tile.icon = Icon.createWithResource(this, R.drawable.ic_tile_sync_watch)
        tile.label = getString(R.string.tile_sync_label)
        if (!ble.hasSavedPairing()) {
            tile.state = Tile.STATE_UNAVAILABLE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = getString(R.string.tile_not_paired)
            }
        } else if (conn == DeviceConnectionState.SYNCING) {
            tile.state = Tile.STATE_ACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = getString(R.string.tile_syncing)
            }
        } else if (conn.isReady()) {
            tile.state = Tile.STATE_ACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = bat?.let { getString(R.string.tile_connected_bat_fmt, it.level) }
                    ?: getString(R.string.tile_connected)
            }
        } else if (conn.isConnecting() || ble.isReconnecting.value) {
            tile.state = Tile.STATE_INACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = getString(R.string.tile_connecting)
            }
        } else {
            tile.state = Tile.STATE_INACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = getString(R.string.tile_tap_to_sync)
            }
        }
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openMainApp() {
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}

/**
 * Android Quick Settings tile to toggle Watch Do Not Disturb.
 */
class WatchDndTileService : TileService() {

    override fun onStartListening() {
        refreshTile()
    }

    override fun onClick() {
        val ble = CmfBleManager.getInstance(applicationContext)
        if (!ble.hasSavedPairing()) return
        val controller = WatchFeatureController.getInstance(applicationContext)
        val currentlyDnd = isWatchDndActive(controller.store.settings.value)
        val next = !currentlyDnd
        updateTileUi(paired = true, active = next)
        controller.setDoNotDisturb(next) { ok ->
            if (!ok) {
                Toast.makeText(applicationContext, R.string.tile_watch_unreachable_saved, Toast.LENGTH_SHORT).show()
            }
            refreshTile()
        }
    }

    private fun refreshTile() {
        val ble = CmfBleManager.getInstance(applicationContext)
        val settings = WatchSettingsStore.getInstance(applicationContext).settings.value
        updateTileUi(paired = ble.hasSavedPairing(), active = isWatchDndActive(settings))
    }

    private fun isWatchDndActive(settings: com.cmfwatch.companion.features.WatchSettings): Boolean =
        settings.effectiveDoNotDisturb(LocalTime.now()) == true

    private fun updateTileUi(paired: Boolean, active: Boolean) {
        val tile = qsTile ?: return
        tile.icon = Icon.createWithResource(this, R.drawable.ic_tile_watch_dnd)
        tile.label = getString(R.string.tile_dnd_label)
        if (!paired) {
            tile.state = Tile.STATE_UNAVAILABLE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = getString(R.string.tile_not_paired)
            }
        } else {
            tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = getString(if (active) R.string.tile_dnd_on else R.string.tile_dnd_off)
            }
        }
        tile.updateTile()
    }
}

/**
 * Android Quick Settings tile to ring/vibrate the connected CMF watch.
 */
class FindWatchTileService : TileService() {

    override fun onStartListening() {
        refreshTile(ringing = false)
    }

    override fun onClick() {
        val ble = CmfBleManager.getInstance(applicationContext)
        if (!ble.hasSavedPairing()) return
        if (!ble.connectionState.value.isReady()) {
            runCatching { CmfBleService.start(applicationContext) }
            ble.reconnectNow()
            Toast.makeText(applicationContext, R.string.tile_find_reconnecting, Toast.LENGTH_SHORT).show()
            refreshTile(ringing = false)
            return
        }
        refreshTile(ringing = true)
        ble.findMyWatch { ok ->
            Toast.makeText(
                applicationContext,
                getString(if (ok) R.string.device_find_sent else R.string.device_find_failed),
                Toast.LENGTH_SHORT
            ).show()
            refreshTile(ringing = false)
        }
    }

    private fun refreshTile(ringing: Boolean) {
        val tile = qsTile ?: return
        val ble = CmfBleManager.getInstance(applicationContext)
        val paired = ble.hasSavedPairing()
        val ready = ble.connectionState.value.isReady()
        tile.icon = Icon.createWithResource(this, R.drawable.ic_tile_find_watch)
        tile.label = getString(R.string.tile_find_label)
        tile.state = when {
            !paired -> Tile.STATE_UNAVAILABLE
            ringing -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when {
                !paired -> getString(R.string.tile_not_paired)
                ringing -> getString(R.string.device_ringing)
                ready -> getString(R.string.tile_find_sub_ready)
                else -> getString(R.string.tile_tap_to_reconnect)
            }
        }
        tile.updateTile()
    }
}
