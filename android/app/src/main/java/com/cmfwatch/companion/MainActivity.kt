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
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.cmfwatch.companion.ui.home.HomeViewModel
import com.cmfwatch.companion.ui.navigation.AppActions
import com.cmfwatch.companion.ui.navigation.AppNavigationShell
import com.cmfwatch.companion.ui.theme.CmfWatchTheme
import com.cmfwatch.companion.ui.theme.LightBackground
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning

class MainActivity : ComponentActivity() {

    private val viewModel: HomeViewModel by viewModels()

    /** Recomputed on resume and after the permission dialog, so the UI always reflects reality. */
    private val hasPermissions = mutableStateOf(false)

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
    }

    private val enableBluetoothLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshBluetoothState()
        viewModel.onBluetoothReady()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        refreshPermissionState()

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
            onRefreshAfterRestore = viewModel::refreshAfterRestore
        )

        setContent {
            CmfWatchTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = LightBackground) {
                    val summary by viewModel.uiState.collectAsState()
                    val permissionsGranted by hasPermissions
                    AppNavigationShell(
                        summary = summary,
                        hasPermissions = permissionsGranted,
                        actions = actions
                    )
                }
            }
        }

        // A paired user who previously granted access shouldn't see any prompt; only ask
        // up-front when a paired watch can't be reached because permission was revoked.
        if (viewModel.uiState.value.isPairedWithWatch && !hasPermissions.value) requestPermissions()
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

    private fun refreshPermissionState() {
        hasPermissions.value = requiredPermissions().all(::isGranted)
    }

    private fun requestPermissions() {
        val toRequest = requiredPermissions().toMutableList()
        // Notifications are optional (background connection status); ask alongside, never block on it.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !isGranted(Manifest.permission.POST_NOTIFICATIONS)) {
            toRequest += Manifest.permission.POST_NOTIFICATIONS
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
                if (BuildConfig.DEBUG) Log.i(TAG, "Pairing QR payload: $raw")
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
