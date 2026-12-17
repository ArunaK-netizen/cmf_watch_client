package com.cmfwatch.companion.ui.device

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import com.cmfwatch.companion.R
import com.cmfwatch.companion.health.HealthConnectAvailability
import com.cmfwatch.companion.health.HealthConnectSyncManager
import com.cmfwatch.companion.ui.components.CmfDetailScaffold
import com.cmfwatch.companion.ui.components.CmfPillShape
import com.cmfwatch.companion.ui.components.cmfCard
import com.cmfwatch.companion.ui.theme.CmfError
import com.cmfwatch.companion.ui.theme.CmfOnPrimary
import com.cmfwatch.companion.ui.theme.CmfOnSurface
import com.cmfwatch.companion.ui.theme.CmfOnSurfaceVariant
import com.cmfwatch.companion.ui.theme.CmfPrimary
import com.cmfwatch.companion.ui.theme.CmfPrimaryContainer
import com.cmfwatch.companion.ui.theme.CmfSurfaceContainer
import com.cmfwatch.companion.ui.theme.CmfSurfaceLow
import com.cmfwatch.companion.ui.theme.CmfTertiary
import com.cmfwatch.companion.ui.theme.HeadlineFontFamily
import com.cmfwatch.companion.ui.theme.InterFontFamily
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun HealthConnectSettingsScreen(
    backLabel: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val manager = remember { HealthConnectSyncManager.getInstance(context) }
    val state by manager.state.collectAsState()
    val timeFmt = remember { DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.getDefault()).withZone(ZoneId.systemDefault()) }

    val permLauncher = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract()
    ) {
        manager.refreshStatus()
        manager.syncNow()
    }

    LaunchedEffect(Unit) {
        manager.refreshStatus()
    }

    CmfDetailScaffold(
        title = stringResource(R.string.hc_title),
        eyebrow = stringResource(R.string.nav_device),
        backLabel = backLabel,
        onBack = onBack,
        modifier = modifier
    ) {
        item {
            Column(
                modifier = Modifier.fillMaxWidth().cmfCard().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val icon = when {
                        state.availability != HealthConnectAvailability.AVAILABLE -> Icons.Outlined.ErrorOutline
                        state.allPermissionsGranted -> Icons.Outlined.CheckCircle
                        else -> Icons.Outlined.HealthAndSafety
                    }
                    val tint = when {
                        state.availability != HealthConnectAvailability.AVAILABLE -> CmfError
                        state.allPermissionsGranted -> CmfTertiary
                        else -> CmfPrimary
                    }
                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(26.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = when (state.availability) {
                                HealthConnectAvailability.UNAVAILABLE -> stringResource(R.string.hc_status_unavailable)
                                HealthConnectAvailability.UPDATE_REQUIRED -> stringResource(R.string.hc_status_update_needed)
                                HealthConnectAvailability.AVAILABLE -> if (state.allPermissionsGranted) {
                                    stringResource(R.string.hc_status_connected)
                                } else {
                                    stringResource(R.string.hc_status_needs_perm, state.grantedPermissions.size, HealthConnectSyncManager.WRITE_PERMISSIONS.size)
                                }
                            },
                            fontFamily = HeadlineFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            color = CmfOnSurface
                        )
                        Text(
                            text = stringResource(R.string.hc_subtitle),
                            fontFamily = InterFontFamily,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            color = CmfOnSurfaceVariant
                        )
                    }
                }

                when (state.availability) {
                    HealthConnectAvailability.UNAVAILABLE, HealthConnectAvailability.UPDATE_REQUIRED -> {
                        HcActionButton(
                            text = stringResource(R.string.hc_install_btn),
                            icon = Icons.Outlined.OpenInNew,
                            primary = true,
                            enabled = true,
                            onClick = { manager.openHealthConnectPlayStore(context) }
                        )
                    }
                    HealthConnectAvailability.AVAILABLE -> {
                        if (!state.allPermissionsGranted) {
                            HcActionButton(
                                text = stringResource(R.string.hc_grant_btn),
                                icon = Icons.Outlined.HealthAndSafety,
                                primary = true,
                                enabled = !state.isSyncing,
                                onClick = { permLauncher.launch(HealthConnectSyncManager.WRITE_PERMISSIONS) }
                            )
                        }
                        if (state.grantedPermissions.isNotEmpty()) {
                            HcActionButton(
                                text = if (state.isSyncing) stringResource(R.string.hc_syncing) else stringResource(R.string.hc_sync_now),
                                icon = Icons.Outlined.Sync,
                                primary = state.allPermissionsGranted,
                                busy = state.isSyncing,
                                enabled = !state.isSyncing,
                                onClick = { manager.syncNow() }
                            )
                        }
                    }
                }

                state.lastError?.let { err ->
                    Text(err, fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfError)
                }
            }
        }

        if (state.availability == HealthConnectAvailability.AVAILABLE) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().cmfCard().padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.hc_auto_sync_title),
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                color = CmfOnSurface
                            )
                            Text(
                                stringResource(R.string.hc_auto_sync_sub),
                                fontFamily = InterFontFamily,
                                fontSize = 12.sp,
                                color = CmfOnSurfaceVariant
                            )
                        }
                        Switch(
                            checked = state.autoSyncEnabled,
                            onCheckedChange = { manager.setAutoSyncEnabled(it) },
                            colors = SwitchDefaults.colors(checkedTrackColor = CmfPrimaryContainer)
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CmfPillShape)
                            .background(CmfSurfaceLow)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Outlined.CloudSync, contentDescription = null, tint = CmfPrimary, modifier = Modifier.size(16.dp))
                            Text(stringResource(R.string.hc_last_sync_label), fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurfaceVariant)
                        }
                        Text(
                            text = state.lastSyncedAt?.let { "${timeFmt.format(it)} · ${state.lastRecordCount}" } ?: stringResource(R.string.hc_never_synced),
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = CmfOnSurface
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CmfPillShape)
                            .background(CmfSurfaceContainer)
                            .clickable {
                                runCatching {
                                    context.startActivity(
                                        Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            }
                            .padding(vertical = 11.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.OpenInNew, contentDescription = null, tint = CmfOnSurface, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.hc_open_app_btn),
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = CmfOnSurface
                        )
                    }
                }
            }
        }

        item {
            Column(
                modifier = Modifier.fillMaxWidth().cmfCard().padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    stringResource(R.string.hc_included_heading),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    letterSpacing = 0.6.sp,
                    color = CmfOnSurfaceVariant
                )
                Text(
                    stringResource(R.string.hc_included_body),
                    fontFamily = InterFontFamily,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = CmfOnSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun HcActionButton(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    primary: Boolean,
    enabled: Boolean,
    busy: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CmfPillShape)
            .background(
                when {
                    !enabled -> CmfSurfaceContainer
                    primary -> CmfPrimaryContainer
                    else -> CmfSurfaceContainer
                }
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = if (primary) CmfOnPrimary else CmfPrimary
            )
        } else {
            Icon(
                icon,
                contentDescription = null,
                tint = if (primary && enabled) CmfOnPrimary else CmfOnSurface,
                modifier = Modifier.size(17.dp)
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = text,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            color = if (primary && enabled) CmfOnPrimary else CmfOnSurface
        )
    }
}
