package com.cmfwatch.companion.ui.vitals

import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.TrackChanges
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cmfwatch.companion.R
import com.cmfwatch.companion.domain.algorithms.HeartAnomalyConfidence
import com.cmfwatch.companion.domain.algorithms.HeartAnomalyDetector
import com.cmfwatch.companion.domain.algorithms.HeartAnomalyKind
import com.cmfwatch.companion.domain.algorithms.HeartAnomalySensitivity
import com.cmfwatch.companion.domain.algorithms.HeartAnomalyStatus
import com.cmfwatch.companion.domain.models.DashboardSummary
import com.cmfwatch.companion.features.AppTimeFormat
import com.cmfwatch.companion.features.HeartAlerts
import com.cmfwatch.companion.features.WatchFeatureController
import com.cmfwatch.companion.storage.UserGoalStore
import com.cmfwatch.companion.ui.components.CmfDetailScaffold
import com.cmfwatch.companion.ui.components.CmfOptionPickerPopup
import com.cmfwatch.companion.ui.components.CmfPillShape
import com.cmfwatch.companion.ui.components.CmfSectionLabel
import com.cmfwatch.companion.ui.components.CmfSegmented
import com.cmfwatch.companion.ui.components.CmfStatusPill
import com.cmfwatch.companion.ui.components.cmfCard
import com.cmfwatch.companion.ui.theme.CmfPrimaryContainer
import com.cmfwatch.companion.ui.theme.CmfBackground
import com.cmfwatch.companion.ui.theme.CmfError
import com.cmfwatch.companion.ui.theme.CmfOnSurface
import com.cmfwatch.companion.ui.theme.CmfOnSurfaceVariant
import com.cmfwatch.companion.ui.theme.CmfOutlineVariant
import com.cmfwatch.companion.ui.theme.CmfPrimary
import com.cmfwatch.companion.ui.theme.CmfSecondaryContainer
import com.cmfwatch.companion.ui.theme.CmfSurfaceLow
import com.cmfwatch.companion.ui.theme.CmfSurfaceLowest
import com.cmfwatch.companion.ui.theme.CmfTertiary
import com.cmfwatch.companion.ui.theme.CmfTertiaryContainer
import com.cmfwatch.companion.ui.theme.HeadlineFontFamily
import com.cmfwatch.companion.ui.theme.InterFontFamily
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

/** The vitals that share this detail layout. */
enum class Vital(val title: String, val unit: String, val icon: ImageVector) {
    HEART_RATE("Heart Rate", "bpm", Icons.Filled.Favorite),
    SPO2("Blood Oxygen", "%", Icons.Filled.WaterDrop),
    STRESS("Stress", "", Icons.Filled.SelfImprovement);

    val color: Color
        @Composable get() = when (this) {
            HEART_RATE -> CmfError
            SPO2 -> CmfSecondaryContainer
            STRESS -> CmfTertiary
        }
}

fun stressLevel(score: Int): String = when {
    score < 30 -> "Relaxed"
    score < 60 -> "Normal"
    score < 80 -> "Medium"
    else -> "High"
}

private data class Reading(val time: Instant, val value: Int, val note: String?)

/**
 * One screen for heart rate, blood oxygen and stress: pick Day / Week / Month, step back in time,
 * tap a bar for that hour or day, then the numbers and the individual readings underneath.
 * Everything shown comes straight from the watch's readings.
 */
@Composable
fun VitalDetailScreen(
    vital: Vital,
    summary: DashboardSummary,
    backLabel: String,
    onBack: () -> Unit,
    onOpenWatchSettings: () -> Unit,
    onOpenEmergencySos: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val is24h = AppTimeFormat.is24Hour(context)
    val controller = remember { WatchFeatureController.getInstance(context) }
    val watchSettings by controller.store.settings.collectAsState()
    val goalVersion by UserGoalStore.version.collectAsState()
    val goals = remember(context, goalVersion) { UserGoalStore(context).getGoals() }
    val sendToast: (Boolean) -> Unit = remember(context) {
        { sent ->
            if (!sent) Toast.makeText(context, "Saved. Will sync when your watch connects.", Toast.LENGTH_SHORT).show()
        }
    }
    var pickingGoalType by remember { mutableStateOf<String?>(null) }
    var pickingSensitivity by remember { mutableStateOf(false) }
    val zone = remember { ZoneId.systemDefault() }
    var period by rememberSaveable { mutableStateOf(Period.DAY) }
    var offset by rememberSaveable(period) { mutableIntStateOf(0) }
    var selected by remember(period, offset) { mutableStateOf<Int?>(null) }
    var showAllReadings by rememberSaveable(period, offset, selected) { mutableStateOf(false) }
    val window = remember(period, offset, is24h) { Window.of(period, offset, zone, is24h = is24h) }

    val all: List<Reading> = remember(vital, summary.hrSamplesAll, summary.spo2All, summary.stressAll) {
        when (vital) {
            Vital.HEART_RATE -> summary.hrSamplesAll.map { Reading(it.timestamp, it.bpm, if (it.opcode == "0x00E0") "Workout" else null) }
            Vital.SPO2 -> summary.spo2All.map { Reading(it.timestamp, it.percentage, null) }
            Vital.STRESS -> summary.stressAll.map { Reading(it.timestamp, it.score, stressLevel(it.score)) }
        }
    }
    val inWindow = remember(all, window) { all.filter { !it.time.isBefore(window.start) && it.time.isBefore(window.end) } }
    val buckets = remember(inWindow, window) { window.aggregate(inWindow, zone, { it.time }, { it.value.toFloat() }) }
    val focus = selected?.let { i -> inWindow.filter { window.bucketOf(it.time, zone) == i } } ?: inWindow
    val timeFmt = remember(is24h) { DateTimeFormatter.ofPattern(if (is24h) "HH:mm" else "h:mm a", Locale.getDefault()) }
    val dayFmt = remember { DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()) }

    CmfDetailScaffold(
        title = when (vital) {
            Vital.HEART_RATE -> stringResource(R.string.vital_heart_rate)
            Vital.SPO2 -> stringResource(R.string.vital_blood_oxygen)
            Vital.STRESS -> stringResource(R.string.vital_stress)
        },
        eyebrow = backLabel,
        backLabel = backLabel,
        onBack = onBack,
        modifier = modifier,
        titleTrailing = {
            Box(Modifier.padding(bottom = 6.dp).size(36.dp).clip(CircleShape).background(vital.color.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                Icon(vital.icon, null, tint = vital.color, modifier = Modifier.size(20.dp))
            }
        }
    ) {
        item {
            val dayLbl = stringResource(R.string.vitals_range_day)
            val weekLbl = stringResource(R.string.vitals_range_week)
            val monthLbl = stringResource(R.string.vitals_range_month)
            CmfSegmented(
                options = Period.entries,
                selected = period,
                label = { when (it) { Period.DAY -> dayLbl; Period.WEEK -> weekLbl; Period.MONTH -> monthLbl } },
                onSelect = { period = it }
            )
        }

        // Headline + chart
        item {
            Column(Modifier.fillMaxWidth().cmfCard().padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ArrowButton(Icons.Filled.ChevronLeft, stringResource(R.string.common_earlier), enabled = true) { offset-- }
                    Text(
                        window.title, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                        color = CmfOnSurface, textAlign = TextAlign.Center, modifier = Modifier.weight(1f)
                    )
                    ArrowButton(Icons.Filled.ChevronRight, stringResource(R.string.common_later), enabled = offset < 0) { offset++ }
                }
                Spacer(Modifier.height(14.dp))

                val caption: String
                val big: String?
                val unit: String
                when {
                    focus.isEmpty() -> { caption = stringResource(R.string.vital_no_readings); big = null; unit = "" }
                    selected != null -> {
                        caption = if (window.period == Period.DAY) {
                            "${Window.hourLabel(selected!!, is24h)} – ${Window.hourLabel((selected!! + 1) % 24, is24h)}"
                        } else window.days[selected!!].format(dayFmt)
                        big = rangeText(focus); unit = vital.unit
                    }
                    vital == Vital.HEART_RATE -> { caption = stringResource(R.string.vital_range); big = rangeText(focus); unit = vital.unit }
                    else -> { caption = stringResource(R.string.vital_average); big = focus.map { it.value }.average().toInt().toString(); unit = vital.unit.ifEmpty { stressLevel(focus.map { it.value }.average().toInt()) } }
                }
                Text(caption.uppercase(Locale.getDefault()), fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, letterSpacing = 0.6.sp, color = CmfOnSurfaceVariant)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(big ?: "--", fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold, fontSize = 40.sp, color = CmfOnSurface)
                    if (big != null && unit.isNotEmpty()) {
                        Spacer(Modifier.width(6.dp))
                        Text(unit, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = CmfOnSurfaceVariant, modifier = Modifier.padding(bottom = 7.dp))
                    }
                }
                Text(
                    when {
                        selected != null -> stringResource(R.string.vital_tap_clear, focus.size)
                        inWindow.isEmpty() -> emptyHint(vital)
                        else -> stringResource(R.string.vital_tap_details, inWindow.size)
                    },
                    fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))
                RangeBars(
                    buckets = buckets.map { a -> a?.let { it.min to it.max } },
                    labels = window.labels,
                    color = vital.color,
                    selected = selected,
                    floorValue = when (vital) { Vital.SPO2 -> 80f; Vital.STRESS -> 0f; Vital.HEART_RATE -> null },
                    ceilValue = when (vital) { Vital.SPO2 -> 100f; Vital.STRESS -> 100f; Vital.HEART_RATE -> null },
                    onSelect = { i -> selected = if (selected == i || buckets.getOrNull(i) == null) null else i }
                )
            }
        }

        // Numbers
        if (focus.isNotEmpty()) {
            item {
                val values = focus.map { it.value }
                Column(Modifier.fillMaxWidth().cmfCard().padding(horizontal = 18.dp, vertical = 8.dp)) {
                    StatRow("Average", "${values.average().toInt()}${unitSuffix(vital)}")
                    Divider()
                    StatRow("Lowest", "${values.min()}${unitSuffix(vital)}")
                    Divider()
                    StatRow("Highest", "${values.max()}${unitSuffix(vital)}")
                    if (vital == Vital.HEART_RATE) {
                        Divider()
                        StatRow("Resting (latest from watch)", summary.restingHeartRate?.let { "$it bpm" } ?: "--")
                    }
                    if (vital == Vital.STRESS) {
                        listOf("Relaxed" to 1..29, "Normal" to 30..59, "Medium" to 60..79, "High" to 80..100).forEach { (label, range) ->
                            Divider()
                            StatRow("Time $label", "${values.count { it in range } * 100 / values.size}%")
                        }
                    }
                }
            }

        }

        // Context-aware heart abnormality screening on Heart Rate detail
        if (vital == Vital.HEART_RATE) {
            item {
                val sensLabel = when (watchSettings.heartAnomalySensitivity) {
                    HeartAnomalySensitivity.CONSERVATIVE -> stringResource(R.string.heart_anomaly_sens_conservative)
                    HeartAnomalySensitivity.BALANCED -> stringResource(R.string.heart_anomaly_sens_balanced)
                    HeartAnomalySensitivity.SENSITIVE -> stringResource(R.string.heart_anomaly_sens_sensitive)
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.heart_anomaly_upper),
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        letterSpacing = 0.66.sp,
                        color = CmfOnSurfaceVariant
                    )
                    Text(
                        text = stringResource(R.string.heart_anomaly_sens_pill_fmt, sensLabel),
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        color = CmfPrimary,
                        modifier = Modifier
                            .clip(CmfPillShape)
                            .background(CmfPrimaryContainer.copy(alpha = 0.14f))
                            .clickable { pickingSensitivity = true }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
            item {
                val report = remember(
                    summary.hrSamplesAll,
                    summary.stepIntervalsAll,
                    summary.workoutsAll,
                    summary.sleepSessionsAll,
                    summary.restingHeartRate,
                    watchSettings.heartAlerts,
                    watchSettings.heartAnomalySensitivity,
                    watchSettings.dismissedHeartAnomalyKeys,
                    zone
                ) {
                    HeartAnomalyDetector.analyze(
                        hrSamples = summary.hrSamplesAll,
                        stepIntervals = summary.stepIntervalsAll,
                        workouts = summary.workoutsAll,
                        sleepSessions = summary.sleepSessionsAll,
                        reportedRestingBpm = summary.restingHeartRate,
                        highThresholdBpm = watchSettings.heartAlerts?.highBpm,
                        lowThresholdBpm = watchSettings.heartAlerts?.lowBpm,
                        zone = zone,
                        sensitivity = watchSettings.heartAnomalySensitivity,
                        dismissedEventKeys = watchSettings.dismissedHeartAnomalyKeys
                    )
                }
                val (statusLabel, statusTint) = when (report.status) {
                    HeartAnomalyStatus.COLLECTING_BASELINE -> stringResource(R.string.heart_anomaly_status_collecting_long) to CmfOnSurfaceVariant
                    HeartAnomalyStatus.NORMAL -> stringResource(R.string.heart_anomaly_status_normal) to CmfTertiaryContainer
                    HeartAnomalyStatus.ATTENTION -> stringResource(R.string.heart_anomaly_status_attention) to CmfError
                }
                Column(
                    modifier = Modifier.fillMaxWidth().cmfCard().padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Outlined.MonitorHeart, null, tint = CmfPrimary, modifier = Modifier.size(18.dp))
                            Text(
                                text = report.summaryLine,
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = CmfOnSurface
                            )
                        }
                        CmfStatusPill(
                            text = statusLabel,
                            container = statusTint.copy(alpha = 0.14f),
                            content = statusTint
                        )
                    }
                    StatRow(
                        stringResource(R.string.heart_anomaly_awake_baseline_row),
                        report.awakeBaselineBpm?.let { "$it bpm" } ?: stringResource(R.string.heart_anomaly_collecting_dots)
                    )
                    report.sleepBaselineBpm?.let { sleepBase ->
                        Divider()
                        StatRow(stringResource(R.string.heart_anomaly_sleep_baseline_row), "$sleepBase bpm")
                    }
                    Divider()
                    StatRow(stringResource(R.string.heart_anomaly_checks_row), "${report.quietChecksCount}")
                    Divider()
                    StatRow(stringResource(R.string.heart_anomaly_bounds_row), stringResource(R.string.heart_anomaly_bounds_val, report.effectiveLowBpm, report.effectiveHighBpm))

                    if (report.recentEvents.isNotEmpty()) {
                        Divider()
                        report.recentEvents.take(5).forEachIndexed { idx, event ->
                            if (idx > 0) Divider()
                            val z = event.timestamp.atZone(zone)
                            val whenText = "${z.format(dayFmt)}, ${z.format(timeFmt)}"
                            val tagColor = if (event.kind == HeartAnomalyKind.LOW_AT_REST) CmfPrimaryContainer else CmfError
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(whenText, fontFamily = InterFontFamily, fontSize = 13.sp, color = CmfOnSurface)
                                        Text(event.detail, fontFamily = InterFontFamily, fontSize = 11.sp, color = CmfOnSurfaceVariant)
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Text("${event.bpm} bpm", fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = CmfOnSurface)
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        CmfStatusPill(
                                            text = event.kind.label,
                                            container = tagColor.copy(alpha = 0.14f),
                                            content = tagColor
                                        )
                                        val confText = stringResource(
                                            if (event.confidence == HeartAnomalyConfidence.HIGH) R.string.heart_anomaly_conf_high
                                            else R.string.heart_anomaly_conf_moderate
                                        )
                                        CmfStatusPill(
                                            text = confText,
                                            container = CmfSurfaceLow,
                                            content = CmfOnSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = stringResource(R.string.heart_anomaly_dismiss),
                                        fontFamily = InterFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp,
                                        color = CmfPrimary,
                                        modifier = Modifier
                                            .clip(CmfPillShape)
                                            .clickable {
                                                controller.store.updateSettings { cur ->
                                                    val updated = (cur.dismissedHeartAnomalyKeys + event.key).toList().takeLast(100).toSet()
                                                    cur.copy(dismissedHeartAnomalyKeys = updated)
                                                }
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (report.dismissedEvents.isNotEmpty()) {
                        Divider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.heart_anomaly_dismissed_count, report.dismissedEvents.size),
                                fontFamily = InterFontFamily,
                                fontSize = 12.sp,
                                color = CmfOnSurfaceVariant
                            )
                            Text(
                                text = stringResource(R.string.heart_anomaly_restore_dismissed),
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = CmfPrimary,
                                modifier = Modifier
                                    .clip(CmfPillShape)
                                    .clickable {
                                        controller.store.updateSettings { it.copy(dismissedHeartAnomalyKeys = emptySet()) }
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.heart_anomaly_disclaimer),
                        fontFamily = InterFontFamily,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = CmfOnSurfaceVariant
                    )
                    Divider()
                    Text(
                        text = stringResource(R.string.heart_anomaly_sos_link),
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = CmfPrimary,
                        modifier = Modifier
                            .clip(CmfPillShape)
                            .clickable(onClick = onOpenEmergencySos)
                            .padding(vertical = 4.dp)
                    )
                }
            }
        }

        // Goals, alerts & monitoring right on this vital's screen
        item {
            CmfSectionLabel(stringResource(R.string.vital_goal_alerts))
        }
        item {
            val alerts = watchSettings.heartAlerts ?: HeartAlerts()
            Column(Modifier.fillMaxWidth().cmfCard().padding(horizontal = 18.dp, vertical = 6.dp)) {
                val offLabel = stringResource(R.string.common_off)
                val watchDefaultLabel = stringResource(R.string.vital_watch_default)
                when (vital) {
                    Vital.HEART_RATE -> {
                        VitalSettingChoiceRow(
                            title = stringResource(R.string.vital_high_hr_alert),
                            valueText = watchSettings.heartAlerts?.highBpm?.let { if (it == 0) offLabel else "$it bpm" } ?: watchDefaultLabel,
                            onClick = { pickingGoalType = "hr_high" }
                        )
                        Divider()
                        VitalSettingChoiceRow(
                            title = stringResource(R.string.vital_low_hr_alert),
                            valueText = watchSettings.heartAlerts?.lowBpm?.let { if (it == 0) offLabel else "$it bpm" } ?: watchDefaultLabel,
                            onClick = { pickingGoalType = "hr_low" }
                        )
                        Divider()
                        VitalSettingToggleRow(
                            title = stringResource(R.string.vital_continuous_hr),
                            checked = watchSettings.continuousHeartRate ?: false,
                            onChange = { controller.setContinuousHeartRate(it, sendToast) }
                        )
                    }
                    Vital.SPO2 -> {
                        VitalSettingChoiceRow(
                            title = stringResource(R.string.vital_low_spo2_alert),
                            valueText = watchSettings.heartAlerts?.lowSpo2?.let { if (it == 0) offLabel else "< $it%" } ?: watchDefaultLabel,
                            onClick = { pickingGoalType = "spo2_low" }
                        )
                        Divider()
                        VitalSettingToggleRow(
                            title = stringResource(R.string.vital_all_day_spo2),
                            checked = watchSettings.allDaySpo2 ?: false,
                            onChange = { controller.setAllDaySpo2(it, sendToast) }
                        )
                    }
                    Vital.STRESS -> {
                        VitalSettingChoiceRow(
                            title = stringResource(R.string.vital_stress_ceiling),
                            valueText = "< ${goals.stressGoalMax} (${stressLevel(goals.stressGoalMax - 1)})",
                            onClick = { pickingGoalType = "stress_max" }
                        )
                        Divider()
                        VitalSettingToggleRow(
                            title = stringResource(R.string.vital_stress_monitoring),
                            checked = watchSettings.stressMonitoring ?: false,
                            onChange = { controller.setStressMonitoring(it, sendToast) }
                        )
                    }
                }
            }
        }

        // Keep the reading history useful without pushing the primary settings far down the screen.
        if (focus.isNotEmpty()) {
            item { CmfSectionLabel(stringResource(R.string.vital_readings)) }
            item {
                val sorted = focus.sortedByDescending { it.time }
                val shown = sorted.take(if (showAllReadings) MAX_READINGS else PREVIEW_READINGS)
                Column(Modifier.fillMaxWidth().cmfCard().padding(horizontal = 18.dp, vertical = 6.dp)) {
                    shown.forEachIndexed { i, r ->
                        if (i > 0) Divider()
                        val z = r.time.atZone(zone)
                        val whenText = if (window.period == Period.DAY) z.format(timeFmt) else "${z.format(dayFmt)}, ${z.format(timeFmt)}"
                        Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(whenText, fontFamily = InterFontFamily, fontSize = 14.sp, color = CmfOnSurfaceVariant, modifier = Modifier.weight(1f))
                            if (r.note != null) {
                                Text(r.note, fontFamily = InterFontFamily, fontSize = 12.sp, color = vital.color,
                                    modifier = Modifier.clip(CmfPillShape).background(vital.color.copy(alpha = 0.12f)).padding(horizontal = 8.dp, vertical = 2.dp))
                                Spacer(Modifier.width(10.dp))
                            }
                            Text("${r.value}${unitSuffix(vital)}", fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = CmfOnSurface)
                        }
                    }
                    if (sorted.size > PREVIEW_READINGS) {
                        Divider()
                        Text(
                            text = if (showAllReadings) stringResource(R.string.vital_show_fewer) else stringResource(R.string.vital_show_all, minOf(sorted.size, MAX_READINGS)),
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = CmfPrimary,
                            modifier = Modifier.fillMaxWidth().clickable { showAllReadings = !showAllReadings }.padding(vertical = 12.dp)
                        )
                    }
                    if (sorted.size > MAX_READINGS && showAllReadings) {
                        Text(stringResource(R.string.vital_showing_newest, MAX_READINGS, sorted.size), fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurfaceVariant, modifier = Modifier.padding(bottom = 10.dp))
                    }
                }
            }
        }

        // About + quick link to full device watch settings
        item {
            Column(Modifier.fillMaxWidth().cmfCard().padding(18.dp)) {
                val aboutHeading = when (vital) {
                    Vital.HEART_RATE -> stringResource(R.string.vital_about_hr)
                    Vital.SPO2 -> stringResource(R.string.vital_about_spo2)
                    Vital.STRESS -> stringResource(R.string.vital_about_stress)
                }
                Text(aboutHeading, fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = CmfOnSurface)
                Spacer(Modifier.height(6.dp))
                Text(about(vital), fontFamily = InterFontFamily, fontSize = 13.sp, lineHeight = 18.sp, color = CmfOnSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                Text(
                    stringResource(R.string.vital_all_watch_settings),
                    fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = CmfPrimary,
                    modifier = Modifier.clip(CmfPillShape).clickable(onClick = onOpenWatchSettings).padding(vertical = 6.dp)
                )
            }
        }
    }

    if (pickingSensitivity) {
        CmfOptionPickerPopup(
            title = stringResource(R.string.heart_anomaly_sens_title),
            subtitle = stringResource(R.string.heart_anomaly_sens_sub),
            icon = Icons.Outlined.MonitorHeart,
            iconTint = CmfPrimary,
            options = HeartAnomalySensitivity.entries,
            selected = watchSettings.heartAnomalySensitivity,
            label = { mode ->
                when (mode) {
                    HeartAnomalySensitivity.CONSERVATIVE -> context.getString(R.string.heart_anomaly_sens_conservative)
                    HeartAnomalySensitivity.BALANCED -> context.getString(R.string.heart_anomaly_sens_balanced)
                    HeartAnomalySensitivity.SENSITIVE -> context.getString(R.string.heart_anomaly_sens_sensitive)
                }
            },
            helperForOption = { mode ->
                when (mode) {
                    HeartAnomalySensitivity.CONSERVATIVE -> context.getString(R.string.heart_anomaly_sens_conservative_desc)
                    HeartAnomalySensitivity.BALANCED -> context.getString(R.string.heart_anomaly_sens_balanced_desc)
                    HeartAnomalySensitivity.SENSITIVE -> context.getString(R.string.heart_anomaly_sens_sensitive_desc)
                }
            },
            onConfirm = { picked ->
                pickingSensitivity = false
                controller.store.updateSettings { it.copy(heartAnomalySensitivity = picked) }
            },
            onDismiss = { pickingSensitivity = false }
        )
    }

    val currentAlerts = watchSettings.heartAlerts ?: HeartAlerts()
    val offText = stringResource(R.string.common_off)
    when (pickingGoalType) {
        "hr_high" -> CmfOptionPickerPopup(
            title = stringResource(R.string.vital_high_hr_alert),
            subtitle = "Alert when resting HR stays above this",
            icon = Icons.Outlined.NotificationsActive,
            iconTint = CmfError,
            options = listOf(0) + (100..180 step 10).toList(),
            selected = watchSettings.heartAlerts?.highBpm,
            label = { if (it == 0) offText else "$it bpm" },
            onConfirm = { picked ->
                pickingGoalType = null
                controller.setHeartAlerts(currentAlerts.copy(highBpm = picked), sendToast)
            },
            onDismiss = { pickingGoalType = null }
        )
        "hr_low" -> CmfOptionPickerPopup(
            title = stringResource(R.string.vital_low_hr_alert),
            subtitle = "Alert when resting HR drops below this",
            icon = Icons.Outlined.NotificationsActive,
            iconTint = CmfPrimaryContainer,
            options = listOf(0, 40, 45, 50, 55),
            selected = watchSettings.heartAlerts?.lowBpm,
            label = { if (it == 0) offText else "$it bpm" },
            onConfirm = { picked ->
                pickingGoalType = null
                controller.setHeartAlerts(currentAlerts.copy(lowBpm = picked), sendToast)
            },
            onDismiss = { pickingGoalType = null }
        )
        "spo2_low" -> CmfOptionPickerPopup(
            title = stringResource(R.string.vital_low_spo2_alert),
            subtitle = "Alert when measured SpO₂ falls below this",
            icon = Icons.Outlined.TrackChanges,
            iconTint = CmfSecondaryContainer,
            options = listOf(0, 80, 85, 88, 90, 92, 95),
            selected = watchSettings.heartAlerts?.lowSpo2,
            label = { if (it == 0) offText else "$it%" },
            onConfirm = { picked ->
                pickingGoalType = null
                controller.setHeartAlerts(currentAlerts.copy(lowSpo2 = picked), sendToast)
            },
            onDismiss = { pickingGoalType = null }
        )
        "stress_max" -> CmfOptionPickerPopup(
            title = stringResource(R.string.vital_stress_ceiling),
            subtitle = "Target upper stress score to stay below",
            icon = Icons.Outlined.TrackChanges,
            iconTint = CmfTertiary,
            options = listOf(29, 45, 59, 75),
            selected = goals.stressGoalMax,
            label = { "< $it (${stressLevel(it - 1)})" },
            onConfirm = { picked ->
                pickingGoalType = null
                UserGoalStore(context).saveGoals(goals.copy(stressGoalMax = picked))
                Toast.makeText(context, "Stress goal updated.", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { pickingGoalType = null }
        )
    }
}

@Composable
private fun VitalSettingChoiceRow(title: String, valueText: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, fontFamily = InterFontFamily, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = CmfOnSurface, modifier = Modifier.weight(1f))
        Text(valueText, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = CmfPrimary)
        Spacer(Modifier.width(4.dp))
        Icon(Icons.Outlined.ChevronRight, null, tint = CmfPrimary, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun VitalSettingToggleRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, fontFamily = InterFontFamily, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = CmfOnSurface, modifier = Modifier.weight(1f))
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
}

private const val MAX_READINGS = 30
private const val PREVIEW_READINGS = 8

private fun rangeText(r: List<Reading>): String {
    val lo = r.minOf { it.value }
    val hi = r.maxOf { it.value }
    return if (lo == hi) "$lo" else "$lo–$hi"
}

private fun unitSuffix(v: Vital) = when (v) { Vital.HEART_RATE -> " bpm"; Vital.SPO2 -> "%"; Vital.STRESS -> "" }

private fun emptyHint(v: Vital) = when (v) {
    Vital.HEART_RATE -> "No heart-rate readings in this period"
    Vital.SPO2 -> "No blood-oxygen readings in this period"
    Vital.STRESS -> "No stress readings in this period"
}

private fun about(v: Vital) = when (v) {
    Vital.HEART_RATE -> "Beats per minute measured by your watch: all-day readings, manual measurements and readings recorded during workouts. How often it measures depends on the watch's heart-rate setting."
    Vital.SPO2 -> "Blood oxygen saturation measured by your watch. Readings vary with fit and movement, and the watch isn't a medical device. With all-day blood oxygen off, you'll only see readings you take on the watch."
    Vital.STRESS -> "A 1–100 score your watch estimates from heart-rate data: Relaxed below 30, Normal 30–59, Medium 60–79, High 80 and above."
}

@Composable
private fun ArrowButton(icon: ImageVector, description: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(34.dp).clip(CircleShape).background(CmfSurfaceLow).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, description, tint = if (enabled) CmfOnSurface else CmfOutlineVariant, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontFamily = InterFontFamily, fontSize = 14.sp, color = CmfOnSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = CmfOnSurface)
    }
}

@Composable
private fun Divider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(CmfOutlineVariant.copy(alpha = 0.35f)))
}

/** Min–max capsule per slot with a value axis; tap a slot to select it. */
@Composable
internal fun RangeBars(
    buckets: List<Pair<Float, Float>?>,
    labels: List<String?>,
    color: Color,
    selected: Int?,
    floorValue: Float?,
    ceilValue: Float?,
    onSelect: (Int) -> Unit
) {
    val measurer = rememberTextMeasurer()
    val axisColor = CmfOnSurfaceVariant
    val gridColor = CmfOutlineVariant.copy(alpha = 0.5f)
    val labelStyle = TextStyle(fontFamily = InterFontFamily, fontSize = 10.sp, color = axisColor)
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(190.dp)
            .pointerInput(buckets.size) {
                detectTapGestures { pos ->
                    val axisW = 32.dp.toPx()
                    val w = size.width - axisW
                    if (pos.x <= w && buckets.isNotEmpty()) onSelect((pos.x / (w / buckets.size)).toInt().coerceIn(0, buckets.lastIndex))
                }
            }
    ) {
        val axisW = 32.dp.toPx()
        val labelH = 18.dp.toPx()
        val w = size.width - axisW
        val h = size.height - labelH
        val present = buckets.filterNotNull()
        val lo = floorValue ?: (present.minOfOrNull { it.first } ?: 50f)
        val hi = ceilValue ?: (present.maxOfOrNull { it.second } ?: 100f)
        val step = niceStep(max(10f, hi - lo))
        val minY = floor(lo / step) * step
        val maxY = max(minY + step, ceil(hi / step) * step)
        fun y(v: Float) = h - (v - minY) / (maxY - minY) * h

        var g = minY
        while (g <= maxY + 0.01f) {
            val gy = y(g)
            drawLine(gridColor, Offset(0f, gy), Offset(w, gy), strokeWidth = 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
            val t = measurer.measure(g.toInt().toString(), labelStyle)
            drawText(t, topLeft = Offset(w + 6.dp.toPx(), (gy - t.size.height / 2f).coerceIn(0f, h - t.size.height)))
            g += step
        }
        if (buckets.isEmpty()) return@Canvas
        val slot = w / buckets.size
        val barW = (slot * 0.55f).coerceIn(3.dp.toPx(), 14.dp.toPx())
        buckets.forEachIndexed { i, b ->
            if (i == selected) {
                drawRoundRect(color.copy(alpha = 0.10f), topLeft = Offset(slot * i, 0f), size = Size(slot, h), cornerRadius = CornerRadius(6.dp.toPx()))
            }
            if (b == null) return@forEachIndexed
            val top = y(b.second)
            val bottom = y(b.first)
            val bh = max(bottom - top, barW)
            val alpha = if (selected == null || selected == i) 1f else 0.35f
            drawRoundRect(
                color.copy(alpha = alpha),
                topLeft = Offset(slot * i + (slot - barW) / 2, top - (bh - (bottom - top)) / 2),
                size = Size(barW, bh),
                cornerRadius = CornerRadius(barW / 2)
            )
        }
        labels.forEachIndexed { i, label ->
            if (label.isNullOrEmpty()) return@forEachIndexed
            val t = measurer.measure(label, labelStyle)
            drawText(t, topLeft = Offset((slot * i + slot / 2 - t.size.width / 2f).coerceIn(0f, w - t.size.width), h + 4.dp.toPx()))
        }
    }
}

private fun niceStep(range: Float): Float {
    val raw = range / 3
    val mag = Math.pow(10.0, floor(Math.log10(raw.toDouble()))).toFloat()
    val n = raw / mag
    return mag * when {
        n <= 1f -> 1f
        n <= 2f -> 2f
        n <= 5f -> 5f
        else -> 10f
    }
}
