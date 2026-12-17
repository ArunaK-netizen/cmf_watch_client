package com.cmfwatch.companion.ui.device

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cmfwatch.companion.BuildConfig
import com.cmfwatch.companion.R
import com.cmfwatch.companion.ble.BleDiagnosticsLog
import com.cmfwatch.companion.ble.CmfBleManager
import com.cmfwatch.companion.domain.models.DashboardSummary
import com.cmfwatch.companion.features.WatchNotificationListener
import com.cmfwatch.companion.ui.components.CmfDetailScaffold
import com.cmfwatch.companion.ui.components.CmfPillShape
import com.cmfwatch.companion.ui.components.cmfCard
import com.cmfwatch.companion.ui.theme.CmfError
import com.cmfwatch.companion.ui.theme.CmfOnPrimary
import com.cmfwatch.companion.ui.theme.CmfOnSurface
import com.cmfwatch.companion.ui.theme.CmfOnSurfaceVariant
import com.cmfwatch.companion.ui.theme.CmfOutlineVariant
import com.cmfwatch.companion.ui.theme.CmfPrimary
import com.cmfwatch.companion.ui.theme.CmfPrimaryContainer
import com.cmfwatch.companion.ui.theme.CmfSecondary
import com.cmfwatch.companion.ui.theme.CmfSurfaceLow
import com.cmfwatch.companion.ui.theme.CmfSurfaceLowest
import com.cmfwatch.companion.ui.theme.CmfTertiary
import com.cmfwatch.companion.ui.theme.HeadlineFontFamily
import com.cmfwatch.companion.ui.theme.InterFontFamily
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun BleDiagnosticsScreen(
    summary: DashboardSummary,
    backLabel: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val ble = remember { CmfBleManager.getInstance(context) }
    val snap by BleDiagnosticsLog.snapshot.collectAsState()
    val mtu = ble.currentMtu
    val maskedMac = remember(summary.deviceName) { BleDiagnosticsLog.maskMac(ble.getSavedDeviceMac()) }
    val notifGranted = WatchNotificationListener.isAccessGranted(context)
    val listenerBound = WatchNotificationListener.isListenerConnected
    val timeFmt = remember { DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US).withZone(ZoneId.systemDefault()) }

    fun buildReport(): String = BleDiagnosticsLog.formatShareReport(
        appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
        androidRelease = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
        phoneModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
        deviceName = summary.deviceName,
        maskedMac = maskedMac,
        firmware = summary.firmwareVersion,
        state = summary.connectionState,
        batteryLevel = summary.deviceBatteryLevel,
        mtu = mtu,
        notificationAccessGranted = notifGranted,
        notificationListenerBound = listenerBound,
        lastSyncedAt = summary.lastSyncedAt,
        lastWatchfaceError = ble.lastWatchfaceError,
        snap = snap
    )

    CmfDetailScaffold(
        title = stringResource(R.string.diag_title),
        eyebrow = stringResource(R.string.nav_device),
        backLabel = backLabel,
        onBack = onBack,
        modifier = modifier
    ) {
        item {
            Column(Modifier.fillMaxWidth().cmfCard().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        stringResource(R.string.diag_session_heading),
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        letterSpacing = 0.6.sp,
                        color = CmfOnSurfaceVariant
                    )
                    DiagRow("Watch", "${summary.deviceName ?: "Unpaired"} · $maskedMac")
                    DiagRow("Connection", summary.connectionState.name)
                    DiagRow("Firmware / MTU", "${summary.firmwareVersion ?: "--"} · $mtu B")
                    DiagRow("Notifications / Media", if (notifGranted) (if (listenerBound) "Granted & bound" else "Granted (rebinding)") else "Not granted")
                    DiagRow("Last synced", summary.lastSyncedAt?.let(timeFmt::format) ?: "Never")
                    snap.lastError?.let { DiagRow("Last error", it, valueColor = CmfError) }
                }
            }

            item {
                Column(Modifier.fillMaxWidth().cmfCard().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        stringResource(R.string.diag_counters_heading),
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        letterSpacing = 0.6.sp,
                        color = CmfOnSurfaceVariant
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DiagStatTile(Modifier.weight(1f), "TX", snap.txCount.toString())
                        DiagStatTile(Modifier.weight(1f), "RX", snap.rxCount.toString())
                        DiagStatTile(Modifier.weight(1f), "Syncs", snap.syncCount.toString())
                        DiagStatTile(Modifier.weight(1f), "Errors", snap.errorCount.toString(), highlightError = snap.errorCount > 0)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DiagActionPill(
                            modifier = Modifier.weight(1f),
                            icon = Icons.Outlined.ContentCopy,
                            label = stringResource(R.string.diag_copy),
                            primary = true,
                            onClick = {
                                val cm = context.getSystemService(ClipboardManager::class.java)
                                cm?.setPrimaryClip(ClipData.newPlainText("CMF Diagnostics", buildReport()))
                                Toast.makeText(context, context.getString(R.string.diag_copied), Toast.LENGTH_SHORT).show()
                            }
                        )
                        DiagActionPill(
                            modifier = Modifier.weight(1f),
                            icon = Icons.Outlined.Share,
                            label = stringResource(R.string.diag_share),
                            primary = false,
                            onClick = {
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "CMF Watch Client Diagnostics")
                                    putExtra(Intent.EXTRA_TEXT, buildReport())
                                }
                                runCatching {
                                    context.startActivity(Intent.createChooser(share, context.getString(R.string.diag_share)))
                                }
                            }
                        )
                        DiagActionPill(
                            modifier = Modifier.weight(0.8f),
                            icon = Icons.Outlined.DeleteSweep,
                            label = stringResource(R.string.diag_clear),
                            primary = false,
                            onClick = { BleDiagnosticsLog.clear() }
                        )
                    }
                }
            }

            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(CmfSurfaceLowest)
                        .border(1.dp, CmfOutlineVariant.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(CmfSurfaceLow)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.diag_events_heading, snap.entries.size),
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            letterSpacing = 0.5.sp,
                            color = CmfOnSurfaceVariant
                        )
                        Text(
                            text = "${snap.entries.size}/${BleDiagnosticsLog.MAX_ENTRIES}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = CmfOnSurfaceVariant
                        )
                    }

                    if (snap.entries.isEmpty()) {
                        Box(Modifier.fillMaxWidth().padding(18.dp)) {
                            Text(
                                text = stringResource(R.string.diag_empty),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                color = CmfOnSurfaceVariant
                            )
                        }
                    } else {
                        val listState = rememberLazyListState()
                        val hScroll = rememberScrollState()
                        val reversedEntries = remember(snap.entries) { snap.entries.asReversed() }
                        val totalItems = reversedEntries.size

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(340.dp)
                                .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 6.dp)
                        ) {
                            SelectionContainer(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(end = 10.dp)
                                    .horizontalScroll(hScroll)
                            ) {
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier.fillMaxSize(),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    items(reversedEntries, key = { "${it.timestampMs}-${it.summary}-${it.level}" }) { entry ->
                                        val levelColor = when (entry.level) {
                                            BleDiagnosticsLog.Level.TX -> CmfPrimary
                                            BleDiagnosticsLog.Level.RX -> CmfTertiary
                                            BleDiagnosticsLog.Level.ERR -> CmfError
                                            BleDiagnosticsLog.Level.INFO -> CmfSecondary
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(
                                                text = timeFmt.format(Instant.ofEpochMilli(entry.timestampMs)),
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 11.sp,
                                                color = CmfOnSurfaceVariant
                                            )
                                            Text(
                                                text = entry.level.name.padEnd(4),
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 11.sp,
                                                color = levelColor
                                            )
                                            Text(
                                                text = entry.summary,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 11.sp,
                                                color = CmfOnSurface
                                            )
                                        }
                                    }
                                }
                            }

                            // Visible proportional vertical scrollbar track + thumb inside the code cell
                            if (totalItems > 1) {
                                val firstVisible = listState.firstVisibleItemIndex
                                val visibleCount = listState.layoutInfo.visibleItemsInfo.size.coerceAtLeast(1)
                                if (totalItems > visibleCount) {
                                    val thumbFraction = (visibleCount.toFloat() / totalItems.toFloat()).coerceIn(0.12f, 1f)
                                    val maxOffsetIdx = (totalItems - visibleCount).coerceAtLeast(1)
                                    val offsetFraction = (firstVisible.toFloat() / maxOffsetIdx.toFloat()).coerceIn(0f, 1f)
                                    androidx.compose.foundation.layout.BoxWithConstraints(
                                        modifier = Modifier
                                            .align(Alignment.CenterEnd)
                                            .fillMaxHeight()
                                            .width(4.dp)
                                            .clip(CmfPillShape)
                                            .background(CmfOutlineVariant.copy(alpha = 0.25f))
                                    ) {
                                        val trackH = maxHeight
                                        val thumbH = trackH * thumbFraction
                                        val topPad = (trackH - thumbH) * offsetFraction
                                        Box(
                                            modifier = Modifier
                                                .padding(top = topPad)
                                                .fillMaxWidth()
                                                .height(thumbH)
                                                .clip(CmfPillShape)
                                                .background(CmfOnSurfaceVariant.copy(alpha = 0.6f))
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

@Composable
private fun DiagRow(label: String, value: String, valueColor: Color = CmfOnSurface) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontFamily = InterFontFamily, fontSize = 13.sp, color = CmfOnSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Text(value, fontFamily = InterFontFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = valueColor)
    }
}

@Composable
private fun DiagStatTile(modifier: Modifier, label: String, value: String, highlightError: Boolean = false) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(CmfSurfaceLow)
            .padding(vertical = 10.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, fontFamily = InterFontFamily, fontSize = 10.sp, color = CmfOnSurfaceVariant)
        Spacer(Modifier.height(2.dp))
        Text(
            value,
            fontFamily = HeadlineFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 17.sp,
            color = if (highlightError) CmfError else CmfOnSurface
        )
    }
}

@Composable
private fun DiagActionPill(
    icon: ImageVector,
    label: String,
    primary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(CmfPillShape)
            .background(if (primary) CmfPrimaryContainer else CmfSurfaceLow)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = if (primary) CmfOnPrimary else CmfOnSurface, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(5.dp))
        Text(
            label,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            color = if (primary) CmfOnPrimary else CmfOnSurface
        )
    }
}
