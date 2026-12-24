package com.cmfwatch.companion.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BluetoothDisabled
import androidx.compose.material.icons.outlined.DirectionsRun
import androidx.compose.material.icons.outlined.DonutLarge
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cmfwatch.companion.R
import com.cmfwatch.companion.backup.GoogleDriveBackupManager
import com.cmfwatch.companion.domain.models.DashboardSummary
import com.cmfwatch.companion.features.GitHubStarPromptStore
import com.cmfwatch.companion.features.HeartSosManager
import com.cmfwatch.companion.domain.models.DeviceConnectionState
import com.cmfwatch.companion.domain.models.isConnecting
import com.cmfwatch.companion.domain.models.isReady
import com.cmfwatch.companion.storage.SavedWorkout
import com.cmfwatch.companion.ui.activity.ActiveWorkoutScreen
import com.cmfwatch.companion.ui.activity.ActivityScreen
import com.cmfwatch.companion.ui.activity.WorkoutDetailScreen
import com.cmfwatch.companion.ui.activity.WorkoutMetricDetailScreen
import com.cmfwatch.companion.ui.activity.WorkoutMetricPage
import com.cmfwatch.companion.ui.components.AccountBackupPopup
import com.cmfwatch.companion.ui.components.AppUpdatePopup
import com.cmfwatch.companion.ui.components.CmfDialogActions
import com.cmfwatch.companion.ui.components.CmfPopupDialog
import com.cmfwatch.companion.ui.components.GitHubStarPopup
import com.cmfwatch.companion.ui.device.BleDiagnosticsScreen
import com.cmfwatch.companion.ui.device.DeviceScreen
import com.cmfwatch.companion.ui.device.HealthConnectSettingsScreen
import com.cmfwatch.companion.ui.device.WatchFaceGalleryScreen
import com.cmfwatch.companion.ui.device.WatchHelpScreen
import com.cmfwatch.companion.ui.health.HealthScreen
import com.cmfwatch.companion.ui.home.HomeScreen
import com.cmfwatch.companion.ui.pairing.PairingUiState
import com.cmfwatch.companion.domain.models.CmfSport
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
import com.cmfwatch.companion.update.AppUpdateManager
import com.cmfwatch.companion.update.AppUpdateState
import com.cmfwatch.companion.widgets.CmfWidgetTargets
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant

enum class NavDestination(val labelRes: Int, val icon: ImageVector) {
    TODAY(R.string.nav_today, Icons.Outlined.DonutLarge),
    VITALS(R.string.nav_vitals, Icons.Outlined.MonitorHeart),
    WORKOUTS(R.string.nav_workouts, Icons.Outlined.DirectionsRun),
    COACH(R.string.nav_coach, Icons.Outlined.AutoAwesome),
    DEVICE(R.string.nav_device, Icons.Outlined.Watch);

    @Composable
    fun localizedLabel(): String = stringResource(labelRes)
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
    val onFlashWatchface: (ByteArray, (Float) -> Unit, (Boolean) -> Unit) -> Unit,
    val onStartWorkout: (CmfSport, (Boolean) -> Unit) -> Unit = { _, cb -> cb(false) },
    val onPauseWorkout: () -> Unit = {},
    val onResumeWorkout: () -> Unit = {},
    val onStopWorkout: () -> Unit = {},
    val onRefreshAfterRestore: () -> Unit = {}
)

@Composable
fun AppNavigationShell(
    summary: DashboardSummary,
    hasPermissions: Boolean,
    actions: AppActions,
    widgetLaunchTarget: String? = null,
    onConsumeWidgetLaunchTarget: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var currentDestination by rememberSaveable { mutableStateOf(NavDestination.TODAY) }
    var vitalDetail by rememberSaveable { mutableStateOf<Vital?>(null) }
    var isViewingSleepDetail by rememberSaveable { mutableStateOf(false) }
    var isViewingAiCoachSettings by rememberSaveable { mutableStateOf(false) }
    var isViewingHealthConnect by rememberSaveable { mutableStateOf(false) }
    var isViewingDiagnostics by rememberSaveable { mutableStateOf(false) }
    var isViewingHelpGuide by rememberSaveable { mutableStateOf(false) }
    var workoutMetricPage by rememberSaveable { mutableStateOf<WorkoutMetricPage?>(null) }
    var selectedWorkoutStartMs by rememberSaveable { mutableStateOf<Long?>(null) }
    var settingsPage by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    var watchFacesOpen by rememberSaveable { mutableStateOf(false) }
    var isWorkoutMinimized by rememberSaveable { mutableStateOf(false) }
    var showWorkoutFullScreen by rememberSaveable { mutableStateOf(false) }
    // The pairing flow stays up after pairing succeeds until the user taps Continue.
    var pairingFlowOpen by rememberSaveable { mutableStateOf(!summary.isPairedWithWatch) }
    var pairingDismissed by rememberSaveable { mutableStateOf(false) }
    var showAccountPopup by rememberSaveable { mutableStateOf(false) }
    var showGitHubStarPopup by rememberSaveable { mutableStateOf(false) }
    var checkedStarPromptThisSession by rememberSaveable { mutableStateOf(false) }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val updater = remember { AppUpdateManager.getInstance(context) }
    val updateState by updater.state.collectAsState()
    val driveManager = remember { GoogleDriveBackupManager.getInstance(context) }
    val account by driveManager.account.collectAsState()

    LaunchedEffect(Unit) {
        delay(1_800)
        updater.checkOnStartupIfNeeded()
    }

    LaunchedEffect(pairingFlowOpen, showAccountPopup, updateState) {
        if (!checkedStarPromptThisSession &&
            !pairingFlowOpen &&
            !showAccountPopup &&
            (updateState is AppUpdateState.Idle || updateState is AppUpdateState.UpToDate)
        ) {
            delay(2_400)
            if (!checkedStarPromptThisSession && GitHubStarPromptStore.shouldShow(context)) {
                showGitHubStarPopup = true
            }
            checkedStarPromptThisSession = true
        }
    }

    LaunchedEffect(widgetLaunchTarget) {
        val target = widgetLaunchTarget ?: return@LaunchedEffect
        settingsPage = null
        watchFacesOpen = false
        selectedWorkoutStartMs = null
        workoutMetricPage = null
        isViewingAiCoachSettings = false
        isViewingHealthConnect = false
        isViewingDiagnostics = false
        when (target) {
            CmfWidgetTargets.TODAY -> {
                currentDestination = NavDestination.TODAY
                vitalDetail = null
                isViewingSleepDetail = false
            }
            CmfWidgetTargets.DEVICE -> {
                currentDestination = NavDestination.DEVICE
                vitalDetail = null
                isViewingSleepDetail = false
            }
            CmfWidgetTargets.WORKOUTS -> {
                currentDestination = NavDestination.WORKOUTS
                vitalDetail = null
                isViewingSleepDetail = false
            }
            CmfWidgetTargets.SLEEP -> {
                currentDestination = NavDestination.VITALS
                vitalDetail = null
                isViewingSleepDetail = true
            }
            CmfWidgetTargets.HEART_RATE -> {
                currentDestination = NavDestination.VITALS
                isViewingSleepDetail = false
                vitalDetail = Vital.HEART_RATE
            }
            CmfWidgetTargets.SPO2 -> {
                currentDestination = NavDestination.VITALS
                isViewingSleepDetail = false
                vitalDetail = Vital.SPO2
            }
        }
        onConsumeWidgetLaunchTarget()
    }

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

    BackHandler(enabled = watchFacesOpen || settingsPage != null || vitalDetail != null || isViewingSleepDetail || isViewingAiCoachSettings || isViewingHealthConnect || isViewingDiagnostics || isViewingHelpGuide || selectedWorkoutStartMs != null || workoutMetricPage != null || showWorkoutFullScreen || currentDestination != NavDestination.TODAY) {
        when {
            settingsPage != null -> settingsPage = if (settingsPage == SettingsPage.APP_NOTIFICATIONS) {
                SettingsPage.NOTIFICATIONS
            } else if (settingsPage == SettingsPage.MAIN) {
                null
            } else {
                SettingsPage.MAIN
            }
            watchFacesOpen -> watchFacesOpen = false
            showWorkoutFullScreen -> {
                showWorkoutFullScreen = false
                isWorkoutMinimized = true
            }
            selectedWorkoutStartMs != null -> selectedWorkoutStartMs = null
            workoutMetricPage != null -> workoutMetricPage = null
            vitalDetail != null -> vitalDetail = null
            isViewingSleepDetail -> isViewingSleepDetail = false
            isViewingAiCoachSettings -> isViewingAiCoachSettings = false
            isViewingHealthConnect -> isViewingHealthConnect = false
            isViewingDiagnostics -> isViewingDiagnostics = false
            isViewingHelpGuide -> isViewingHelpGuide = false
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
        val selectedWorkout = selectedWorkoutStartMs?.let { ts ->
            summary.workoutsAll.find { it.startTime.toEpochMilli() == ts }
        }
        // Which screen is showing, as one key, so moving between screens can animate.
        val screen = when {
            showWorkoutFullScreen && summary.isWorkoutActive -> "workout"
            settingsPage != null && summary.isPairedWithWatch -> "settings:${settingsPage!!.name}"
            watchFacesOpen && summary.isPairedWithWatch -> "faces"
            selectedWorkout != null -> "workoutDetail:${selectedWorkout.startTime.toEpochMilli()}"
            workoutMetricPage != null -> "workoutMetric:${workoutMetricPage!!.name}"
            isViewingAiCoachSettings -> "aiCoachSettings"
            isViewingHealthConnect -> "healthConnect"
            isViewingDiagnostics -> "diagnostics"
            isViewingHelpGuide -> "helpGuide"
            isViewingSleepDetail -> "sleep"
            vitalDetail != null -> "vital:${vitalDetail!!.name}"
            else -> "tab:${currentDestination.name}"
        }
        val parentLabel = currentDestination.localizedLabel()

        AnimatedContent(
            targetState = screen,
            transitionSpec = {
                val from = screenDepth(initialState)
                val to = screenDepth(targetState)
                when {
                    targetState == "workout" -> slideInVertically(tween(320)) { it } togetherWith fadeOut(tween(200))
                    initialState == "workout" -> fadeIn(tween(200)) togetherWith slideOutVertically(tween(280)) { it }
                    to > from -> (slideInHorizontally(tween(300)) { it } + fadeIn(tween(200))) togetherWith
                        (slideOutHorizontally(tween(300)) { -it / 5 } + fadeOut(tween(250)))
                    to < from -> (slideInHorizontally(tween(300)) { -it / 5 } + fadeIn(tween(200))) togetherWith
                        (slideOutHorizontally(tween(300)) { it } + fadeOut(tween(250)))
                    else -> fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                }
            },
            label = "screen"
        ) { target ->
            when {
                target == "workout" -> {
                    val since = (summary.lastSyncedAt ?: Instant.now()).minusSeconds(summary.liveWorkoutDurationSec.toLong() + 3600)
                    ActiveWorkoutScreen(
                        workoutType = summary.activeWorkoutType,
                        bpm = summary.liveWorkoutBpm ?: summary.latestHeartRate,
                        durationSec = summary.liveWorkoutDurationSec,
                        workoutHr = summary.hrSamplesToday.filter {
                            (it.opcode == "0x00E0" || it.opcode == "0xA078") && it.timestamp.isAfter(since)
                        },
                        caloriesKcal = summary.liveWorkoutCaloriesKcal,
                        distanceMeters = summary.liveWorkoutDistanceMeters,
                        steps = summary.liveWorkoutSteps,
                        isPaused = summary.isWorkoutPaused,
                        canControlWatch = summary.connectionState.isReady() && summary.isWorkoutLinked,
                        onPauseToggle = {
                            if (summary.isWorkoutPaused) actions.onResumeWorkout() else actions.onPauseWorkout()
                        },
                        onStopWorkout = actions.onStopWorkout,
                        onMinimize = {
                            showWorkoutFullScreen = false
                            isWorkoutMinimized = true
                        }
                    )
                }
                target.startsWith("settings:") -> WatchSettingsScreen(
                    page = SettingsPage.valueOf(target.removePrefix("settings:")),
                    connected = summary.connectionState.isReady(),
                    onNavigate = { settingsPage = it },
                    onBack = { settingsPage = null }
                )
                target == "faces" -> WatchFaceGalleryScreen(
                    canInstall = summary.connectionState.isReady(),
                    onBack = { watchFacesOpen = false },
                    onFlashWatchface = actions.onFlashWatchface
                )
                target.startsWith("workoutDetail:") -> {
                    val workout = selectedWorkout
                    if (workout != null) {
                        WorkoutDetailScreen(
                            workout = workout,
                            summary = summary,
                            backLabel = parentLabel,
                            onBack = { selectedWorkoutStartMs = null }
                        )
                    } else {
                        LaunchedEffect(Unit) { selectedWorkoutStartMs = null }
                    }
                }
                target.startsWith("workoutMetric:") -> WorkoutMetricDetailScreen(
                    page = WorkoutMetricPage.valueOf(target.removePrefix("workoutMetric:")),
                    summary = summary,
                    backLabel = NavDestination.WORKOUTS.localizedLabel(),
                    onBack = { workoutMetricPage = null },
                    onWorkoutClick = { w -> selectedWorkoutStartMs = w.startTime.toEpochMilli() }
                )
                target == "aiCoachSettings" -> com.cmfwatch.companion.ui.settings.AiCoachSettingsScreen(
                    summary = summary,
                    backLabel = parentLabel,
                    onBack = { isViewingAiCoachSettings = false }
                )
                target == "healthConnect" -> HealthConnectSettingsScreen(
                    backLabel = parentLabel,
                    onBack = { isViewingHealthConnect = false }
                )
                target == "diagnostics" -> BleDiagnosticsScreen(
                    summary = summary,
                    backLabel = parentLabel,
                    onBack = { isViewingDiagnostics = false }
                )
                target == "helpGuide" -> WatchHelpScreen(
                    backLabel = parentLabel,
                    onBack = { isViewingHelpGuide = false }
                )
                target == "sleep" -> SleepDetailScreen(
                    sessions = summary.sleepSessionsAll,
                    hrSamples = summary.hrSamplesAll,
                    backLabel = parentLabel,
                    onBackClick = { isViewingSleepDetail = false }
                )
                target.startsWith("vital:") -> VitalDetailScreen(
                    vital = Vital.valueOf(target.removePrefix("vital:")),
                    summary = summary,
                    backLabel = parentLabel,
                    onBack = { vitalDetail = null },
                    onOpenWatchSettings = {
                        vitalDetail = null
                        currentDestination = NavDestination.DEVICE
                        settingsPage = SettingsPage.MAIN
                    },
                    onOpenEmergencySos = {
                        vitalDetail = null
                        currentDestination = NavDestination.DEVICE
                        settingsPage = SettingsPage.EMERGENCY_SOS
                    }
                )
                else -> TabContent(
                    destination = NavDestination.valueOf(target.removePrefix("tab:")),
                    summary = summary,
                    hasPermissions = hasPermissions,
                    accountInitials = account?.initials,
                    currentVersionLabel = updater.currentVersionLabel(),
                    actions = actions,
                    onNavigate = { currentDestination = it },
                    onOpenSleep = { isViewingSleepDetail = true },
                    onOpenWorkoutMetric = { page -> workoutMetricPage = page; currentDestination = NavDestination.WORKOUTS },
                    onOpenVital = { vitalDetail = it },
                    onOpenWorkout = { w -> selectedWorkoutStartMs = w.startTime.toEpochMilli() },
                    onOpenLiveWorkout = { showWorkoutFullScreen = true },
                    onOpenWatchSettings = { settingsPage = SettingsPage.MAIN },
                    onOpenWomensHealth = {
                        currentDestination = NavDestination.DEVICE
                        settingsPage = SettingsPage.WOMENS_HEALTH
                    },
                    onOpenWatchFaces = { watchFacesOpen = true },
                    onOpenAiCoachSettings = { isViewingAiCoachSettings = true },
                    onOpenHealthConnect = { isViewingHealthConnect = true },
                    onOpenDiagnostics = { isViewingDiagnostics = true },
                    onOpenHelpGuide = { isViewingHelpGuide = true },
                    onOpenAccount = { showAccountPopup = true },
                    onCheckUpdates = { scope.launch { updater.checkManually() } },
                    onPair = {
                        pairingDismissed = false
                        pairingFlowOpen = true
                    }
                )
            }
        }

        val density = LocalDensity.current
        val imeVisible = WindowInsets.ime.getBottom(density) > WindowInsets.navigationBars.getBottom(density)
        if (screen != "workout" && !imeVisible) {
            CmfBottomNav(
                currentDestination = currentDestination,
                onDestinationSelected = {
                    // A tab always shows that tab's main screen, whatever was open on top.
                    settingsPage = null
                    watchFacesOpen = false
                    vitalDetail = null
                    selectedWorkoutStartMs = null
                    workoutMetricPage = null
                    isViewingSleepDetail = false
                    isViewingAiCoachSettings = false
                    isViewingHealthConnect = false
                    isViewingDiagnostics = false
                    isViewingHelpGuide = false
                    currentDestination = it
                },
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }

        if (showAccountPopup) {
            AccountBackupPopup(
                currentVersionLabel = updater.currentVersionLabel(),
                onCheckUpdates = { scope.launch { updater.checkManually() } },
                onDataRestored = actions.onRefreshAfterRestore,
                onDismiss = { showAccountPopup = false }
            )
        }

        AppUpdatePopup(
            state = updateState,
            updater = updater
        )

        if (showGitHubStarPopup) {
            GitHubStarPopup(
                onStarNow = {
                    GitHubStarPromptStore.markStarred(context)
                    showGitHubStarPopup = false
                },
                onRemindLater = {
                    GitHubStarPromptStore.remindLater(context)
                    showGitHubStarPopup = false
                },
                onNever = {
                    GitHubStarPromptStore.neverAskAgain(context)
                    showGitHubStarPopup = false
                }
            )
        }

        val sosCountdown by HeartSosManager.countdown.collectAsState()
        sosCountdown?.let { c ->
            CmfPopupDialog(
                title = stringResource(if (c.isTest) R.string.sos_popup_test_title else R.string.sos_popup_title),
                subtitle = stringResource(R.string.sos_alerting_in, c.event.bpm, c.secondsRemaining),
                icon = Icons.Outlined.HealthAndSafety,
                iconTint = CmfError,
                onDismissRequest = {},
                footer = {
                    CmfDialogActions(
                        confirmText = stringResource(R.string.common_im_ok_cancel),
                        dismissText = stringResource(R.string.common_send_now),
                        onDismiss = { HeartSosManager.sendNow(context) },
                        onConfirm = { HeartSosManager.cancelCountdown(context) }
                    )
                }
            ) {}
        }
    }
}

/** 0 = a tab's main screen, 1 = a page opened from it, 2 = a page opened from that. */
private fun screenDepth(key: String): Int = when {
    key.startsWith("tab:") -> 0
    key.startsWith("workoutMetric:") -> 1
    key == "settings:MAIN" -> 1
    key.startsWith("settings:") -> 2
    key == "workout" -> 3
    else -> 1
}

@Composable
private fun TabContent(
    destination: NavDestination,
    summary: DashboardSummary,
    hasPermissions: Boolean,
    accountInitials: String?,
    currentVersionLabel: String,
    actions: AppActions,
    onNavigate: (NavDestination) -> Unit,
    onOpenSleep: () -> Unit,
    onOpenWorkoutMetric: (WorkoutMetricPage) -> Unit,
    onOpenVital: (Vital) -> Unit,
    onOpenWorkout: (SavedWorkout) -> Unit,
    onOpenLiveWorkout: () -> Unit,
    onOpenWatchSettings: () -> Unit,
    onOpenWomensHealth: () -> Unit,
    onOpenWatchFaces: () -> Unit,
    onOpenAiCoachSettings: () -> Unit,
    onOpenHealthConnect: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenHelpGuide: () -> Unit,
    onOpenAccount: () -> Unit,
    onCheckUpdates: () -> Unit,
    onPair: () -> Unit
) {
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
            when (destination) {
                NavDestination.TODAY -> HomeScreen(
                    summary = summary,
                    accountInitials = accountInitials,
                    onSyncNow = actions.onSyncNow,
                    onSetStandHours = actions.onSetStandHours,
                    onActivityClick = { onNavigate(NavDestination.WORKOUTS) },
                    onWorkoutClick = onOpenWorkout,
                    onSleepClick = onOpenSleep,
                    onHeartRateClick = { onOpenVital(Vital.HEART_RATE) },
                    onSpO2Click = { onOpenVital(Vital.SPO2) },
                    onStressClick = { onOpenVital(Vital.STRESS) },
                    onWatchCardClick = onOpenAccount
                )
                NavDestination.VITALS -> HealthScreen(
                    summary = summary,
                    accountInitials = accountInitials,
                    onHeartRateClick = { onOpenVital(Vital.HEART_RATE) },
                    onSpO2Click = { onOpenVital(Vital.SPO2) },
                    onStressClick = { onOpenVital(Vital.STRESS) },
                    onSleepClick = onOpenSleep,
                    onWomensHealthClick = onOpenWomensHealth,
                    onTrainingLoadClick = { onOpenWorkoutMetric(WorkoutMetricPage.FITNESS) },
                    onAvatarClick = onOpenAccount
                )
                NavDestination.WORKOUTS -> ActivityScreen(
                    summary = summary,
                    accountInitials = accountInitials,
                    onAvatarClick = onOpenAccount,
                    onOpenLiveWorkout = onOpenLiveWorkout,
                    onWorkoutClick = onOpenWorkout,
                    onSyncNow = actions.onSyncNow,
                    onStartWorkout = actions.onStartWorkout,
                    onPauseToggle = {
                        if (summary.isWorkoutPaused) actions.onResumeWorkout() else actions.onPauseWorkout()
                    },
                    onStopWorkout = actions.onStopWorkout,
                    onOpenSteps = { onOpenWorkoutMetric(WorkoutMetricPage.ACTIVITY) },
                    onOpenDistance = { onOpenWorkoutMetric(WorkoutMetricPage.DISTANCE) },
                    onOpenFitness = { onOpenWorkoutMetric(WorkoutMetricPage.FITNESS) },
                    onOpenVolume = { onOpenWorkoutMetric(WorkoutMetricPage.VOLUME) },
                    onOpenHistory = { onOpenWorkoutMetric(WorkoutMetricPage.HISTORY) }
                )
                NavDestination.COACH -> com.cmfwatch.companion.ui.coach.AiCoachScreen(
                    summary = summary,
                    onOpenSettings = onOpenAiCoachSettings,
                    onStartWorkout = actions.onStartWorkout,
                    onOpenLiveWorkout = onOpenLiveWorkout
                )
                NavDestination.DEVICE -> if (summary.isPairedWithWatch) {
                    DeviceScreen(
                        summary = summary,
                        accountInitials = accountInitials,
                        currentVersionLabel = currentVersionLabel,
                        onAvatarClick = onOpenAccount,
                        onCheckUpdates = onCheckUpdates,
                        onReconnect = actions.onReconnect,
                        onEnableBluetooth = actions.onEnableBluetooth,
                        onDisconnectDevice = actions.onDisconnect,
                        onUnpairWatch = actions.onUnpair,
                        onSyncNow = actions.onSyncNow,
                        onFindWatch = actions.onFindWatch,
                        onFlashWatchface = actions.onFlashWatchface,
                        onOpenWatchSettings = onOpenWatchSettings,
                        onOpenWatchFaces = onOpenWatchFaces,
                        onOpenAiCoachSettings = onOpenAiCoachSettings,
                        onOpenHealthConnect = onOpenHealthConnect,
                        onOpenDiagnostics = onOpenDiagnostics,
                        onOpenHelpGuide = onOpenHelpGuide
                    )
                } else {
                    NoWatchPlaceholder(onPair = onPair, onOpenHelpGuide = onOpenHelpGuide)
                }
            }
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
private fun NoWatchPlaceholder(onPair: () -> Unit, onOpenHelpGuide: () -> Unit) {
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
        Text(stringResource(R.string.no_watch_paired), fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = CmfOnSurface)
        Spacer(Modifier.height(6.dp))
        Text(stringResource(R.string.no_watch_paired_desc), fontFamily = InterFontFamily, fontSize = 14.sp, color = CmfOnSurfaceVariant)
        Spacer(Modifier.height(20.dp))
        Text(
            stringResource(R.string.pair_watch_btn),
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
        Spacer(Modifier.height(14.dp))
        Text(
            stringResource(R.string.pairing_help_link),
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            color = CmfPrimary,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .clickable(onClick = onOpenHelpGuide)
                .padding(horizontal = 14.dp, vertical = 8.dp)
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
                        .padding(horizontal = 6.dp, vertical = 8.dp)
                ) {
                    val navLabel = destination.localizedLabel()
                    Icon(
                        imageVector = destination.icon,
                        contentDescription = navLabel,
                        tint = tint,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = navLabel,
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
