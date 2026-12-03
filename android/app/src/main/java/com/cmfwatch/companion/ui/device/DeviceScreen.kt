package com.cmfwatch.companion.ui.device

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.BatteryStd
import androidx.compose.material.icons.outlined.BluetoothDisabled
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cmfwatch.companion.domain.models.DashboardSummary
import com.cmfwatch.companion.domain.models.DeviceConnectionState
import com.cmfwatch.companion.domain.models.isConnecting
import com.cmfwatch.companion.domain.models.isReady
import com.cmfwatch.companion.ui.components.CmfAppHeader
import com.cmfwatch.companion.ui.components.CmfConfirmPopup
import com.cmfwatch.companion.ui.components.cmfCard
import com.cmfwatch.companion.ui.components.isCmfConnected
import com.cmfwatch.companion.ui.theme.CmfBackground
import com.cmfwatch.companion.ui.theme.CmfError
import com.cmfwatch.companion.ui.theme.CmfOnSurface
import com.cmfwatch.companion.ui.theme.CmfOnSurfaceVariant
import com.cmfwatch.companion.ui.theme.CmfOutlineVariant
import com.cmfwatch.companion.ui.theme.CmfPrimary
import com.cmfwatch.companion.ui.theme.CmfPrimaryContainer
import com.cmfwatch.companion.ui.theme.CmfSurfaceLow
import com.cmfwatch.companion.ui.theme.CmfSurfaceLowest
import com.cmfwatch.companion.ui.theme.CmfTertiaryContainer
import com.cmfwatch.companion.ui.theme.HeadlineFontFamily
import com.cmfwatch.companion.ui.theme.InterFontFamily
import java.time.Duration
import java.time.Instant

private val CardShape = RoundedCornerShape(28.dp)
private val PillShape = RoundedCornerShape(50)

/** Connection status as one short line plus a colour, derived only from real state. */
data class ConnectionStatus(val label: String, val color: Color, val busy: Boolean)

fun DashboardSummary.connectionStatus(): ConnectionStatus = when {
    !bluetoothEnabled -> ConnectionStatus("Bluetooth is off", CmfOnSurfaceVariant, false)
    connectionState == DeviceConnectionState.SYNCING -> ConnectionStatus("Syncing", CmfTertiaryContainer, true)
    connectionState == DeviceConnectionState.CONNECTED_PAIRED -> ConnectionStatus("Connected", CmfTertiaryContainer, false)
    connectionState.isConnecting() -> ConnectionStatus("Connecting…", CmfPrimaryContainer, true)
    isReconnecting -> ConnectionStatus("Reconnecting…", CmfPrimaryContainer, true)
    connectionState == DeviceConnectionState.ERROR -> ConnectionStatus("Couldn't connect", CmfError, false)
    else -> ConnectionStatus("Disconnected", CmfOnSurfaceVariant, false)
}

fun formatLastSynced(at: Instant?, now: Instant = Instant.now()): String {
    if (at == null) return "Not synced yet"
    val d = Duration.between(at, now)
    return when {
        d.toMinutes() < 1 -> "Just now"
        d.toMinutes() < 60 -> "${d.toMinutes()}m ago"
        d.toHours() < 24 -> "${d.toHours()}h ago"
        else -> "${d.toDays()}d ago"
    }
}

@Composable
fun DeviceScreen(
    summary: DashboardSummary,
    accountInitials: String? = null,
    currentVersionLabel: String = "",
    onAvatarClick: () -> Unit = {},
    onCheckUpdates: () -> Unit = {},
    onReconnect: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onDisconnectDevice: () -> Unit,
    onUnpairWatch: () -> Unit,
    onSyncNow: () -> Unit,
    onFindWatch: ((Boolean) -> Unit) -> Unit,
    onFlashWatchface: (ByteArray, (Float) -> Unit, (Boolean) -> Unit) -> Unit,
    onOpenWatchSettings: () -> Unit,
    onOpenWatchFaces: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showUnpairDialog by remember { mutableStateOf(false) }
    var showWatchFaces by remember { mutableStateOf(false) }
    var findingWatch by remember { mutableStateOf(false) }

    val status = summary.connectionStatus()
    val ready = summary.connectionState.isReady()
    val name = summary.deviceName ?: "CMF Watch Pro 2"

    LaunchedEffect(ready) {
        if (ready) com.cmfwatch.companion.ble.CmfBleManager.getInstance(context).refreshWatchfaces()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(CmfBackground)
    ) {
        CmfAppHeader(
            connected = summary.connectionState.isCmfConnected(),
            battery = summary.deviceBatteryLevel,
            deviceName = summary.deviceName,
            accountInitials = accountInitials,
            onAvatarClick = onAvatarClick
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Compact Watch Card with Front-View Watch & Live Active Dial
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .cmfCard()
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Compact title & live status row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = name,
                                fontFamily = HeadlineFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 19.sp,
                                color = CmfOnSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (status.busy) {
                                    CircularProgressIndicator(modifier = Modifier.size(10.dp), strokeWidth = 1.8.dp, color = status.color)
                                } else {
                                    Box(Modifier.size(7.dp).clip(CircleShape).background(status.color))
                                }
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = summary.connectionMessage ?: status.label,
                                    fontFamily = InterFontFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.sp,
                                    color = CmfOnSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    WatchFrontHero(
                        deviceName = summary.deviceName,
                        faceName = summary.activeWatchfaceName,
                        faceGroup = summary.activeWatchfaceGroup,
                        facePreviewPath = summary.activeWatchfacePreviewPath,
                        batteryLevel = summary.deviceBatteryLevel,
                        todaySteps = summary.todaySteps,
                        latestHr = summary.latestHeartRate,
                        onOpenWatchFaces = onOpenWatchFaces,
                        dialSize = 158.dp
                    )

                    Spacer(Modifier.height(14.dp))

                    // Compact labeled Battery · Sync · Firmware bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(CmfSurfaceLow)
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CompactStat(
                            icon = if (summary.isDeviceCharging) Icons.Outlined.BatteryChargingFull else Icons.Outlined.BatteryStd,
                            label = "Battery",
                            value = when {
                                summary.deviceBatteryLevel == null -> "--"
                                summary.isDeviceCharging -> "${summary.deviceBatteryLevel}% ⚡"
                                else -> "${summary.deviceBatteryLevel}%"
                            },
                            accent = if (summary.isDeviceCharging) CmfTertiaryContainer else CmfPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        Box(Modifier.width(1.dp).height(26.dp).background(CmfOutlineVariant.copy(alpha = 0.45f)))
                        CompactStat(
                            icon = Icons.Outlined.Sync,
                            label = "Sync",
                            value = formatLastSynced(summary.lastSyncedAt),
                            accent = if (ready) CmfTertiaryContainer else CmfOnSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        Box(Modifier.width(1.dp).height(26.dp).background(CmfOutlineVariant.copy(alpha = 0.45f)))
                        CompactStat(
                            icon = Icons.Outlined.Info,
                            label = "Firmware",
                            value = summary.firmwareVersion ?: "--",
                            accent = CmfPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Primary actions
            item {
                when {
                    !summary.bluetoothEnabled -> ActionButton("Turn on Bluetooth", Icons.Outlined.BluetoothDisabled, primary = true, onClick = onEnableBluetooth)
                    !ready && !summary.connectionState.isConnecting() && !summary.isReconnecting ->
                        ActionButton("Reconnect", Icons.Outlined.Refresh, primary = true, onClick = onReconnect)
                    else -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ActionButton(
                            text = if (summary.connectionState == DeviceConnectionState.SYNCING) "Syncing…" else "Sync now",
                            icon = Icons.Outlined.Sync,
                            primary = true,
                            enabled = summary.connectionState == DeviceConnectionState.CONNECTED_PAIRED,
                            onClick = onSyncNow
                        )
                        ActionButton(
                            text = if (findingWatch) "Ringing…" else "Find watch",
                            icon = Icons.Outlined.Sensors,
                            enabled = ready && !findingWatch,
                            onClick = {
                                findingWatch = true
                                onFindWatch { sent ->
                                    findingWatch = false
                                    Toast.makeText(
                                        context,
                                        if (sent) "Sent — your watch should vibrate." else "Couldn't reach your watch.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        )
                    }
                }
            }

            item {
                SettingRow(
                    icon = Icons.Outlined.Tune,
                    title = "Watch settings",
                    subtitle = "Weather, world clock, cycle tracking, alerts, alarms",
                    onClick = onOpenWatchSettings
                )
            }

            item {
                SettingRow(
                    icon = Icons.Outlined.Palette,
                    title = "Watch faces",
                    subtitle = "Browse community faces or install a .bin file",
                    onClick = onOpenWatchFaces
                )
            }

            item {
                SettingRow(
                    icon = Icons.Outlined.SystemUpdate,
                    title = "Check for app updates",
                    subtitle = if (currentVersionLabel.isNotBlank()) "Installed $currentVersionLabel · GitHub Releases" else "GitHub Releases",
                    onClick = onCheckUpdates
                )
            }

            // Connection management
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().cmfCard()
                ) {
                    if (ready || summary.connectionState.isConnecting() || summary.isReconnecting) {
                        PlainRow("Disconnect for now", "The app reconnects when you tap Reconnect", CmfOnSurface, onDisconnectDevice)
                        Box(Modifier.fillMaxWidth().height(1.dp).background(CmfOutlineVariant.copy(alpha = 0.4f)))
                    }
                    PlainRow("Unpair watch", "Removes the watch and its data from this app", CmfError) { showUnpairDialog = true }
                }
            }
        }
    }

    if (showWatchFaces) {
        WatchFaceManagerDialog(
            canInstall = summary.connectionState == DeviceConnectionState.CONNECTED_PAIRED,
            onDismiss = { showWatchFaces = false },
            onFlashWatchface = onFlashWatchface
        )
    }

    if (showUnpairDialog) {
        CmfConfirmPopup(
            title = "Unpair $name?",
            body = "This removes the pairing from this phone and clears synced watch data stored in this app.",
            warningNote = "Data already on your watch is not affected. Reset the watch in its system settings if pairing to another phone.",
            icon = Icons.Outlined.LinkOff,
            confirmText = "Unpair",
            destructive = true,
            onConfirm = {
                showUnpairDialog = false
                onUnpairWatch()
            },
            onDismiss = { showUnpairDialog = false }
        )
    }
}

@Composable
private fun CompactStat(
    icon: ImageVector,
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(icon, null, tint = accent, modifier = Modifier.size(13.dp))
            Text(
                text = label.uppercase(),
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 10.sp,
                letterSpacing = 0.5.sp,
                color = CmfOnSurfaceVariant,
                maxLines = 1
            )
        }
        Text(
            text = value,
            fontFamily = HeadlineFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            color = CmfOnSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun RowScope.ActionButton(
    text: String,
    icon: ImageVector,
    primary: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    ActionButtonContent(text, icon, primary, enabled, onClick, Modifier.weight(1f))
}

@Composable
private fun ActionButton(text: String, icon: ImageVector, primary: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    ActionButtonContent(text, icon, primary, enabled, onClick, Modifier.fillMaxWidth())
}

@Composable
private fun ActionButtonContent(text: String, icon: ImageVector, primary: Boolean, enabled: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val bg = when {
        !enabled -> CmfSurfaceLow
        primary -> CmfPrimaryContainer
        else -> CmfSurfaceLowest
    }
    val fg = when {
        !enabled -> CmfOnSurfaceVariant
        primary -> Color.White
        else -> CmfOnSurface
    }
    Row(
        modifier = modifier
            .height(50.dp)
            .clip(PillShape)
            .background(bg)
            .then(if (!primary && enabled) Modifier.border(1.dp, CmfOutlineVariant, PillShape) else Modifier)
            .clickable(enabled = enabled, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = fg)
    }
}

@Composable
private fun SettingRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .cmfCard()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(CmfPrimaryContainer.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = CmfPrimary, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = CmfOnSurface)
            Text(subtitle, fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurfaceVariant)
        }
    }
}

@Composable
private fun PlainRow(title: String, subtitle: String, color: Color, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 15.dp)
    ) {
        Text(title, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = color)
        Text(subtitle, fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurfaceVariant)
    }
}
