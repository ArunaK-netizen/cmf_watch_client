package com.cmfwatch.companion.ui.settings

import android.app.TimePickerDialog
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.cmfwatch.companion.ble.WatchCommands
import com.cmfwatch.companion.features.HeartAlerts
import com.cmfwatch.companion.features.MediaBridge
import com.cmfwatch.companion.features.Reminder
import com.cmfwatch.companion.domain.models.CmfSport
import com.cmfwatch.companion.features.WatchAlarm
import com.cmfwatch.companion.features.WatchContact
import com.cmfwatch.companion.features.WatchFeatureController
import com.cmfwatch.companion.features.WatchNotificationListener
import com.cmfwatch.companion.ui.components.CmfPillShape
import com.cmfwatch.companion.ui.theme.CmfBackground
import com.cmfwatch.companion.ui.theme.CmfError
import com.cmfwatch.companion.ui.theme.CmfOnSurface
import com.cmfwatch.companion.ui.theme.CmfOnSurfaceVariant
import com.cmfwatch.companion.ui.theme.CmfOutlineVariant
import com.cmfwatch.companion.ui.theme.CmfPrimary
import com.cmfwatch.companion.ui.theme.CmfPrimaryContainer
import com.cmfwatch.companion.ui.theme.CmfSurfaceLow
import com.cmfwatch.companion.ui.theme.CmfSurfaceLowest
import com.cmfwatch.companion.ui.theme.HeadlineFontFamily
import com.cmfwatch.companion.ui.theme.InterFontFamily
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val GroupShape = RoundedCornerShape(24.dp)

/** Which settings page is open. */
enum class SettingsPage { MAIN, NOTIFICATIONS, ALARMS, CONTACTS, WORKOUTS }

@Composable
fun WatchSettingsScreen(
    page: SettingsPage,
    connected: Boolean,
    onNavigate: (SettingsPage) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    when (page) {
        SettingsPage.MAIN -> MainSettings(connected, onNavigate, onBack, modifier)
        SettingsPage.NOTIFICATIONS -> NotificationSettings(connected, onBack = { onNavigate(SettingsPage.MAIN) }, modifier)
        SettingsPage.ALARMS -> AlarmSettings(connected, onBack = { onNavigate(SettingsPage.MAIN) }, modifier)
        SettingsPage.CONTACTS -> ContactSettings(connected, onBack = { onNavigate(SettingsPage.MAIN) }, modifier)
        SettingsPage.WORKOUTS -> WorkoutListSettings(connected, onBack = { onNavigate(SettingsPage.MAIN) }, modifier)
    }
}

/** Toast for a setting change: either it reached the watch, or it waits for the next connection. */
@Composable
private fun rememberResultToast(): (Boolean) -> Unit {
    val context = LocalContext.current
    return remember(context) {
        { sent: Boolean ->
            if (!sent) Toast.makeText(context, "Saved. It'll be sent when your watch connects.", Toast.LENGTH_SHORT).show()
        }
    }
}

// ----------------------------------------------------------------------------------------
// Main page
// ----------------------------------------------------------------------------------------

@Composable
private fun MainSettings(connected: Boolean, onNavigate: (SettingsPage) -> Unit, onBack: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val controller = remember { WatchFeatureController.getInstance(context) }
    val settings by controller.store.settings.collectAsState()
    val alarms by controller.store.alarms.collectAsState()
    val notifPrefs by controller.store.notifications.collectAsState()
    val contacts by controller.store.contacts.collectAsState()
    val sports by controller.store.sports.collectAsState()
    val access = rememberNotificationAccess()
    val toast = rememberResultToast()

    SettingsList(title = "Watch settings", backLabel = "Device", onBack = onBack, modifier = modifier) {
        item { ConnectionNote(connected) }

        item {
            Group {
                NavRow(
                    icon = Icons.Outlined.Notifications,
                    title = "Notifications & calls",
                    subtitle = when {
                        !access -> "Needs notification access"
                        !notifPrefs.enabled -> "Off"
                        else -> "On" + if (notifPrefs.calls) " · calls too" else ""
                    },
                    onClick = { onNavigate(SettingsPage.NOTIFICATIONS) }
                )
                Divider()
                NavRow(
                    icon = Icons.Outlined.Alarm,
                    title = "Alarms",
                    subtitle = when {
                        !controller.store.alarmsManaged -> "Not set from this phone"
                        alarms.isEmpty() -> "No alarms"
                        else -> "${alarms.count { it.enabled }} of ${alarms.size} on"
                    },
                    onClick = { onNavigate(SettingsPage.ALARMS) }
                )
                Divider()
                NavRow(
                    icon = Icons.Outlined.Contacts,
                    title = "Favourite contacts",
                    subtitle = when {
                        !controller.store.contactsManaged -> "Not set from this phone"
                        contacts.isEmpty() -> "None"
                        else -> "${contacts.size} on the watch"
                    },
                    onClick = { onNavigate(SettingsPage.CONTACTS) }
                )
                Divider()
                NavRow(
                    icon = Icons.Outlined.FitnessCenter,
                    title = "Workouts on the watch",
                    subtitle = sports?.let { "${it.size} workouts" } ?: "Not arranged from this phone",
                    onClick = { onNavigate(SettingsPage.WORKOUTS) }
                )
            }
        }

        item { GroupTitle("Health monitoring") }
        item {
            Group {
                ToggleRow("Continuous heart rate", "Measures heart rate automatically through the day", settings.continuousHeartRate) {
                    controller.setContinuousHeartRate(it, toast)
                }
                Divider()
                ToggleRow("All-day SpO₂", "Measures blood oxygen periodically; uses more battery", settings.allDaySpo2) {
                    controller.setAllDaySpo2(it, toast)
                }
                Divider()
                ToggleRow("Stress monitoring", "Estimates stress from heart-rate data", settings.stressMonitoring) {
                    controller.setStressMonitoring(it, toast)
                }
            }
        }

        item { GroupTitle("Alerts") }
        item {
            val alerts = settings.heartAlerts ?: HeartAlerts()
            Group {
                ChoiceRow(
                    title = "High heart rate",
                    subtitle = "Watch alerts you while resting above this",
                    options = listOf(0) + (100..180 step 10).toList(),
                    selected = settings.heartAlerts?.highBpm,
                    label = { if (it == 0) "Off" else "$it bpm" }
                ) { controller.setHeartAlerts(alerts.copy(highBpm = it), toast) }
                Divider()
                ChoiceRow(
                    title = "Low heart rate",
                    subtitle = "Alert below this",
                    options = listOf(0, 40, 45, 50, 55),
                    selected = settings.heartAlerts?.lowBpm,
                    label = { if (it == 0) "Off" else "$it bpm" }
                ) { controller.setHeartAlerts(alerts.copy(lowBpm = it), toast) }
                Divider()
                ChoiceRow(
                    title = "Low SpO₂",
                    subtitle = "Alert below this blood-oxygen level",
                    options = listOf(0, 80, 85, 88, 90),
                    selected = settings.heartAlerts?.lowSpo2,
                    label = { if (it == 0) "Off" else "$it%" }
                ) { controller.setHeartAlerts(alerts.copy(lowSpo2 = it), toast) }
            }
        }

        item { GroupTitle("Reminders") }
        item {
            Group {
                ReminderRows(
                    title = "Move reminder",
                    subtitle = "Nudge after sitting still",
                    reminder = settings.moveReminder,
                    onChange = { controller.setMoveReminder(it, toast) }
                )
                Divider()
                ReminderRows(
                    title = "Drink water",
                    subtitle = "Regular hydration reminder",
                    reminder = settings.waterReminder,
                    onChange = { controller.setWaterReminder(it, toast) }
                )
            }
        }

        item { GroupTitle("Display & units") }
        item {
            Group {
                ToggleRow("Raise to wake", "Turn the screen on when you lift your wrist", settings.wristRaise) {
                    controller.setWristRaise(it, toast)
                }
                Divider()
                ChoiceRow(
                    title = "Units",
                    subtitle = "Distance and temperature",
                    options = listOf(true, false),
                    selected = settings.metricUnits,
                    label = { if (it) "Metric" else "Imperial" }
                ) { controller.setMetricUnits(it, toast) }
                Divider()
                ToggleRow(
                    "Match phone's time format",
                    if (DateFormat.is24HourFormat(context)) "Phone uses 24-hour time" else "Phone uses 12-hour time",
                    settings.syncTimeFormat
                ) { controller.setSyncTimeFormat(it, toast) }
                Divider()
                ToggleRow("Send goals to the watch", "Use this app's step, distance and calorie goals", settings.syncGoals) {
                    controller.setSyncGoals(it, toast)
                }
            }
        }

        item {
            Footnote(
                "The watch doesn't report its current settings, so options you haven't changed here show " +
                    "\"Watch default\" and are left as they are. Anything you set is re-applied each time the watch connects."
            )
        }
    }
}

@Composable
private fun ReminderRows(title: String, subtitle: String, reminder: Reminder?, onChange: (Reminder) -> Unit) {
    val current = reminder ?: Reminder(enabled = false)
    ToggleRow(title, subtitle, reminder?.enabled) { onChange(current.copy(enabled = it)) }
    if (reminder?.enabled == true) {
        ChoiceRow(
            title = "Every",
            subtitle = null,
            options = listOf(30, 45, 60, 90, 120),
            selected = current.intervalMinutes,
            label = { if (it < 60) "$it min" else if (it % 60 == 0) "${it / 60} h" else "${it / 60} h ${it % 60} min" },
            indent = true
        ) { onChange(current.copy(intervalMinutes = it)) }
    }
}

// ----------------------------------------------------------------------------------------
// Notifications page
// ----------------------------------------------------------------------------------------

@Composable
private fun NotificationSettings(connected: Boolean, onBack: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val controller = remember { WatchFeatureController.getInstance(context) }
    val prefs by controller.store.notifications.collectAsState()
    val access = rememberNotificationAccess()
    val pm = context.packageManager
    val apps = remember(prefs.seenPackages) {
        prefs.seenPackages.keys
            .map { pkg -> pkg to (runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrNull() ?: pkg) }
            .sortedBy { it.second.lowercase() }
    }

    SettingsList(title = "Notifications", backLabel = "Watch settings", onBack = onBack, modifier = modifier) {
        if (!access) {
            item {
                Column(
                    Modifier.fillMaxWidth().clip(GroupShape).background(CmfSurfaceLowest).padding(20.dp)
                ) {
                    Text("Allow notification access", fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = CmfOnSurface)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Android needs your permission before this app can read notifications and send them to your watch. " +
                            "The same access lets the watch control music. Nothing is uploaded anywhere.",
                        fontFamily = InterFontFamily, fontSize = 13.sp, color = CmfOnSurfaceVariant
                    )
                    Spacer(Modifier.height(14.dp))
                    PrimaryButton("Open settings") {
                        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, WatchNotificationListener.component(context).flattenToString())
                        } else {
                            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                        }
                        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            .onFailure {
                                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                    }
                }
            }
        }

        item {
            Group {
                ToggleRow("Send notifications to watch", null, prefs.enabled) { on ->
                    controller.store.updateNotifications { it.copy(enabled = on) }
                }
                Divider()
                ToggleRow("Incoming calls", "Shows the caller on your watch", prefs.calls) { on ->
                    controller.store.updateNotifications { it.copy(calls = on) }
                }
                Divider()
                ToggleRow("Only when I'm not using the phone", "Skip notifications while the phone is unlocked and on", prefs.skipWhenPhoneInUse) { on ->
                    controller.store.updateNotifications { it.copy(skipWhenPhoneInUse = on) }
                }
            }
        }

        item {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                SecondaryButton("Send a test notification", enabled = connected && access) {
                    controller.sendNotification(
                        WatchCommands.Icon.GENERIC,
                        System.currentTimeMillis() / 1000,
                        "CMF Companion",
                        "Notifications are working."
                    )
                    Toast.makeText(context, "Sent — check your watch.", Toast.LENGTH_SHORT).show()
                }
            }
        }

        item { GroupTitle("Apps") }
        if (apps.isEmpty()) {
            item { Footnote("Apps appear here after they post a notification. Every app is sent unless you switch it off.") }
        } else {
            item {
                Group {
                    apps.forEachIndexed { i, (pkg, label) ->
                        if (i > 0) Divider()
                        ToggleRow(label, null, pkg !in prefs.mutedPackages) { on ->
                            controller.store.updateNotifications {
                                it.copy(mutedPackages = if (on) it.mutedPackages - pkg else it.mutedPackages + pkg)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Re-checked on every resume, since access is granted in system settings. */
@Composable
private fun rememberNotificationAccess(): Boolean {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var granted by remember { mutableStateOf(WatchNotificationListener.isAccessGranted(context)) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val now = WatchNotificationListener.isAccessGranted(context)
                if (now && !granted) MediaBridge.start(context)
                granted = now
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return granted
}

// ----------------------------------------------------------------------------------------
// Alarms page
// ----------------------------------------------------------------------------------------

private val DAY_LABELS = listOf(
    "M" to WatchCommands.Days.MON, "T" to WatchCommands.Days.TUE, "W" to WatchCommands.Days.WED,
    "T" to WatchCommands.Days.THU, "F" to WatchCommands.Days.FRI, "S" to WatchCommands.Days.SAT, "S" to WatchCommands.Days.SUN
)

@Composable
private fun AlarmSettings(connected: Boolean, onBack: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val controller = remember { WatchFeatureController.getInstance(context) }
    val alarms by controller.store.alarms.collectAsState()
    val toast = rememberResultToast()
    val is24h = DateFormat.is24HourFormat(context)
    val timeFormat = remember(is24h) { DateTimeFormatter.ofPattern(if (is24h) "HH:mm" else "h:mm a") }

    fun save(list: List<WatchAlarm>) = controller.saveAlarms(list, toast)

    fun pickTime(initial: WatchAlarm?, onPicked: (Int, Int) -> Unit) {
        TimePickerDialog(context, { _, h, m -> onPicked(h, m) }, initial?.hour ?: 7, initial?.minute ?: 0, is24h).show()
    }

    SettingsList(title = "Alarms", backLabel = "Watch settings", onBack = onBack, modifier = modifier) {
        item {
            Footnote(
                "The watch vibrates at these times. Saving replaces every alarm on the watch, " +
                    "including ones you created on the watch itself."
            )
        }
        if (alarms.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().clip(GroupShape).background(CmfSurfaceLowest).padding(28.dp), contentAlignment = Alignment.Center) {
                    Text("No alarms", fontFamily = InterFontFamily, fontSize = 14.sp, color = CmfOnSurfaceVariant)
                }
            }
        }
        items(alarms.size) { index ->
            val alarm = alarms[index]
            Column(Modifier.fillMaxWidth().clip(GroupShape).background(CmfSurfaceLowest).padding(horizontal = 18.dp, vertical = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        LocalTime.of(alarm.hour, alarm.minute).format(timeFormat),
                        fontFamily = HeadlineFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 30.sp,
                        color = if (alarm.enabled) CmfOnSurface else CmfOnSurfaceVariant,
                        modifier = Modifier.weight(1f).clickable {
                            pickTime(alarm) { h, m -> save(alarms.toMutableList().also { it[index] = alarm.copy(hour = h, minute = m) }) }
                        }
                    )
                    Icon(
                        Icons.Outlined.Delete, contentDescription = "Delete alarm", tint = CmfOnSurfaceVariant,
                        modifier = Modifier.size(40.dp).clip(CircleShape).clickable { save(alarms.filterIndexed { i, _ -> i != index }) }.padding(9.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    CmfSwitch(alarm.enabled) { on -> save(alarms.toMutableList().also { it[index] = alarm.copy(enabled = on) }) }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    DAY_LABELS.forEach { (label, bit) ->
                        val on = alarm.repeatDays and bit != 0
                        Box(
                            Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(if (on) CmfPrimaryContainer else CmfSurfaceLow)
                                .clickable { save(alarms.toMutableList().also { it[index] = alarm.copy(repeatDays = alarm.repeatDays xor bit) }) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(label, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = if (on) Color.White else CmfOnSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(repeatSummary(alarm.repeatDays), fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurfaceVariant)
                }
            }
        }
        item {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (alarms.size < WatchCommands.MAX_ALARMS) {
                    SecondaryButton("Add alarm", icon = Icons.Outlined.Add) {
                        pickTime(null) { h, m -> save(alarms + WatchAlarm(h, m, enabled = true, repeatDays = 0)) }
                    }
                } else {
                    Footnote("You can set up to ${WatchCommands.MAX_ALARMS} alarms.")
                }
            }
        }
        if (!connected) item { ConnectionNote(false) }
    }
}

// ----------------------------------------------------------------------------------------
// Contacts page
// ----------------------------------------------------------------------------------------

@Composable
private fun ContactSettings(connected: Boolean, onBack: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val controller = remember { WatchFeatureController.getInstance(context) }
    val contacts by controller.store.contacts.collectAsState()
    val toast = rememberResultToast()

    // Picking a phone number grants one-off read access to that row; no contacts permission needed.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data ?: return@rememberLauncherForActivityResult
        val picked = runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
                null, null, null
            )?.use { c -> if (c.moveToFirst()) WatchContact(c.getString(0).orEmpty(), c.getString(1).orEmpty()) else null }
        }.getOrNull()
        if (picked == null || picked.number.isBlank()) {
            Toast.makeText(context, "That contact has no phone number.", Toast.LENGTH_SHORT).show()
        } else if (contacts.none { it.number.filter(Char::isDigit) == picked.number.filter(Char::isDigit) }) {
            controller.saveContacts(contacts + picked, toast)
        }
    }

    SettingsList(title = "Favourite contacts", backLabel = "Watch settings", onBack = onBack, modifier = modifier) {
        item {
            Footnote(
                "These appear in the watch's contacts for quick calling. Saving replaces the list on the watch. " +
                    "Up to ${WatchCommands.MAX_CONTACTS} contacts."
            )
        }
        if (contacts.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().clip(GroupShape).background(CmfSurfaceLowest).padding(28.dp), contentAlignment = Alignment.Center) {
                    Text("No contacts", fontFamily = InterFontFamily, fontSize = 14.sp, color = CmfOnSurfaceVariant)
                }
            }
        } else {
            item {
                Group {
                    contacts.forEachIndexed { i, c ->
                        if (i > 0) Divider()
                        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(c.name.ifBlank { c.number }, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = CmfOnSurface)
                                Text(c.number, fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurfaceVariant)
                            }
                            SmallIcon(Icons.Outlined.Delete, "Remove ${c.name}", enabled = true) {
                                controller.saveContacts(contacts.filterIndexed { j, _ -> j != i }, toast)
                            }
                        }
                    }
                }
            }
        }
        item {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (contacts.size < WatchCommands.MAX_CONTACTS) {
                    SecondaryButton("Add contact", icon = Icons.Outlined.Add) {
                        runCatching { picker.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)) }
                    }
                }
            }
        }
        if (!connected) item { ConnectionNote(false) }
    }
}

// ----------------------------------------------------------------------------------------
// Workout list page
// ----------------------------------------------------------------------------------------

@Composable
private fun WorkoutListSettings(connected: Boolean, onBack: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val controller = remember { WatchFeatureController.getInstance(context) }
    val saved by controller.store.sports.collectAsState()
    val toast = rememberResultToast()
    var picking by remember { mutableStateOf(false) }
    val list = saved.orEmpty().map { CmfSport.fromId(it) }.filter { it != CmfSport.UNKNOWN }

    fun save(sports: List<CmfSport>) = controller.saveSports(sports.map { it.id }, toast)

    SettingsList(title = "Workouts on the watch", backLabel = "Watch settings", onBack = onBack, modifier = modifier) {
        item {
            Footnote(
                "Choose which workouts the watch lists and in what order. Saving replaces the watch's list " +
                    "(up to ${WatchCommands.MAX_SPORTS})."
            )
        }
        if (saved == null) {
            item {
                Column(Modifier.fillMaxWidth().clip(GroupShape).background(CmfSurfaceLowest).padding(20.dp)) {
                    Text("Not arranged from this phone yet", fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = CmfOnSurface)
                    Spacer(Modifier.height(4.dp))
                    Text("Your watch keeps its current list until you save one here.", fontFamily = InterFontFamily, fontSize = 13.sp, color = CmfOnSurfaceVariant)
                    Spacer(Modifier.height(14.dp))
                    PrimaryButton("Start with popular workouts") { save(CmfSport.popularSports.filter { it != CmfSport.UNKNOWN }) }
                }
            }
        } else {
            item {
                Group {
                    list.forEachIndexed { i, sport ->
                        if (i > 0) Divider()
                        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${i + 1}", fontFamily = InterFontFamily, fontSize = 13.sp, color = CmfOnSurfaceVariant, modifier = Modifier.width(26.dp))
                            Text(sport.displayName, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = CmfOnSurface, modifier = Modifier.weight(1f))
                            SmallIcon(Icons.Outlined.KeyboardArrowUp, "Move up", enabled = i > 0) {
                                save(list.toMutableList().also { java.util.Collections.swap(it, i, i - 1) })
                            }
                            SmallIcon(Icons.Outlined.KeyboardArrowDown, "Move down", enabled = i < list.lastIndex) {
                                save(list.toMutableList().also { java.util.Collections.swap(it, i, i + 1) })
                            }
                            SmallIcon(Icons.Outlined.Delete, "Remove", enabled = list.size > 1) {
                                save(list.filterIndexed { j, _ -> j != i })
                            }
                        }
                    }
                }
            }
            item {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (list.size < WatchCommands.MAX_SPORTS) SecondaryButton("Add workout", icon = Icons.Outlined.Add) { picking = true }
                }
            }
        }
        if (!connected) item { ConnectionNote(false) }
    }

    if (picking) {
        val available = CmfSport.selectable.filter { it !in list }.groupBy { it.category }
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text("Add workout", fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold) },
            text = {
                LazyColumn(Modifier.height(420.dp)) {
                    available.forEach { (category, sports) ->
                        item { GroupTitle(category.displayName) }
                        items(sports.size) { i ->
                            val sport = sports[i]
                            Text(
                                sport.displayName,
                                fontFamily = InterFontFamily,
                                fontSize = 15.sp,
                                color = CmfOnSurface,
                                modifier = Modifier.fillMaxWidth().clickable {
                                    picking = false
                                    save(list + sport)
                                }.padding(horizontal = 6.dp, vertical = 12.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { picking = false }) { Text("Close") } }
        )
    }
}

@Composable
private fun SmallIcon(icon: ImageVector, description: String, enabled: Boolean, onClick: () -> Unit) {
    Icon(
        icon,
        contentDescription = description,
        tint = if (enabled) CmfOnSurfaceVariant else CmfOnSurfaceVariant.copy(alpha = 0.3f),
        modifier = Modifier.size(40.dp).clip(CircleShape).clickable(enabled = enabled, onClick = onClick).padding(9.dp)
    )
}

private fun repeatSummary(days: Int): String = when (days and WatchCommands.Days.EVERY_DAY) {
    0 -> "Once"
    WatchCommands.Days.EVERY_DAY -> "Every day"
    WatchCommands.Days.WEEKDAYS -> "Weekdays"
    WatchCommands.Days.SAT or WatchCommands.Days.SUN -> "Weekends"
    else -> ""
}

// ----------------------------------------------------------------------------------------
// Building blocks
// ----------------------------------------------------------------------------------------

@Composable
private fun SettingsList(
    title: String,
    backLabel: String,
    onBack: () -> Unit,
    modifier: Modifier,
    content: LazyListScope.() -> Unit
) {
    LazyColumn(
        modifier = modifier.fillMaxSize().background(CmfBackground).statusBarsPadding().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clip(CmfPillShape).clickable(onClick = onBack).padding(vertical = 4.dp, horizontal = 2.dp)
            ) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = CmfOnSurfaceVariant, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(4.dp))
                Text(backLabel, fontFamily = InterFontFamily, fontSize = 16.sp, color = CmfOnSurfaceVariant)
            }
            Spacer(Modifier.height(10.dp))
            Text(title, fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold, fontSize = 28.sp, color = CmfOnSurface)
        }
        content()
    }
}

@Composable
private fun ConnectionNote(connected: Boolean) {
    if (connected) return
    Text(
        "Your watch isn't connected. Changes are saved and sent when it reconnects.",
        fontFamily = InterFontFamily,
        fontSize = 13.sp,
        color = CmfError,
        modifier = Modifier.fillMaxWidth().clip(GroupShape).background(CmfError.copy(alpha = 0.08f)).padding(14.dp)
    )
}

@Composable
private fun Group(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(GroupShape).background(CmfSurfaceLowest), content = content)
}

@Composable
private fun GroupTitle(text: String) {
    Text(
        text.uppercase(),
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        letterSpacing = 0.8.sp,
        color = CmfOnSurfaceVariant,
        modifier = Modifier.padding(start = 6.dp, top = 8.dp)
    )
}

@Composable
private fun Divider() {
    Box(Modifier.fillMaxWidth().padding(start = 18.dp).height(1.dp).background(CmfOutlineVariant.copy(alpha = 0.4f)))
}

@Composable
private fun Footnote(text: String) {
    Text(text, fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurfaceVariant, modifier = Modifier.padding(horizontal = 6.dp))
}

@Composable
private fun NavRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(CmfPrimaryContainer.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = CmfPrimary, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = CmfOnSurface)
            Text(subtitle, fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurfaceVariant)
        }
        Icon(Icons.Outlined.ChevronRight, null, tint = CmfOnSurfaceVariant)
    }
}

/** A switch for a value that may never have been set ([value] == null → "Watch default"). */
@Composable
private fun ToggleRow(title: String, subtitle: String?, value: Boolean?, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!(value ?: false)) }.padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = CmfOnSurface)
            val sub = listOfNotNull(subtitle, if (value == null) "Watch default" else null).joinToString(" · ")
            if (sub.isNotEmpty()) Text(sub, fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        CmfSwitch(value ?: false, onChange)
    }
}

@Composable
private fun CmfSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    Switch(
        checked = checked,
        onCheckedChange = onChange,
        colors = SwitchDefaults.colors(
            checkedTrackColor = CmfPrimaryContainer,
            checkedThumbColor = Color.White,
            uncheckedTrackColor = CmfSurfaceLow,
            uncheckedBorderColor = CmfOutlineVariant
        )
    )
}

@Composable
private fun <T> ChoiceRow(
    title: String,
    subtitle: String?,
    options: List<T>,
    selected: T?,
    label: (T) -> String,
    indent: Boolean = false,
    onSelect: (T) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable { open = true }
            .padding(start = if (indent) 34.dp else 18.dp, end = 18.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = CmfOnSurface)
            if (subtitle != null) Text(subtitle, fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurfaceVariant)
        }
        Box {
            Text(
                selected?.let(label) ?: "Watch default",
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                color = if (selected == null) CmfOnSurfaceVariant else CmfPrimary
            )
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(label(option), fontFamily = InterFontFamily, fontWeight = if (option == selected) FontWeight.Bold else FontWeight.Normal) },
                        onClick = {
                            open = false
                            if (option != selected) onSelect(option)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun PrimaryButton(text: String, onClick: () -> Unit) {
    Box(
        Modifier.clip(CmfPillShape).background(CmfPrimaryContainer).clickable(onClick = onClick).padding(horizontal = 22.dp, vertical = 12.dp)
    ) {
        Text(text, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Color.White)
    }
}

@Composable
private fun SecondaryButton(text: String, icon: ImageVector? = null, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(CmfPillShape)
            .border(1.dp, CmfOutlineVariant, CmfPillShape)
            .background(CmfSurfaceLowest)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val color = if (enabled) CmfOnSurface else CmfOnSurfaceVariant.copy(alpha = 0.6f)
        if (icon != null) {
            Icon(icon, null, tint = color, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = color)
    }
}
