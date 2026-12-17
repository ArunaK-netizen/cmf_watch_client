package com.cmfwatch.companion.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cmfwatch.companion.R
import com.cmfwatch.companion.ui.theme.CmfError
import com.cmfwatch.companion.ui.theme.CmfOnSurface
import com.cmfwatch.companion.ui.theme.CmfOnSurfaceVariant
import com.cmfwatch.companion.ui.theme.CmfOutlineVariant
import com.cmfwatch.companion.ui.theme.CmfPrimary
import com.cmfwatch.companion.ui.theme.CmfPrimaryContainer
import com.cmfwatch.companion.ui.theme.CmfSurfaceContainer
import com.cmfwatch.companion.ui.theme.CmfSurfaceHigh
import com.cmfwatch.companion.ui.theme.CmfSurfaceLow
import com.cmfwatch.companion.ui.theme.CmfTertiary
import com.cmfwatch.companion.ui.theme.CmfTertiaryContainer
import com.cmfwatch.companion.ui.theme.HeadlineFontFamily
import com.cmfwatch.companion.ui.theme.InterFontFamily
import com.cmfwatch.companion.update.AppUpdateManager
import com.cmfwatch.companion.update.AppUpdateState
import com.cmfwatch.companion.update.ReleaseMarkdown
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
                title = stringResource(R.string.update_checking_title),
                subtitle = stringResource(R.string.update_checking_sub),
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
                    Text(stringResource(R.string.update_looking), fontFamily = InterFontFamily, fontSize = 13.sp, color = CmfOnSurfaceVariant)
                }
            }
        }

        is AppUpdateState.UpToDate -> {
            CmfPopupDialog(
                title = stringResource(R.string.update_up_to_date_title),
                subtitle = stringResource(R.string.update_running_fmt, state.currentVersion),
                icon = Icons.Outlined.CheckCircle,
                iconTint = CmfTertiaryContainer,
                onDismissRequest = { updater.dismissDialog() },
                footer = {
                    CmfDialogActions(confirmText = stringResource(R.string.common_done), onConfirm = { updater.dismissDialog() })
                }
            ) {
                Text(
                    stringResource(R.string.update_latest_body),
                    fontFamily = InterFontFamily,
                    fontSize = 13.sp,
                    color = CmfOnSurfaceVariant
                )
            }
        }

        is AppUpdateState.Available -> {
            val rel = state.release
            val mb = rel.sizeBytes / (1024f * 1024f)
            val blocks = remember(rel.notes) { ReleaseMarkdown.parseBlocks(rel.notes) }
            val notesScroll = rememberScrollState()
            CmfPopupDialog(
                title = stringResource(R.string.update_available_title),
                subtitle = "${rel.tagName} · ${String.format(Locale.US, "%.1f MB", mb)}",
                icon = Icons.Outlined.SystemUpdate,
                onDismissRequest = { updater.dismissDialog() },
                footer = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CmfDialogActions(
                            confirmText = stringResource(R.string.common_install),
                            onConfirm = { scope.launch { updater.downloadAndInstall(rel) } },
                            dismissText = stringResource(R.string.common_later),
                            onDismiss = { updater.dismissDialog() }
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                            Text(
                                text = stringResource(R.string.update_skip),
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
                val scrollTrackColor = CmfOutlineVariant.copy(alpha = 0.45f)
                val scrollThumbColor = CmfPrimaryContainer.copy(alpha = 0.85f)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 90.dp, max = 220.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(CmfSurfaceLow)
                        .drawWithContent {
                            drawContent()
                            val maxScroll = notesScroll.maxValue
                            if (maxScroll > 0 && size.height > 0f) {
                                val trackPad = 8.dp.toPx()
                                val barWidth = 3.5.dp.toPx()
                                val trackHeight = (size.height - trackPad * 2f).coerceAtLeast(1f)
                                val contentHeight = size.height + maxScroll
                                val thumbHeight = (trackHeight * (size.height / contentHeight))
                                    .coerceIn(24.dp.toPx(), trackHeight)
                                val fraction = notesScroll.value.toFloat() / maxScroll.toFloat()
                                val thumbTop = trackPad + (trackHeight - thumbHeight) * fraction
                                val x = size.width - barWidth - 5.dp.toPx()
                                drawRoundRect(
                                    color = scrollTrackColor,
                                    topLeft = Offset(x, trackPad),
                                    size = Size(barWidth, trackHeight),
                                    cornerRadius = CornerRadius(barWidth, barWidth)
                                )
                                drawRoundRect(
                                    color = scrollThumbColor,
                                    topLeft = Offset(x, thumbTop),
                                    size = Size(barWidth, thumbHeight),
                                    cornerRadius = CornerRadius(barWidth, barWidth)
                                )
                            }
                        }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(notesScroll)
                            .padding(start = 14.dp, top = 12.dp, end = 18.dp, bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = rel.title,
                            fontFamily = HeadlineFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = CmfOnSurface
                        )
                        if (blocks.isEmpty()) {
                            Text(
                                text = "Bug fixes and performance improvements.",
                                fontFamily = InterFontFamily,
                                fontSize = 12.sp,
                                color = CmfOnSurfaceVariant
                            )
                        } else {
                            MarkdownBlocks(blocks)
                        }
                    }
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
                title = stringResource(R.string.update_downloading),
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
                title = stringResource(R.string.update_ready),
                subtitle = state.release.tagName,
                icon = Icons.Outlined.CheckCircle,
                iconTint = CmfTertiaryContainer,
                onDismissRequest = { updater.dismissDialog() },
                footer = {
                    CmfDialogActions(
                        confirmText = stringResource(R.string.common_install),
                        onConfirm = { updater.triggerInstall(state.apkFile) },
                        dismissText = stringResource(R.string.common_close),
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
                title = stringResource(R.string.update_failed),
                icon = Icons.Outlined.SystemUpdate,
                iconTint = CmfError,
                onDismissRequest = { updater.dismissDialog() },
                footer = {
                    if (state.release != null) {
                        CmfDialogActions(
                            confirmText = stringResource(R.string.common_retry),
                            onConfirm = { scope.launch { updater.downloadAndInstall(state.release) } },
                            dismissText = stringResource(R.string.common_close),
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

@Composable
private fun MarkdownBlocks(blocks: List<ReleaseMarkdown.Block>) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        blocks.forEach { block ->
            when (block) {
                is ReleaseMarkdown.Block.Heading -> {
                    val size = when (block.level) {
                        1 -> 15.sp
                        2 -> 14.sp
                        else -> 13.sp
                    }
                    Text(
                        text = buildMarkdownAnnotatedString(block.spans),
                        fontFamily = HeadlineFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = size,
                        color = CmfOnSurface,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                is ReleaseMarkdown.Block.Bullet -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (block.indent * 12).dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 6.dp, end = 8.dp)
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(CmfPrimaryContainer)
                        )
                        Text(
                            text = buildMarkdownAnnotatedString(block.spans),
                            fontFamily = InterFontFamily,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = CmfOnSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is ReleaseMarkdown.Block.Numbered -> {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        Text(
                            text = block.number,
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = CmfPrimary,
                            modifier = Modifier.width(20.dp)
                        )
                        Text(
                            text = buildMarkdownAnnotatedString(block.spans),
                            fontFamily = InterFontFamily,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = CmfOnSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is ReleaseMarkdown.Block.Quote -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(CmfSurfaceContainer.copy(alpha = 0.7f))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(16.dp)
                                .clip(CmfPillShape)
                                .background(CmfPrimaryContainer)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = buildMarkdownAnnotatedString(block.spans),
                            fontFamily = InterFontFamily,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = CmfOnSurfaceVariant
                        )
                    }
                }

                is ReleaseMarkdown.Block.Paragraph -> {
                    Text(
                        text = buildMarkdownAnnotatedString(block.spans),
                        fontFamily = InterFontFamily,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = CmfOnSurfaceVariant
                    )
                }

                ReleaseMarkdown.Block.Divider -> {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 2.dp),
                        thickness = 0.75.dp,
                        color = CmfOutlineVariant.copy(alpha = 0.4f)
                    )
                }
            }
        }
    }
}

@Composable
private fun buildMarkdownAnnotatedString(spans: List<ReleaseMarkdown.Span>): AnnotatedString =
    buildAnnotatedString {
        spans.forEach { span ->
            when (span) {
                is ReleaseMarkdown.Span.Plain -> append(span.text)
                is ReleaseMarkdown.Span.Bold -> withStyle(
                    SpanStyle(fontWeight = FontWeight.SemiBold, color = CmfOnSurface)
                ) { append(span.text) }
                is ReleaseMarkdown.Span.Italic -> withStyle(
                    SpanStyle(fontStyle = FontStyle.Italic)
                ) { append(span.text) }
                is ReleaseMarkdown.Span.Code -> withStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Medium,
                        color = CmfPrimary,
                        background = CmfSurfaceHigh
                    )
                ) { append(" ${span.text} ") }
                is ReleaseMarkdown.Span.Link -> withStyle(
                    SpanStyle(
                        color = CmfPrimary,
                        fontWeight = FontWeight.Medium,
                        textDecoration = TextDecoration.Underline
                    )
                ) { append(span.label) }
            }
        }
    }
