package com.cmfwatch.companion.ui.pairing

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.BluetoothDisabled
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.NearMe
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cmfwatch.companion.R
import com.cmfwatch.companion.domain.models.DeviceConnectionState
import com.cmfwatch.companion.domain.models.DiscoveredDevice
import com.cmfwatch.companion.domain.models.isConnecting
import com.cmfwatch.companion.domain.models.isReady
import com.cmfwatch.companion.ui.theme.CmfBackground
import com.cmfwatch.companion.ui.theme.CmfError
import com.cmfwatch.companion.ui.theme.CmfOnSurface
import com.cmfwatch.companion.ui.theme.CmfOnSurfaceVariant
import com.cmfwatch.companion.ui.theme.CmfOutlineVariant
import com.cmfwatch.companion.ui.theme.CmfPrimaryContainer
import com.cmfwatch.companion.ui.theme.CmfPrimaryFixed
import com.cmfwatch.companion.ui.theme.CmfSecondary
import com.cmfwatch.companion.ui.theme.CmfSurfaceLow
import com.cmfwatch.companion.ui.theme.CmfSurfaceLowest
import com.cmfwatch.companion.ui.theme.CmfTertiaryContainer
import com.cmfwatch.companion.ui.theme.HeadlineFontFamily
import com.cmfwatch.companion.ui.theme.InterFontFamily
import com.cmfwatch.companion.ui.theme.TextMuted as ThemeTextMuted

private val PairingBg: Color @Composable @ReadOnlyComposable get() = CmfBackground
private val CmfOrange: Color @Composable @ReadOnlyComposable get() = CmfPrimaryContainer
private val CmfOrangeContainer: Color @Composable @ReadOnlyComposable get() = CmfPrimaryFixed
private val CmfGreen: Color @Composable @ReadOnlyComposable get() = CmfTertiaryContainer
private val CmfPurple: Color @Composable @ReadOnlyComposable get() = CmfSecondary
private val CmfRed: Color @Composable @ReadOnlyComposable get() = CmfError
private val TextOnSurface: Color @Composable @ReadOnlyComposable get() = CmfOnSurface
private val TextVariant: Color @Composable @ReadOnlyComposable get() = CmfOnSurfaceVariant
private val TextMuted: Color @Composable @ReadOnlyComposable get() = ThemeTextMuted
private val CardBg: Color @Composable @ReadOnlyComposable get() = CmfSurfaceLowest
private val TroughBg: Color @Composable @ReadOnlyComposable get() = CmfSurfaceLow
private val CardBorder: Color @Composable @ReadOnlyComposable get() = CmfOutlineVariant
private val PillShape = RoundedCornerShape(50)
private val CardShape = RoundedCornerShape(24.dp)

/** Everything the pairing flow needs, decoupled from DashboardSummary for clarity. */
data class PairingUiState(
    val hasPermissions: Boolean,
    val bluetoothEnabled: Boolean,
    val connectionState: DeviceConnectionState,
    val connectionMessage: String?,
    val isScanning: Boolean,
    val discoveredDevices: List<DiscoveredDevice>,
    val isPaired: Boolean,
    val deviceName: String?
)

private enum class Step { PERMISSION, BLUETOOTH_OFF, CHOOSE_METHOD, NEARBY, CONNECTING, FAILED, SUCCESS }

/**
 * Pairing flow. Steps are derived from real state, so the screen can never claim progress
 * that isn't happening:
 *  permission → Bluetooth on → scan the watch's QR code (or pick a nearby watch) →
 *  live connection progress → success (waits for the user) or a clear error with retry.
 */
@Composable
fun WatchPairingScreen(
    state: PairingUiState,
    onGrantPermissions: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onScanQr: () -> Unit,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onConnectDevice: (String) -> Unit,
    onCancelConnection: () -> Unit,
    onDone: () -> Unit,
    onClose: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    var showNearby by rememberSaveable { mutableStateOf(false) }
    var attemptStarted by rememberSaveable { mutableStateOf(false) }
    var lastTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var showHelpGuide by rememberSaveable { mutableStateOf(false) }

    if (showHelpGuide) {
        BackHandler { showHelpGuide = false }
        com.cmfwatch.companion.ui.device.WatchHelpScreen(
            backLabel = stringResource(R.string.pairing_back_label),
            onBack = { showHelpGuide = false },
            modifier = modifier
        )
        return
    }

    val connecting = state.connectionState.isConnecting()
    // Success is shown once a pairing attempt made on this screen ends authenticated.
    val succeeded = attemptStarted && state.isPaired && state.connectionState.isReady()
    val failed = attemptStarted && !connecting && !succeeded &&
        (state.connectionState == DeviceConnectionState.ERROR || state.connectionState == DeviceConnectionState.DISCONNECTED)

    LaunchedEffect(connecting) { if (connecting) attemptStarted = true }

    val step = when {
        succeeded -> Step.SUCCESS
        !state.hasPermissions -> Step.PERMISSION
        !state.bluetoothEnabled -> Step.BLUETOOTH_OFF
        connecting -> Step.CONNECTING
        failed -> Step.FAILED
        showNearby -> Step.NEARBY
        else -> Step.CHOOSE_METHOD
    }

    val connect: (String) -> Unit = { mac ->
        lastTarget = mac
        attemptStarted = true
        onConnectDevice(mac)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(PairingBg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)
        ) {
            item {
                Header(
                    onHelp = { showHelpGuide = true },
                    onClose = onClose.takeIf { step != Step.CONNECTING && step != Step.SUCCESS }
                )
            }
            item { Hero(step) }
            item {
                AnimatedContent(
                    targetState = step,
                    transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(150)) },
                    label = "pairingStep"
                ) { s ->
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        when (s) {
                            Step.PERMISSION -> PermissionStep(onGrantPermissions)
                            Step.BLUETOOTH_OFF -> BluetoothOffStep(onEnableBluetooth)
                            Step.CHOOSE_METHOD -> ChooseMethodStep(
                                onScanQr = onScanQr,
                                onNearby = {
                                    showNearby = true
                                    onStartScan()
                                }
                            )
                            Step.NEARBY -> NearbyStep(
                                isScanning = state.isScanning,
                                devices = state.discoveredDevices,
                                onRescan = onStartScan,
                                onPick = connect,
                                onBack = {
                                    onStopScan()
                                    showNearby = false
                                }
                            )
                            Step.CONNECTING -> ConnectingStep(state.connectionState, state.connectionMessage, onCancel = {
                                onCancelConnection()
                                attemptStarted = false
                            })
                            Step.FAILED -> FailedStep(
                                message = state.connectionMessage,
                                canRetry = lastTarget != null,
                                onRetry = { lastTarget?.let(connect) },
                                onStartOver = {
                                    attemptStarted = false
                                    showNearby = false
                                }
                            )
                            Step.SUCCESS -> SuccessStep(state.deviceName, onDone)
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(18.dp)) }
            item {
                Text(
                    text = stringResource(R.string.pairing_help_link),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    color = CmfOrange,
                    modifier = Modifier
                        .clip(PillShape)
                        .clickable { showHelpGuide = true }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

// ----------------------------------------------------------------------------------------
// Header & hero
// ----------------------------------------------------------------------------------------

@Composable
private fun Header(onHelp: () -> Unit, onClose: (() -> Unit)?) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Set up your watch",
            fontFamily = HeadlineFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 20.sp,
            color = TextOnSurface,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onHelp) {
            Icon(Icons.Outlined.HelpOutline, contentDescription = stringResource(R.string.help_title), tint = TextOnSurface)
        }
        if (onClose != null) {
            IconButton(onClick = onClose) {
                Icon(Icons.Default.Close, contentDescription = "Not now", tint = TextOnSurface)
            }
        }
    }
}

@Composable
private fun Hero(step: Step) {
    val active = step == Step.CONNECTING || step == Step.NEARBY
    val ringColor = when (step) {
        Step.SUCCESS -> CmfGreen
        Step.FAILED -> CmfRed
        Step.CONNECTING -> CmfOrange
        else -> CmfPurple
    }
    val transition = rememberInfiniteTransition(label = "hero")
    val pulse by transition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse"
    )
    Box(
        modifier = Modifier.fillMaxWidth().height(240.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(220.dp)
                .scale(if (active) pulse else 1f)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(
                            (if (step == Step.CHOOSE_METHOD || step == Step.PERMISSION) CmfOrangeContainer else ringColor)
                                .copy(alpha = if (active) 0.35f else 0.25f),
                            Color.Transparent
                        )
                    )
                )
        )
        Image(
            painter = painterResource(id = R.drawable.cmf_watch_pro2),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(180.dp)
        )
        if (step == Step.SUCCESS) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(CmfGreen),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Check, contentDescription = null, tint = Color.White)
            }
        }
    }
}

// ----------------------------------------------------------------------------------------
// Steps
// ----------------------------------------------------------------------------------------

@Composable
private fun Title(title: String, body: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = title,
            fontFamily = HeadlineFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 24.sp,
            color = TextOnSurface,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = body,
            fontFamily = InterFontFamily,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            color = TextVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun PermissionStep(onGrant: () -> Unit) {
    Title(
        "Allow Nearby devices",
        "The app talks to your watch directly over Bluetooth. Android needs your permission to find and connect to it. Nothing leaves your phone."
    )
    PrimaryButton("Allow", Icons.Outlined.Bluetooth, onGrant)
}

@Composable
private fun BluetoothOffStep(onEnable: () -> Unit) {
    Title("Bluetooth is off", "Turn on Bluetooth so your phone can reach your watch.")
    PrimaryButton("Turn on Bluetooth", Icons.Outlined.BluetoothDisabled, onEnable)
}

@Composable
private fun ChooseMethodStep(onScanQr: () -> Unit, onNearby: () -> Unit) {
    Title(
        "Pair your CMF Watch",
        "Start pairing on your watch. It shows a QR code. Scan that code to connect to exactly that watch."
    )
    InstructionCard(
        listOf(
            "Wear the watch or keep it next to your phone.",
            "A new or reset watch shows a pairing QR code on its screen.",
            "If it's still paired with another phone, unpair or reset it there first so the code appears."
        )
    )
    PrimaryButton("Scan QR code on watch", Icons.Outlined.QrCodeScanner, onScanQr)
    SecondaryButton("Find nearby watches instead", Icons.Outlined.NearMe, onNearby)
}

@Composable
private fun InstructionCard(lines: List<String>) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(CardBg)
            .border(1.dp, CardBorder, CardShape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        lines.forEachIndexed { i, line ->
            Row(verticalAlignment = Alignment.Top) {
                Box(
                    modifier = Modifier.size(22.dp).clip(CircleShape).background(TroughBg),
                    contentAlignment = Alignment.Center
                ) {
                    Text("${i + 1}", fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = TextOnSurface)
                }
                Spacer(Modifier.width(10.dp))
                Text(line, fontFamily = InterFontFamily, fontSize = 13.sp, lineHeight = 18.sp, color = TextVariant)
            }
        }
    }
}

@Composable
private fun NearbyStep(
    isScanning: Boolean,
    devices: List<DiscoveredDevice>,
    onRescan: () -> Unit,
    onPick: (String) -> Unit,
    onBack: () -> Unit
) {
    Title(
        if (isScanning && devices.isEmpty()) "Looking for watches…" else "Nearby watches",
        "Pick your watch. If you see more than one, the strongest signal is usually the one closest to you."
    )
    if (devices.isEmpty() && !isScanning) {
        InstructionCard(
            listOf(
                "Make sure the watch is on and close to your phone.",
                "A watch connected to another phone may not appear. Disconnect it there first.",
                "Scanning the watch's QR code is the most reliable way to pair."
            )
        )
    }
    devices.forEach { device -> DeviceRow(device) { onPick(device.address) } }
    if (isScanning) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = CmfPurple)
            Spacer(Modifier.width(8.dp))
            Text("Scanning…", fontFamily = InterFontFamily, fontSize = 13.sp, color = TextMuted)
        }
    } else {
        SecondaryButton("Scan again", Icons.Outlined.Refresh, onRescan)
    }
    TextLink("Back", onBack)
}

@Composable
private fun DeviceRow(device: DiscoveredDevice, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(CardBg)
            .border(1.dp, CardBorder, CardShape)
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(40.dp).clip(CircleShape).background(CmfOrangeContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Outlined.Watch, contentDescription = null, tint = CmfOrange)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(device.name, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = TextOnSurface)
            Text(
                text = if (device.rssi == 0) "Saved on this phone" else signalLabel(device.rssi),
                fontFamily = InterFontFamily,
                fontSize = 12.sp,
                color = TextMuted
            )
        }
        Text("Connect", fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = CmfOrange)
    }
}

private fun signalLabel(rssi: Int): String = when {
    rssi >= -60 -> "Very close"
    rssi >= -75 -> "Nearby"
    else -> "Far away"
}

private val connectingStages = listOf(
    DeviceConnectionState.CONNECTING to "Reaching your watch",
    DeviceConnectionState.DISCOVERING_SERVICES to "Opening a secure channel",
    DeviceConnectionState.AUTHENTICATING to "Signing in",
)

@Composable
private fun ConnectingStep(state: DeviceConnectionState, message: String?, onCancel: () -> Unit) {
    Title("Connecting…", message ?: "Keep your watch close. This usually takes a few seconds.")
    val currentIndex = when (state) {
        DeviceConnectionState.CONNECTING -> 0
        DeviceConnectionState.CONNECTED, DeviceConnectionState.DISCOVERING_SERVICES, DeviceConnectionState.SUBSCRIBING,
        DeviceConnectionState.BONDING -> 1
        DeviceConnectionState.AUTHENTICATING -> 2
        else -> 0
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(CardBg)
            .border(1.dp, CardBorder, CardShape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        connectingStages.forEachIndexed { i, (_, label) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                when {
                    i < currentIndex -> Box(
                        modifier = Modifier.size(22.dp).clip(CircleShape).background(CmfGreen),
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(14.dp)) }
                    i == currentIndex -> CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp, color = CmfOrange)
                    else -> Box(Modifier.size(22.dp).clip(CircleShape).background(TroughBg))
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    label,
                    fontFamily = InterFontFamily,
                    fontWeight = if (i == currentIndex) FontWeight.SemiBold else FontWeight.Normal,
                    fontSize = 14.sp,
                    color = if (i <= currentIndex) TextOnSurface else TextMuted
                )
            }
        }
    }
    TextLink("Cancel", onCancel)
}

@Composable
private fun FailedStep(message: String?, canRetry: Boolean, onRetry: () -> Unit, onStartOver: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.ErrorOutline, null, tint = CmfRed)
        Spacer(Modifier.width(6.dp))
        Text("Couldn't connect", fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = TextOnSurface)
    }
    Text(
        text = message ?: "The watch didn't respond. Keep it close to your phone and try again.",
        fontFamily = InterFontFamily,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = TextVariant,
        textAlign = TextAlign.Center
    )
    if (canRetry) PrimaryButton("Try again", Icons.Outlined.Refresh, onRetry)
    SecondaryButton("Start over", Icons.Outlined.QrCodeScanner, onStartOver)
}

@Composable
private fun SuccessStep(deviceName: String?, onDone: () -> Unit) {
    Title(
        "You're all set",
        "${deviceName ?: "Your watch"} is paired. Your health data is syncing now and stays on this phone."
    )
    PrimaryButton("Continue", Icons.Default.Check, onDone)
}

// ----------------------------------------------------------------------------------------
// Buttons
// ----------------------------------------------------------------------------------------

@Composable
private fun PrimaryButton(text: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(PillShape)
            .background(CmfOrange)
            .clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, fontFamily = HeadlineFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = Color.White)
    }
}

@Composable
private fun SecondaryButton(text: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(PillShape)
            .background(CardBg)
            .border(1.dp, CardBorder, PillShape)
            .clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = TextOnSurface, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = TextOnSurface)
    }
}

@Composable
private fun TextLink(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        color = TextMuted,
        modifier = Modifier
            .clip(PillShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    )
}
