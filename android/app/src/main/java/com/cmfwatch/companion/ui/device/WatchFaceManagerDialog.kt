package com.cmfwatch.companion.ui.device

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cmfwatch.companion.ui.theme.CmfError
import com.cmfwatch.companion.ui.theme.CmfOnPrimary
import com.cmfwatch.companion.ui.theme.CmfOnSurface
import com.cmfwatch.companion.ui.theme.CmfOnSurfaceVariant
import com.cmfwatch.companion.ui.theme.CmfPrimary
import com.cmfwatch.companion.ui.theme.CmfSurfaceContainer
import com.cmfwatch.companion.ui.theme.CmfSurfaceLowest
import com.cmfwatch.companion.ui.theme.CmfTertiary
import com.cmfwatch.companion.ui.theme.HeadlineFontFamily
import com.cmfwatch.companion.ui.theme.InterFontFamily

/** Largest watch-face package we will send (the watch's face partition is a few MB). */
private const val MAX_FACE_BYTES = 8 * 1024 * 1024
private const val MIN_FACE_BYTES = 1024

private sealed class InstallState {
    object Idle : InstallState()
    data class Ready(val name: String, val bytes: ByteArray) : InstallState()
    data class Installing(val name: String, val progress: Float) : InstallState()
    data class Done(val name: String) : InstallState()
    data class Failed(val reason: String) : InstallState()
}

/**
 * Installs a custom watch-face package (`.bin`) built for this watch model, e.g. exported from
 * the open-source FMC editor. Nothing is sent until the user picks a real file.
 */
@Composable
fun WatchFaceManagerDialog(
    canInstall: Boolean,
    onDismiss: () -> Unit,
    onFlashWatchface: (ByteArray, (Float) -> Unit, (Boolean) -> Unit) -> Unit
) {
    val context = LocalContext.current
    var state by remember { mutableStateOf<InstallState>(InstallState.Idle) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        state = try {
            val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: "watch face"
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            when {
                bytes == null -> InstallState.Failed("Couldn't read that file.")
                !name.endsWith(".bin", ignoreCase = true) -> InstallState.Failed("Pick a watch-face .bin file.")
                bytes.size < MIN_FACE_BYTES -> InstallState.Failed("That file is too small to be a watch face.")
                bytes.size > MAX_FACE_BYTES -> InstallState.Failed("That file is too large (${bytes.size / 1024 / 1024} MB) for the watch.")
                else -> InstallState.Ready(name, bytes)
            }
        } catch (e: Exception) {
            InstallState.Failed("Couldn't read that file: ${e.message}")
        }
    }

    val installing = state is InstallState.Installing

    AlertDialog(
        onDismissRequest = { if (!installing) onDismiss() },
        icon = { Icon(Icons.Outlined.Palette, contentDescription = null, tint = CmfPrimary) },
        title = {
            Text("Install a watch face", fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = CmfOnSurface)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                when (val s = state) {
                    InstallState.Idle, is InstallState.Failed -> {
                        Body("Choose a custom watch face package (.bin) made for your watch model. It replaces the current custom face on the watch.")
                        Body("You can design one with the free FMC editor (fmc.freethinkel.dev) and export it as .bin.")
                        if (!canInstall) Warning("Connect your watch first.")
                        if (s is InstallState.Failed) Warning(s.reason)
                        OutlinedButton(onClick = { picker.launch("*/*") }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Outlined.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Choose .bin file")
                        }
                    }
                    is InstallState.Ready -> {
                        FileCard(s.name, "${s.bytes.size / 1024} KB")
                        if (!canInstall) Warning("Connect your watch to install.")
                        TextButton(onClick = { picker.launch("*/*") }) { Text("Choose a different file") }
                    }
                    is InstallState.Installing -> {
                        FileCard(s.name, "Installing… ${(s.progress * 100).toInt()}%")
                        LinearProgressIndicator(
                            progress = { s.progress },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                            color = CmfPrimary,
                            trackColor = CmfSurfaceContainer
                        )
                        Body("Keep the watch close and the app open until this finishes.")
                    }
                    is InstallState.Done -> {
                        Text("Installed", fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = CmfTertiary)
                        Body("${s.name} is now on your watch.")
                    }
                }
            }
        },
        confirmButton = {
            when (val s = state) {
                is InstallState.Ready -> Button(
                    enabled = canInstall,
                    onClick = {
                        state = InstallState.Installing(s.name, 0f)
                        onFlashWatchface(
                            s.bytes,
                            { p -> if (state is InstallState.Installing) state = InstallState.Installing(s.name, p) },
                            { ok ->
                                state = if (ok) InstallState.Done(s.name)
                                else InstallState.Failed(com.cmfwatch.companion.ble.CmfBleManager.getInstance(context).lastWatchfaceError ?: "The watch didn't accept the face. Check it's made for this model, keep the watch close, and try again.")
                            }
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CmfPrimary)
                ) { Text("Install", color = CmfOnPrimary, fontWeight = FontWeight.Bold) }
                is InstallState.Done -> Button(onClick = onDismiss, colors = ButtonDefaults.buttonColors(containerColor = CmfPrimary)) {
                    Text("Done", color = CmfOnPrimary, fontWeight = FontWeight.Bold)
                }
                else -> Unit
            }
        },
        dismissButton = {
            if (!installing && state !is InstallState.Done) TextButton(onClick = onDismiss) { Text("Close", color = CmfOnSurface) }
        }
    )
}

@Composable
private fun Body(text: String) {
    Text(text, fontFamily = InterFontFamily, fontSize = 13.sp, lineHeight = 18.sp, color = CmfOnSurfaceVariant)
}

@Composable
private fun Warning(text: String) {
    Text(text, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = CmfError)
}

@Composable
private fun FileCard(name: String, detail: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CmfSurfaceLowest)
            .border(1.dp, CmfSurfaceContainer, RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) {
        Text(name, fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = CmfOnSurface)
        Text(detail, fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurfaceVariant)
    }
}
