package com.cmfwatch.companion.ui.components

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cmfwatch.companion.R
import com.cmfwatch.companion.backup.BackupSyncPolicy
import com.cmfwatch.companion.backup.DriveActionState
import com.cmfwatch.companion.backup.DriveAuthOutcome
import com.cmfwatch.companion.backup.GoogleDriveBackupManager
import com.cmfwatch.companion.ui.theme.CmfError
import com.cmfwatch.companion.ui.theme.CmfOnSurface
import com.cmfwatch.companion.ui.theme.CmfOnSurfaceVariant
import com.cmfwatch.companion.ui.theme.CmfOutlineVariant
import com.cmfwatch.companion.ui.theme.CmfPrimary
import com.cmfwatch.companion.ui.theme.CmfPrimaryContainer
import com.cmfwatch.companion.ui.theme.CmfSurfaceLow
import com.cmfwatch.companion.ui.theme.CmfTertiary
import com.cmfwatch.companion.ui.theme.CmfTertiaryContainer
import com.cmfwatch.companion.ui.theme.HeadlineFontFamily
import com.cmfwatch.companion.ui.theme.InterFontFamily
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private enum class PendingDriveOp { SIGN_IN_ONLY, BACKUP, RESTORE }

@Composable
fun AccountBackupPopup(
    currentVersionLabel: String,
    onCheckUpdates: () -> Unit,
    onDataRestored: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val manager = remember(context) { GoogleDriveBackupManager.getInstance(context) }
    val account by manager.account.collectAsState()
    val autoBackupEnabled by manager.autoBackupEnabled.collectAsState()
    val revisions by manager.revisions.collectAsState()
    val actionState by manager.actionState.collectAsState()
    val scope = rememberCoroutineScope()
    var pendingOp by remember { mutableStateOf(PendingDriveOp.SIGN_IN_ONLY) }
    var pendingRevisionId by remember { mutableStateOf<String?>(null) }
    var showSetupHelp by remember { mutableStateOf(false) }

    LaunchedEffect(account?.email) {
        if (account != null && activity != null) {
            manager.loadRevisionsIfSignedIn(activity)
        }
    }

    val resolutionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (activity == null) return@rememberLauncherForActivityResult
        scope.launch {
            if (pendingOp == PendingDriveOp.SIGN_IN_ONLY) {
                val outcome = manager.completeSignInAndAutoRestore(activity, result.data, onDataRestored)
                if (outcome is DriveAuthOutcome.Error) {
                    if (outcome.needsOAuthSetup) showSetupHelp = true
                    Toast.makeText(context, outcome.message, Toast.LENGTH_LONG).show()
                }
                return@launch
            }
            val outcome = manager.completeResolution(activity, result.data)
            when (outcome) {
                is DriveAuthOutcome.Authorized -> {
                    when (pendingOp) {
                        PendingDriveOp.BACKUP -> manager.backupNow(activity) {}
                        PendingDriveOp.RESTORE -> manager.restoreNow(activity, {}, onDataRestored, pendingRevisionId)
                        PendingDriveOp.SIGN_IN_ONLY -> Unit
                    }
                }
                is DriveAuthOutcome.Error -> {
                    if (outcome.needsOAuthSetup) showSetupHelp = true
                    Toast.makeText(context, outcome.message, Toast.LENGTH_LONG).show()
                }
                is DriveAuthOutcome.NeedsResolution -> Unit
            }
        }
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(manager.exportBackupJsonString().toByteArray(Charsets.UTF_8))
            }
        }.onSuccess {
            Toast.makeText(context, "Backup exported.", Toast.LENGTH_SHORT).show()
        }.onFailure {
            Toast.makeText(context, "Export failed: ${it.message}", Toast.LENGTH_LONG).show()
        }
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val text = runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
        }.getOrNull()
        if (text == null) {
            Toast.makeText(context, "Couldn't read that file.", Toast.LENGTH_SHORT).show()
            return@rememberLauncherForActivityResult
        }
        manager.importBackupJsonString(text)
            .onSuccess {
                onDataRestored()
                Toast.makeText(context, "Backup restored from file.", Toast.LENGTH_SHORT).show()
            }
            .onFailure {
                Toast.makeText(context, "Invalid backup file: ${it.message}", Toast.LENGTH_LONG).show()
            }
    }

    val busy = actionState is DriveActionState.Busy

    CmfPopupDialog(
        title = if (account == null) stringResource(R.string.account_title) else account!!.displayName,
        subtitle = account?.email ?: stringResource(R.string.account_sub),
        icon = if (account != null) Icons.Outlined.CloudDone else Icons.Outlined.Person,
        iconTint = if (account != null) CmfTertiaryContainer else CmfPrimaryContainer,
        showCloseButton = true,
        onDismissRequest = { if (!busy) onDismiss() }
    ) {
        if (account == null) {
            Text(
                text = "Backups stay in your private Google Drive App Data folder — never on third-party servers.",
                fontFamily = InterFontFamily,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = CmfOnSurfaceVariant
            )
            Spacer(Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CmfPillShape)
                    .background(CmfPrimaryContainer)
                    .clickable(enabled = !busy && activity != null) {
                        if (activity == null) return@clickable
                        pendingOp = PendingDriveOp.SIGN_IN_ONLY
                        manager.clearActionState()
                        scope.launch {
                            when (
                                val auth = manager.signInAndAutoRestore(
                                    activity = activity,
                                    onNeedsResolution = { sender ->
                                        resolutionLauncher.launch(IntentSenderRequest.Builder(sender).build())
                                    },
                                    onRestored = onDataRestored
                                )
                            ) {
                                is DriveAuthOutcome.Authorized -> Unit
                                is DriveAuthOutcome.NeedsResolution -> Unit
                                is DriveAuthOutcome.Error -> {
                                    if (auth.needsOAuthSetup) showSetupHelp = true
                                    Toast.makeText(context, auth.message, Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    }
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(stringResource(R.string.account_sign_in_google), fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Color.White)
            }
        } else {
            val acc = account!!
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(CmfSurfaceLow)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Google Drive AppData",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = CmfOnSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = acc.lastCloudBackupMs?.let { formatBackupTime(it) } ?: "No cloud backup yet",
                        fontFamily = InterFontFamily,
                        fontSize = 11.sp,
                        color = CmfOnSurfaceVariant
                    )
                }
                acc.lastCloudSizeBytes?.let { size ->
                    Text(
                        text = "Cloud snapshot: ${(size / 1024).coerceAtLeast(1)} KB",
                        fontFamily = InterFontFamily,
                        fontSize = 12.sp,
                        color = CmfOnSurfaceVariant
                    )
                }
                Spacer(Modifier.height(4.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(CmfOutlineVariant.copy(alpha = 0.3f)))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { manager.setAutoBackupEnabled(!autoBackupEnabled) }
                        .padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Auto-backup to Drive",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = CmfOnSurface
                        )
                        Text(
                            text = "Automatically saves after watch syncs & edits",
                            fontFamily = InterFontFamily,
                            fontSize = 11.sp,
                            color = CmfOnSurfaceVariant
                        )
                    }
                    Switch(
                        checked = autoBackupEnabled,
                        onCheckedChange = { manager.setAutoBackupEnabled(it) },
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = CmfPrimaryContainer,
                            checkedThumbColor = Color.White,
                            uncheckedTrackColor = CmfSurfaceLow,
                            uncheckedBorderColor = CmfOutlineVariant
                        )
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ActionChip(
                    icon = Icons.Outlined.CloudUpload,
                    label = stringResource(R.string.account_backup),
                    primary = true,
                    enabled = !busy && activity != null,
                    modifier = Modifier.weight(1f)
                ) {
                    if (activity == null) return@ActionChip
                    pendingOp = PendingDriveOp.BACKUP
                    scope.launch {
                        manager.backupNow(activity) { sender ->
                            resolutionLauncher.launch(IntentSenderRequest.Builder(sender).build())
                        }
                    }
                }
                ActionChip(
                    icon = Icons.Outlined.CloudDownload,
                    label = stringResource(R.string.account_restore),
                    primary = false,
                    enabled = !busy && activity != null,
                    modifier = Modifier.weight(1f)
                ) {
                    if (activity == null) return@ActionChip
                    pendingOp = PendingDriveOp.RESTORE
                    pendingRevisionId = null
                    scope.launch {
                        manager.restoreNow(
                            activity = activity,
                            onNeedsResolution = { sender ->
                                resolutionLauncher.launch(IntentSenderRequest.Builder(sender).build())
                            },
                            onRestored = onDataRestored
                        )
                    }
                }
            }

            val earlierRevisions = remember(revisions) { revisions.filter { !it.isHead }.take(4) }
            val highlightedRev = remember(revisions) { BackupSyncPolicy.findLargerEarlierRevision(revisions) }
            if (earlierRevisions.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (highlightedRev != null) CmfPrimaryContainer.copy(alpha = 0.08f)
                            else CmfSurfaceLow
                        )
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(
                            Icons.Outlined.History,
                            null,
                            tint = if (highlightedRev != null) CmfPrimary else CmfOnSurfaceVariant,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (highlightedRev != null) "Earlier larger snapshot found" else "Previous Drive snapshots",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = if (highlightedRev != null) CmfPrimary else CmfOnSurface
                        )
                    }
                    earlierRevisions.forEach { rev ->
                        val sizeKb = (rev.sizeBytes / 1024L).coerceAtLeast(1L)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${formatBackupTime(rev.modifiedMs).removePrefix("Saved ")} · $sizeKb KB",
                                fontFamily = InterFontFamily,
                                fontSize = 11.sp,
                                color = CmfOnSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "Recover",
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp,
                                color = CmfPrimary,
                                modifier = Modifier
                                    .clip(CmfPillShape)
                                    .background(CmfPrimaryContainer.copy(alpha = 0.14f))
                                    .clickable(enabled = !busy && activity != null) {
                                        if (activity == null) return@clickable
                                        pendingOp = PendingDriveOp.RESTORE
                                        pendingRevisionId = rev.id
                                        scope.launch {
                                            manager.restoreNow(
                                                activity = activity,
                                                onNeedsResolution = { sender ->
                                                    resolutionLauncher.launch(IntentSenderRequest.Builder(sender).build())
                                                },
                                                onRestored = onDataRestored,
                                                revisionId = rev.id
                                            )
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }

        when (val s = actionState) {
            is DriveActionState.Busy -> {
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = CmfPrimaryContainer)
                    Spacer(Modifier.width(10.dp))
                    Text(s.label, fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurfaceVariant)
                }
            }
            is DriveActionState.Success -> {
                Spacer(Modifier.height(12.dp))
                Text(s.message, fontFamily = InterFontFamily, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = CmfTertiary)
            }
            is DriveActionState.Failed -> {
                Spacer(Modifier.height(12.dp))
                Text(s.message, fontFamily = InterFontFamily, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = CmfError)
                if (s.needsOAuthSetup) showSetupHelp = true
            }
            DriveActionState.Idle -> Unit
        }

        if (showSetupHelp) {
            val sha1 = remember { manager.getAppSigningSha1() }
            Spacer(Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(CmfPrimaryContainer.copy(alpha = 0.08f))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("Google Cloud OAuth Setup", fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = CmfPrimary)
                Text(
                    "Enable Drive API + add Android OAuth 2.0 Client ID for package ${context.packageName} with SHA-1:",
                    fontFamily = InterFontFamily,
                    fontSize = 11.sp,
                    color = CmfOnSurfaceVariant
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cb.setPrimaryClip(ClipData.newPlainText("SHA-1", sha1))
                            Toast.makeText(context, "SHA-1 copied", Toast.LENGTH_SHORT).show()
                        }
                        .padding(vertical = 2.dp)
                ) {
                    Text(sha1, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = CmfOnSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Outlined.ContentCopy, null, tint = CmfPrimary, modifier = Modifier.size(14.dp))
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(CmfOutlineVariant.copy(alpha = 0.35f)))
        Spacer(Modifier.height(12.dp))

        // Local JSON fallback & app update trigger
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionChip(
                icon = Icons.Outlined.FileUpload,
                label = stringResource(R.string.account_export_json),
                primary = false,
                enabled = !busy,
                modifier = Modifier.weight(1f)
            ) { exportJsonLauncher.launch("cmf_companion_backup.json") }
            ActionChip(
                icon = Icons.Outlined.FileDownload,
                label = stringResource(R.string.account_import_json),
                primary = false,
                enabled = !busy,
                modifier = Modifier.weight(1f)
            ) { importJsonLauncher.launch(arrayOf("application/json", "*/*")) }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(CmfSurfaceLow)
                .clickable(enabled = !busy) {
                    onDismiss()
                    onCheckUpdates()
                }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Outlined.SystemUpdate, null, tint = CmfPrimary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.device_check_updates), fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = CmfOnSurface)
                Text(stringResource(R.string.account_installed_fmt, currentVersionLabel), fontFamily = InterFontFamily, fontSize = 11.sp, color = CmfOnSurfaceVariant)
            }
        }

        if (account != null) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CmfPillShape)
                    .clickable(enabled = !busy) { manager.signOut() }
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.Logout, null, tint = CmfError, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.account_sign_out), fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = CmfError)
            }
        }
    }
}

@Composable
private fun ActionChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    primary: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .clip(CmfPillShape)
            .background(if (primary) CmfPrimaryContainer else CmfSurfaceLow)
            .border(1.dp, if (primary) CmfPrimaryContainer else CmfOutlineVariant.copy(alpha = 0.45f), CmfPillShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 11.dp, horizontal = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = if (primary) Color.White else CmfOnSurface, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            color = if (primary) Color.White else CmfOnSurface,
            maxLines = 1
        )
    }
}

private fun formatBackupTime(ms: Long): String = runCatching {
    val formatter = DateTimeFormatter.ofPattern("MMM d, HH:mm").withZone(ZoneId.systemDefault())
    "Saved ${formatter.format(Instant.ofEpochMilli(ms))}"
}.getOrDefault("Synced")
