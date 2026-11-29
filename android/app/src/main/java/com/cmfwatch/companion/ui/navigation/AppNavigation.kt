package com.cmfwatch.companion.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BluetoothDisabled
import androidx.compose.material.icons.outlined.DirectionsRun
import androidx.compose.material.icons.outlined.DonutLarge
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cmfwatch.companion.domain.models.DashboardSummary
import com.cmfwatch.companion.domain.models.DeviceConnectionState
import com.cmfwatch.companion.domain.models.isConnecting
import com.cmfwatch.companion.domain.models.isReady
import com.cmfwatch.companion.ui.activity.ActiveWorkoutScreen
import com.cmfwatch.companion.ui.activity.ActivityScreen
import com.cmfwatch.companion.ui.device.DeviceScreen
import com.cmfwatch.companion.ui.health.HealthScreen
import com.cmfwatch.companion.ui.home.HomeScreen
import com.cmfwatch.companion.ui.pairing.PairingUiState
import com.cmfwatch.companion.ui.pairing.WatchPairingScreen
import com.cmfwatch.companion.ui.settings.SettingsPage
import com.cmfwatch.companion.ui.settings.WatchSettingsScreen
import com.cmfwatch.companion.ui.sleep.SleepDetailScreen
import com.cmfwatch.companion.ui.theme.CmfBackground
import com.cmfwatch.companion.ui.theme.CmfError
import com.cmfwatch.companion.ui.theme.CmfOnSurface
import com.cmfwatch.companion.ui.theme.CmfOnSurfaceVariant
import com.cmfwatch.companion.ui.theme.CmfPrimary
import com.cmfwatch.companion.ui.theme.CmfPrimaryContainer
import com.cmfwatch.companion.ui.theme.CmfSurfaceLowest
import com.cmfwatch.companion.ui.theme.InterFontFamily
import com.cmfwatch.companion.ui.vitals.Vital
import com.cmfwatch.companion.ui.vitals.VitalDetailScreen
import java.time.Instant

enum class NavDestination(val label: String, val icon: ImageVector) {
    TODAY("Today", Icons.Outlined.DonutLarge),
    VITALS("Vitals", Icons.Outlined.MonitorHeart),
    WORKOUTS("Workouts", Icons.Outlined.DirectionsRun),
    DEVICE("Device", Icons.Outlined.Watch)
}

/** All user actions the shell can trigger; implemented by MainActivity / HomeViewModel. */
data class AppActions(
    val onGrantPermissions: () -> Unit,
    val onEnableBluetooth: () -> Unit,
    val onScanQr: () -> Unit,
    val onStartScan: () -> Unit,
    val onStopScan: () -> Unit,
    val onConnectDevice: (String) -> Unit,
    val onCancelConnection: () -> Unit,
    val onReconnect: () -> Unit,
    val onDisconnect: () -> Unit,
    val onUnpair: () -> Unit,
    val onSyncNow: () -> Unit,
    val onFindWatch: ((Boolean) -> Unit) -> Unit,
    val onSetStandHours: (Int) -> Unit,
    val onFlashWatchface: (ByteArray, (Float) -> Unit, (Boolean) -> Unit) -> Unit
)

@Composable
fun AppNavigationShell(
    summary: DashboardSummary,
    hasPermissions: Boolean,
    actions: AppActions,
    modifier: Modifier = Modifier
) {
    var currentDestination by rememberSaveable { mutableStateOf(NavDestination.TODAY) }
    var vitalDetail by rememberSaveable { mutableStateOf<Vital?>(null) }
    var isViewingSleepDetail by rememberSaveable { mutableStateOf(false) }
    var settingsPage by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    var isWorkoutMinimized by rememberSaveable { mutableStateOf(false) }
    var showWorkoutFullScreen by rememberSaveable { mutableStateOf(false) }
    // The pairing flow stays up after pairing succeeds until the user taps Continue.
    var pairingFlowOpen by rememberSaveable { mutableStateOf(!summary.isPairedWithWatch) }
    var pairingDismissed by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(summary.isPairedWithWatch) {
        if (!summary.isPairedWithWatch) {
            pairingFlowOpen = true
            pairingDismissed = false
        }
    }
    LaunchedEffect(summary.isWorkoutActive) {
        if (summary.isWorkoutActive) {
            if (!isWorkoutMinimized) showWorkoutFullScreen = true
        } else {
            showWorkoutFullScreen = false
            isWorkoutMinimized = false
        }
    }

    BackHandler(enabled = settingsPage != null || vitalDetail != null || isViewingSleepDetail || showWorkoutFullScreen || currentDestination != NavDestination.TODAY) {
        when {
            settingsPage != null -> settingsPage = if (settingsPage == SettingsPage.MAIN) null else SettingsPage.MAIN
            showWorkoutFullScreen -> {
                showWorkoutFullScreen = false
                isWorkoutMinimized = true
            }
            vitalDetail != null -> vitalDetail = null
            isViewingSleepDetail -> isViewingSleepDetail = false
            else -> currentDestination = NavDestination.TODAY
        }
    }

    if (pairingFlowOpen && !pairingDismissed) {
        WatchPairingScreen(
            state = PairingUiState(
                hasPermissions = hasPermissions,
                bluetoothEnabled = summary.bluetoothEnabled,
                connectionState = summary.connectionState,
                connectionMessage = summary.connectionMessage,
                isScanning = summary.isScanning,
                discoveredDevices = summary.discoveredDevices,
                isPaired = summary.isPairedWithWatch,
                deviceName = summary.deviceName
            ),
            onGrantPermissions = actions.onGrantPermissions,
            onEnableBluetooth = actions.onEnableBluetooth,
            onScanQr = actions.onScanQr,
            onStartScan = actions.onStartScan,
            onStopScan = actions.onStopScan,
            onConnectDevice = actions.onConnectDevice,
            onCancelConnection = actions.onCancelConnection,
            onDone = {
                pairingFlowOpen = false
                currentDestination = NavDestination.TODAY
            },
            // Browsing without a watch is allowed; the Device tab offers pairing again.
            onClose = if (summary.isPairedWithWatch) null else ({ pairingDismissed = true }),
            modifier = modifier
        )
        return
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(CmfBackground)
    ) {
        when {
            showWorkoutFullScreen && summary.isWorkoutActive -> {
                val since = Instant.now().minusSeconds(summary.liveWorkoutDurationSec.toLong() + 60)
                ActiveWorkoutScreen(
                    workoutType = summary.activeWorkoutType,
                    bpm = summary.liveWorkoutBpm,
                    durationSec = summary.liveWorkoutDurationSec,
                    workoutHr = summary.hrSamplesToday.filter { it.opcode == "0x00E0" && it.timestamp.isAfter(since) },
                    onMinimize = {
                        showWorkoutFullScreen = false
                        isWorkoutMinimized = true
                    }
                )
            }
            settingsPage != null && summary.isPairedWithWatch -> WatchSettingsScreen(
                page = settingsPage!!,
                connected = summary.connectionState.isReady(),
                onNavigate = { settingsPage = it },
                onBack = { settingsPage = null }
            )
            isViewingSleepDetail -> SleepDetailScreen(
                sessions = summary.sleepSessionsAll,
                hrSamples = summary.hrSamplesAll,
                backLabel = if (currentDestination == NavDestination.TODAY) "Today" else "Vitals",
                onBackClick = { isViewingSleepDetail = false }
            )
            vitalDetail != null -> VitalDetailScreen(
                vital = vitalDetail!!,
                summary = summary,
                backLabel = if (currentDestination == NavDestination.TODAY) "Today" else "Vitals",
                onBack = { vitalDetail = null },
                onOpenWatchSettings = {
                    vitalDetail = null
                    currentDestination = NavDestination.DEVICE
                    settingsPage = SettingsPage.MAIN
                }
            )
            else -> {
                val bannerVisible = summary.isPairedWithWatch && needsBanner(summary, hasPermissions)
                Column(Modifier.fillMaxSize()) {
                    if (summary.isPairedWithWatch) {
                        ConnectionBanner(
                            summary = summary,
                            onEnableBluetooth = actions.onEnableBluetooth,
                            onReconnect = actions.onReconnect,
                            onGrantPermissions = actions.onGrantPermissions,
                            hasPermissions = hasPermissions
                        )
                    }
                    // The banner already sits below the status bar; don't let screens pad for it again.
                    Box(Modifier.weight(1f).then(if (bannerVisible) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier)) {
                        when (currentDestination) {
                            NavDestination.TODAY -> HomeScreen(
                                summary = summary,
                                onSyncNow = actions.onSyncNow,
                                onSetStandHours = actions.onSetStandHours,
                                onActivityClick = { currentDestination = NavDestination.WORKOUTS },
                                onSleepClick = { isViewingSleepDetail = true },
                                onHeartRateClick = { vitalDetail = Vital.HEART_RATE },
                                onSpO2Click = { vitalDetail = Vital.SPO2 },
                                onStressClick = { vitalDetail = Vital.STRESS },
                                onWatchCardClick = { currentDestination = NavDestination.DEVICE }
                            )
                            NavDestination.VITALS -> HealthScreen(
                                summary = summary,
                                onHeartRateClick = { vitalDetail = Vital.HEART_RATE },
                                onSpO2Click = { vitalDetail = Vital.SPO2 },
                                onStressClick = { vitalDetail = Vital.STRESS },
                                onSleepClick = { isViewingSleepDetail = true },
                                onAvatarClick = { currentDestination = NavDestination.DEVICE }
                            )
                            NavDestination.WORKOUTS -> ActivityScreen(
                                summary = summary,
                                onAvatarClick = { currentDestination = NavDestination.DEVICE },
                                onOpenLiveWorkout = { showWorkoutFullScreen = true },
                                onSyncNow = actions.onSyncNow
                            )
                            NavDestination.DEVICE -> if (summary.isPairedWithWatch) {
                                DeviceScreen(
                                    summary = summary,
                                    onReconnect = actions.onReconnect,
                                    onEnableBluetooth = actions.onEnableBluetooth,
                                    onDisconnectDevice = actions.onDisconnect,
                                    onUnpairWatch = actions.onUnpair,
                                    onSyncNow = actions.onSyncNow,
                                    onFindWatch = actions.onFindWatch,
                                    onFlashWatchface = actions.onFlashWatchface,
                                    onOpenWatchSettings = { settingsPage = SettingsPage.MAIN }
                                )
                            } else {
                                NoWatchPlaceholder(onPair = {
                                    pairingDismissed = false
                                    pairingFlowOpen = true
                                })
                            }
                        }
                    }
                }
            }
        }

        if (!showWorkoutFullScreen && vitalDetail == null && !isViewingSleepDetail) {
            CmfBottomNav(
                currentDestination = currentDestination,
                onDestinationSelected = {
                    // A tab always shows that tab's main screen, whatever was open on top.
                    settingsPage = null
                    vitalDetail = null
                    isViewingSleepDetail = false
                    currentDestination = it
                },
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }
}

private fun needsBanner(summary: DashboardSummary, hasPermissions: Boolean): Boolean =
    !hasPermissions || !summary.bluetoothEnabled || !summary.connectionState.isReady()

/**
 * One-line status for a paired watch that isn't connected right now, with the single action
 * that fixes it. Hidden while everything is fine.
 */
@Composable
private fun ConnectionBanner(
    summary: DashboardSummary,
    hasPermissions: Boolean,
    onEnableBluetooth: () -> Unit,
    onReconnect: () -> Unit,
    onGrantPermissions: () -> Unit
) {
    data class Banner(val icon: ImageVector?, val text: String, val action: String?, val onAction: () -> Unit, val color: Color, val busy: Boolean = false)

    val banner: Banner? = when {
        !hasPermissions -> Banner(Icons.Outlined.ErrorOutline, "Nearby devices permission is needed to reach your watch.", "Allow", onGrantPermissions, CmfError)
        !summary.bluetoothEnabled -> Banner(Icons.Outlined.BluetoothDisabled, "Bluetooth is off. Your watch can't sync.", "Turn on", onEnableBluetooth, CmfOnSurfaceVariant)
        summary.connectionState.isReady() -> null
        summary.connectionState.isConnecting() -> Banner(null, "Connecting to your watch…", null, {}, CmfPrimaryContainer, busy = true)
        summary.isReconnecting -> Banner(null, summary.connectionMessage ?: "Reconnecting to your watch…", null, {}, CmfPrimaryContainer, busy = true)
        summary.connectionState == DeviceConnectionState.ERROR ->
            Banner(Icons.Outlined.ErrorOutline, summary.connectionMessage ?: "Couldn't connect to your watch.", "Retry", onReconnect, CmfError)
        else -> Banner(Icons.Outlined.Watch, "Watch disconnected.", "Reconnect", onReconnect, CmfOnSurfaceVariant)
    }

    AnimatedVisibility(visible = banner != null) {
        val b = banner ?: return@AnimatedVisibility
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 8.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(CmfSurfaceLowest)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (b.busy) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = b.color)
            } else if (b.icon != null) {
                Icon(b.icon, null, tint = b.color, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(10.dp))
            Text(b.text, fontFamily = InterFontFamily, fontSize = 13.sp, color = CmfOnSurface, modifier = Modifier.weight(1f))
            if (b.action != null) {
                Text(
                    b.action,
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = CmfPrimary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = b.onAction)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun NoWatchPlaceholder(onPair: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Outlined.Watch, null, tint = CmfPrimaryContainer, modifier = Modifier.size(48.dp))
        Spacer(Modifier.height(12.dp))
        Text("No watch paired", fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = CmfOnSurface)
        Spacer(Modifier.height(6.dp))
        Text("Pair your CMF Watch to start syncing.", fontFamily = InterFontFamily, fontSize = 14.sp, color = CmfOnSurfaceVariant)
        Spacer(Modifier.height(20.dp))
        Text(
            "Pair watch",
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            color = Color.White,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(CmfPrimaryContainer)
                .clickable(onClick = onPair)
                .padding(horizontal = 28.dp, vertical = 14.dp)
        )
    }
}

@Composable
fun CmfBottomNav(
    currentDestination: NavDestination,
    onDestinationSelected: (NavDestination) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = 448.dp)
                .fillMaxWidth()
                .height(64.dp)
                .shadow(
                    elevation = 18.dp,
                    shape = RoundedCornerShape(50),
                    ambientColor = Color(0x14111315),
                    spotColor = Color(0x14111315)
                )
                .clip(RoundedCornerShape(50))
                .background(CmfSurfaceLowest.copy(alpha = 0.92f))
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            NavDestination.entries.forEach { destination ->
                val selected = destination == currentDestination
                val tint = if (selected) CmfPrimaryContainer else CmfOnSurfaceVariant
                val interaction = remember { MutableInteractionSource() }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(
                            interactionSource = interaction,
                            indication = null
                        ) { onDestinationSelected(destination) }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = destination.icon,
                        contentDescription = destination.label,
                        tint = tint,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = destination.label,
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        letterSpacing = 0.66.sp,
                        color = tint,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
        }
    }
}
