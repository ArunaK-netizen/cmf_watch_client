package com.cmfwatch.companion.ui.settings

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cmfwatch.companion.features.WatchWidgetCard
import com.cmfwatch.companion.features.WatchWidgetCatalog
import com.cmfwatch.companion.features.WatchWidgetItem
import com.cmfwatch.companion.ui.theme.HeadlineFontFamily
import com.cmfwatch.companion.ui.theme.InterFontFamily
import java.util.concurrent.ConcurrentHashMap

private val WatchBezelOuter = Color(0xFF2B2E36)
private val WatchScreenBlack = Color(0xFF000000)
private val WatchMutedText = Color(0xFF9EA4B3)

private val bitmapCache = ConcurrentHashMap<String, ImageBitmap>()

private fun loadWidgetAsset(context: Context, fileName: String): ImageBitmap? {
    bitmapCache[fileName]?.let { return it }
    val decoded = runCatching {
        context.assets.open("watch_widgets/$fileName").use { stream ->
            BitmapFactory.decodeStream(stream)?.asImageBitmap()
        }
    }.getOrNull() ?: return null
    bitmapCache.putIfAbsent(fileName, decoded)
    return decoded
}

internal data class WidgetPreviewRow(
    val isFullWidth: Boolean,
    val left: WatchWidgetItem?,
    val right: WatchWidgetItem? = null
)

/**
 * Packs composite widgets into up to 2 visual rows (each row = 2 slots) matching Watch Pro 2's
 * circular widget screen grid (`1` Wide widget or `2` Compact widgets per row).
 */
internal fun layoutWatchWidgetRows(items: List<WatchWidgetItem>): List<WidgetPreviewRow> {
    val rows = ArrayList<WidgetPreviewRow>(2)
    var pendingCompact: WatchWidgetItem? = null
    for (item in items) {
        if (WatchWidgetCatalog.slotCost(item.widgetId) >= 2) {
            if (pendingCompact != null) {
                rows += WidgetPreviewRow(isFullWidth = false, left = pendingCompact, right = null)
                pendingCompact = null
            }
            rows += WidgetPreviewRow(isFullWidth = true, left = item)
        } else {
            if (pendingCompact == null) {
                pendingCompact = item
            } else {
                rows += WidgetPreviewRow(isFullWidth = false, left = pendingCompact, right = item)
                pendingCompact = null
            }
        }
    }
    if (pendingCompact != null) {
        rows += WidgetPreviewRow(isFullWidth = false, left = pendingCompact, right = null)
    }
    while (rows.size < 2) {
        rows += WidgetPreviewRow(isFullWidth = false, left = null, right = null)
    }
    return rows.take(3)
}

/**
 * Circular Watch Pro 2 screen mockup rendering the official watch widget images
 * inside the watch's black dial bezel.
 */
@Composable
fun WatchCardScreenPreview(
    card: WatchWidgetCard,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Box(
        modifier = modifier
            .size(196.dp)
            .clip(CircleShape)
            .background(WatchBezelOuter)
            .padding(5.dp)
            .clip(CircleShape)
            .background(WatchScreenBlack)
            .border(1.dp, Color.White.copy(alpha = 0.08f), CircleShape)
            .padding(horizontal = 24.dp, vertical = 26.dp),
        contentAlignment = Alignment.Center
    ) {
        when (card) {
            is WatchWidgetCard.FullView -> {
                val fallbackFile = "fullActivity1.png"
                val bmp = remember(fallbackFile) { loadWidgetAsset(context, fallbackFile) }
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = "App screen #${card.viewId}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = "App screen #${card.viewId}",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            is WatchWidgetCard.Composite -> {
                val rows = layoutWatchWidgetRows(card.items)
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    rows.forEach { row ->
                        if (row.isFullWidth && row.left != null) {
                            WatchDialSlot(
                                item = row.left,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                            )
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                WatchDialSlot(
                                    item = row.left,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxSize()
                                )
                                WatchDialSlot(
                                    item = row.right,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxSize()
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WatchDialSlot(item: WatchWidgetItem?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    if (item != null) {
        val asset = WatchWidgetCatalog.widgetAssetFile(item.widgetId)
        val bmp = remember(asset) { asset?.let { loadWidgetAsset(context, it) } }
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            if (bmp != null) {
                Image(
                    bitmap = bmp,
                    contentDescription = WatchWidgetCatalog.describeItem(item),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(
                    text = WatchWidgetCatalog.familyName(item.widgetId),
                    fontFamily = InterFontFamily,
                    fontSize = 10.sp,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    } else {
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(18.dp))
                .background(Color.White.copy(alpha = 0.04f)),
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.fillMaxSize().padding(1.dp)) {
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.16f),
                    cornerRadius = CornerRadius(17.dp.toPx(), 17.dp.toPx()),
                    style = Stroke(
                        width = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                    )
                )
            }
            Text(
                text = "+",
                fontFamily = HeadlineFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                color = WatchMutedText.copy(alpha = 0.55f)
            )
        }
    }
}

/**
 * Thumbnail preview of an official Watch Pro 2 widget asset for list rows and the Add Widget picker.
 */
@Composable
fun WatchWidgetThumbnail(
    item: WatchWidgetItem,
    wide: Boolean = WatchWidgetCatalog.slotCost(item.widgetId) >= 2,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val asset = WatchWidgetCatalog.widgetAssetFile(item.widgetId)
    val bmp = remember(asset) { asset?.let { loadWidgetAsset(context, it) } }
    val width = if (wide) 82.dp else 44.dp
    val height = 42.dp
    Box(
        modifier = modifier.size(width = width, height = height),
        contentAlignment = Alignment.Center
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = WatchWidgetCatalog.describeItem(item),
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF282B30)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = WatchWidgetCatalog.familyName(item.widgetId),
                    fontFamily = InterFontFamily,
                    fontSize = 9.sp,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
