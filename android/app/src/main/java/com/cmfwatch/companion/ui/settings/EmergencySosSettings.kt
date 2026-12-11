package com.cmfwatch.companion.ui.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.cmfwatch.companion.R
import com.cmfwatch.companion.features.EmergencyContact
import com.cmfwatch.companion.features.EmergencySosStore
import com.cmfwatch.companion.features.HeartSosManager
import com.cmfwatch.companion.ui.components.CmfDetailScaffold
import com.cmfwatch.companion.ui.components.CmfDialogActions
import com.cmfwatch.companion.ui.components.CmfOptionPickerPopup
import com.cmfwatch.companion.ui.components.CmfPillShape
import com.cmfwatch.companion.ui.components.CmfPopupDialog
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
import com.cmfwatch.companion.ui.theme.HeadlineFontFamily
import com.cmfwatch.companion.ui.theme.InterFontFamily

@Composable
fun EmergencySosSettings(
    backLabel: String = "Watch settings",
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val store = remember { EmergencySosStore.getInstance(context) }
    val config by store.config.collectAsState()
    val activeCountdown by HeartSosManager.countdown.collectAsState()

    var showAddContact by remember { mutableStateOf(false) }
    var pickingOption by remember { mutableStateOf<String?>(null) }
    var smsPermissionDeniedHint by remember { mutableStateOf(false) }

    // Picking a phone number grants one-off read access to that row; no READ_CONTACTS permission needed.
    val contactPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data ?: return@rememberLauncherForActivityResult
        val picked = runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.getString(0).orEmpty().trim() to cursor.getString(1).orEmpty().trim()
                } else {
                    null
                }
            }
        }.getOrNull()

        if (picked == null || picked.second.isBlank()) {
            Toast.makeText(
                context,
                context.getString(R.string.sos_contact_no_number),
                Toast.LENGTH_SHORT
            ).show()
            return@rememberLauncherForActivityResult
        }

        val (pickedName, pickedPhone) = picked
        val digits = pickedPhone.filter(Char::isDigit)
        if (config.contacts.any { it.phone.filter(Char::isDigit) == digits && digits.isNotEmpty() }) {
            Toast.makeText(
                context,
                context.getString(R.string.sos_contact_duplicate),
                Toast.LENGTH_SHORT
            ).show()
            return@rememberLauncherForActivityResult
        }

        val displayName = pickedName.ifBlank { pickedPhone }
        store.update { cur ->
            if (cur.contacts.size >= 5) cur
            else cur.copy(contacts = cur.contacts + EmergencyContact(name = displayName, phone = pickedPhone))
        }
    }

    val smsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            smsPermissionDeniedHint = false
            store.update { it.copy(autoSendSms = true) }
        } else {
            smsPermissionDeniedHint = true
            store.update { it.copy(autoSendSms = false) }
            Toast.makeText(
                context,
                context.getString(R.string.sos_sms_denied_toast),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    val smsGranted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.SEND_SMS
    ) == PackageManager.PERMISSION_GRANTED

    CmfDetailScaffold(
        title = stringResource(R.string.sos_title),
        eyebrow = backLabel,
        backLabel = backLabel,
        onBack = onBack,
        modifier = modifier,
        titleTrailing = {
            CmfStatusPill(
                text = stringResource(R.string.badge_beta),
                container = CmfPrimaryContainer.copy(alpha = 0.14f),
                content = CmfPrimary
            )
        }
    ) {
        if (activeCountdown != null) {
            val c = activeCountdown!!
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .cmfCard()
                        .background(CmfError.copy(alpha = 0.08f))
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(if (c.isTest) R.string.sos_test_countdown_active else R.string.sos_countdown_active),
                        fontFamily = HeadlineFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = CmfError
                    )
                    Text(
                        text = stringResource(R.string.sos_alerting_in, c.event.bpm, c.secondsRemaining),
                        fontFamily = InterFontFamily,
                        fontSize = 13.sp,
                        color = CmfOnSurface
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(CmfPillShape)
                                .background(CmfPrimaryContainer)
                                .clickable { HeartSosManager.cancelCountdown(context) }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(stringResource(R.string.common_im_ok_cancel), fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Color.White)
                        }
                        Box(
                            modifier = Modifier
                                .clip(CmfPillShape)
                                .background(CmfError.copy(alpha = 0.16f))
                                .clickable { HeartSosManager.sendNow(context) }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(stringResource(R.string.common_send_now), fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = CmfError)
                        }
                    }
                }
            }
        }

        item {
            Column(
                modifier = Modifier.fillMaxWidth().cmfCard().padding(horizontal = 18.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SosSwitchRow(
                    title = stringResource(R.string.sos_enable_title),
                    subtitle = stringResource(R.string.sos_enable_sub),
                    checked = config.enabled,
                    onCheckedChange = { on -> store.update { it.copy(enabled = on) } }
                )
                Box(Modifier.fillMaxWidth().height(1.dp).background(CmfOutlineVariant.copy(alpha = 0.45f)))
                SosSwitchRow(
                    title = stringResource(R.string.sos_auto_sms_title),
                    subtitle = when {
                        config.autoSendSms && smsGranted -> stringResource(R.string.sos_auto_sms_on)
                        smsPermissionDeniedHint -> stringResource(R.string.sos_auto_sms_denied)
                        else -> stringResource(R.string.sos_auto_sms_off)
                    },
                    checked = config.autoSendSms && smsGranted,
                    onCheckedChange = { on ->
                        if (on) {
                            if (smsGranted) store.update { it.copy(autoSendSms = true) }
                            else smsLauncher.launch(Manifest.permission.SEND_SMS)
                        } else {
                            store.update { it.copy(autoSendSms = false) }
                        }
                    }
                )
                if (smsPermissionDeniedHint) {
                    Text(
                        text = stringResource(R.string.sos_open_restricted),
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = CmfPrimary,
                        modifier = Modifier
                            .clip(CmfPillShape)
                            .clickable {
                                context.startActivity(
                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                                        .setData(Uri.fromParts("package", context.packageName, null))
                                )
                            }
                            .padding(vertical = 6.dp)
                    )
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(CmfOutlineVariant.copy(alpha = 0.45f)))
                SosSwitchRow(
                    title = stringResource(R.string.sos_location_title),
                    subtitle = stringResource(R.string.sos_location_sub),
                    checked = config.includeLocation,
                    onCheckedChange = { on -> store.update { it.copy(includeLocation = on) } }
                )
            }
        }

        item { CmfSectionLabel(stringResource(R.string.sos_contacts_section, config.contacts.size)) }
        item {
            Column(
                modifier = Modifier.fillMaxWidth().cmfCard().padding(horizontal = 18.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (config.contacts.isEmpty()) {
                    Text(
                        text = stringResource(R.string.sos_contacts_empty),
                        fontFamily = InterFontFamily,
                        fontSize = 13.sp,
                        color = CmfOnSurfaceVariant
                    )
                } else {
                    config.contacts.forEachIndexed { idx, contact ->
                        if (idx > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(CmfOutlineVariant.copy(alpha = 0.45f)))
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier.size(36.dp).clip(CircleShape).background(CmfPrimaryContainer.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Outlined.Person, null, tint = CmfPrimary, modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(contact.name, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = CmfOnSurface)
                                Text(contact.phone, fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurfaceVariant)
                            }
                            IconButton(onClick = {
                                store.update { cur -> cur.copy(contacts = cur.contacts.filterNot { it.id == contact.id }) }
                            }) {
                                Icon(Icons.Outlined.Delete, stringResource(R.string.common_close), tint = CmfOnSurfaceVariant, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

                if (config.contacts.size < 5) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CmfPillShape)
                            .background(CmfPrimaryContainer.copy(alpha = 0.14f))
                            .clickable {
                                val pickIntent = Intent(
                                    Intent.ACTION_PICK,
                                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI
                                )
                                runCatching { contactPicker.launch(pickIntent) }
                                    .onFailure { showAddContact = true }
                            }
                            .padding(vertical = 11.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.Add, null, tint = CmfPrimary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.sos_add_contact), fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = CmfPrimary)
                    }
                }
            }
        }

        item { CmfSectionLabel(stringResource(R.string.sos_trigger_rules)) }
        item {
            Column(
                modifier = Modifier.fillMaxWidth().cmfCard().padding(horizontal = 18.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                SosChoiceRow(stringResource(R.string.sos_wearer_name), config.wearerName.ifBlank { stringResource(R.string.sos_not_set) }) { pickingOption = "name" }
                Box(Modifier.fillMaxWidth().height(1.dp).background(CmfOutlineVariant.copy(alpha = 0.45f)))
                SosChoiceRow(stringResource(R.string.sos_high_trigger), ">= ${config.highThresholdBpm} bpm") { pickingOption = "high" }
                Box(Modifier.fillMaxWidth().height(1.dp).background(CmfOutlineVariant.copy(alpha = 0.45f)))
                SosChoiceRow(stringResource(R.string.sos_low_trigger), "<= ${config.lowThresholdBpm} bpm") { pickingOption = "low" }
                Box(Modifier.fillMaxWidth().height(1.dp).background(CmfOutlineVariant.copy(alpha = 0.45f)))
                SosChoiceRow(stringResource(R.string.sos_countdown_rule), stringResource(R.string.sos_seconds_val, config.countdownSeconds)) { pickingOption = "countdown" }
                Box(Modifier.fillMaxWidth().height(1.dp).background(CmfOutlineVariant.copy(alpha = 0.45f)))
                SosChoiceRow(stringResource(R.string.sos_cooldown_rule), stringResource(R.string.sos_cooldown_val, config.cooldownHours)) { pickingOption = "cooldown" }
            }
        }

        item {
            Column(
                modifier = Modifier.fillMaxWidth().cmfCard().padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.HealthAndSafety, null, tint = CmfPrimary, modifier = Modifier.size(20.dp))
                    Text(stringResource(R.string.sos_safety_title), fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = CmfOnSurface)
                }
                Text(
                    text = stringResource(R.string.sos_safety_body),
                    fontFamily = InterFontFamily,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = CmfOnSurfaceVariant
                )
                config.lastIncidentSummary?.let { last ->
                    Text(stringResource(R.string.sos_last_status, last), fontFamily = InterFontFamily, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = CmfOnSurface)
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CmfPillShape)
                        .background(CmfSurfaceLow)
                        .clickable { HeartSosManager.startTestCountdown(context) }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(stringResource(R.string.sos_test_btn), fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = CmfOnSurface)
                }
            }
        }
    }

    if (showAddContact) {
        AddEmergencyContactDialog(
            onDismiss = { showAddContact = false },
            onAdd = { name, phone ->
                store.update { cur ->
                    cur.copy(contacts = cur.contacts + EmergencyContact(name = name, phone = phone))
                }
                showAddContact = false
            }
        )
    }

    when (pickingOption) {
        "high" -> CmfOptionPickerPopup(
            title = stringResource(R.string.sos_high_trigger),
            subtitle = stringResource(R.string.sos_enable_sub),
            icon = Icons.Outlined.NotificationsActive,
            iconTint = CmfError,
            options = listOf(115, 120, 130, 140, 150, 160),
            selected = config.highThresholdBpm,
            label = { ">= $it bpm" },
            onConfirm = { v -> pickingOption = null; store.update { it.copy(highThresholdBpm = v) } },
            onDismiss = { pickingOption = null }
        )
        "low" -> CmfOptionPickerPopup(
            title = stringResource(R.string.sos_low_trigger),
            subtitle = stringResource(R.string.sos_enable_sub),
            icon = Icons.Outlined.NotificationsActive,
            iconTint = CmfPrimaryContainer,
            options = listOf(34, 36, 38, 40, 42, 45),
            selected = config.lowThresholdBpm,
            label = { "<= $it bpm" },
            onConfirm = { v -> pickingOption = null; store.update { it.copy(lowThresholdBpm = v) } },
            onDismiss = { pickingOption = null }
        )
        "countdown" -> CmfOptionPickerPopup(
            title = stringResource(R.string.sos_countdown_rule),
            subtitle = stringResource(R.string.sos_enable_sub),
            icon = Icons.Outlined.Timer,
            iconTint = CmfPrimary,
            options = listOf(30, 45, 60, 90),
            selected = config.countdownSeconds,
            label = { context.getString(R.string.sos_seconds_val, it) },
            onConfirm = { v -> pickingOption = null; store.update { it.copy(countdownSeconds = v) } },
            onDismiss = { pickingOption = null }
        )
        "cooldown" -> CmfOptionPickerPopup(
            title = stringResource(R.string.sos_cooldown_rule),
            subtitle = stringResource(R.string.sos_cooldown_rule),
            icon = Icons.Outlined.Timer,
            iconTint = CmfPrimary,
            options = listOf(1, 3, 6, 12, 24),
            selected = config.cooldownHours,
            label = { context.getString(R.string.sos_cooldown_val, it) },
            onConfirm = { v -> pickingOption = null; store.update { it.copy(cooldownHours = v) } },
            onDismiss = { pickingOption = null }
        )
        "name" -> {
            var draftName by remember { mutableStateOf(config.wearerName) }
            CmfPopupDialog(
                title = stringResource(R.string.sos_wearer_name),
                subtitle = stringResource(R.string.sos_wearer_dialog_sub),
                icon = Icons.Outlined.Person,
                onDismissRequest = { pickingOption = null }
            ) {
                SosTextField(value = draftName, placeholder = "Arun", onValueChange = { draftName = it })
                Spacer(Modifier.height(14.dp))
                CmfDialogActions(
                    confirmText = stringResource(R.string.common_save),
                    dismissText = stringResource(R.string.common_cancel),
                    onDismiss = { pickingOption = null },
                    onConfirm = {
                        store.update { it.copy(wearerName = draftName.trim()) }
                        pickingOption = null
                    }
                )
            }
        }
    }
}

@Composable
private fun SosSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontFamily = InterFontFamily, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = CmfOnSurface)
            Text(subtitle, fontFamily = InterFontFamily, fontSize = 12.sp, lineHeight = 16.sp, color = CmfOnSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = CmfPrimaryContainer,
                uncheckedThumbColor = CmfOnSurfaceVariant,
                uncheckedTrackColor = CmfSurfaceLow
            )
        )
    }
}

@Composable
private fun SosChoiceRow(title: String, value: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, fontFamily = InterFontFamily, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = CmfOnSurface, modifier = Modifier.weight(1f))
        Text(value, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = CmfPrimary)
    }
}

@Composable
private fun AddEmergencyContactDialog(
    onDismiss: () -> Unit,
    onAdd: (String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    CmfPopupDialog(
        title = stringResource(R.string.sos_contact_dialog_title),
        subtitle = stringResource(R.string.sos_contact_dialog_sub),
        icon = Icons.Outlined.Phone,
        onDismissRequest = onDismiss
    ) {
        Text(stringResource(R.string.sos_contact_name), fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = CmfOnSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        SosTextField(value = name, placeholder = "Mom, Alex, ...", onValueChange = { name = it })
        Spacer(Modifier.height(10.dp))
        Text(stringResource(R.string.sos_contact_phone), fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = CmfOnSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        SosTextField(value = phone, placeholder = "+1 555 0100", onValueChange = { phone = it })
        Spacer(Modifier.height(14.dp))
        CmfDialogActions(
            confirmText = stringResource(R.string.common_add),
            confirmEnabled = phone.trim().length >= 5,
            dismissText = stringResource(R.string.common_cancel),
            onDismiss = onDismiss,
            onConfirm = {
                val cleanPhone = phone.trim()
                val cleanName = name.trim().ifEmpty { cleanPhone }
                onAdd(cleanName, cleanPhone)
            }
        )
    }
}

@Composable
private fun SosTextField(value: String, placeholder: String, onValueChange: (String) -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CmfSurfaceLow)
            .border(1.dp, CmfOutlineVariant.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        if (value.isEmpty()) {
            Text(placeholder, fontFamily = InterFontFamily, fontSize = 14.sp, color = CmfOnSurfaceVariant)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            cursorBrush = SolidColor(CmfPrimary),
            textStyle = TextStyle(fontFamily = InterFontFamily, fontSize = 14.sp, color = CmfOnSurface),
            modifier = Modifier.fillMaxWidth()
        )
    }
}
