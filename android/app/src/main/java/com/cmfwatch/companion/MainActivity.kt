package com.cmfwatch.companion

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.cmfwatch.companion.domain.models.CmfSport
import com.cmfwatch.companion.storage.AppLocaleManager
import com.cmfwatch.companion.storage.AppThemeManager
import com.cmfwatch.companion.ui.home.HomeViewModel
import com.cmfwatch.companion.ui.navigation.AppActions
import com.cmfwatch.companion.ui.navigation.AppNavigationShell
import com.cmfwatch.companion.ui.theme.CmfBackground
import com.cmfwatch.companion.ui.theme.CmfWatchTheme
import com.cmfwatch.companion.ui.theme.isCmfDarkTheme
import com.cmfwatch.companion.widgets.EXTRA_WIDGET_TARGET
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning

class MainActivity : ComponentActivity() {

    private val viewModel: HomeViewModel by viewModels()

    /** Recomputed on resume and after the permission dialog, so the UI always reflects reality. */
    private val hasPermissions = mutableStateOf(false)
    private val widgetLaunchTarget = mutableStateOf<String?>(null)
    private var pendingWorkoutStart: Pair<CmfSport, (Boolean) -> Unit>? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshPermissionState()
        if (hasPermissions.value) {
            viewModel.refreshBluetoothState()
            viewModel.onBluetoothReady()
        } else if (requiredPermissions().any { !shouldShowRequestPermissionRationale(it) && !isGranted(it) }) {
            // "Don't ask again": the only way forward is system settings.
            Toast.makeText(this, "Allow Nearby devices for this app in Settings › Apps.", Toast.LENGTH_LONG).show()
            openAppSettings()
        }
        pendingWorkoutStart?.let { (sport, callback) ->
            pendingWorkoutStart = null
            if (hasPermissions.value) {
                viewModel.startWatchWorkout(sport, callback)
            } else {
                callback(false)
            }
        }
    }

    private val enableBluetoothLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshBluetoothState()
        viewModel.onBluetoothReady()
    }

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(AppLocaleManager.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        refreshPermissionState()
        widgetLaunchTarget.value = intent?.getStringExtra(EXTRA_WIDGET_TARGET)

        val actions = AppActions(
            onGrantPermissions = ::requestPermissions,
            onEnableBluetooth = ::requestEnableBluetooth,
            onScanQr = ::scanPairingQr,
            onStartScan = {
                if (hasPermissions.value) viewModel.startScan() else requestPermissions()
            },
            onStopScan = viewModel::stopScan,
            onConnectDevice = viewModel::connectToWatch,
            onCancelConnection = viewModel::disconnect,
            onReconnect = viewModel::retryConnection,
            onDisconnect = viewModel::disconnect,
            onUnpair = viewModel::unpairWatch,
            onSyncNow = viewModel::triggerSync,
            onFindWatch = viewModel::findMyWatch,
            onSetStandHours = viewModel::setStandHours,
            onFlashWatchface = viewModel::flashWatchface,
            onStartWorkout = { sport, cb ->
                if (sport.isGpsEnabled && !hasLocationPermission()) {
                    pendingWorkoutStart = sport to cb
                    requestPermissions()
                } else {
                    viewModel.startWatchWorkout(sport, cb)
                }
            },
            onPauseWorkout = { viewModel.pauseWatchWorkout() },
            onResumeWorkout = { viewModel.resumeWatchWorkout() },
            onStopWorkout = { viewModel.stopWatchWorkout() },
            onRefreshAfterRestore = viewModel::refreshAfterRestore
        )

        AppThemeManager.currentMode(this)
        setContent {
            val themeMode by AppThemeManager.mode.collectAsState()
            val darkTheme = isCmfDarkTheme(themeMode)
            DisposableEffect(darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    }
                )
                onDispose {}
            }
            CmfWatchTheme(themeMode = themeMode) {
                Surface(modifier = Modifier.fillMaxSize(), color = CmfBackground) {
                    val summary by viewModel.uiState.collectAsState()
                    val permissionsGranted by hasPermissions
                    val widgetTarget by widgetLaunchTarget
                    AppNavigationShell(
                        summary = summary,
                        hasPermissions = permissionsGranted,
                        actions = actions,
                        widgetLaunchTarget = widgetTarget,
                        onConsumeWidgetLaunchTarget = { widgetLaunchTarget.value = null }
                    )
                }
            }
        }

        // A paired user who previously granted access shouldn't see any prompt; only ask
        // up-front when a paired watch can't be reached because permission was revoked, or
        // once to offer location access for watch GPS assistance.
        val uiPrefs = getSharedPreferences("cmf_ui_prefs", MODE_PRIVATE)
        val askedLocation = uiPrefs.getBoolean("asked_gps_location_v1", false)
        val needsLocationOnce = !askedLocation &&
            !isGranted(Manifest.permission.ACCESS_FINE_LOCATION) &&
            !isGranted(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (viewModel.uiState.value.isPairedWithWatch && (!hasPermissions.value || needsLocationOnce)) {
            if (needsLocationOnce) uiPrefs.edit().putBoolean("asked_gps_location_v1", true).apply()
            requestPermissions()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        widgetLaunchTarget.value = intent.getStringExtra(EXTRA_WIDGET_TARGET)
    }

    override fun onStart() {
        super.onStart()
        viewModel.setAppInForeground(true)
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionState()
        viewModel.refreshBluetoothState()
        if (hasPermissions.value) viewModel.onBluetoothReady()
    }

    override fun onStop() {
        viewModel.setAppInForeground(false)
        super.onStop()
    }

    // ------------------------------------------------------------------------------------

    private fun requiredPermissions(): List<String> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    } else {
        listOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    private fun isGranted(permission: String) =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun hasLocationPermission() =
        isGranted(Manifest.permission.ACCESS_FINE_LOCATION) ||
            isGranted(Manifest.permission.ACCESS_COARSE_LOCATION)

    private fun refreshPermissionState() {
        hasPermissions.value = requiredPermissions().all(::isGranted)
    }

    private fun requestPermissions() {
        val toRequest = requiredPermissions().toMutableList()
        // Notifications and Location are optional (status notification & watch GPS push); never block BLE on them.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !isGranted(Manifest.permission.POST_NOTIFICATIONS)) {
            toRequest += Manifest.permission.POST_NOTIFICATIONS
        }
        if (!isGranted(Manifest.permission.ACCESS_FINE_LOCATION)) {
            toRequest += Manifest.permission.ACCESS_FINE_LOCATION
            toRequest += Manifest.permission.ACCESS_COARSE_LOCATION
        }
        permissionLauncher.launch(toRequest.toTypedArray())
    }

    private fun requestEnableBluetooth() {
        if (!hasPermissions.value) {
            requestPermissions()
            return
        }
        try {
            enableBluetoothLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
        } catch (e: SecurityException) {
            requestPermissions()
        } catch (e: ActivityNotFoundException) {
            startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS))
        }
    }

    private fun openAppSettings() {
        startActivity(
            Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(android.net.Uri.fromParts("package", packageName, null))
        )
    }

    /**
     * Scan the pairing QR shown on the watch with Google's code scanner (no camera permission
     * needed; the camera UI is provided by Play services).
     */
    private fun scanPairingQr() {
        if (!hasPermissions.value) {
            requestPermissions()
            return
        }
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .enableAutoZoom()
            .build()
        GmsBarcodeScanning.getClient(this, options)
            .startScan()
            .addOnSuccessListener { barcode ->
                val raw = barcode.rawValue.orEmpty()
                if (!viewModel.onPairingQrScanned(raw)) {
                    Toast.makeText(
                        this,
                        "That QR code doesn't contain a watch address. Use \"Find nearby watches\" instead.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            .addOnFailureListener { e ->
                Log.w(TAG, "QR scanner unavailable: ${e.message}")
                Toast.makeText(
                    this,
                    "The QR scanner isn't available on this phone. Use \"Find nearby watches\".",
                    Toast.LENGTH_LONG
                ).show()
            }
    }

    private companion object {
        const val TAG = "MainActivity"
    }
}
