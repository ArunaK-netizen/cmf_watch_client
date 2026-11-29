package com.cmfwatch.companion.ui.vitals

import android.text.format.DateFormat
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cmfwatch.companion.domain.models.DashboardSummary
import com.cmfwatch.companion.ui.components.CmfPillShape
import com.cmfwatch.companion.ui.components.cmfCard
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
        get() = when (this) {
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
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val is24h = DateFormat.is24HourFormat(context)
    val zone = remember { ZoneId.systemDefault() }
    var period by rememberSaveable { mutableStateOf(Period.DAY) }
    var offset by rememberSaveable(period) { mutableIntStateOf(0) }
    var selected by remember(period, offset) { mutableStateOf<Int?>(null) }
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

    LazyColumn(
        modifier = modifier.fillMaxSize().background(CmfBackground).statusBarsPadding().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Back + title
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clip(CmfPillShape).clickable(onClick = onBack).padding(vertical = 4.dp, horizontal = 2.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = CmfOnSurfaceVariant, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(4.dp))
                Text(backLabel, fontFamily = InterFontFamily, fontSize = 16.sp, color = CmfOnSurfaceVariant)
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).clip(CircleShape).background(vital.color.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                    Icon(vital.icon, null, tint = vital.color, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(10.dp))
                Text(vital.title, fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold, fontSize = 28.sp, color = CmfOnSurface)
            }
        }

        // Period picker
        item {
            Row(Modifier.fillMaxWidth().clip(CmfPillShape).background(CmfSurfaceLowest).padding(4.dp)) {
                Period.entries.forEach { p ->
                    val on = p == period
                    Box(
                        Modifier.weight(1f).height(36.dp).clip(CmfPillShape)
                            .background(if (on) CmfOnSurface else Color.Transparent)
                            .clickable { period = p },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            when (p) { Period.DAY -> "Day"; Period.WEEK -> "Week"; Period.MONTH -> "Month" },
                            fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                            color = if (on) CmfSurfaceLowest else CmfOnSurfaceVariant
                        )
                    }
                }
            }
        }

        // Headline + chart
        item {
            Column(Modifier.fillMaxWidth().cmfCard(radius = 28.dp).padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ArrowButton(Icons.Filled.ChevronLeft, "Earlier", enabled = true) { offset-- }
                    Text(
                        window.title, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                        color = CmfOnSurface, textAlign = TextAlign.Center, modifier = Modifier.weight(1f)
                    )
                    ArrowButton(Icons.Filled.ChevronRight, "Later", enabled = offset < 0) { offset++ }
                }
                Spacer(Modifier.height(14.dp))

                val caption: String
                val big: String?
                val unit: String
                when {
                    focus.isEmpty() -> { caption = "No readings"; big = null; unit = "" }
                    selected != null -> {
                        caption = if (window.period == Period.DAY) {
                            "${Window.hourLabel(selected!!, is24h)} – ${Window.hourLabel((selected!! + 1) % 24, is24h)}"
                        } else window.days[selected!!].format(dayFmt)
                        big = rangeText(focus); unit = vital.unit
                    }
                    vital == Vital.HEART_RATE -> { caption = "Range"; big = rangeText(focus); unit = vital.unit }
                    else -> { caption = "Average"; big = focus.map { it.value }.average().toInt().toString(); unit = vital.unit.ifEmpty { stressLevel(focus.map { it.value }.average().toInt()) } }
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
                        selected != null -> "${focus.size} reading${if (focus.size == 1) "" else "s"} · tap the bar again to clear"
                        inWindow.isEmpty() -> emptyHint(vital)
                        else -> "${inWindow.size} reading${if (inWindow.size == 1) "" else "s"} · tap a bar for details"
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
                Column(Modifier.fillMaxWidth().cmfCard(radius = 28.dp).padding(horizontal = 18.dp, vertical = 8.dp)) {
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

            // Readings, newest first
            item {
                Text("READINGS", fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, letterSpacing = 0.6.sp, color = CmfOnSurfaceVariant, modifier = Modifier.padding(start = 6.dp, top = 4.dp))
            }
            item {
                val shown = focus.sortedByDescending { it.time }.take(MAX_READINGS)
                Column(Modifier.fillMaxWidth().cmfCard(radius = 28.dp).padding(horizontal = 18.dp, vertical = 6.dp)) {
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
                    if (focus.size > MAX_READINGS) {
                        Divider()
                        Text("Showing the newest $MAX_READINGS of ${focus.size}", fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurfaceVariant, modifier = Modifier.padding(vertical = 10.dp))
                    }
                }
            }
        }

        // About + the setting that controls how often the watch measures
        item {
            Column(Modifier.fillMaxWidth().cmfCard(radius = 28.dp).padding(18.dp)) {
                Text("About ${vital.title.lowercase(Locale.getDefault())}", fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = CmfOnSurface)
                Spacer(Modifier.height(6.dp))
                Text(about(vital), fontFamily = InterFontFamily, fontSize = 13.sp, lineHeight = 18.sp, color = CmfOnSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                Text(
                    when (vital) {
                        Vital.HEART_RATE -> "Continuous heart rate setting"
                        Vital.SPO2 -> "All-day blood oxygen setting"
                        Vital.STRESS -> "Stress monitoring setting"
                    } + "  ›",
                    fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = CmfPrimary,
                    modifier = Modifier.clip(CmfPillShape).clickable(onClick = onOpenWatchSettings).padding(vertical = 6.dp)
                )
            }
        }
    }
}

private const val MAX_READINGS = 30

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
private fun RangeBars(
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
