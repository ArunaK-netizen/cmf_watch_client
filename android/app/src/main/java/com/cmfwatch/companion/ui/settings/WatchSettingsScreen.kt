package com.cmfwatch.companion.ui.settings

import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.TextButton
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.EventNote
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Reply
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import com.cmfwatch.companion.features.AppTimeFormat
import com.cmfwatch.companion.features.AppUnits
import com.cmfwatch.companion.features.TimeFormatMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.cmfwatch.companion.R
import com.cmfwatch.companion.ble.WatchCommands
import com.cmfwatch.companion.features.EmergencySosStore
import com.cmfwatch.companion.features.HeartAlerts
import com.cmfwatch.companion.features.MediaBridge
import com.cmfwatch.companion.features.NavigationAlertForwarder
import com.cmfwatch.companion.features.NotificationFilterPolicy
import com.cmfwatch.companion.features.NotificationPrefs
import com.cmfwatch.companion.features.Reminder
import com.cmfwatch.companion.domain.models.CmfSport
import com.cmfwatch.companion.features.WatchAlarm
import com.cmfwatch.companion.features.WatchContact
import com.cmfwatch.companion.features.WatchFeatureController
import com.cmfwatch.companion.features.WatchNotificationListener
import com.cmfwatch.companion.features.WatchSettings
import com.cmfwatch.companion.features.WatchTaskReminder
import com.cmfwatch.companion.features.WatchSettingsStore
import com.cmfwatch.companion.features.WatchWidgetCard
import com.cmfwatch.companion.features.WatchWidgetCatalog
import com.cmfwatch.companion.features.WatchWidgetConfig
import com.cmfwatch.companion.features.WatchWidgetItem
import com.cmfwatch.companion.features.WatchWidgetOption
import com.cmfwatch.companion.features.WeatherLocation
import com.cmfwatch.companion.features.WeatherSync
import com.cmfwatch.companion.features.WomensHealthConfig
import com.cmfwatch.companion.features.WorldClockCatalog
import com.cmfwatch.companion.storage.UserGoalStore
import com.cmfwatch.companion.ui.activity.GoalSettingsDialog
import com.cmfwatch.companion.ui.activity.formatSleepGoalLabel
import com.cmfwatch.companion.ui.activity.saveGoalsAndSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.cmfwatch.companion.ui.components.CmfDatePickerPopup
import com.cmfwatch.companion.ui.components.CmfDetailScaffold
import com.cmfwatch.companion.ui.components.CmfDialogActions
import com.cmfwatch.companion.ui.components.CmfOptionPickerPopup
import com.cmfwatch.companion.ui.components.CmfPillShape
import com.cmfwatch.companion.ui.components.CmfPopupDialog
import com.cmfwatch.companion.ui.components.CmfTimePickerPopup
import com.cmfwatch.companion.ui.components.cmfCard
import com.cmfwatch.companion.ui.theme.CmfBackground
import com.cmfwatch.companion.ui.theme.CmfError
import com.cmfwatch.companion.ui.theme.CmfOnSurface
import com.cmfwatch.companion.ui.theme.CmfOnSurfaceVariant
import com.cmfwatch.companion.ui.theme.CmfOutlineVariant
import com.cmfwatch.companion.ui.theme.CmfPrimary
import com.cmfwatch.companion.ui.theme.CmfPrimaryContainer
import com.cmfwatch.companion.ui.theme.CmfSurfaceLow
import com.cmfwatch.companion.ui.theme.CmfSurfaceLowest
import com.cmfwatch.companion.ui.theme.CmfTertiaryContainer
import com.cmfwatch.companion.ui.theme.HeadlineFontFamily
import com.cmfwatch.companion.ui.theme.InterFontFamily
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val GroupShape = RoundedCornerShape(24.dp)

/** Which settings page is open. */
enum class SettingsPage {
    MAIN,
    NOTIFICATIONS,
    APP_NOTIFICATIONS,
    QUICK_REPLIES,
    WIDGETS,
    ALARMS,
    CONTACTS,
    WORKOUTS,
    WEATHER,
    WORLD_CLOCK,
    REMINDERS,
    WOMENS_HEALTH,
    EMERGENCY_SOS
}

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
        SettingsPage.NOTIFICATIONS -> NotificationSettings(
            connected,
            onNavigateAppNotifications = { onNavigate(SettingsPage.APP_NOTIFICATIONS) },
            onNavigateQuickReplies = { onNavigate(SettingsPage.QUICK_REPLIES) },
            onBack = { onNavigate(SettingsPage.MAIN) },
            modifier = modifier
        )
        SettingsPage.APP_NOTIFICATIONS -> AppNotificationsSettings(
            onBack = { onNavigate(SettingsPage.NOTIFICATIONS) },
            modifier = modifier
        )
        SettingsPage.QUICK_REPLIES -> QuickReplySettings(connected, onBack = { onNavigate(SettingsPage.MAIN) }, modifier)
        SettingsPage.WIDGETS -> WatchWidgetsSettings(connected, onBack = { onNavigate(SettingsPage.MAIN) }, modifier)
        SettingsPage.ALARMS -> AlarmSettings(connected, onBack = { onNavigate(SettingsPage.MAIN) }, modifier)
        SettingsPage.CONTACTS -> ContactSettings(connected, onBack = { onNavigate(SettingsPage.MAIN) }, modifier)
        SettingsPage.WORKOUTS -> WorkoutListSettings(connected, onBack = { onNavigate(SettingsPage.MAIN) }, modifier)
        SettingsPage.WEATHER -> WeatherSettings(connected, onBack = { onNavigate(SettingsPage.MAIN) }, modifier)
        SettingsPage.WORLD_CLOCK -> WorldClockSettings(connected, onBack = { onNavigate(SettingsPage.MAIN) }, modifier)
        SettingsPage.REMINDERS -> TaskReminderSettings(connected, onBack = { onNavigate(SettingsPage.MAIN) }, modifier)
        SettingsPage.WOMENS_HEALTH -> WomensHealthSettings(connected, onBack = { onNavigate(SettingsPage.MAIN) }, modifier)
        SettingsPage.EMERGENCY_SOS -> EmergencySosSettings(backLabel = "Watch settings", onBack = { onNavigate(SettingsPage.MAIN) }, modifier = modifier)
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
    val weatherLoc by controller.store.weatherLocation.collectAsState()
    val weatherStatus by controller.store.weatherStatus.collectAsState()
    val worldClockCities by controller.store.worldClockCities.collectAsState()
    val womensHealth by controller.store.womensHealth.collectAsState()
    val taskReminders by controller.store.taskReminders.collectAsState()
    val quickReplies by controller.store.quickReplies.collectAsState()
    val watchWidgets by controller.store.watchWidgets.collectAsState()
    val access = rememberNotificationAccess()
    val toast = rememberResultToast()
    val goalVersion by UserGoalStore.version.collectAsState()
    val goals = remember(context, goalVersion) { UserGoalStore(context).getGoals() }
    var showGoalDialog by remember { mutableStateOf(false) }

    SettingsList(title = stringResource(R.string.settings_title), backLabel = stringResource(R.string.nav_device), onBack = onBack, modifier = modifier) {
        item { ConnectionNote(connected) }

        item {
            Group {
                NavRow(
                    icon = Icons.Outlined.WbSunny,
                    title = "Weather",
                    subtitle = when {
                        !settings.weatherEnabled -> "Off"
                        weatherStatus?.locationName?.isNotBlank() == true ->
                            "${weatherStatus!!.locationName} · ${AppUnits.formatTemp(weatherStatus!!.tempC, settings.effectiveTemperatureMetric())} · ${weatherStatus!!.conditionLabel}"
                        weatherLoc != null -> weatherLoc!!.name
                        else -> "Auto-detects city on sync"
                    },
                    onClick = { onNavigate(SettingsPage.WEATHER) }
                )
                Divider()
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
                    icon = Icons.Outlined.Reply,
                    title = "Quick replies",
                    subtitle = if (controller.store.quickRepliesManaged) {
                        "${quickReplies.size} custom ${if (quickReplies.size == 1) "reply" else "replies"}"
                    } else {
                        "${quickReplies.size} preset replies"
                    },
                    onClick = { onNavigate(SettingsPage.QUICK_REPLIES) }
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
                    icon = Icons.Outlined.Widgets,
                    title = "Watch widgets",
                    subtitle = watchWidgets?.let { cfg ->
                        "${cfg.cards.size} widget ${if (cfg.cards.size == 1) "card" else "cards"}"
                    } ?: "Customize tiles shown beside the watch face",
                    onClick = { onNavigate(SettingsPage.WIDGETS) }
                )
                Divider()
                NavRow(
                    icon = Icons.Outlined.Public,
                    title = "World clock",
                    subtitle = when {
                        !controller.store.worldClockManaged -> "Add cities to show on watch"
                        worldClockCities.isEmpty() -> "No cities added"
                        else -> "${worldClockCities.size} ${if (worldClockCities.size == 1) "city" else "cities"} synced"
                    },
                    onClick = { onNavigate(SettingsPage.WORLD_CLOCK) }
                )
                Divider()
                NavRow(
                    icon = Icons.Outlined.CalendarMonth,
                    title = "Women's health",
                    subtitle = womensHealth?.let { cfg ->
                        if (!cfg.enabled) "Off"
                        else "${cfg.currentPhaseLabel()} · ${cfg.cycleLengthDays}-day cycle"
                    } ?: "Period & cycle tracking",
                    onClick = { onNavigate(SettingsPage.WOMENS_HEALTH) }
                )
                Divider()
                NavRow(
                    icon = Icons.Outlined.FitnessCenter,
                    title = "Workouts on the watch",
                    subtitle = sports?.let { "${it.size} workouts" } ?: "Not arranged from this phone",
                    onClick = { onNavigate(SettingsPage.WORKOUTS) }
                )
                Divider()
                ToggleRow(
                    title = "Auto workout detection",
                    subtitle = "Watch detects walking, running or cycling automatically",
                    value = settings.workoutDetection
                ) { controller.setWorkoutDetection(it, toast) }
            }
        }

        item { GroupTitle(stringResource(R.string.settings_group_health)) }
        item {
            val sosConfig by remember { EmergencySosStore.getInstance(context) }.config.collectAsState()
            Group {
                NavRow(
                    icon = Icons.Outlined.HealthAndSafety,
                    title = stringResource(R.string.sos_row_title),
                    subtitle = when {
                        !sosConfig.enabled -> stringResource(R.string.sos_row_off)
                        sosConfig.contacts.isEmpty() -> stringResource(R.string.sos_row_no_contacts)
                        else -> stringResource(R.string.sos_row_active, sosConfig.contacts.size, sosConfig.countdownSeconds)
                    },
                    onClick = { onNavigate(SettingsPage.EMERGENCY_SOS) }
                )
                Divider()
                ToggleRow(
                    stringResource(R.string.settings_continuous_hr),
                    stringResource(R.string.settings_continuous_hr_sub),
                    settings.continuousHeartRate
                ) {
                    controller.setContinuousHeartRate(it, toast)
                }
                Divider()
                ToggleRow(
                    stringResource(R.string.settings_all_day_spo2),
                    stringResource(R.string.settings_all_day_spo2_sub),
                    settings.allDaySpo2
                ) {
                    controller.setAllDaySpo2(it, toast)
                }
                Divider()
                ToggleRow(
                    stringResource(R.string.vital_stress_monitoring),
                    stringResource(R.string.settings_stress_sub),
                    settings.stressMonitoring
                ) {
                    controller.setStressMonitoring(it, toast)
                }
            }
        }

        item { GroupTitle(stringResource(R.string.settings_group_alerts)) }
        item {
            val alerts = settings.heartAlerts ?: HeartAlerts()
            Group {
                DndSettingsRows(settings, controller, toast)
                Divider()
                ChoiceRow(
                    title = "High heart rate",
                    subtitle = "Watch alerts you while resting above this",
                    options = listOf(0) + (100..180 step 10).toList(),
                    selected = settings.heartAlerts?.highBpm,
                    label = { if (it == 0) "Off" else "$it bpm" },
                    dialogIcon = Icons.Outlined.FavoriteBorder,
                    dialogTint = CmfError,
                    helperForOption = {
                        if (it == 0) "High heart-rate alert disabled"
                        else "Watch vibrates if resting HR exceeds $it bpm for 10 min"
                    }
                ) { controller.setHeartAlerts(alerts.copy(highBpm = it), toast) }
                Divider()
                ChoiceRow(
                    title = "Low heart rate",
                    subtitle = "Alert below this",
                    options = listOf(0, 40, 45, 50, 55),
                    selected = settings.heartAlerts?.lowBpm,
                    label = { if (it == 0) "Off" else "$it bpm" },
                    dialogIcon = Icons.Outlined.FavoriteBorder,
                    dialogTint = CmfPrimaryContainer,
                    helperForOption = {
                        if (it == 0) "Low heart-rate alert disabled"
                        else "Watch alerts if resting HR stays below $it bpm"
                    }
                ) { controller.setHeartAlerts(alerts.copy(lowBpm = it), toast) }
                Divider()
                ChoiceRow(
                    title = "Low SpO₂",
                    subtitle = "Alert below this blood-oxygen level",
                    options = listOf(0, 80, 85, 88, 90),
                    selected = settings.heartAlerts?.lowSpo2,
                    label = { if (it == 0) "Off" else "$it%" },
                    dialogIcon = Icons.Outlined.WaterDrop,
                    dialogTint = CmfTertiaryContainer,
                    helperForOption = {
                        if (it == 0) "Blood oxygen alert disabled"
                        else "Watch warns you when measured SpO₂ drops below $it%"
                    }
                ) { controller.setHeartAlerts(alerts.copy(lowSpo2 = it), toast) }
            }
        }

        item { GroupTitle(stringResource(R.string.settings_group_reminders)) }
        item {
            Group {
                NavRow(
                    icon = Icons.Outlined.EventNote,
                    title = "Reminders",
                    subtitle = when {
                        !controller.store.taskRemindersManaged -> "Schedule reminders on the watch"
                        taskReminders.isEmpty() -> "No reminders"
                        else -> "${taskReminders.count { it.enabled }} active of ${taskReminders.size}"
                    },
                    onClick = { onNavigate(SettingsPage.REMINDERS) }
                )
                Divider()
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

        item { GroupTitle(stringResource(R.string.settings_group_display)) }
        item {
            Group {
                ToggleRow("Raise to wake", "Turn the screen on when you lift your wrist", settings.wristRaise) {
                    controller.setWristRaise(it, toast)
                }
                Divider()
                ChoiceRow(
                    title = "Distance unit",
                    subtitle = "Steps, workouts & pace",
                    options = listOf(true, false),
                    selected = settings.effectiveDistanceMetricSetting(),
                    label = { if (it) "Metric (km, m)" else "Imperial (mi, ft)" },
                    dialogIcon = Icons.Outlined.Straighten,
                    helperForOption = { if (it) "Kilometers, meters & min/km" else "Miles, feet & min/mi" }
                ) { controller.setDistanceUnit(it, toast) }
                Divider()
                ChoiceRow(
                    title = "Temperature unit",
                    subtitle = "Weather on watch & app",
                    options = listOf(true, false),
                    selected = settings.effectiveTemperatureMetricSetting(),
                    label = { if (it) "Celsius (°C)" else "Fahrenheit (°F)" },
                    dialogIcon = Icons.Outlined.Thermostat,
                    helperForOption = { if (it) "Degrees Celsius (°C)" else "Degrees Fahrenheit (°F)" }
                ) { controller.setTemperatureUnit(it, toast) }
                Divider()
                ChoiceRow(
                    title = "Time format",
                    subtitle = "12-hour or 24-hour clock on watch and app",
                    options = TimeFormatMode.entries,
                    selected = settings.timeFormatMode,
                    label = { mode ->
                        when (mode) {
                            TimeFormatMode.SYSTEM -> "Match phone"
                            TimeFormatMode.HOUR_24 -> "24-hour"
                            TimeFormatMode.HOUR_12 -> "12-hour"
                        }
                    },
                    dialogIcon = Icons.Outlined.Schedule,
                    helperForOption = { mode ->
                        when (mode) {
                            TimeFormatMode.SYSTEM -> if (DateFormat.is24HourFormat(context)) "Follows phone setting (currently 24-hour)" else "Follows phone setting (currently 12-hour)"
                            TimeFormatMode.HOUR_24 -> "Always use 24-hour clock (e.g. 21:30)"
                            TimeFormatMode.HOUR_12 -> "Always use 12-hour clock (e.g. 9:30 PM)"
                        }
                    }
                ) { controller.setTimeFormatMode(it, toast) }
            }
        }

        item { GroupTitle("Daily & sleep goals") }
        item {
            Group {
                NavRow(
                    icon = Icons.Outlined.EmojiEvents,
                    title = "Edit goals",
                    subtitle = "${goals.stepGoal} steps · ${goals.caloriesGoal} kcal · Sleep ${formatSleepGoalLabel(goals.sleepGoalMinutes)}",
                    onClick = { showGoalDialog = true }
                )
                Divider()
                ToggleRow("Send goals to the watch", "Sync step, distance, calorie, exercise, stand and sleep goals", settings.syncGoals) {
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

    if (showGoalDialog) {
        GoalSettingsDialog(
            currentGoals = goals,
            onDismiss = { showGoalDialog = false },
            onSave = {
                saveGoalsAndSync(context, it)
                showGoalDialog = false
            }
        )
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

@Composable
private fun DndSettingsRows(
    settings: WatchSettings,
    controller: WatchFeatureController,
    toast: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val is24h = AppTimeFormat.is24Hour(context)
    val timeFormat = remember(is24h) { DateTimeFormatter.ofPattern(if (is24h) "HH:mm" else "h:mm a") }
    val sched = settings.dndSchedule
    val startText = LocalTime.of(sched.startHour, sched.startMinute).format(timeFormat)
    val endText = LocalTime.of(sched.endHour, sched.endMinute).format(timeFormat)
    val activeBySchedule = sched.enabled && sched.isActiveAt(LocalTime.now())

    // Null = editing none; true = editing start time; false = editing end time.
    var editingStart by remember { mutableStateOf<Boolean?>(null) }
    var showDndExceptionsDialog by remember { mutableStateOf(false) }

    val bypassContacts = settings.dndBypassContacts
    val exceptionPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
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
        } else if (bypassContacts.none { it.number.filter(Char::isDigit) == picked.number.filter(Char::isDigit) }) {
            controller.setDndBypassContacts(bypassContacts + picked, toast)
        }
    }

    if (showDndExceptionsDialog) {
        CmfPopupDialog(
            title = "Allow calls during DND",
            subtitle = "Requires Do Not Disturb or Scheduled DND enabled here in the app (the watch doesn't sync wrist-toggled DND). Exception callers lift DND for a BLE alert while ringing, then restore DND automatically.",
            icon = Icons.Outlined.Contacts,
            onDismissRequest = { showDndExceptionsDialog = false },
            footer = {
                CmfDialogActions(
                    confirmText = "+ Add contact",
                    onConfirm = {
                        val intent = Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)
                        runCatching { exceptionPicker.launch(intent) }
                            .onFailure { Toast.makeText(context, "No contacts app found.", Toast.LENGTH_SHORT).show() }
                    },
                    dismissText = "Done",
                    onDismiss = { showDndExceptionsDialog = false }
                )
            }
        ) {
            if (bypassContacts.isEmpty()) {
                Text(
                    "No exception contacts added yet.",
                    fontFamily = InterFontFamily,
                    fontSize = 13.sp,
                    color = CmfOnSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    bypassContacts.forEachIndexed { idx, contact ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(CmfSurfaceLow)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(contact.name.ifBlank { contact.number }, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = CmfOnSurface)
                                Text(contact.number, fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurfaceVariant)
                            }
                            Icon(
                                Icons.Outlined.Delete,
                                contentDescription = "Remove contact",
                                tint = CmfOnSurfaceVariant,
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        controller.setDndBypassContacts(bypassContacts.filterIndexed { i, _ -> i != idx }, toast)
                                    }
                                    .padding(6.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    editingStart?.let { pickStart ->
        CmfTimePickerPopup(
            title = if (pickStart) "DND starts" else "DND ends",
            initialHour = if (pickStart) sched.startHour else sched.endHour,
            initialMinute = if (pickStart) sched.startMinute else sched.endMinute,
            is24Hour = is24h,
            icon = Icons.Outlined.Schedule,
            onConfirm = { h, m ->
                editingStart = null
                val updated = if (pickStart) sched.copy(startHour = h, startMinute = m) else sched.copy(endHour = h, endMinute = m)
                controller.setDndSchedule(updated, toast)
            },
            onDismiss = { editingStart = null }
        )
    }

    ToggleRow(
        title = "Do Not Disturb",
        subtitle = if (activeBySchedule && settings.doNotDisturb != true) {
            "Active now by schedule ($startText – $endText)"
        } else {
            "Silence notifications, calls and alerts on your watch"
        },
        value = settings.doNotDisturb
    ) { controller.setDoNotDisturb(it, toast) }
    Divider()
    ToggleRow(
        title = "Scheduled Do Not Disturb",
        subtitle = if (sched.enabled) {
            "$startText – $endText daily" + if (activeBySchedule) " · Active now" else ""
        } else {
            "Turn Do Not Disturb on automatically during quiet hours"
        },
        value = sched.enabled
    ) { on -> controller.setDndSchedule(sched.copy(enabled = on), toast) }
    if (sched.enabled) {
        TimePillRow("From", startText, indent = true) { editingStart = true }
        TimePillRow("To", endText, indent = true) { editingStart = false }
    }
    Divider()
    NavRow(
        icon = Icons.Outlined.Contacts,
        title = "Allow calls during DND",
        subtitle = if (bypassContacts.isEmpty()) {
            "None · All calls silenced during DND"
        } else {
            "${bypassContacts.size} exception(s): " + bypassContacts.take(2).joinToString(", ") { it.name.ifBlank { it.number } } +
                if (bypassContacts.size > 2) " +${bypassContacts.size - 2}" else ""
        },
        onClick = { showDndExceptionsDialog = true }
    )
}

@Composable
private fun TimePillRow(title: String, timeText: String, indent: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick)
            .padding(start = if (indent) 34.dp else 18.dp, end = 18.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            color = CmfOnSurface,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        Row(
            modifier = Modifier
                .clip(CmfPillShape)
                .background(CmfPrimaryContainer.copy(alpha = 0.12f))
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                timeText,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = CmfPrimaryContainer
            )
            Spacer(Modifier.width(2.dp))
            Icon(
                Icons.Outlined.ChevronRight,
                null,
                tint = CmfPrimaryContainer,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

// ----------------------------------------------------------------------------------------
// Notifications page
// ----------------------------------------------------------------------------------------

@Composable
private fun NotificationSettings(
    connected: Boolean,
    onNavigateAppNotifications: () -> Unit,
    onNavigateQuickReplies: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier
) {
    val context = LocalContext.current
    val controller = remember { WatchFeatureController.getInstance(context) }
    val settings by controller.store.settings.collectAsState()
    val prefs by controller.store.notifications.collectAsState()
    val quickReplies by controller.store.quickReplies.collectAsState()
    val toast = rememberResultToast()
    val access = rememberNotificationAccess()
    var showAddKeywordDialog by remember { mutableStateOf(false) }
    var newKeywordText by remember { mutableStateOf("") }
    val installedApps = rememberInstalledApps(context, prefs)
    val allApps = installedApps.orEmpty()
    val allowedCount = allApps.count { (pkg, _) -> pkg !in prefs.mutedPackages }
    val dialerPackages = remember(allApps) { resolveDialerPackages(context, allApps) }
    val navPackages = NavigationAlertForwarder.SUPPORTED_PACKAGES

    if (showAddKeywordDialog) {
        CmfPopupDialog(
            title = "Mute keyword",
            subtitle = "Notifications containing this phrase won't buzz your watch",
            icon = Icons.Outlined.Notifications,
            onDismissRequest = { showAddKeywordDialog = false; newKeywordText = "" },
            footer = {
                CmfDialogActions(
                    confirmText = "Add",
                    confirmEnabled = newKeywordText.isNotBlank(),
                    dismissText = "Cancel",
                    onDismiss = { showAddKeywordDialog = false; newKeywordText = "" },
                    onConfirm = {
                        val cleaned = newKeywordText.trim()
                        if (cleaned.isNotEmpty()) {
                            controller.store.updateNotifications {
                                it.copy(mutedKeywords = (it.mutedKeywords + cleaned).take(30).toSet())
                            }
                        }
                        newKeywordText = ""
                        showAddKeywordDialog = false
                    }
                )
            }
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(CmfSurfaceLow)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                BasicTextField(
                    value = newKeywordText,
                    onValueChange = { newKeywordText = it.take(40) },
                    singleLine = true,
                    textStyle = TextStyle(fontFamily = InterFontFamily, fontSize = 14.sp, color = CmfOnSurface),
                    cursorBrush = SolidColor(CmfPrimary),
                    modifier = Modifier.fillMaxWidth(),
                    decorationBox = { inner ->
                        if (newKeywordText.isEmpty()) Text("e.g. OTP, reacted to, promo", fontFamily = InterFontFamily, fontSize = 14.sp, color = CmfOnSurfaceVariant)
                        inner()
                    }
                )
            }
        }
    }

    SettingsList(title = "Notifications", backLabel = "Watch settings", onBack = onBack, modifier = modifier) {
        if (!access) {
            item {
                Column(
                    Modifier.fillMaxWidth().cmfCard().padding(20.dp)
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
                DndSettingsRows(settings, controller, toast)
                Divider()
                ToggleRow("Send notifications to watch", null, prefs.enabled) { on ->
                    controller.store.updateNotifications { it.copy(enabled = on) }
                }
                Divider()
                ToggleRow("Incoming calls", "Shows the caller on your watch", prefs.calls) { on ->
                    controller.store.updateNotifications {
                        NotificationFilterPolicy.setIncomingCalls(it, on, dialerPackages)
                    }
                }
                Divider()
                ToggleRow("Only when I'm not using the phone", "Skip notifications while the phone is unlocked and on", prefs.skipWhenPhoneInUse) { on ->
                    controller.store.updateNotifications { it.copy(skipWhenPhoneInUse = on) }
                }
                Divider()
                ToggleRow(
                    stringResource(R.string.notif_nav_forwarding_title),
                    if (!access) stringResource(R.string.notif_nav_needs_access) else stringResource(R.string.notif_nav_forwarding_sub),
                    prefs.navigationForwarding
                ) { on ->
                    controller.store.updateNotifications {
                        NotificationFilterPolicy.setNavigationForwarding(it, on, navPackages)
                    }
                }
                Divider()
                NavRow(
                    icon = Icons.Outlined.Notifications,
                    title = "App notifications",
                    subtitle = if (installedApps == null) "Choose which apps notify your watch" else "$allowedCount of ${allApps.size} apps allowed",
                    onClick = onNavigateAppNotifications
                )
                Divider()
                NavRow(
                    icon = Icons.Outlined.Reply,
                    title = "Quick replies",
                    subtitle = "${quickReplies.size} preset replies for messages on the watch",
                    onClick = onNavigateQuickReplies
                )
            }
        }

        item { GroupTitle("Smart filtering") }
        item {
            Group {
                ToggleRow("Skip silent notifications", "Hide low-priority or silent Android notifications", prefs.skipSilent) { on ->
                    controller.store.updateNotifications { it.copy(skipSilent = on) }
                }
                Divider()
                ChoiceRow(
                    title = "Burst cooldown",
                    subtitle = "Limit repeated buzzes from busy chats",
                    options = listOf(0, 15, 30, 60, 120),
                    selected = prefs.burstCooldownSec,
                    label = { sec ->
                        when (sec) {
                            0 -> "Off"
                            120 -> "2 min"
                            else -> "${sec}s"
                        }
                    },
                    dialogIcon = Icons.Outlined.Schedule,
                    helperForOption = { sec ->
                        if (sec == 0) "Forward every new message immediately"
                        else "Suppress follow-up alerts from the same chat for ${if (sec == 120) "2 minutes" else "$sec seconds"}"
                    }
                ) { sec ->
                    controller.store.updateNotifications { it.copy(burstCooldownSec = sec) }
                }
                Divider()
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text("Muted keywords", fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = CmfOnSurface)
                            Text(
                                if (prefs.mutedKeywords.isEmpty()) "Block notifications containing chosen words"
                                else "${prefs.mutedKeywords.size} muted phrase(s) · Tap to remove",
                                fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurfaceVariant
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(CmfPillShape)
                                .background(CmfPrimaryContainer.copy(alpha = 0.14f))
                                .clickable { showAddKeywordDialog = true }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("+ Add", fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = CmfPrimary)
                        }
                    }
                    if (prefs.mutedKeywords.isNotEmpty()) {
                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            prefs.mutedKeywords.sorted().forEach { kw ->
                                Row(
                                    modifier = Modifier
                                        .clip(CmfPillShape)
                                        .background(CmfSurfaceLow)
                                        .clickable {
                                            controller.store.updateNotifications {
                                                it.copy(mutedKeywords = it.mutedKeywords - kw)
                                            }
                                        }
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(kw, fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurface)
                                    Text("×", fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = CmfOnSurfaceVariant)
                                }
                            }
                        }
                    }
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
    }
}

@Composable
private fun AppNotificationsSettings(onBack: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val controller = remember { WatchFeatureController.getInstance(context) }
    val prefs by controller.store.notifications.collectAsState()
    val pm = context.packageManager
    val installedApps = rememberInstalledApps(context, prefs)
    var appQuery by remember { mutableStateOf("") }
    val allApps = installedApps.orEmpty()
    val knownPackages = remember(allApps) { allApps.map { it.first }.toSet() }
    val dialerPackages = remember(allApps) { resolveDialerPackages(context, allApps) }
    val navPackages = NavigationAlertForwarder.SUPPORTED_PACKAGES
    val filteredApps = remember(allApps, appQuery, prefs.mutedPackages) {
        val q = appQuery.trim().lowercase()
        val matched = if (q.isEmpty()) {
            allApps
        } else {
            allApps.filter { (pkg, label) -> label.lowercase().contains(q) || pkg.lowercase().contains(q) }
        }
        matched.sortedWith(
            compareBy<Pair<String, String>> { it.first in prefs.mutedPackages }
                .thenBy { it.second.lowercase() }
                .thenBy { it.first }
        )
    }

    SettingsList(title = "App notifications", backLabel = "Notifications", onBack = onBack, modifier = modifier) {
        item {
            val allowedCount = allApps.count { (pkg, _) -> pkg !in prefs.mutedPackages }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                GroupTitle(
                    if (installedApps == null) "Apps (loading…)"
                    else "Apps ($allowedCount/${allApps.size} allowed)"
                )
                if (allApps.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Allow all",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = CmfPrimary,
                            modifier = Modifier
                                .clip(CmfPillShape)
                                .clickable {
                                    controller.store.updateNotifications {
                                        NotificationFilterPolicy.setAllPackagesAllowed(it, true, knownPackages, dialerPackages, navPackages)
                                    }
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                        Text(
                            text = "Mute all",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = CmfOnSurfaceVariant,
                            modifier = Modifier
                                .clip(CmfPillShape)
                                .clickable {
                                    controller.store.updateNotifications {
                                        NotificationFilterPolicy.setAllPackagesAllowed(it, false, knownPackages, dialerPackages, navPackages)
                                    }
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(CmfPillShape)
                    .background(CmfSurfaceLowest)
                    .border(1.dp, CmfOutlineVariant.copy(alpha = 0.5f), CmfPillShape)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.Search, null, tint = CmfOnSurfaceVariant, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    if (appQuery.isEmpty()) Text("Search installed apps…", fontFamily = InterFontFamily, fontSize = 14.sp, color = CmfOnSurfaceVariant)
                    BasicTextField(
                        value = appQuery,
                        onValueChange = { appQuery = it },
                        singleLine = true,
                        textStyle = TextStyle(fontFamily = InterFontFamily, fontSize = 14.sp, color = CmfOnSurface),
                        cursorBrush = SolidColor(CmfPrimaryContainer),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        if (installedApps != null && filteredApps.isEmpty()) {
            item { Footnote(if (allApps.isEmpty()) "No launchable apps found." else "No apps matching \"$appQuery\".") }
        } else {
            items(filteredApps, key = { it.first }) { (pkg, label) ->
                val allowed = pkg !in prefs.mutedPackages
                var iconBitmap by remember(pkg) { mutableStateOf<ImageBitmap?>(null) }
                LaunchedEffect(pkg) {
                    iconBitmap = withContext(Dispatchers.IO) {
                        runCatching { pm.getApplicationIcon(pkg).toBitmap(72, 72).asImageBitmap() }.getOrNull()
                    }
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(CmfSurfaceLowest)
                        .clickable {
                            controller.store.updateNotifications {
                                NotificationFilterPolicy.setPackageAllowed(it, pkg, !allowed, dialerPackages, navPackages, knownPackages)
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (iconBitmap != null) {
                        Image(
                            bitmap = iconBitmap!!,
                            contentDescription = null,
                            modifier = Modifier.size(34.dp).clip(RoundedCornerShape(9.dp))
                        )
                    } else {
                        Box(
                            Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)).background(CmfSurfaceLow),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Outlined.Notifications, null, tint = CmfOnSurfaceVariant, modifier = Modifier.size(18.dp))
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(label, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = CmfOnSurface)
                        if (pkg in prefs.seenPackages) {
                            Text("Recently notified", fontFamily = InterFontFamily, fontSize = 11.sp, color = CmfOnSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    CmfSwitch(allowed) { on ->
                        controller.store.updateNotifications {
                            NotificationFilterPolicy.setPackageAllowed(it, pkg, on, dialerPackages, navPackages, knownPackages)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberInstalledApps(context: android.content.Context, prefs: NotificationPrefs): List<Pair<String, String>>? {
    val pm = context.packageManager
    var installedApps by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    LaunchedEffect(prefs.seenPackages, prefs.mutedPackages) {
        installedApps = withContext(Dispatchers.IO) {
            val map = LinkedHashMap<String, String>()
            val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(launcherIntent, android.content.pm.PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(launcherIntent, 0)
            }
            for (ri in resolved) {
                val pkg = ri.activityInfo?.packageName ?: continue
                if (pkg == context.packageName) continue
                val label = runCatching { ri.loadLabel(pm).toString() }.getOrNull()?.takeIf { it.isNotBlank() } ?: pkg
                map.putIfAbsent(pkg, label)
            }
            for (pkg in prefs.seenPackages.keys + prefs.mutedPackages) {
                if (pkg == context.packageName || map.containsKey(pkg)) continue
                val label = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrNull() ?: pkg
                map[pkg] = label
            }
            map.entries
                .map { it.key to it.value }
                .sortedWith(compareBy<Pair<String, String>> { it.second.lowercase() }.thenBy { it.first })
        }
    }
    return installedApps
}

private fun resolveDialerPackages(context: android.content.Context, allApps: List<Pair<String, String>>): Set<String> {
    val pkgs = linkedSetOf(
        "com.google.android.dialer",
        "com.android.dialer",
        "com.android.incallui",
        "com.android.phone",
        "com.android.server.telecom",
        "com.samsung.android.dialer",
        "com.samsung.android.incallui",
        "com.oneplus.dialer",
        "com.coloros.dialer",
        "com.nothing.dialer"
    )
    runCatching {
        val tm = context.getSystemService(android.telecom.TelecomManager::class.java)
        tm?.defaultDialerPackage?.takeIf { it.isNotBlank() }?.let(pkgs::add)
    }
    runCatching {
        val pm = context.packageManager
        val dialIntent = Intent(Intent.ACTION_DIAL)
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(dialIntent, android.content.pm.PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(dialIntent, 0)
        }
        resolved.mapNotNull { it.activityInfo?.packageName }.forEach(pkgs::add)
    }
    allApps.filter { (pkg, label) ->
        label.equals("Phone", ignoreCase = true) || pkg.contains("dialer") || pkg.contains("incallui")
    }.forEach { (pkg, _) -> pkgs.add(pkg) }
    return pkgs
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
                if (now && !granted) {
                    MediaBridge.start(context)
                    MediaBridge.pushCurrent(context)
                }
                granted = now
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return granted
}

// ----------------------------------------------------------------------------------------
// Quick replies page (0x9073)
// ----------------------------------------------------------------------------------------

@Composable
private fun QuickReplySettings(connected: Boolean, onBack: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val controller = remember { WatchFeatureController.getInstance(context) }
    val replies by controller.store.quickReplies.collectAsState()
    val toast = rememberResultToast()
    var editing by remember { mutableStateOf<Pair<Int?, String>?>(null) }

    fun save(next: List<String>) = controller.saveQuickReplies(next, toast)

    editing?.let { (editIndex, initialText) ->
        var text by remember(editIndex, initialText) { mutableStateOf(initialText) }
        val utf8Bytes = text.toByteArray(Charsets.UTF_8).size
        CmfPopupDialog(
            title = if (editIndex != null) "Edit quick reply" else "New quick reply",
            subtitle = "Shown on your watch when replying to supported messages",
            icon = Icons.Outlined.Reply,
            onDismissRequest = { editing = null },
            footer = {
                CmfDialogActions(
                    confirmText = "Save",
                    confirmEnabled = text.trim().isNotEmpty(),
                    onConfirm = {
                        val trimmed = text.trim()
                        val next = if (editIndex != null) {
                            replies.mapIndexed { idx, s -> if (idx == editIndex) trimmed else s }
                        } else {
                            replies + trimmed
                        }
                        save(next)
                        editing = null
                    },
                    dismissText = "Cancel",
                    onDismiss = { editing = null }
                )
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(CmfSurfaceLow)
                        .border(1.dp, CmfOutlineVariant.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    if (text.isEmpty()) Text("Type a short reply…", fontFamily = InterFontFamily, fontSize = 14.sp, color = CmfOnSurfaceVariant)
                    BasicTextField(
                        value = text,
                        onValueChange = {
                            if (it.toByteArray(Charsets.UTF_8).size <= WatchCommands.MAX_QUICK_REPLY_BYTES) text = it
                        },
                        maxLines = 3,
                        textStyle = TextStyle(fontFamily = InterFontFamily, fontSize = 14.sp, color = CmfOnSurface),
                        cursorBrush = SolidColor(CmfPrimaryContainer),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Text(
                    "$utf8Bytes / ${WatchCommands.MAX_QUICK_REPLY_BYTES} bytes",
                    fontFamily = InterFontFamily,
                    fontSize = 11.sp,
                    color = CmfOnSurfaceVariant
                )
            }
        }
    }

    SettingsList(title = "Quick replies", backLabel = "Watch settings", onBack = onBack, modifier = modifier) {
        item { ConnectionNote(connected) }
        item {
            Footnote(
                "Messages from apps with notification reply (SMS, WhatsApp, Telegram, etc.) show a Quick Reply button on your watch. " +
                    "Reorder or edit up to ${WatchCommands.MAX_QUICK_REPLIES} preset replies."
            )
        }
        item { GroupTitle("Replies (${replies.size}/${WatchCommands.MAX_QUICK_REPLIES})") }
        if (replies.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().cmfCard().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text("No quick replies configured", fontFamily = InterFontFamily, fontSize = 14.sp, color = CmfOnSurfaceVariant)
                }
            }
        } else {
            item {
                Group {
                    replies.forEachIndexed { idx, reply ->
                        if (idx > 0) Divider()
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { editing = idx to reply }
                                .padding(start = 18.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${idx + 1}",
                                fontFamily = InterFontFamily,
                                fontSize = 13.sp,
                                color = CmfOnSurfaceVariant,
                                modifier = Modifier.width(24.dp)
                            )
                            Text(
                                reply,
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 14.sp,
                                color = CmfOnSurface,
                                modifier = Modifier.weight(1f)
                            )
                            SmallIcon(Icons.Outlined.KeyboardArrowUp, "Move up", enabled = idx > 0) {
                                save(replies.toMutableList().also { java.util.Collections.swap(it, idx, idx - 1) })
                            }
                            SmallIcon(Icons.Outlined.KeyboardArrowDown, "Move down", enabled = idx < replies.lastIndex) {
                                save(replies.toMutableList().also { java.util.Collections.swap(it, idx, idx + 1) })
                            }
                            SmallIcon(Icons.Outlined.Delete, "Delete", enabled = replies.size > 1) {
                                save(replies.filterIndexed { i, _ -> i != idx })
                            }
                        }
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
                if (replies.size < WatchCommands.MAX_QUICK_REPLIES) {
                    SecondaryButton("Add reply", icon = Icons.Outlined.Add) { editing = null to "" }
                }
                SecondaryButton("Sync defaults", icon = Icons.Outlined.Refresh) {
                    save(WatchSettingsStore.DEFAULT_QUICK_REPLIES)
                }
            }
        }
    }
}

// ----------------------------------------------------------------------------------------
// Watch Widgets page (0xFFFF / 0x906D)
// ----------------------------------------------------------------------------------------

@Composable
private fun WatchWidgetsSettings(connected: Boolean, onBack: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val controller = remember { WatchFeatureController.getInstance(context) }
    val savedConfig by controller.store.watchWidgets.collectAsState()
    val toast = rememberResultToast()
    var syncingFromWatch by remember { mutableStateOf(false) }
    var addingToCardIndex by remember { mutableStateOf<Int?>(null) }
    var pickingSportForCard by remember { mutableStateOf<Pair<Int, WatchWidgetOption>?>(null) }

    LaunchedEffect(connected) {
        if (connected && savedConfig == null) {
            syncingFromWatch = true
            controller.refreshWatchWidgets { syncingFromWatch = false }
        }
    }

    fun save(next: WatchWidgetConfig) = controller.saveWatchWidgets(next, toast)

    pickingSportForCard?.let { (cardIdx, option) ->
        var sportQuery by remember { mutableStateOf("") }
        val filteredSports = remember(sportQuery) {
            val q = sportQuery.trim().lowercase()
            CmfSport.selectable.filter { q.isEmpty() || it.displayName.lowercase().contains(q) }
        }
        CmfPopupDialog(
            title = "Pick workout for tile",
            subtitle = option.title,
            icon = Icons.Outlined.FitnessCenter,
            onDismissRequest = { pickingSportForCard = null },
            footer = {
                CmfDialogActions(confirmText = "Cancel", onConfirm = { pickingSportForCard = null })
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(CmfPillShape)
                        .background(CmfSurfaceLow)
                        .border(1.dp, CmfOutlineVariant.copy(alpha = 0.5f), CmfPillShape)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.Search, null, tint = CmfOnSurfaceVariant, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f)) {
                        if (sportQuery.isEmpty()) Text("Filter workouts…", fontFamily = InterFontFamily, fontSize = 13.sp, color = CmfOnSurfaceVariant)
                        BasicTextField(
                            value = sportQuery,
                            onValueChange = { sportQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(fontFamily = InterFontFamily, fontSize = 13.sp, color = CmfOnSurface),
                            cursorBrush = SolidColor(CmfPrimaryContainer),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                val cfg = savedConfig
                Column(
                    modifier = Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    filteredSports.forEach { sport ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(CmfSurfaceLow.copy(alpha = 0.6f))
                                .clickable {
                                    pickingSportForCard = null
                                    if (cfg != null) {
                                        val newItem = WatchWidgetItem(option.widgetId, sport.id)
                                        val nextCards = cfg.cards.toMutableList()
                                        if (cardIdx == nextCards.size) {
                                            nextCards += WatchWidgetCard.Composite(listOf(newItem))
                                        } else {
                                            val c = nextCards[cardIdx]
                                            if (c is WatchWidgetCard.Composite) {
                                                nextCards[cardIdx] = c.copy(items = c.items + newItem)
                                            }
                                        }
                                        save(cfg.copy(cards = nextCards))
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(sport.displayName, fontFamily = InterFontFamily, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = CmfOnSurface)
                        }
                    }
                }
            }
        }
    }

    addingToCardIndex?.let { cardIdx ->
        val cfg = savedConfig ?: WatchWidgetCatalog.STARTER_CONFIG
        val isNewCard = cardIdx >= cfg.cards.size
        val currentItems = if (isNewCard) emptyList() else (cfg.cards[cardIdx] as? WatchWidgetCard.Composite)?.items.orEmpty()
        val freeSlots = WatchWidgetCatalog.SLOTS_PER_CARD - WatchWidgetCatalog.slotsUsed(currentItems)
        var query by remember { mutableStateOf("") }
        val choices = remember(query, freeSlots) {
            val q = query.trim().lowercase()
            WatchWidgetCatalog.options.filter { opt ->
                opt.sizeSlots <= freeSlots &&
                    (q.isEmpty() || opt.title.lowercase().contains(q) || opt.family.lowercase().contains(q))
            }
        }
        CmfPopupDialog(
            title = if (isNewCard) "New widget card" else "Add widget",
            subtitle = "$freeSlots slot${if (freeSlots == 1) "" else "s"} available on this screen",
            icon = Icons.Outlined.Widgets,
            onDismissRequest = { addingToCardIndex = null },
            footer = {
                CmfDialogActions(confirmText = "Cancel", onConfirm = { addingToCardIndex = null })
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(CmfPillShape)
                        .background(CmfSurfaceLow)
                        .border(1.dp, CmfOutlineVariant.copy(alpha = 0.5f), CmfPillShape)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.Search, null, tint = CmfOnSurfaceVariant, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f)) {
                        if (query.isEmpty()) Text("Search widgets…", fontFamily = InterFontFamily, fontSize = 13.sp, color = CmfOnSurfaceVariant)
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = TextStyle(fontFamily = InterFontFamily, fontSize = 13.sp, color = CmfOnSurface),
                            cursorBrush = SolidColor(CmfPrimaryContainer),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                Column(
                    modifier = Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    choices.forEach { option ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(CmfSurfaceLow.copy(alpha = 0.65f))
                                .clickable {
                                    addingToCardIndex = null
                                    if (option.supportsSportParam) {
                                        pickingSportForCard = cardIdx to option
                                    } else {
                                        val newItem = WatchWidgetItem(option.widgetId, 0)
                                        val nextCards = cfg.cards.toMutableList()
                                        if (isNewCard) {
                                            nextCards += WatchWidgetCard.Composite(listOf(newItem))
                                        } else {
                                            val c = nextCards[cardIdx]
                                            if (c is WatchWidgetCard.Composite) {
                                                nextCards[cardIdx] = c.copy(items = c.items + newItem)
                                            }
                                        }
                                        save(cfg.copy(cards = nextCards))
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            WatchWidgetThumbnail(
                                item = WatchWidgetItem(option.widgetId, 0),
                                wide = option.sizeSlots >= 2
                            )
                            Column(Modifier.weight(1f)) {
                                Text(option.title, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = CmfOnSurface)
                                Text(option.family, fontFamily = InterFontFamily, fontSize = 11.sp, color = CmfOnSurfaceVariant)
                            }
                            Box(
                                Modifier
                                    .clip(CmfPillShape)
                                    .background(if (option.sizeSlots == 2) CmfPrimaryContainer.copy(alpha = 0.14f) else CmfSurfaceLowest)
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = if (option.sizeSlots == 2) "Wide · 2 slots" else "Compact · 1 slot",
                                    fontFamily = InterFontFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 11.sp,
                                    color = if (option.sizeSlots == 2) CmfPrimary else CmfOnSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    SettingsList(title = "Watch widgets", backLabel = "Watch settings", onBack = onBack, modifier = modifier) {
        item { ConnectionNote(connected) }
        item {
            Footnote(
                "Arrange the widget cards shown when swiping left or right from the watch face " +
                    "(up to ${WatchWidgetCatalog.MAX_CARDS} cards, ${WatchWidgetCatalog.SLOTS_PER_CARD} slots per card)."
            )
        }

        val config = savedConfig
        if (config == null) {
            item {
                Column(Modifier.fillMaxWidth().cmfCard().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        if (syncingFromWatch) "Reading widgets from your watch…" else "Load your watch's current widgets",
                        fontFamily = HeadlineFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = CmfOnSurface
                    )
                    Text(
                        "Read the active cards from your watch first so nothing already configured is replaced unintentionally.",
                        fontFamily = InterFontFamily,
                        fontSize = 13.sp,
                        color = CmfOnSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PrimaryButton(if (syncingFromWatch) "Reading…" else "Read from watch", enabled = connected && !syncingFromWatch) {
                            syncingFromWatch = true
                            controller.refreshWatchWidgets { res ->
                                syncingFromWatch = false
                                if (res == null) {
                                    Toast.makeText(context, "Could not read widgets from watch.", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                        SecondaryButton("Starter layout") {
                            save(WatchWidgetCatalog.STARTER_CONFIG)
                        }
                    }
                }
            }
            return@SettingsList
        }

        item {
            Group {
                ToggleRow(
                    title = "Loop cards continuously",
                    subtitle = "Swipe smoothly past the last card back to the watch face",
                    value = config.cycleScrolling
                ) { on ->
                    save(config.copy(cycleScrolling = on))
                }
            }
        }

        item {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                GroupTitle("Cards (${config.cards.size}/${WatchWidgetCatalog.MAX_CARDS})")
                if (connected) {
                    Text(
                        text = if (syncingFromWatch) "Syncing…" else "Refresh from watch",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = CmfPrimary,
                        modifier = Modifier
                            .clip(CmfPillShape)
                            .clickable(enabled = !syncingFromWatch) {
                                syncingFromWatch = true
                                controller.refreshWatchWidgets { syncingFromWatch = false }
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }

        items(config.cards.size) { cardIdx ->
            val card = config.cards[cardIdx]
            Column(Modifier.fillMaxWidth().cmfCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Card ${cardIdx + 1}",
                            fontFamily = HeadlineFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = CmfOnSurface
                        )
                        val sub = when (card) {
                            is WatchWidgetCard.FullView -> "Full app screen #${card.viewId}"
                            is WatchWidgetCard.Composite -> "${WatchWidgetCatalog.slotsUsed(card.items)} / ${WatchWidgetCatalog.SLOTS_PER_CARD} slots used"
                        }
                        Text(sub, fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurfaceVariant)
                    }
                    SmallIcon(Icons.Outlined.KeyboardArrowUp, "Move card up", enabled = cardIdx > 0) {
                        save(config.copy(cards = config.cards.toMutableList().also { java.util.Collections.swap(it, cardIdx, cardIdx - 1) }))
                    }
                    SmallIcon(Icons.Outlined.KeyboardArrowDown, "Move card down", enabled = cardIdx < config.cards.lastIndex) {
                        save(config.copy(cards = config.cards.toMutableList().also { java.util.Collections.swap(it, cardIdx, cardIdx + 1) }))
                    }
                    SmallIcon(Icons.Outlined.Delete, "Delete card", enabled = config.cards.size > 1) {
                        save(config.copy(cards = config.cards.filterIndexed { i, _ -> i != cardIdx }))
                    }
                }

                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    WatchCardScreenPreview(card = card)
                }

                when (card) {
                    is WatchWidgetCard.FullView -> {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(CmfSurfaceLow.copy(alpha = 0.6f))
                                .padding(12.dp)
                        ) {
                            Text(
                                "Full-screen card (View #${card.viewId})",
                                fontFamily = InterFontFamily,
                                fontSize = 13.sp,
                                color = CmfOnSurface
                            )
                        }
                    }
                    is WatchWidgetCard.Composite -> {
                        card.items.forEachIndexed { itemIdx, item ->
                            val cost = WatchWidgetCatalog.slotCost(item.widgetId)
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(CmfSurfaceLow.copy(alpha = 0.65f))
                                    .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                WatchWidgetThumbnail(item = item, wide = cost >= 2)
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        WatchWidgetCatalog.describeItem(item),
                                        fontFamily = InterFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        color = CmfOnSurface
                                    )
                                    Text(
                                        "${WatchWidgetCatalog.styleLabel(item.widgetId)} · ${if (cost == 2) "2 slots" else "1 slot"}",
                                        fontFamily = InterFontFamily,
                                        fontSize = 11.sp,
                                        color = CmfOnSurfaceVariant
                                    )
                                }
                                SmallIcon(Icons.Outlined.KeyboardArrowUp, "Move tile up", enabled = itemIdx > 0) {
                                    val updatedItems = card.items.toMutableList().also { java.util.Collections.swap(it, itemIdx, itemIdx - 1) }
                                    val nextCards = config.cards.toMutableList().also { it[cardIdx] = card.copy(items = updatedItems) }
                                    save(config.copy(cards = nextCards))
                                }
                                SmallIcon(Icons.Outlined.KeyboardArrowDown, "Move tile down", enabled = itemIdx < card.items.lastIndex) {
                                    val updatedItems = card.items.toMutableList().also { java.util.Collections.swap(it, itemIdx, itemIdx + 1) }
                                    val nextCards = config.cards.toMutableList().also { it[cardIdx] = card.copy(items = updatedItems) }
                                    save(config.copy(cards = nextCards))
                                }
                                SmallIcon(Icons.Outlined.Delete, "Remove tile", enabled = card.items.size > 1) {
                                    val updatedItems = card.items.filterIndexed { j, _ -> j != itemIdx }
                                    val nextCards = config.cards.toMutableList().also { it[cardIdx] = card.copy(items = updatedItems) }
                                    save(config.copy(cards = nextCards))
                                }
                            }
                        }

                        val freeSlots = WatchWidgetCatalog.SLOTS_PER_CARD - WatchWidgetCatalog.slotsUsed(card.items)
                        if (freeSlots > 0 && card.items.size < 4) {
                            SecondaryButton(
                                text = "Add widget ($freeSlots slot${if (freeSlots == 1) "" else "s"} free)",
                                icon = Icons.Outlined.Add
                            ) {
                                addingToCardIndex = cardIdx
                            }
                        }
                    }
                }
            }
        }

        if (config.cards.size < WatchWidgetCatalog.MAX_CARDS) {
            item {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    SecondaryButton("Add widget card", icon = Icons.Outlined.Add) {
                        addingToCardIndex = config.cards.size
                    }
                }
            }
        }
    }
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
    val is24h = AppTimeFormat.is24Hour(context)
    val timeFormat = remember(is24h) { DateTimeFormatter.ofPattern(if (is24h) "HH:mm" else "h:mm a") }

    var timePickerState by remember { mutableStateOf<Pair<WatchAlarm?, (Int, Int) -> Unit>?>(null) }

    fun save(list: List<WatchAlarm>) = controller.saveAlarms(list, toast)

    fun pickTime(initial: WatchAlarm?, onPicked: (Int, Int) -> Unit) {
        timePickerState = initial to onPicked
    }

    timePickerState?.let { (initial, onPicked) ->
        CmfTimePickerPopup(
            title = if (initial == null) "New alarm" else "Edit alarm",
            initialHour = initial?.hour ?: 7,
            initialMinute = initial?.minute ?: 0,
            is24Hour = is24h,
            icon = Icons.Outlined.Alarm,
            onConfirm = { h, m ->
                timePickerState = null
                onPicked(h, m)
            },
            onDismiss = { timePickerState = null }
        )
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
                Box(Modifier.fillMaxWidth().cmfCard().padding(28.dp), contentAlignment = Alignment.Center) {
                    Text("No alarms", fontFamily = InterFontFamily, fontSize = 14.sp, color = CmfOnSurfaceVariant)
                }
            }
        }
        items(alarms.size) { index ->
            val alarm = alarms[index]
            Column(Modifier.fillMaxWidth().cmfCard().padding(horizontal = 18.dp, vertical = 14.dp)) {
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
                                .size(40.dp)
                                .clip(CircleShape)
                                .clickable { save(alarms.toMutableList().also { it[index] = alarm.copy(repeatDays = alarm.repeatDays xor bit) }) }
                                .semantics {
                                    contentDescription = dayName(bit)
                                    stateDescription = if (on) "Selected" else "Not selected"
                                    role = Role.Checkbox
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(Modifier.size(32.dp).clip(CircleShape).background(if (on) CmfPrimaryContainer else CmfSurfaceLow), contentAlignment = Alignment.Center) {
                                Text(label, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = if (on) Color.White else CmfOnSurfaceVariant)
                            }
                        }
                    }
                }
                Text(repeatSummary(alarm.repeatDays), fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurfaceVariant, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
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
                Box(Modifier.fillMaxWidth().cmfCard().padding(28.dp), contentAlignment = Alignment.Center) {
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
    val settings by controller.store.settings.collectAsState()
    val saved by controller.store.sports.collectAsState()
    val toast = rememberResultToast()
    var picking by remember { mutableStateOf(false) }
    val list = saved.orEmpty().map { CmfSport.fromId(it) }.filter { it != CmfSport.UNKNOWN }

    fun save(sports: List<CmfSport>) = controller.saveSports(sports.map { it.id }, toast)

    SettingsList(title = "Workouts on the watch", backLabel = "Watch settings", onBack = onBack, modifier = modifier) {
        item {
            Group {
                ToggleRow(
                    title = "Auto workout detection",
                    subtitle = "Prompt on watch when activity starts automatically",
                    value = settings.workoutDetection
                ) { controller.setWorkoutDetection(it, toast) }
            }
        }
        item {
            Footnote(
                "Choose which workouts the watch lists and in what order. Saving replaces the watch's list " +
                    "(up to ${WatchCommands.MAX_SPORTS})."
            )
        }
        if (saved == null) {
            item {
                Column(Modifier.fillMaxWidth().cmfCard().padding(20.dp)) {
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
        var sportQuery by remember { mutableStateOf("") }
        val available = CmfSport.selectable
            .filter { it !in list && (sportQuery.isBlank() || it.displayName.contains(sportQuery.trim(), ignoreCase = true)) }
            .groupBy { it.category }
        CmfPopupDialog(
            title = "Add workout",
            subtitle = "Choose an activity to sync onto your watch",
            icon = Icons.Outlined.FitnessCenter,
            showCloseButton = true,
            onDismissRequest = { picking = false },
            footer = {
                CmfDialogActions(confirmText = "Done", onConfirm = { picking = false })
            }
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(CmfPillShape)
                    .background(CmfSurfaceLow)
                    .border(1.dp, CmfOutlineVariant.copy(alpha = 0.45f), CmfPillShape)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.Search, null, tint = CmfOnSurfaceVariant, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    if (sportQuery.isEmpty()) Text("Filter workouts…", fontFamily = InterFontFamily, fontSize = 13.sp, color = CmfOnSurfaceVariant)
                    BasicTextField(
                        value = sportQuery,
                        onValueChange = { sportQuery = it },
                        singleLine = true,
                        textStyle = TextStyle(fontFamily = InterFontFamily, fontSize = 13.sp, color = CmfOnSurface),
                        cursorBrush = SolidColor(CmfPrimaryContainer),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            LazyColumn(Modifier.height(320.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                available.forEach { (category, sports) ->
                    item { GroupTitle(category.displayName) }
                    items(sports.size) { i ->
                        val sport = sports[i]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(CmfSurfaceLow)
                                .clickable {
                                    picking = false
                                    save(list + sport)
                                }
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(sport.displayName, fontFamily = InterFontFamily, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = CmfOnSurface, modifier = Modifier.weight(1f))
                            Icon(Icons.Outlined.Add, null, tint = CmfPrimary, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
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
    else -> DAY_LABELS.mapIndexedNotNull { index, (_, bit) ->
        if (days and bit != 0) listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")[index] else null
    }.joinToString(", ")
}

private fun dayName(bit: Int): String = when (bit) {
    WatchCommands.Days.MON -> "Monday"
    WatchCommands.Days.TUE -> "Tuesday"
    WatchCommands.Days.WED -> "Wednesday"
    WatchCommands.Days.THU -> "Thursday"
    WatchCommands.Days.FRI -> "Friday"
    WatchCommands.Days.SAT -> "Saturday"
    else -> "Sunday"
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
    CmfDetailScaffold(title = title, eyebrow = backLabel, backLabel = backLabel, onBack = onBack, modifier = modifier, content = content)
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
    Column(Modifier.fillMaxWidth().cmfCard(), content = content)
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
    dialogIcon: ImageVector = Icons.Outlined.Schedule,
    dialogTint: Color = CmfPrimaryContainer,
    helperForOption: ((T) -> String)? = null,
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
        Spacer(Modifier.width(8.dp))
        Row(
            modifier = Modifier
                .clip(CmfPillShape)
                .background(if (selected == null) CmfSurfaceLow else dialogTint.copy(alpha = 0.12f))
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                selected?.let(label) ?: "Watch default",
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = if (selected == null) CmfOnSurfaceVariant else dialogTint
            )
            Spacer(Modifier.width(2.dp))
            Icon(
                Icons.Outlined.ChevronRight,
                null,
                tint = if (selected == null) CmfOnSurfaceVariant else dialogTint,
                modifier = Modifier.size(15.dp)
            )
        }
    }

    if (open) {
        CmfOptionPickerPopup(
            title = title,
            subtitle = subtitle,
            icon = dialogIcon,
            iconTint = dialogTint,
            options = options,
            selected = selected,
            label = label,
            helperForOption = helperForOption,
            onConfirm = { picked ->
                open = false
                if (picked != selected) onSelect(picked)
            },
            onDismiss = { open = false }
        )
    }
}

@Composable
private fun PrimaryButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(CmfPillShape)
            .background(if (enabled) CmfPrimaryContainer else CmfPrimaryContainer.copy(alpha = 0.45f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 12.dp)
    ) {
        Text(
            text,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            color = if (enabled) Color.White else Color.White.copy(alpha = 0.75f)
        )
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

// ----------------------------------------------------------------------------------------
// Weather
// ----------------------------------------------------------------------------------------

@Composable
private fun WeatherSettings(connected: Boolean, onBack: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val controller = remember { WatchFeatureController.getInstance(context) }
    val settings by controller.store.settings.collectAsState()
    val location by controller.store.weatherLocation.collectAsState()
    val status by controller.store.weatherStatus.collectAsState()
    val scope = rememberCoroutineScope()
    val toast = rememberResultToast()

    var syncing by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<WeatherLocation>>(emptyList()) }
    var searchError by remember { mutableStateOf<String?>(null) }

    SettingsList(title = "Weather", backLabel = "Watch settings", onBack = onBack, modifier = modifier) {
        item { ConnectionNote(connected) }

        item {
            Group {
                ToggleRow(
                    title = "Weather on watch",
                    subtitle = "Syncs current weather, 7-day forecast, 24h outlook, and sunrise/sunset",
                    value = settings.weatherEnabled
                ) { controller.setWeatherEnabled(it, toast) }
            }
        }

        item {
            Column(Modifier.fillMaxWidth().cmfCard().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    location?.let { "${it.name}${if (it.subtitle.isNotBlank()) " · ${it.subtitle}" else ""}" } ?: "City not set yet (auto-detect on sync)",
                    fontFamily = HeadlineFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = CmfOnSurface
                )
                status?.let { s ->
                    if (s.locationName.isNotBlank()) {
                        val tempMetric = settings.effectiveTemperatureMetric()
                        Text(
                            "${AppUnits.formatTemp(s.tempC, tempMetric)} · ${s.conditionLabel} (H ${AppUnits.formatTemp(s.maxTempC, tempMetric, includeUnit = false)} / L ${AppUnits.formatTemp(s.minTempC, tempMetric, includeUnit = false)})",
                            fontFamily = InterFontFamily,
                            fontSize = 14.sp,
                            color = CmfOnSurfaceVariant
                        )
                    }
                    s.error?.let { err ->
                        Text(err, fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfError)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton(
                        text = if (syncing) "Syncing…" else "Sync now",
                        icon = Icons.Outlined.Refresh,
                        enabled = connected && !syncing
                    ) {
                        syncing = true
                        controller.syncWeatherNow { ok ->
                            syncing = false
                            if (ok) Toast.makeText(context, "Weather sent to watch", Toast.LENGTH_SHORT).show()
                        }
                    }
                    SecondaryButton(
                        text = "Auto-detect",
                        icon = Icons.Outlined.MyLocation,
                        enabled = !syncing
                    ) {
                        syncing = true
                        controller.setWeatherLocation(null) {
                            syncing = false
                            toast(it)
                        }
                    }
                }
            }
        }

        item { GroupTitle("Choose city") }
        item {
            Column(Modifier.fillMaxWidth().cmfCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(CmfPillShape)
                        .background(CmfSurfaceLowest)
                        .border(1.dp, CmfOutlineVariant.copy(alpha = 0.5f), CmfPillShape)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.Search, null, tint = CmfOnSurfaceVariant, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f)) {
                        if (query.isEmpty()) Text("Search city name (e.g. Bengaluru)", fontFamily = InterFontFamily, fontSize = 14.sp, color = CmfOnSurfaceVariant)
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = TextStyle(fontFamily = InterFontFamily, fontSize = 14.sp, color = CmfOnSurface),
                            cursorBrush = SolidColor(CmfPrimaryContainer),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (searching) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = CmfPrimaryContainer)
                    } else {
                        TextButton(
                            enabled = query.trim().length >= 2,
                            onClick = {
                                searching = true
                                searchError = null
                                scope.launch {
                                    runCatching { WeatherSync.searchCities(query) }
                                        .onSuccess {
                                            searchResults = it
                                            if (it.isEmpty()) searchError = "No matching cities found."
                                        }
                                        .onFailure { searchError = "Search failed. Check internet connection." }
                                    searching = false
                                }
                            }
                        ) { Text("Search") }
                    }
                }
                searchError?.let { Text(it, fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfError) }
                searchResults.forEachIndexed { idx, city ->
                    if (idx > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(CmfOutlineVariant.copy(alpha = 0.35f)))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                syncing = true
                                controller.setWeatherLocation(city) { ok ->
                                    syncing = false
                                    if (ok) Toast.makeText(context, "Weather set to ${city.name}", Toast.LENGTH_SHORT).show()
                                    else toast(false)
                                }
                            }
                            .padding(vertical = 10.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(city.name, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = CmfOnSurface)
                            if (city.subtitle.isNotBlank()) {
                                Text(city.subtitle, fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurfaceVariant)
                            }
                        }
                        if (location?.name == city.name && location?.latitude == city.latitude) {
                            Text("Selected", fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = CmfPrimary)
                        }
                    }
                }
            }
        }

        item { Footnote("Forecast and air quality data provided by Open-Meteo.") }
    }
}

// ----------------------------------------------------------------------------------------
// World clock
// ----------------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorldClockSettings(connected: Boolean, onBack: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val controller = remember { WatchFeatureController.getInstance(context) }
    val selectedIds by controller.store.worldClockCities.collectAsState()
    val toast = rememberResultToast()
    val is24h = AppTimeFormat.is24Hour(context)
    val now = remember(selectedIds) { Instant.now() }

    var query by remember { mutableStateOf("") }
    val filteredCities = remember(query) { WorldClockCatalog.search(query) }
    val popular = remember { WorldClockCatalog.popularCities() }

    fun save(ids: List<Int>) = controller.saveWorldClockCities(ids, toast)

    SettingsList(title = "World clock", backLabel = "Watch settings", onBack = onBack, modifier = modifier) {
        item { ConnectionNote(connected) }
        item {
            Footnote(
                "Cities you add here sync to your watch's World Clock app (up to ${WatchCommands.MAX_WORLD_CLOCK_CITIES} cities) " +
                    "along with local daylight-saving rules."
            )
        }

        if (selectedIds.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().cmfCard().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(
                        "No world clock cities added yet",
                        fontFamily = InterFontFamily,
                        fontSize = 14.sp,
                        color = CmfOnSurfaceVariant
                    )
                }
            }
        } else {
            item { GroupTitle("On your watch (${selectedIds.size}/${WatchCommands.MAX_WORLD_CLOCK_CITIES})") }
            items(selectedIds.size) { idx ->
                val city = WorldClockCatalog.byId(selectedIds[idx]) ?: return@items
                Row(
                    Modifier.fillMaxWidth().cmfCard().padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(city.name, fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = CmfOnSurface)
                        Text(
                            WorldClockCatalog.formatRelativeOffset(city, now),
                            fontFamily = InterFontFamily,
                            fontSize = 12.sp,
                            color = CmfOnSurfaceVariant
                        )
                    }
                    Text(
                        WorldClockCatalog.formatLocalTime(city, is24h, now),
                        fontFamily = HeadlineFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = CmfPrimary
                    )
                    Spacer(Modifier.width(8.dp))
                    if (idx > 0) {
                        Icon(
                            Icons.Outlined.KeyboardArrowUp,
                            contentDescription = "Move up",
                            tint = CmfOnSurfaceVariant,
                            modifier = Modifier.size(34.dp).clip(CircleShape).clickable {
                                val next = selectedIds.toMutableList()
                                next[idx] = next[idx - 1].also { next[idx - 1] = next[idx] }
                                save(next)
                            }.padding(6.dp)
                        )
                    }
                    if (idx < selectedIds.lastIndex) {
                        Icon(
                            Icons.Outlined.KeyboardArrowDown,
                            contentDescription = "Move down",
                            tint = CmfOnSurfaceVariant,
                            modifier = Modifier.size(34.dp).clip(CircleShape).clickable {
                                val next = selectedIds.toMutableList()
                                next[idx] = next[idx + 1].also { next[idx + 1] = next[idx] }
                                save(next)
                            }.padding(6.dp)
                        )
                    }
                    Icon(
                        Icons.Outlined.Delete,
                        contentDescription = "Remove city",
                        tint = CmfOnSurfaceVariant,
                        modifier = Modifier.size(34.dp).clip(CircleShape).clickable {
                            save(selectedIds.filterNot { it == city.id })
                        }.padding(6.dp)
                    )
                }
            }
        }

        item { GroupTitle("Quick add") }
        item {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                popular.forEach { city ->
                    val added = city.id in selectedIds
                    Row(
                        Modifier
                            .clip(CmfPillShape)
                            .background(if (added) CmfPrimaryContainer.copy(alpha = 0.14f) else CmfSurfaceLowest)
                            .border(1.dp, if (added) CmfPrimaryContainer else CmfOutlineVariant.copy(alpha = 0.5f), CmfPillShape)
                            .clickable {
                                if (added) save(selectedIds - city.id)
                                else if (selectedIds.size < WatchCommands.MAX_WORLD_CLOCK_CITIES) save(selectedIds + city.id)
                                else Toast.makeText(context, "Maximum 20 cities on watch.", Toast.LENGTH_SHORT).show()
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (added) {
                            Icon(Icons.Outlined.Check, null, tint = CmfPrimary, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(
                            city.name,
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 13.sp,
                            color = if (added) CmfPrimary else CmfOnSurface
                        )
                    }
                }
            }
        }

        item { GroupTitle("All cities (${filteredCities.size})") }
        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(CmfPillShape)
                    .background(CmfSurfaceLowest)
                    .border(1.dp, CmfOutlineVariant.copy(alpha = 0.5f), CmfPillShape)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.Search, null, tint = CmfOnSurfaceVariant, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text("Filter 125 watch cities (e.g. Tokyo)", fontFamily = InterFontFamily, fontSize = 14.sp, color = CmfOnSurfaceVariant)
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(fontFamily = InterFontFamily, fontSize = 14.sp, color = CmfOnSurface),
                        cursorBrush = SolidColor(CmfPrimaryContainer),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        items(filteredCities, key = { it.id }) { city ->
            val added = city.id in selectedIds
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(CmfSurfaceLowest)
                    .clickable {
                        if (added) {
                            save(selectedIds - city.id)
                        } else if (selectedIds.size < WatchCommands.MAX_WORLD_CLOCK_CITIES) {
                            save(selectedIds + city.id)
                        } else {
                            Toast.makeText(context, "Maximum 20 cities on watch.", Toast.LENGTH_SHORT).show()
                        }
                    }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(city.name, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = CmfOnSurface)
                    Text(
                        "${WorldClockCatalog.formatLocalTime(city, is24h, now)} · ${WorldClockCatalog.formatRelativeOffset(city, now)}",
                        fontFamily = InterFontFamily,
                        fontSize = 12.sp,
                        color = CmfOnSurfaceVariant
                    )
                }
                if (added) {
                    Text("Added", fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = CmfPrimary)
                } else {
                    Icon(Icons.Outlined.Add, contentDescription = "Add city", tint = CmfOnSurfaceVariant, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

// ----------------------------------------------------------------------------------------
// Event / To-Do reminders (0x9072)
// ----------------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskReminderSettings(connected: Boolean, onBack: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val controller = remember { WatchFeatureController.getInstance(context) }
    val reminders by controller.store.taskReminders.collectAsState()
    val toast = rememberResultToast()
    val is24h = AppTimeFormat.is24Hour(context)
    val timeFormat = remember(is24h) { DateTimeFormatter.ofPattern(if (is24h) "HH:mm" else "h:mm a") }
    val dateFormat = remember { DateTimeFormatter.ofPattern("MMM d, yyyy") }

    var editing by remember { mutableStateOf<WatchTaskReminder?>(null) }
    var reminderDatePicker by remember { mutableStateOf<Pair<LocalDate, (LocalDate) -> Unit>?>(null) }
    var reminderTimePicker by remember { mutableStateOf<Triple<Int, Int, (Int, Int) -> Unit>?>(null) }

    fun save(list: List<WatchTaskReminder>) = controller.saveTaskReminders(list, toast)

    reminderDatePicker?.let { (initial, onPicked) ->
        CmfDatePickerPopup(
            initialDate = initial,
            onConfirm = { picked ->
                reminderDatePicker = null
                onPicked(picked)
            },
            onDismiss = { reminderDatePicker = null }
        )
    }

    reminderTimePicker?.let { (ih, im, onPicked) ->
        CmfTimePickerPopup(
            title = "Reminder time",
            initialHour = ih,
            initialMinute = im,
            is24Hour = is24h,
            icon = Icons.Outlined.EventNote,
            onConfirm = { nh, nm ->
                reminderTimePicker = null
                onPicked(nh, nm)
            },
            onDismiss = { reminderTimePicker = null }
        )
    }

    editing?.let { draft ->
        var title by remember(draft.id) { mutableStateOf(draft.title) }
        var day by remember(draft.id) { mutableStateOf(LocalDate.ofEpochDay(draft.epochDay)) }
        var hour by remember(draft.id) { mutableStateOf(draft.hour) }
        var minute by remember(draft.id) { mutableStateOf(draft.minute) }
        var repeatMode by remember(draft.id) { mutableStateOf(draft.repeatMode) }
        var daysMask by remember(draft.id) { mutableStateOf(draft.repeatDaysMask) }

        val repeatOptions = listOf(
            WatchCommands.ReminderRepeat.ONCE to "Once",
            WatchCommands.ReminderRepeat.DAILY to "Daily",
            WatchCommands.ReminderRepeat.WEEKLY to "Weekly",
            WatchCommands.ReminderRepeat.MONTHLY to "Monthly",
            WatchCommands.ReminderRepeat.YEARLY to "Yearly",
            WatchCommands.ReminderRepeat.CUSTOM_WEEKDAYS to "Custom"
        )

        val utf8Bytes = title.toByteArray(Charsets.UTF_8).size
        CmfPopupDialog(
            title = if (reminders.any { it.id == draft.id }) "Edit reminder" else "New reminder",
            subtitle = "Synced to your watch's Reminders app",
            icon = Icons.Outlined.EventNote,
            onDismissRequest = { editing = null },
            footer = {
                CmfDialogActions(
                    confirmText = "Save",
                    confirmEnabled = title.trim().isNotEmpty(),
                    onConfirm = {
                        val updated = draft.copy(
                            title = title.trim(),
                            epochDay = day.toEpochDay(),
                            hour = hour,
                            minute = minute,
                            repeatMode = repeatMode,
                            repeatDaysMask = if (repeatMode == WatchCommands.ReminderRepeat.CUSTOM_WEEKDAYS) daysMask else 0
                        )
                        val exists = reminders.any { it.id == updated.id }
                        save(if (exists) reminders.map { if (it.id == updated.id) updated else it } else reminders + updated)
                        editing = null
                    },
                    dismissText = "Cancel",
                    onDismiss = { editing = null }
                )
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(CmfSurfaceLow)
                        .border(1.dp, CmfOutlineVariant.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    if (title.isEmpty()) Text("What do you want to be reminded of?", fontFamily = InterFontFamily, fontSize = 14.sp, color = CmfOnSurfaceVariant)
                    BasicTextField(
                        value = title,
                        onValueChange = { if (it.toByteArray(Charsets.UTF_8).size <= WatchCommands.MAX_TASK_REMINDER_BYTES) title = it },
                        maxLines = 3,
                        textStyle = TextStyle(fontFamily = InterFontFamily, fontSize = 14.sp, color = CmfOnSurface),
                        cursorBrush = SolidColor(CmfPrimaryContainer),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Text(
                    "$utf8Bytes / ${WatchCommands.MAX_TASK_REMINDER_BYTES} bytes",
                    fontFamily = InterFontFamily,
                    fontSize = 11.sp,
                    color = CmfOnSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton(day.format(dateFormat), icon = Icons.Outlined.CalendarMonth) {
                        reminderDatePicker = day to { day = it }
                    }
                    SecondaryButton(LocalTime.of(hour, minute).format(timeFormat), icon = Icons.Outlined.Schedule) {
                        reminderTimePicker = Triple(hour, minute) { nh, nm -> hour = nh; minute = nm }
                    }
                }
                Text("Repeat", fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = CmfOnSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeatOptions.forEach { (mode, label) ->
                        val selected = repeatMode == mode
                        Box(
                            Modifier
                                .clip(CmfPillShape)
                                .background(if (selected) CmfPrimaryContainer else CmfSurfaceLow)
                                .clickable { repeatMode = mode }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(label, fontFamily = InterFontFamily, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (selected) Color.White else CmfOnSurfaceVariant)
                        }
                    }
                }
                if (repeatMode == WatchCommands.ReminderRepeat.CUSTOM_WEEKDAYS) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DAY_LABELS.forEach { (label, bit) ->
                            val on = daysMask and bit != 0
                            Box(
                                Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .clickable { daysMask = daysMask xor bit }
                                    .semantics {
                                        contentDescription = dayName(bit)
                                        stateDescription = if (on) "Selected" else "Not selected"
                                        role = Role.Checkbox
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Box(Modifier.size(32.dp).clip(CircleShape).background(if (on) CmfPrimaryContainer else CmfSurfaceLow), contentAlignment = Alignment.Center) {
                                    Text(label, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = if (on) Color.White else CmfOnSurfaceVariant)
                                }
                            }
                        }
                    }
                    Text(repeatSummary(daysMask), fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurfaceVariant)
                }
            }
        }
    }

    SettingsList(title = "Reminders", backLabel = "Watch settings", onBack = onBack, modifier = modifier) {
        item { ConnectionNote(connected) }
        item {
            Footnote(
                "These sync directly to your watch's Reminders app (up to ${WatchCommands.MAX_TASK_REMINDERS} reminders). " +
                    "Saving replaces the reminder list on the watch."
            )
        }
        if (reminders.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().cmfCard().padding(28.dp), contentAlignment = Alignment.Center) {
                    Text("No reminders yet", fontFamily = InterFontFamily, fontSize = 14.sp, color = CmfOnSurfaceVariant)
                }
            }
        }
        items(reminders, key = { it.id }) { item ->
            val date = LocalDate.ofEpochDay(item.epochDay)
            val time = LocalTime.of(item.hour.coerceIn(0, 23), item.minute.coerceIn(0, 59))
            val repeatLabel = when (item.repeatMode) {
                WatchCommands.ReminderRepeat.DAILY -> "Daily"
                WatchCommands.ReminderRepeat.WEEKLY -> "Weekly"
                WatchCommands.ReminderRepeat.MONTHLY -> "Monthly"
                WatchCommands.ReminderRepeat.YEARLY -> "Yearly"
                WatchCommands.ReminderRepeat.CUSTOM_WEEKDAYS -> repeatSummary(item.repeatDaysMask)
                else -> "Once"
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .cmfCard()
                    .clickable { editing = item }
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        item.title,
                        fontFamily = HeadlineFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = if (item.enabled) CmfOnSurface else CmfOnSurfaceVariant
                    )
                    Text(
                        "${date.format(dateFormat)} · ${time.format(timeFormat)} · $repeatLabel",
                        fontFamily = InterFontFamily,
                        fontSize = 12.sp,
                        color = CmfOnSurfaceVariant
                    )
                }
                Icon(
                    Icons.Outlined.Delete,
                    contentDescription = "Delete reminder",
                    tint = CmfOnSurfaceVariant,
                    modifier = Modifier.size(38.dp).clip(CircleShape).clickable {
                        save(reminders.filterNot { it.id == item.id })
                    }.padding(8.dp)
                )
                Spacer(Modifier.width(4.dp))
                CmfSwitch(item.enabled) { on ->
                    save(reminders.map { if (it.id == item.id) it.copy(enabled = on) else it })
                }
            }
        }
        item {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (reminders.size < WatchCommands.MAX_TASK_REMINDERS) {
                    SecondaryButton("Add reminder", icon = Icons.Outlined.Add) {
                        val nextId = ((1..255).firstOrNull { cand -> reminders.none { it.id == cand } }) ?: (reminders.size + 1)
                        val nowTime = LocalTime.now().plusHours(1)
                        editing = WatchTaskReminder(
                            id = nextId,
                            title = "",
                            epochDay = LocalDate.now().toEpochDay(),
                            hour = nowTime.hour,
                            minute = 0
                        )
                    }
                } else {
                    Footnote("Maximum ${WatchCommands.MAX_TASK_REMINDERS} reminders reached.")
                }
            }
        }
    }
}

// ----------------------------------------------------------------------------------------
// Women's health / cycle tracking (0x9071)
// ----------------------------------------------------------------------------------------

@Composable
private fun WomensHealthSettings(connected: Boolean, onBack: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val controller = remember { WatchFeatureController.getInstance(context) }
    val saved by controller.store.womensHealth.collectAsState()
    val toast = rememberResultToast()

    val config = saved ?: WomensHealthConfig(enabled = false)
    val startDate = LocalDate.ofEpochDay(config.lastPeriodStartEpochDay)
    val endDate = config.markEndEpochDay?.let(LocalDate::ofEpochDay)
    val dateFmt = remember { DateTimeFormatter.ofPattern("MMM d, yyyy") }

    var datePickerRequest by remember { mutableStateOf<Pair<LocalDate, (LocalDate) -> Unit>?>(null) }

    fun save(next: WomensHealthConfig) = controller.saveWomensHealth(next, toast)

    fun pickDate(initial: LocalDate, onPicked: (LocalDate) -> Unit) {
        datePickerRequest = initial to onPicked
    }

    datePickerRequest?.let { (initial, onPicked) ->
        CmfDatePickerPopup(
            initialDate = initial,
            onConfirm = { picked ->
                datePickerRequest = null
                onPicked(picked)
            },
            onDismiss = { datePickerRequest = null }
        )
    }

    SettingsList(title = "Women's health", backLabel = "Watch settings", onBack = onBack, modifier = modifier) {
        item { ConnectionNote(connected) }

        item {
            val today = LocalDate.now()
            val nextPeriod = config.nextPeriodStartDate(today)
            val daysUntil = java.time.temporal.ChronoUnit.DAYS.between(today, nextPeriod).toInt().coerceAtLeast(0)
            Column(Modifier.fillMaxWidth().cmfCard().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    if (saved != null && config.enabled) config.currentPhaseLabel(today) else "Set up cycle tracking",
                    fontFamily = HeadlineFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    color = CmfOnSurface
                )
                Text(
                    if (saved != null && config.enabled) {
                        "Last period started ${startDate.format(dateFmt)}" +
                            (endDate?.let { " (ended ${it.format(dateFmt)})" } ?: "") +
                            " · Next expected ${nextPeriod.format(dateFmt)} (in $daysUntil d)"
                    } else {
                        "Enter your last period start date and cycle length so the watch's Women's Health app can display cycle predictions and reminders."
                    },
                    fontFamily = InterFontFamily,
                    fontSize = 13.sp,
                    color = CmfOnSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("Log start today") {
                        save(
                            config.copy(
                                enabled = true,
                                lastPeriodStartEpochDay = today.toEpochDay(),
                                markEndEpochDay = null
                            )
                        )
                    }
                    SecondaryButton("Pick start date") {
                        pickDate(startDate) { picked ->
                            save(
                                config.copy(
                                    enabled = true,
                                    lastPeriodStartEpochDay = picked.toEpochDay(),
                                    markEndEpochDay = config.markEndEpochDay?.takeIf { it >= picked.toEpochDay() }
                                )
                            )
                        }
                    }
                }
                if (saved != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryButton(if (endDate != null) "End: ${endDate.format(dateFmt)}" else "Log period end") {
                            pickDate(endDate ?: startDate.plusDays((config.periodLengthDays - 1).coerceAtLeast(1).toLong())) { picked ->
                                val clamped = if (picked.isBefore(startDate)) startDate else picked
                                save(config.copy(enabled = true, markEndEpochDay = clamped.toEpochDay()))
                            }
                        }
                        if (endDate != null) {
                            SecondaryButton("Clear end") {
                                save(config.copy(markEndEpochDay = null))
                            }
                        }
                    }
                }
            }
        }

        item { GroupTitle("Cycle settings") }
        item {
            Group {
                ToggleRow(
                    title = "Enable on watch",
                    subtitle = "Sync predictions and cycle calendar to the watch",
                    value = config.enabled
                ) { save(config.copy(enabled = it)) }
                Divider()
                ChoiceRow(
                    title = "Period length",
                    subtitle = "Typical number of bleeding days",
                    options = (2..10).toList(),
                    selected = config.periodLengthDays,
                    label = { "$it days" }
                ) { save(config.copy(enabled = true, periodLengthDays = it)) }
                Divider()
                ChoiceRow(
                    title = "Cycle length",
                    subtitle = "Days from the start of one period to the next",
                    options = listOf(21, 23, 24, 25, 26, 27, 28, 29, 30, 31, 32, 34, 35, 38, 40),
                    selected = config.cycleLengthDays,
                    label = { "$it days" }
                ) { save(config.copy(enabled = true, cycleLengthDays = it)) }
            }
        }

        item { GroupTitle("Watch notifications") }
        item {
            val dayBeforeLabel: (Int) -> String = { if (it == 0) "On the day" else "$it day${if (it == 1) "" else "s"} before" }
            val dayOptions = listOf(0, 1, 2, 3, 5)
            Group {
                ToggleRow(
                    title = "Cycle alerts on watch",
                    subtitle = "Show reminders directly on your wrist",
                    value = config.notificationsEnabled
                ) { save(config.copy(enabled = true, notificationsEnabled = it)) }
                if (config.notificationsEnabled) {
                    Divider()
                    ToggleRow("Period start reminder", null, config.periodStartAlert) {
                        save(config.copy(enabled = true, periodStartAlert = it))
                    }
                    if (config.periodStartAlert) {
                        ChoiceRow("Remind before period", null, dayOptions, config.periodStartDaysBefore, dayBeforeLabel, indent = true) {
                            save(config.copy(enabled = true, periodStartDaysBefore = it))
                        }
                    }
                    Divider()
                    ToggleRow("Ovulation day reminder", null, config.ovulationAlert) {
                        save(config.copy(enabled = true, ovulationAlert = it))
                    }
                    if (config.ovulationAlert) {
                        ChoiceRow("Remind before ovulation", null, dayOptions, config.ovulationDaysBefore, dayBeforeLabel, indent = true) {
                            save(config.copy(enabled = true, ovulationDaysBefore = it))
                        }
                    }
                    Divider()
                    ToggleRow("Fertile window reminder", null, config.fertileWindowAlert) {
                        save(config.copy(enabled = true, fertileWindowAlert = it))
                    }
                    if (config.fertileWindowAlert) {
                        ChoiceRow("Remind before fertile window", null, dayOptions, config.fertileWindowDaysBefore, dayBeforeLabel, indent = true) {
                            save(config.copy(enabled = true, fertileWindowDaysBefore = it))
                        }
                    }
                }
            }
        }
    }
}
