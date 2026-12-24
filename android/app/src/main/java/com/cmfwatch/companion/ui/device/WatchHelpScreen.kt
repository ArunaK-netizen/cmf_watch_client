package com.cmfwatch.companion.ui.device

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalLifecycleOwner
import com.cmfwatch.companion.R
import com.cmfwatch.companion.features.WatchNotificationListener
import com.cmfwatch.companion.ui.components.CmfDetailScaffold
import com.cmfwatch.companion.ui.components.CmfPillShape
import com.cmfwatch.companion.ui.components.CmfSectionLabel
import com.cmfwatch.companion.ui.components.CmfStatusPill
import com.cmfwatch.companion.ui.components.cmfCard
import com.cmfwatch.companion.ui.theme.CmfError
import com.cmfwatch.companion.ui.theme.CmfOnSurface
import com.cmfwatch.companion.ui.theme.CmfOnSurfaceVariant
import com.cmfwatch.companion.ui.theme.CmfOutlineVariant
import com.cmfwatch.companion.ui.theme.CmfPrimary
import com.cmfwatch.companion.ui.theme.CmfPrimaryContainer
import com.cmfwatch.companion.ui.theme.CmfSurfaceLow
import com.cmfwatch.companion.ui.theme.CmfTertiaryContainer
import com.cmfwatch.companion.ui.theme.HeadlineFontFamily
import com.cmfwatch.companion.ui.theme.InterFontFamily

@Composable
fun WatchHelpScreen(
    backLabel: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var refreshTick by remember { mutableIntStateOf(0) }

    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshTick++
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    val permStatus = remember(refreshTick) { readPermissionChecklist(context) }

    CmfDetailScaffold(
        title = stringResource(R.string.help_title),
        eyebrow = backLabel,
        backLabel = backLabel,
        onBack = onBack,
        modifier = modifier
    ) {
        item {
            CmfSectionLabel(stringResource(R.string.help_sec_nothing_x))
        }
        item {
            GuideCard(
                icon = Icons.Outlined.LinkOff,
                title = stringResource(R.string.help_nothing_x_title),
                subtitle = stringResource(R.string.help_nothing_x_sub),
                bullets = listOf(
                    stringResource(R.string.help_nothing_x_step1),
                    stringResource(R.string.help_nothing_x_step2),
                    stringResource(R.string.help_nothing_x_step3),
                    stringResource(R.string.help_nothing_x_step4)
                ),
                actionLabel = stringResource(R.string.help_open_bt_settings),
                onAction = {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
            )
        }

        item {
            CmfSectionLabel(stringResource(R.string.help_sec_models))
        }
        item {
            GuideCard(
                icon = Icons.Outlined.Watch,
                title = stringResource(R.string.help_models_title),
                subtitle = stringResource(R.string.help_models_sub),
                bullets = listOf(
                    stringResource(R.string.help_models_wp1),
                    stringResource(R.string.help_models_wp2),
                    stringResource(R.string.help_models_wp3),
                    stringResource(R.string.help_models_workouts)
                )
            )
        }

        item {
            CmfSectionLabel(stringResource(R.string.help_sec_faces))
        }
        item {
            GuideCard(
                icon = Icons.Outlined.Palette,
                title = stringResource(R.string.help_faces_title),
                subtitle = stringResource(R.string.help_faces_sub),
                bullets = listOf(
                    stringResource(R.string.help_faces_b1),
                    stringResource(R.string.help_faces_b2),
                    stringResource(R.string.help_faces_b3)
                )
            )
        }

        item {
            CmfSectionLabel(stringResource(R.string.help_sec_permissions))
        }
        item {
            Column(
                modifier = Modifier.fillMaxWidth().cmfCard().padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                PermissionRow(
                    icon = Icons.Outlined.Bluetooth,
                    title = stringResource(R.string.help_perm_bt_title),
                    subtitle = stringResource(R.string.help_perm_bt_sub),
                    granted = permStatus.bluetoothGranted,
                    required = true,
                    onClick = { openAppDetails(context) }
                )
                RowDivider()
                PermissionRow(
                    icon = Icons.Outlined.Notifications,
                    title = stringResource(R.string.help_perm_notif_access_title),
                    subtitle = stringResource(R.string.help_perm_notif_access_sub),
                    granted = permStatus.notificationAccess,
                    required = true,
                    onClick = { openNotificationAccess(context) }
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    RowDivider()
                    PermissionRow(
                        icon = Icons.Outlined.Notifications,
                        title = stringResource(R.string.help_perm_post_notif_title),
                        subtitle = stringResource(R.string.help_perm_post_notif_sub),
                        granted = permStatus.postNotifications,
                        required = true,
                        onClick = { openAppNotificationSettings(context) }
                    )
                }
                RowDivider()
                PermissionRow(
                    icon = Icons.Outlined.BatteryChargingFull,
                    title = stringResource(R.string.help_perm_battery_title),
                    subtitle = stringResource(R.string.help_perm_battery_sub),
                    granted = permStatus.ignoringBatteryOptimizations,
                    required = false,
                    onClick = { openBatterySettings(context) }
                )
                RowDivider()
                PermissionRow(
                    icon = Icons.Outlined.Sms,
                    title = stringResource(R.string.help_perm_sms_title),
                    subtitle = stringResource(R.string.help_perm_sms_sub),
                    granted = permStatus.smsGranted,
                    required = false,
                    onClick = { openAppDetails(context) }
                )
            }
        }

        item {
            CmfSectionLabel(stringResource(R.string.help_sec_shortcuts))
        }
        item {
            GuideCard(
                icon = Icons.Outlined.Widgets,
                title = stringResource(R.string.help_shortcuts_title),
                subtitle = stringResource(R.string.help_shortcuts_sub),
                bullets = listOf(
                    stringResource(R.string.help_shortcuts_b1),
                    stringResource(R.string.help_shortcuts_b2)
                )
            )
        }
    }
}

@Composable
private fun GuideCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    bullets: List<String>,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Column(
        modifier = Modifier.fillMaxWidth().cmfCard().padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier.size(34.dp).clip(CircleShape).background(CmfPrimaryContainer.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = CmfPrimary, modifier = Modifier.size(18.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = CmfOnSurface)
                Text(subtitle, fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurfaceVariant)
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(CmfSurfaceLow)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            bullets.forEach { bullet ->
                Text(
                    text = "• $bullet",
                    fontFamily = InterFontFamily,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = CmfOnSurface
                )
            }
        }
        if (actionLabel != null && onAction != null) {
            Text(
                text = "$actionLabel  ›",
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = CmfPrimary,
                modifier = Modifier
                    .clip(CmfPillShape)
                    .clickable(onClick = onAction)
                    .padding(vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    required: Boolean,
    onClick: () -> Unit
) {
    val badgeText = when {
        granted -> stringResource(R.string.help_perm_granted)
        required -> stringResource(R.string.help_perm_needed)
        else -> stringResource(R.string.help_perm_optional)
    }
    val badgeColor = when {
        granted -> CmfTertiaryContainer
        required -> CmfError
        else -> CmfOnSurfaceVariant
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (granted) Icons.Outlined.CheckCircle else icon,
            null,
            tint = if (granted) CmfTertiaryContainer else CmfPrimary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = CmfOnSurface)
            Text(subtitle, fontFamily = InterFontFamily, fontSize = 11.sp, lineHeight = 15.sp, color = CmfOnSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        CmfStatusPill(
            text = badgeText,
            container = badgeColor.copy(alpha = 0.14f),
            content = badgeColor
        )
        Spacer(Modifier.width(4.dp))
        Icon(Icons.Outlined.ChevronRight, null, tint = CmfOnSurfaceVariant, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun RowDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(CmfOutlineVariant.copy(alpha = 0.35f)))
}

private data class PermissionChecklistStatus(
    val bluetoothGranted: Boolean,
    val notificationAccess: Boolean,
    val postNotifications: Boolean,
    val ignoringBatteryOptimizations: Boolean,
    val smsGranted: Boolean
)

private fun readPermissionChecklist(context: Context): PermissionChecklistStatus {
    fun has(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
    val btGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        has(Manifest.permission.BLUETOOTH_SCAN) && has(Manifest.permission.BLUETOOTH_CONNECT)
    } else {
        has(Manifest.permission.ACCESS_FINE_LOCATION)
    }
    val postNotif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        has(Manifest.permission.POST_NOTIFICATIONS)
    } else true
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    val batteryUnrestricted = pm?.isIgnoringBatteryOptimizations(context.packageName) == true
    return PermissionChecklistStatus(
        bluetoothGranted = btGranted,
        notificationAccess = WatchNotificationListener.isAccessGranted(context),
        postNotifications = postNotif,
        ignoringBatteryOptimizations = batteryUnrestricted,
        smsGranted = has(Manifest.permission.SEND_SMS)
    )
}

private fun openAppDetails(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

private fun openAppNotificationSettings(context: Context) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData(Uri.fromParts("package", context.packageName, null))
    }
    runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

private fun openNotificationAccess(context: Context) {
    val detailIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(
                Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                WatchNotificationListener.component(context).flattenToString()
            )
    } else {
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    }
    runCatching { context.startActivity(detailIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
}

private fun openBatterySettings(context: Context) {
    val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
    runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { openAppDetails(context) }
}
