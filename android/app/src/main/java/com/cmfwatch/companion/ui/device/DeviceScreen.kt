package com.cmfwatch.companion.ui.device

import android.app.Activity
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
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.BatteryStd
import androidx.compose.material.icons.outlined.BluetoothDisabled
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cmfwatch.companion.R
import com.cmfwatch.companion.domain.models.DashboardSummary
import com.cmfwatch.companion.domain.models.DeviceConnectionState
import com.cmfwatch.companion.domain.models.isConnecting
import com.cmfwatch.companion.domain.models.isReady
import com.cmfwatch.companion.features.TimeFormatMode
import com.cmfwatch.companion.features.WatchFeatureController
import com.cmfwatch.companion.features.WatchSettingsStore
import com.cmfwatch.companion.storage.AppLanguage
import com.cmfwatch.companion.storage.AppLocaleManager
import com.cmfwatch.companion.storage.AppThemeManager
import com.cmfwatch.companion.storage.AppThemeMode
import com.cmfwatch.companion.ui.components.CmfAppHeader
import com.cmfwatch.companion.ui.components.CmfConfirmPopup
import com.cmfwatch.companion.ui.components.CmfOptionPickerPopup
import com.cmfwatch.companion.ui.components.cmfCard
import com.cmfwatch.companion.widgets.CmfWidgetsUpdater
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

@Composable
fun DashboardSummary.connectionStatus(context: android.content.Context? = null): ConnectionStatus {
    fun s(resId: Int, fallback: String): String = context?.getString(resId) ?: fallback
    return when {
        !bluetoothEnabled -> ConnectionStatus(s(R.string.status_bluetooth_off, "Bluetooth is off"), CmfOnSurfaceVariant, false)
        connectionState == DeviceConnectionState.SYNCING -> ConnectionStatus(s(R.string.status_syncing, "Syncing"), CmfTertiaryContainer, true)
        connectionState == DeviceConnectionState.CONNECTED_PAIRED -> ConnectionStatus(s(R.string.status_connected, "Connected"), CmfTertiaryContainer, false)
        connectionState.isConnecting() -> ConnectionStatus(s(R.string.status_connecting, "Connecting…"), CmfPrimaryContainer, true)
        isReconnecting -> ConnectionStatus(s(R.string.status_reconnecting, "Reconnecting…"), CmfPrimaryContainer, true)
        connectionState == DeviceConnectionState.ERROR -> ConnectionStatus(s(R.string.status_couldnt_connect, "Couldn't connect"), CmfError, false)
        else -> ConnectionStatus(s(R.string.status_disconnected, "Disconnected"), CmfOnSurfaceVariant, false)
    }
}

fun formatLastSynced(
    at: Instant?,
    context: android.content.Context? = null,
    now: Instant = Instant.now()
): String {
    if (at == null) return context?.getString(R.string.sync_not_yet) ?: "Not synced yet"
    val d = Duration.between(at, now)
    return when {
        d.toMinutes() < 1 -> context?.getString(R.string.sync_just_now) ?: "Just now"
        d.toMinutes() < 60 -> {
            val m = d.toMinutes().toInt()
            context?.getString(R.string.sync_mins_ago, m) ?: "${m}m ago"
        }
        d.toHours() < 24 -> {
            val h = d.toHours().toInt()
            context?.getString(R.string.sync_hours_ago, h) ?: "${h}h ago"
        }
        else -> {
            val days = d.toDays().toInt()
            context?.getString(R.string.sync_days_ago, days) ?: "${days}d ago"
        }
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
    onOpenAiCoachSettings: () -> Unit = {},
    onOpenHealthConnect: () -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showUnpairDialog by remember { mutableStateOf(false) }
    var showWatchFaces by remember { mutableStateOf(false) }
    var showLanguagePicker by remember { mutableStateOf(false) }
    var showThemePicker by remember { mutableStateOf(false) }
    var showTimeFormatPicker by remember { mutableStateOf(false) }
    var findingWatch by remember { mutableStateOf(false) }
    val currentLanguage = remember(context) { AppLocaleManager.currentLanguage(context) }
    val currentThemeMode by AppThemeManager.mode.collectAsState()
    val watchSettings by WatchSettingsStore.getInstance(context).settings.collectAsState()

    val status = summary.connectionStatus(context)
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
                            label = stringResource(R.string.device_battery),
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
                            label = stringResource(R.string.device_sync),
                            value = formatLastSynced(summary.lastSyncedAt, context),
                            accent = if (ready) CmfTertiaryContainer else CmfOnSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        Box(Modifier.width(1.dp).height(26.dp).background(CmfOutlineVariant.copy(alpha = 0.45f)))
                        CompactStat(
                            icon = Icons.Outlined.Info,
                            label = stringResource(R.string.device_firmware),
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
                    !summary.bluetoothEnabled -> ActionButton(stringResource(R.string.device_turn_on_bt), Icons.Outlined.BluetoothDisabled, primary = true, onClick = onEnableBluetooth)
                    !ready && !summary.connectionState.isConnecting() && !summary.isReconnecting ->
                        ActionButton(stringResource(R.string.device_reconnect), Icons.Outlined.Refresh, primary = true, onClick = onReconnect)
                    else -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ActionButton(
                            text = if (summary.connectionState == DeviceConnectionState.SYNCING) stringResource(R.string.device_syncing) else stringResource(R.string.device_sync_now),
                            icon = Icons.Outlined.Sync,
                            primary = true,
                            enabled = summary.connectionState == DeviceConnectionState.CONNECTED_PAIRED,
                            onClick = onSyncNow
                        )
                        ActionButton(
                            text = if (findingWatch) stringResource(R.string.device_ringing) else stringResource(R.string.device_find_watch),
                            icon = Icons.Outlined.Sensors,
                            enabled = ready && !findingWatch,
                            onClick = {
                                findingWatch = true
                                onFindWatch { sent ->
                                    findingWatch = false
                                    Toast.makeText(
                                        context,
                                        context.getString(if (sent) R.string.device_find_sent else R.string.device_find_failed),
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
                    title = stringResource(R.string.device_watch_settings),
                    subtitle = stringResource(R.string.device_watch_settings_sub),
                    onClick = onOpenWatchSettings
                )
            }

            item {
                SettingRow(
                    icon = Icons.Outlined.Palette,
                    title = stringResource(R.string.device_watch_faces),
                    subtitle = stringResource(R.string.device_watch_faces_sub),
                    onClick = onOpenWatchFaces
                )
            }

            item {
                val langLabel = when (currentLanguage) {
                    AppLanguage.SYSTEM -> stringResource(R.string.lang_system)
                    AppLanguage.ENGLISH -> stringResource(R.string.lang_english)
                    AppLanguage.FRENCH -> stringResource(R.string.lang_french)
                }
                SettingRow(
                    icon = Icons.Outlined.Language,
                    title = stringResource(R.string.lang_title),
                    subtitle = langLabel,
                    onClick = { showLanguagePicker = true }
                )
            }

            item {
                val themeLabel = when (currentThemeMode) {
                    AppThemeMode.SYSTEM -> stringResource(R.string.theme_system)
                    AppThemeMode.LIGHT -> stringResource(R.string.theme_light)
                    AppThemeMode.DARK -> stringResource(R.string.theme_dark)
                }
                SettingRow(
                    icon = Icons.Outlined.DarkMode,
                    title = stringResource(R.string.theme_title),
                    subtitle = themeLabel,
                    onClick = { showThemePicker = true }
                )
            }

            item {
                val timeFmtLabel = when (watchSettings.timeFormatMode) {
                    TimeFormatMode.SYSTEM -> stringResource(R.string.time_format_system)
                    TimeFormatMode.HOUR_24 -> stringResource(R.string.time_format_24)
                    TimeFormatMode.HOUR_12 -> stringResource(R.string.time_format_12)
                }
                SettingRow(
                    icon = Icons.Outlined.Schedule,
                    title = stringResource(R.string.time_format_title),
                    subtitle = timeFmtLabel,
                    onClick = { showTimeFormatPicker = true }
                )
            }

            item {
                val aiStore = remember { com.cmfwatch.companion.coach.AiCoachStore.getInstance(context) }
                val aiConfig by aiStore.config.collectAsState()
                SettingRow(
                    icon = Icons.Outlined.AutoAwesome,
                    title = stringResource(R.string.coach_settings_title),
                    subtitle = com.cmfwatch.companion.ui.settings.providerName(context, aiConfig.provider),
                    onClick = onOpenAiCoachSettings
                )
            }

            item {
                val hcManager = remember { com.cmfwatch.companion.health.HealthConnectSyncManager.getInstance(context) }
                val hcState by hcManager.state.collectAsState()
                LaunchedEffect(Unit) { hcManager.refreshStatus() }
                val hcSub = when {
                    hcState.availability != com.cmfwatch.companion.health.HealthConnectAvailability.AVAILABLE ->
                        stringResource(R.string.hc_row_unavailable)
                    hcState.allPermissionsGranted ->
                        stringResource(R.string.hc_row_connected, hcState.lastRecordCount)
                    else -> stringResource(R.string.hc_row_setup)
                }
                SettingRow(
                    icon = Icons.Outlined.HealthAndSafety,
                    title = stringResource(R.string.hc_title),
                    subtitle = hcSub,
                    onClick = onOpenHealthConnect
                )
            }

            item {
                SettingRow(
                    icon = Icons.Outlined.BugReport,
                    title = stringResource(R.string.diag_title),
                    subtitle = stringResource(R.string.diag_row_sub),
                    onClick = onOpenDiagnostics
                )
            }

            item {
                SettingRow(
                    icon = Icons.Outlined.SystemUpdate,
                    title = stringResource(R.string.device_check_updates),
                    subtitle = if (currentVersionLabel.isNotBlank()) stringResource(R.string.device_updates_installed_sub, currentVersionLabel) else stringResource(R.string.device_updates_sub),
                    onClick = onCheckUpdates
                )
            }

            // Connection management
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().cmfCard()
                ) {
                    if (ready || summary.connectionState.isConnecting() || summary.isReconnecting) {
                        PlainRow(stringResource(R.string.device_disconnect), stringResource(R.string.device_disconnect_sub), CmfOnSurface, onDisconnectDevice)
                        Box(Modifier.fillMaxWidth().height(1.dp).background(CmfOutlineVariant.copy(alpha = 0.4f)))
                    }
                    PlainRow(stringResource(R.string.device_unpair), stringResource(R.string.device_unpair_sub), CmfError) { showUnpairDialog = true }
                }
            }
        }
    }

    if (showLanguagePicker) {
        CmfOptionPickerPopup(
            title = stringResource(R.string.lang_title),
            subtitle = stringResource(R.string.lang_picker_subtitle),
            icon = Icons.Outlined.Language,
            iconTint = CmfPrimary,
            options = AppLanguage.entries,
            selected = currentLanguage,
            label = { lang ->
                when (lang) {
                    AppLanguage.SYSTEM -> context.getString(R.string.lang_system)
                    AppLanguage.ENGLISH -> context.getString(R.string.lang_english)
                    AppLanguage.FRENCH -> context.getString(R.string.lang_french)
                }
            },
            onConfirm = { selectedLang ->
                showLanguagePicker = false
                AppLocaleManager.setLanguage(context, selectedLang)
                CmfWidgetsUpdater.scheduleRefresh(context, delayMs = 0L)
                (context as? Activity)?.recreate()
            },
            onDismiss = { showLanguagePicker = false }
        )
    }

    if (showThemePicker) {
        CmfOptionPickerPopup(
            title = stringResource(R.string.theme_title),
            subtitle = stringResource(R.string.theme_picker_subtitle),
            icon = Icons.Outlined.DarkMode,
            iconTint = CmfPrimary,
            options = AppThemeMode.entries,
            selected = currentThemeMode,
            label = { mode ->
                when (mode) {
                    AppThemeMode.SYSTEM -> context.getString(R.string.theme_system)
                    AppThemeMode.LIGHT -> context.getString(R.string.theme_light)
                    AppThemeMode.DARK -> context.getString(R.string.theme_dark)
                }
            },
            onConfirm = { selectedMode ->
                showThemePicker = false
                AppThemeManager.setMode(context, selectedMode)
            },
            onDismiss = { showThemePicker = false }
        )
    }

    if (showTimeFormatPicker) {
        CmfOptionPickerPopup(
            title = stringResource(R.string.time_format_title),
            subtitle = stringResource(R.string.time_format_picker_subtitle),
            icon = Icons.Outlined.Schedule,
            iconTint = CmfPrimary,
            options = TimeFormatMode.entries,
            selected = watchSettings.timeFormatMode,
            label = { mode ->
                when (mode) {
                    TimeFormatMode.SYSTEM -> context.getString(R.string.time_format_system)
                    TimeFormatMode.HOUR_24 -> context.getString(R.string.time_format_24)
                    TimeFormatMode.HOUR_12 -> context.getString(R.string.time_format_12)
                }
            },
            onConfirm = { selectedMode ->
                showTimeFormatPicker = false
                WatchFeatureController.getInstance(context).setTimeFormatMode(selectedMode) { ok ->
                    if (!ok && ready) {
                        Toast.makeText(context, R.string.time_format_watch_unreachable, Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onDismiss = { showTimeFormatPicker = false }
        )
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
            title = stringResource(R.string.device_unpair_title, name),
            body = stringResource(R.string.device_unpair_body),
            warningNote = stringResource(R.string.device_unpair_warning),
            icon = Icons.Outlined.LinkOff,
            confirmText = stringResource(R.string.device_unpair_confirm),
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
