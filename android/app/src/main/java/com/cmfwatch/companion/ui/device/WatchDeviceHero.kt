package com.cmfwatch.companion.ui.device

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.Icon
import androidx.compose.ui.platform.LocalContext
import com.cmfwatch.companion.features.AppTimeFormat
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cmfwatch.companion.ui.theme.CmfOnSurface
import com.cmfwatch.companion.ui.theme.CmfOnSurfaceVariant
import com.cmfwatch.companion.ui.theme.CmfOutlineVariant
import com.cmfwatch.companion.ui.theme.CmfPrimary
import com.cmfwatch.companion.ui.theme.CmfPrimaryContainer
import com.cmfwatch.companion.ui.theme.CmfSurfaceLow
import com.cmfwatch.companion.ui.theme.HeadlineFontFamily
import com.cmfwatch.companion.ui.theme.InterFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.cos
import kotlin.math.sin

enum class WatchFormFactor {
    WATCH_PRO,
    WATCH_PRO_2,
    WATCH_3_PRO;

    companion object {
        fun fromDeviceName(deviceName: String?): WatchFormFactor {
            val n = deviceName?.lowercase().orEmpty()
            return when {
                "watch 3" in n -> WATCH_3_PRO
                "pro 2" in n -> WATCH_PRO_2
                "watch pro" in n -> WATCH_PRO
                else -> WATCH_PRO_2
            }
        }
    }
}

/**
 * Pure front-view render of the user's CMF watch dial displaying the currently active watch face
 * (cached custom/gallery preview bitmap if available, or a matching live procedural CMF dial).
 */
@Composable
fun WatchFrontHero(
    deviceName: String?,
    faceName: String?,
    faceGroup: String?,
    facePreviewPath: String?,
    batteryLevel: Int?,
    todaySteps: Int?,
    latestHr: Int?,
    onOpenWatchFaces: () -> Unit,
    dialSize: Dp = 164.dp,
    modifier: Modifier = Modifier
) {
    val model = remember(deviceName) { WatchFormFactor.fromDeviceName(deviceName) }
    var previewImage by remember(facePreviewPath) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(facePreviewPath) {
        previewImage = facePreviewPath?.let { path ->
            withContext(Dispatchers.IO) {
                runCatching { BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull()
            }
        }
    }

    var now by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalTime.now()
            delay(15_000)
        }
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(width = dialSize + 18.dp, height = dialSize)
                .clickable(onClick = onOpenWatchFaces),
            contentAlignment = Alignment.Center
        ) {
            // Side crown / button rendered cleanly in front-profile silhouette
            SideCrown(model = model, modifier = Modifier.align(Alignment.CenterEnd))

            val isSquare = model == WatchFormFactor.WATCH_PRO
            val outerShape = if (isSquare) RoundedCornerShape(38.dp) else CircleShape
            val screenShape = if (isSquare) RoundedCornerShape(30.dp) else CircleShape

            val bezelBrush = when (model) {
                WatchFormFactor.WATCH_PRO -> Brush.linearGradient(
                    listOf(Color(0xFF424752), Color(0xFF23272E), Color(0xFF1A1D22))
                )
                WatchFormFactor.WATCH_3_PRO -> Brush.linearGradient(
                    listOf(Color(0xFF393E48), Color(0xFF1F2329), Color(0xFF13161A))
                )
                WatchFormFactor.WATCH_PRO_2 -> Brush.linearGradient(
                    listOf(Color(0xFF4B515C), Color(0xFF252930), Color(0xFF171A1F))
                )
            }

            // Watch bezel frame (front view only)
            Box(
                modifier = Modifier
                    .size(dialSize)
                    .shadow(14.dp, outerShape, ambientColor = Color(0x36000000), spotColor = Color(0x36000000))
                    .clip(outerShape)
                    .background(bezelBrush)
                    .border(
                        width = if (model == WatchFormFactor.WATCH_PRO_2) 1.5.dp else 1.dp,
                        color = Color(0xFF6B7280).copy(alpha = 0.55f),
                        shape = outerShape
                    )
                    .padding(if (isSquare) 9.dp else 10.dp),
                contentAlignment = Alignment.Center
            ) {
                // Dark inner AMOLED bezel lip + active watchface screen
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(screenShape)
                        .background(Color(0xFF060709))
                        .border(1.dp, Color.Black, screenShape),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = previewImage
                    if (bmp != null) {
                        Image(
                            bitmap = bmp,
                            contentDescription = faceName ?: "Active watch face",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        LiveStockDialFace(
                            faceName = faceName,
                            faceGroup = faceGroup,
                            now = now,
                            batteryLevel = batteryLevel,
                            todaySteps = todaySteps,
                            latestHr = latestHr,
                            isSquare = isSquare
                        )
                    }

                    // Subtle glass highlight across top-left arc
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawArc(
                            brush = Brush.verticalGradient(
                                colors = listOf(Color.White.copy(alpha = 0.14f), Color.Transparent)
                            ),
                            startAngle = 200f,
                            sweepAngle = 140f,
                            useCenter = false,
                            topLeft = Offset(size.width * 0.08f, size.height * 0.05f),
                            size = Size(size.width * 0.84f, size.height * 0.45f),
                            style = Stroke(width = 2.5f, cap = StrokeCap.Round)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(CmfSurfaceLow)
                .border(1.dp, CmfOutlineVariant.copy(alpha = 0.45f), RoundedCornerShape(50))
                .clickable(onClick = onOpenWatchFaces)
                .padding(horizontal = 12.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Outlined.Palette, null, tint = CmfPrimary, modifier = Modifier.size(13.dp))
            Text(
                text = faceName ?: "Active dial · Tap to change",
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                color = CmfOnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SideCrown(model: WatchFormFactor, modifier: Modifier = Modifier) {
    when (model) {
        WatchFormFactor.WATCH_PRO -> {
            // Sleek rectangular button on the Watch Pro right case side
            Box(
                modifier = modifier
                    .offset(x = (-4).dp)
                    .width(7.dp)
                    .height(28.dp)
                    .clip(RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xFF545A66), Color(0xFF282C34))
                        )
                    )
            )
        }
        WatchFormFactor.WATCH_PRO_2, WatchFormFactor.WATCH_3_PRO -> {
            // Signature circular knurled crown at 3 o'clock with CMF orange accent tip
            Box(
                modifier = modifier
                    .offset(x = (-3).dp)
                    .width(9.dp)
                    .height(22.dp)
                    .clip(RoundedCornerShape(topEnd = 5.dp, bottomEnd = 5.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xFF6B7280), Color(0xFF2E333B), Color(0xFF1F2329))
                        )
                    )
                    .border(0.5.dp, Color(0xFF8A92A0).copy(alpha = 0.5f), RoundedCornerShape(topEnd = 5.dp, bottomEnd = 5.dp)),
                contentAlignment = Alignment.CenterEnd
            ) {
                if (model == WatchFormFactor.WATCH_PRO_2) {
                    Box(
                        modifier = Modifier
                            .width(2.5.dp)
                            .height(14.dp)
                            .background(CmfPrimaryContainer)
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveStockDialFace(
    faceName: String?,
    faceGroup: String?,
    now: LocalTime,
    batteryLevel: Int?,
    todaySteps: Int?,
    latestHr: Int?,
    isSquare: Boolean
) {
    val isAnalog = faceGroup.equals("Analog", ignoreCase = true) ||
        (faceName?.contains("Dial", ignoreCase = true) == true && faceName != "Mono Dial")
    val accent = when {
        faceGroup.equals("Creative", ignoreCase = true) -> Color(0xFFFF6B35)
        faceGroup.equals("Digital", ignoreCase = true) -> Color(0xFFFF5500)
        faceGroup.equals("Analog", ignoreCase = true) -> Color(0xFFE5E7EB)
        else -> CmfPrimaryContainer
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    listOf(Color(0xFF15181E), Color(0xFF050608))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        if (isAnalog) {
            val watchPrimary = CmfPrimaryContainer
            Canvas(modifier = Modifier.fillMaxSize().padding(8.dp)) {
                val r = size.minDimension / 2f
                val cx = size.width / 2f
                val cy = size.height / 2f

                for (i in 0 until 12) {
                    val angle = Math.toRadians(i * 30.0 - 90.0)
                    val inner = if (i % 3 == 0) r * 0.78f else r * 0.86f
                    val outer = r * 0.94f
                    drawLine(
                        color = if (i == 0) watchPrimary else Color.White.copy(alpha = if (i % 3 == 0) 0.85f else 0.35f),
                        start = Offset((cx + cos(angle) * inner).toFloat(), (cy + sin(angle) * inner).toFloat()),
                        end = Offset((cx + cos(angle) * outer).toFloat(), (cy + sin(angle) * outer).toFloat()),
                        strokeWidth = if (i % 3 == 0) 3.5f else 2f,
                        cap = StrokeCap.Round
                    )
                }

                // Step progress arc at bottom
                val stepProgress = ((todaySteps ?: 0) / 10_000f).coerceIn(0.06f, 1f)
                drawArc(
                    color = Color.White.copy(alpha = 0.12f),
                    startAngle = 140f,
                    sweepAngle = 260f,
                    useCenter = false,
                    topLeft = Offset(cx - r * 0.56f, cy - r * 0.56f),
                    size = Size(r * 1.12f, r * 1.12f),
                    style = Stroke(width = 5f, cap = StrokeCap.Round)
                )
                drawArc(
                    color = watchPrimary,
                    startAngle = 140f,
                    sweepAngle = 260f * stepProgress,
                    useCenter = false,
                    topLeft = Offset(cx - r * 0.56f, cy - r * 0.56f),
                    size = Size(r * 1.12f, r * 1.12f),
                    style = Stroke(width = 5f, cap = StrokeCap.Round)
                )

                // Hour hand
                val hourAngle = Math.toRadians(((now.hour % 12) + now.minute / 60.0) * 30.0 - 90.0)
                drawLine(
                    color = Color.White,
                    start = Offset(cx, cy),
                    end = Offset((cx + cos(hourAngle) * r * 0.48f).toFloat(), (cy + sin(hourAngle) * r * 0.48f).toFloat()),
                    strokeWidth = 6f,
                    cap = StrokeCap.Round
                )

                // Minute hand
                val minAngle = Math.toRadians(now.minute * 6.0 - 90.0)
                drawLine(
                    color = accent,
                    start = Offset(cx, cy),
                    end = Offset((cx + cos(minAngle) * r * 0.72f).toFloat(), (cy + sin(minAngle) * r * 0.72f).toFloat()),
                    strokeWidth = 4f,
                    cap = StrokeCap.Round
                )

                drawCircle(color = watchPrimary, radius = 6f, center = Offset(cx, cy))
            }
        } else {
            // Digital / Activity Mood CMF signature dial
            val stepFrac = ((todaySteps ?: 0) / 10_000f).coerceIn(0.05f, 1f)
            val battFrac = ((batteryLevel ?: 75) / 100f).coerceIn(0.05f, 1f)
            val watchPrimary = CmfPrimaryContainer
            Canvas(modifier = Modifier.fillMaxSize().padding(7.dp)) {
                val stroke = 6.5f
                if (!isSquare) {
                    drawArc(
                        color = Color.White.copy(alpha = 0.1f),
                        startAngle = -215f,
                        sweepAngle = 250f,
                        useCenter = false,
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = watchPrimary,
                        startAngle = -215f,
                        sweepAngle = 250f * stepFrac,
                        useCenter = false,
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = Color(0xFF00C2A8).copy(alpha = 0.85f),
                        startAngle = 55f,
                        sweepAngle = 70f * battFrac,
                        useCenter = false,
                        style = Stroke(width = 4.5f, cap = StrokeCap.Round)
                    )
                } else {
                    drawRoundRect(
                        color = watchPrimary.copy(alpha = 0.5f),
                        cornerRadius = CornerRadius(24.dp.toPx()),
                        style = Stroke(width = 3f)
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                val heroIs24h = AppTimeFormat.is24Hour(LocalContext.current)
                Text(
                    text = now.format(DateTimeFormatter.ofPattern(if (heroIs24h) "HH:mm" else "h:mm")),
                    fontFamily = HeadlineFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 31.sp,
                    letterSpacing = (-1.0).sp,
                    color = Color.White
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (latestHr != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.FavoriteBorder, null, tint = Color(0xFFFF5A5F), modifier = Modifier.size(10.dp))
                            Spacer(Modifier.width(2.dp))
                            Text("$latestHr", fontFamily = InterFontFamily, fontSize = 10.sp, color = Color(0xFFD1D5DB))
                        }
                    }
                    if (todaySteps != null) {
                        Text(
                            text = "${todaySteps} stp",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.sp,
                            color = CmfPrimaryContainer
                        )
                    } else if (batteryLevel != null) {
                        Text(
                            text = "${batteryLevel}%",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.sp,
                            color = Color(0xFF00C2A8)
                        )
                    }
                }
            }
        }
    }
}
