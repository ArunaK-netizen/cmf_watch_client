package com.cmfwatch.companion.ui.device

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cmfwatch.companion.ble.CmfBleManager
import com.cmfwatch.companion.ble.WatchfaceFit
import com.cmfwatch.companion.ui.components.CmfDialogActions
import com.cmfwatch.companion.ui.components.CmfPillShape
import com.cmfwatch.companion.ui.components.CmfPopupDialog
import com.cmfwatch.companion.ui.theme.CmfError
import com.cmfwatch.companion.ui.theme.CmfOnSurface
import com.cmfwatch.companion.ui.theme.CmfOnSurfaceVariant
import com.cmfwatch.companion.ui.theme.CmfOutlineVariant
import com.cmfwatch.companion.ui.theme.CmfPrimary
import com.cmfwatch.companion.ui.theme.CmfPrimaryContainer
import com.cmfwatch.companion.ui.theme.CmfSurfaceContainer
import com.cmfwatch.companion.ui.theme.CmfSurfaceLow
import com.cmfwatch.companion.ui.theme.CmfTertiary
import com.cmfwatch.companion.ui.theme.CmfTertiaryContainer
import com.cmfwatch.companion.ui.theme.HeadlineFontFamily
import com.cmfwatch.companion.ui.theme.InterFontFamily

private const val MAX_FACE_BYTES = 8 * 1024 * 1024
private const val MIN_FACE_BYTES = 1024

private sealed class InstallState {
    object Idle : InstallState()
    data class Ready(val name: String, val bytes: ByteArray, val preview: ImageBitmap?) : InstallState()
    data class Installing(val name: String, val progress: Float, val preview: ImageBitmap?) : InstallState()
    data class Done(val name: String, val preview: ImageBitmap?) : InstallState()
    data class Failed(val reason: String) : InstallState()
}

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
                name.endsWith(".wfc", ignoreCase = true) -> InstallState.Failed(
                    ".wfc files are Watch Pro 1 editor projects and can't be flashed to Watch Pro 2. Export a compiled .bin from FMC or use the Photo Watch Face Builder."
                )
                !name.endsWith(".bin", ignoreCase = true) && !name.endsWith(".wfdl", ignoreCase = true) -> InstallState.Failed("Pick a compiled .bin or .wfdl watch face file.")
                bytes.size < MIN_FACE_BYTES -> InstallState.Failed("That file is too small to be a watch face.")
                bytes.size > MAX_FACE_BYTES -> InstallState.Failed("That file is too large (${bytes.size / 1024 / 1024} MB) for the watch.")
                else -> {
                    val bmp = runCatching { WatchfaceFit.extractPreviewBitmap(bytes)?.asImageBitmap() }.getOrNull()
                    InstallState.Ready(name, bytes, bmp)
                }
            }
        } catch (e: Exception) {
            InstallState.Failed("Couldn't read that file: ${e.message}")
        }
    }

    val installing = state is InstallState.Installing

    CmfPopupDialog(
        title = "Install watch face",
        subtitle = "Custom .bin dial file for CMF Watch Pro 2",
        icon = if (state is InstallState.Done) Icons.Outlined.CheckCircle else Icons.Outlined.Palette,
        iconTint = if (state is InstallState.Done) CmfTertiaryContainer else CmfPrimaryContainer,
        dismissOnClickOutside = !installing,
        onDismissRequest = { if (!installing) onDismiss() },
        footer = {
            when (val s = state) {
                is InstallState.Ready -> CmfDialogActions(
                    confirmText = "Install on watch",
                    confirmEnabled = canInstall,
                    onConfirm = {
                        state = InstallState.Installing(s.name, 0f, s.preview)
                        onFlashWatchface(
                            s.bytes,
                            { p -> if (state is InstallState.Installing) state = InstallState.Installing(s.name, p, s.preview) },
                            { ok ->
                                state = if (ok) InstallState.Done(s.name, s.preview)
                                else InstallState.Failed(
                                    CmfBleManager.getInstance(context).lastWatchfaceError
                                        ?: "The watch didn't accept the face. Check it's made for this model, keep the watch close, and try again."
                                )
                            }
                        )
                    },
                    dismissText = "Close",
                    onDismiss = onDismiss
                )
                is InstallState.Done -> CmfDialogActions(confirmText = "Done", onConfirm = onDismiss)
                is InstallState.Installing -> Unit
                else -> CmfDialogActions(
                    confirmText = "Choose .bin file",
                    onConfirm = { picker.launch("*/*") },
                    dismissText = "Close",
                    onDismiss = onDismiss
                )
            }
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            when (val s = state) {
                InstallState.Idle, is InstallState.Failed -> {
                    Body("Pick a custom .bin watch face (e.g. exported from fmc.tools). Existing custom dials are kept cleanly or replaced automatically when slots are full.")
                    if (!canInstall) WarningPill("Connect your watch first before installing.")
                    if (s is InstallState.Failed) WarningPill(s.reason)
                }
                is InstallState.Ready -> {
                    if (s.preview != null) PreviewCircle(s.preview)
                    FileCard(s.name, "${s.bytes.size / 1024} KB · Ready to transfer")
                    if (!canInstall) WarningPill("Connect your watch to install.")
                    Text(
                        text = "Choose a different file",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = CmfPrimary,
                        modifier = Modifier
                            .clip(CmfPillShape)
                            .clickable { picker.launch("*/*") }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
                is InstallState.Installing -> {
                    if (s.preview != null) PreviewCircle(s.preview)
                    FileCard(s.name, "Installing… ${(s.progress * 100).toInt()}%")
                    LinearProgressIndicator(
                        progress = { s.progress },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(CmfPillShape),
                        color = CmfPrimaryContainer,
                        trackColor = CmfSurfaceContainer
                    )
                    Body("Keep your watch close and the screen awake until finished.")
                }
                is InstallState.Done -> {
                    if (s.preview != null) PreviewCircle(s.preview)
                    Text(
                        "${s.name} is now active on your watch.",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = CmfTertiary
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewCircle(bmp: ImageBitmap) {
    Box(
        modifier = Modifier
            .size(118.dp)
            .clip(CircleShape)
            .background(Color.Black)
            .border(3.dp, Color(0xFF2D323B), CircleShape)
    ) {
        Image(bitmap = bmp, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

@Composable
private fun Body(text: String) {
    Text(text, fontFamily = InterFontFamily, fontSize = 13.sp, lineHeight = 18.sp, color = CmfOnSurfaceVariant)
}

@Composable
private fun WarningPill(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CmfError.copy(alpha = 0.08f))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Outlined.FileOpen, null, tint = CmfError, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = CmfError)
    }
}

@Composable
private fun FileCard(name: String, detail: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CmfSurfaceLow)
            .border(1.dp, CmfOutlineVariant.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) {
        Text(name, fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = CmfOnSurface)
        Text(detail, fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurfaceVariant)
    }
}
