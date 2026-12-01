package com.cmfwatch.companion.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cmfwatch.companion.ui.theme.CmfError
import com.cmfwatch.companion.ui.theme.CmfOnSurface
import com.cmfwatch.companion.ui.theme.CmfOnSurfaceVariant
import com.cmfwatch.companion.ui.theme.CmfPrimary
import com.cmfwatch.companion.ui.theme.CmfPrimaryContainer
import com.cmfwatch.companion.ui.theme.CmfSurfaceContainer
import com.cmfwatch.companion.ui.theme.CmfSurfaceLow
import com.cmfwatch.companion.ui.theme.CmfTertiary
import com.cmfwatch.companion.ui.theme.CmfTertiaryContainer
import com.cmfwatch.companion.ui.theme.InterFontFamily
import com.cmfwatch.companion.update.AppUpdateManager
import com.cmfwatch.companion.update.AppUpdateState
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun AppUpdatePopup(
    state: AppUpdateState,
    updater: AppUpdateManager
) {
    val scope = rememberCoroutineScope()

    when (state) {
        AppUpdateState.Idle -> Unit

        AppUpdateState.Checking -> {
            CmfPopupDialog(
                title = "Checking for updates",
                subtitle = "Connecting to GitHub Releases…",
                icon = Icons.Outlined.SystemUpdate,
                onDismissRequest = { updater.dismissDialog() }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp, color = CmfPrimaryContainer)
                    Spacer(Modifier.width(12.dp))
                    Text("Looking for newer builds…", fontFamily = InterFontFamily, fontSize = 13.sp, color = CmfOnSurfaceVariant)
                }
            }
        }

        is AppUpdateState.UpToDate -> {
            CmfPopupDialog(
                title = "You're up to date",
                subtitle = "Running ${state.currentVersion}",
                icon = Icons.Outlined.CheckCircle,
                iconTint = CmfTertiaryContainer,
                onDismissRequest = { updater.dismissDialog() },
                footer = {
                    CmfDialogActions(confirmText = "Done", onConfirm = { updater.dismissDialog() })
                }
            ) {
                Text(
                    "You already have the latest release of CMF Companion installed.",
                    fontFamily = InterFontFamily,
                    fontSize = 13.sp,
                    color = CmfOnSurfaceVariant
                )
            }
        }

        is AppUpdateState.Available -> {
            val rel = state.release
            val mb = rel.sizeBytes / (1024f * 1024f)
            CmfPopupDialog(
                title = "Update available",
                subtitle = "${rel.tagName} · ${String.format(Locale.US, "%.1f MB", mb)}",
                icon = Icons.Outlined.SystemUpdate,
                onDismissRequest = { updater.dismissDialog() },
                footer = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CmfDialogActions(
                            confirmText = "Download & install",
                            onConfirm = { scope.launch { updater.downloadAndInstall(rel) } },
                            dismissText = "Later",
                            onDismiss = { updater.dismissDialog() }
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                            Text(
                                text = "Skip this version",
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 12.sp,
                                color = CmfOnSurfaceVariant,
                                modifier = Modifier
                                    .clip(CmfPillShape)
                                    .clickable { updater.skipVersion(rel.tagName) }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(CmfSurfaceLow)
                        .padding(14.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(rel.title, fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = CmfOnSurface)
                    Text(rel.notes, fontFamily = InterFontFamily, fontSize = 12.sp, lineHeight = 17.sp, color = CmfOnSurfaceVariant)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Current: ${updater.currentVersionLabel()}",
                    fontFamily = InterFontFamily,
                    fontSize = 11.sp,
                    color = CmfPrimary
                )
            }
        }

        is AppUpdateState.Downloading -> {
            CmfPopupDialog(
                title = "Downloading update",
                subtitle = state.release.tagName,
                icon = Icons.Outlined.SystemUpdate,
                dismissOnClickOutside = false,
                onDismissRequest = {}
            ) {
                LinearProgressIndicator(
                    progress = { state.progress },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(CmfPillShape),
                    color = CmfPrimaryContainer,
                    trackColor = CmfSurfaceContainer
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = String.format(
                        Locale.US,
                        "%d%% · %.1f / %.1f MB",
                        (state.progress * 100).toInt(),
                        state.downloadedMb,
                        state.totalMb
                    ),
                    fontFamily = InterFontFamily,
                    fontSize = 12.sp,
                    color = CmfOnSurfaceVariant
                )
            }
        }

        is AppUpdateState.ReadyToInstall -> {
            CmfPopupDialog(
                title = "Ready to install",
                subtitle = state.release.tagName,
                icon = Icons.Outlined.CheckCircle,
                iconTint = CmfTertiaryContainer,
                onDismissRequest = { updater.dismissDialog() },
                footer = {
                    CmfDialogActions(
                        confirmText = "Install APK",
                        onConfirm = { updater.triggerInstall(state.apkFile) },
                        dismissText = "Close",
                        onDismiss = { updater.dismissDialog() }
                    )
                }
            ) {
                Text(
                    if (updater.canRequestPackageInstalls()) {
                        "Tap Install APK if Android's installer didn't open automatically."
                    } else {
                        "Allow \"Install unknown apps\" for CMF Companion in Android settings, then tap Install APK."
                    },
                    fontFamily = InterFontFamily,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = CmfTertiary
                )
            }
        }

        is AppUpdateState.Failed -> {
            CmfPopupDialog(
                title = "Update check failed",
                icon = Icons.Outlined.SystemUpdate,
                iconTint = CmfError,
                onDismissRequest = { updater.dismissDialog() },
                footer = {
                    if (state.release != null) {
                        CmfDialogActions(
                            confirmText = "Retry",
                            onConfirm = { scope.launch { updater.downloadAndInstall(state.release) } },
                            dismissText = "Close",
                            onDismiss = { updater.dismissDialog() }
                        )
                    } else {
                        CmfDialogActions(confirmText = "Close", onConfirm = { updater.dismissDialog() })
                    }
                }
            ) {
                Text(state.message, fontFamily = InterFontFamily, fontSize = 13.sp, color = CmfError)
            }
        }
    }
}
