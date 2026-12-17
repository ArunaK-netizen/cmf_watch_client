package com.cmfwatch.companion.ui.device

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cmfwatch.companion.R
import com.cmfwatch.companion.ble.CmfBleManager
import com.cmfwatch.companion.ble.PhotoWatchfaceEncoder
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
import com.cmfwatch.companion.ui.theme.CmfSurfaceContainer
import com.cmfwatch.companion.ui.theme.CmfSurfaceLow
import com.cmfwatch.companion.ui.theme.CmfTertiary
import com.cmfwatch.companion.ui.theme.HeadlineFontFamily
import com.cmfwatch.companion.ui.theme.InterFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val CLOCK_SWATCHES = listOf(
    Color(0xFFFFFFFF),
    Color(0xFFFF5326),
    Color(0xFF00D68F),
    Color(0xFF4BA3FF),
    Color(0xFFFFD166),
    Color(0xFF1A1A1D)
)

private sealed interface PhotoInstallState {
    data object Idle : PhotoInstallState
    data object Encoding : PhotoInstallState
    data class Installing(val progress: Float) : PhotoInstallState
    data object Done : PhotoInstallState
    data class Failed(val reason: String) : PhotoInstallState
}

@Composable
fun CustomPhotoFaceScreen(
    canInstall: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val ble = remember { CmfBleManager.getInstance(context) }
    val installedFaces by ble.installedFaces.collectAsState()
    val reportedCount by ble.reportedFaceCount.collectAsState()
    val busy by ble.faceTransferBusy.collectAsState()
    val scope = rememberCoroutineScope()

    var sourceBitmap by remember { mutableStateOf(createDefaultGradientBitmap()) }
    var photoLabel by remember { mutableStateOf("Photo Dial") }
    var style by remember { mutableStateOf(PhotoWatchfaceEncoder.ClockStyle.CLASSIC) }
    var placement by remember { mutableStateOf(PhotoWatchfaceEncoder.ClockPlacement.TOP) }
    var tintColor by remember { mutableStateOf(CLOCK_SWATCHES.first()) }
    var replaceFaceId by remember { mutableStateOf<Int?>(null) }
    var installState by remember { mutableStateOf<PhotoInstallState>(PhotoInstallState.Idle) }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            }
            if (loaded != null) {
                sourceBitmap = PhotoWatchfaceEncoder.renderSquareBitmap(loaded, PhotoWatchfaceEncoder.FULL_WIDTH)
                photoLabel = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.')?.take(24) ?: "Photo Dial"
                installState = PhotoInstallState.Idle
            } else {
                installState = PhotoInstallState.Failed(context.getString(R.string.photo_face_decode_failed))
            }
        }
    }

    val usedSlots = maxOf(installedFaces?.size ?: 0, reportedCount ?: 0)
    val needsSlotPick = usedSlots >= CmfBleManager.FACE_CAPACITY
    val slots = installedFaces.orEmpty()
    val isBusy = busy || installState is PhotoInstallState.Encoding || installState is PhotoInstallState.Installing

    CmfDetailScaffold(
        title = stringResource(R.string.photo_face_title),
        eyebrow = stringResource(R.string.device_watch_faces),
        backLabel = stringResource(R.string.device_watch_faces),
        onBack = onBack,
        modifier = modifier
    ) {
        item {
            Column(
                modifier = Modifier.fillMaxWidth().cmfCard().padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Live circular Watch Pro 2 dial preview
                Box(
                    modifier = Modifier
                        .size(210.dp)
                        .clip(CircleShape)
                        .background(Color.Black)
                        .border(4.dp, CmfOutlineVariant.copy(alpha = 0.7f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = sourceBitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().clip(CircleShape)
                    )
                    // Subtle scrim around clock region for legibility in preview
                    val alignment = when (placement) {
                        PhotoWatchfaceEncoder.ClockPlacement.TOP -> Alignment.TopCenter
                        PhotoWatchfaceEncoder.ClockPlacement.CENTER -> Alignment.Center
                        PhotoWatchfaceEncoder.ClockPlacement.BOTTOM -> Alignment.BottomCenter
                    }
                    Column(
                        modifier = Modifier
                            .align(alignment)
                            .padding(vertical = 22.dp, horizontal = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = when (style) {
                                PhotoWatchfaceEncoder.ClockStyle.MINIMAL -> "10\n09"
                                PhotoWatchfaceEncoder.ClockStyle.SPLIT -> "10 : 09"
                                else -> "10:09"
                            },
                            fontFamily = HeadlineFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = if (style == PhotoWatchfaceEncoder.ClockStyle.MINIMAL) 30.sp else 34.sp,
                            lineHeight = 32.sp,
                            textAlign = TextAlign.Center,
                            color = tintColor
                        )
                        if (style == PhotoWatchfaceEncoder.ClockStyle.CLASSIC || style == PhotoWatchfaceEncoder.ClockStyle.COMPACT) {
                            Text(
                                text = "THU 17",
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp,
                                letterSpacing = 1.sp,
                                color = tintColor.copy(alpha = 0.9f)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier
                        .clip(CmfPillShape)
                        .background(CmfSurfaceContainer)
                        .clickable(enabled = !isBusy) { imagePicker.launch("image/*") }
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, tint = CmfPrimary, modifier = Modifier.size(18.dp))
                    Text(
                        stringResource(R.string.photo_face_pick_image),
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = CmfOnSurface
                    )
                }
            }
        }

        item {
            Column(
                modifier = Modifier.fillMaxWidth().cmfCard().padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    stringResource(R.string.photo_face_clock_style),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = CmfOnSurfaceVariant
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PhotoWatchfaceEncoder.ClockStyle.entries.forEach { itemStyle ->
                        val selected = itemStyle == style
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(CmfPillShape)
                                .background(if (selected) CmfPrimaryContainer else CmfSurfaceLow)
                                .clickable(enabled = !isBusy) { style = itemStyle }
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(itemStyle.labelRes),
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp,
                                color = if (selected) CmfOnPrimary else CmfOnSurface,
                                maxLines = 1
                            )
                        }
                    }
                }

                Text(
                    stringResource(R.string.photo_face_clock_pos),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = CmfOnSurfaceVariant
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PhotoWatchfaceEncoder.ClockPlacement.entries.forEach { pos ->
                        val selected = pos == placement
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(CmfPillShape)
                                .background(if (selected) CmfPrimaryContainer else CmfSurfaceLow)
                                .clickable(enabled = !isBusy) { placement = pos }
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(pos.labelRes),
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = if (selected) CmfOnPrimary else CmfOnSurface
                            )
                        }
                    }
                }

                Text(
                    stringResource(R.string.photo_face_clock_color),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = CmfOnSurfaceVariant
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CLOCK_SWATCHES.forEach { swatch ->
                        val selected = swatch == tintColor
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(swatch)
                                .border(
                                    width = if (selected) 3.dp else 1.dp,
                                    color = if (selected) CmfPrimary else CmfOutlineVariant,
                                    shape = CircleShape
                                )
                                .clickable(enabled = !isBusy) { tintColor = swatch },
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Icon(
                                    Icons.Outlined.Check,
                                    contentDescription = null,
                                    tint = if (swatch == Color(0xFFFFFFFF) || swatch == Color(0xFFFFD166)) Color.Black else Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (needsSlotPick && slots.isNotEmpty()) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().cmfCard().padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        stringResource(R.string.photo_face_replace_slot),
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = CmfError
                    )
                    slots.forEach { slotFace ->
                        val selected = replaceFaceId == slotFace.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CmfPillShape)
                                .background(if (selected) CmfPrimaryContainer.copy(alpha = 0.14f) else CmfSurfaceLow)
                                .border(1.dp, if (selected) CmfPrimaryContainer else Color.Transparent, CmfPillShape)
                                .clickable(enabled = !isBusy) { replaceFaceId = slotFace.id }
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                slotFace.name,
                                fontFamily = InterFontFamily,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                fontSize = 13.sp,
                                color = if (selected) CmfPrimary else CmfOnSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Text(slotFace.detail, fontFamily = InterFontFamily, fontSize = 11.sp, color = CmfOnSurfaceVariant)
                        }
                    }
                }
            }
        }

        item {
            Column(
                modifier = Modifier.fillMaxWidth().cmfCard().padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (val s = installState) {
                    PhotoInstallState.Encoding -> {
                        LinearProgressIndicator(Modifier.fillMaxWidth().height(6.dp).clip(CmfPillShape), color = CmfPrimaryContainer, trackColor = CmfSurfaceContainer)
                        Text(stringResource(R.string.photo_face_encoding), fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurfaceVariant)
                    }
                    is PhotoInstallState.Installing -> {
                        LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(CmfPillShape), color = CmfPrimaryContainer, trackColor = CmfSurfaceContainer)
                        Text(stringResource(R.string.photo_face_installing, (s.progress * 100).toInt()), fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurfaceVariant)
                    }
                    PhotoInstallState.Done -> {
                        Text(stringResource(R.string.photo_face_installed), fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = CmfTertiary, textAlign = TextAlign.Center)
                    }
                    is PhotoInstallState.Failed -> {
                        Text(s.reason, fontFamily = InterFontFamily, fontSize = 13.sp, color = CmfError, textAlign = TextAlign.Center)
                    }
                    PhotoInstallState.Idle -> Unit
                }

                val installEnabled = canInstall && !isBusy && (!needsSlotPick || replaceFaceId != null)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CmfPillShape)
                        .background(if (installEnabled) CmfPrimaryContainer else CmfSurfaceContainer)
                        .clickable(enabled = installEnabled) {
                            installState = PhotoInstallState.Encoding
                            scope.launch {
                                val encoded = withContext(Dispatchers.Default) {
                                    PhotoWatchfaceEncoder.encodeBitmapForWatchPro2(sourceBitmap)
                                }
                                val init2 = PhotoWatchfaceEncoder.buildPhotoInit2(
                                    binSize = encoded.binBytes.size,
                                    styleId = style.styleId,
                                    posX = placement.posX,
                                    posY = placement.posY,
                                    color565 = PhotoWatchfaceEncoder.color565(tintColor.toArgb())
                                )
                                installState = PhotoInstallState.Installing(0.02f)
                                ble.flashPhotoWatchface(
                                    photoBin = encoded.binBytes,
                                    init2Payload = init2,
                                    label = photoLabel,
                                    previewBitmap = encoded.previewBitmap,
                                    replaceFaceId = if (needsSlotPick) replaceFaceId else null,
                                    onProgress = { p -> installState = PhotoInstallState.Installing(p) },
                                    onComplete = { ok ->
                                        installState = if (ok) {
                                            PhotoInstallState.Done
                                        } else {
                                            PhotoInstallState.Failed(ble.lastWatchfaceError ?: context.getString(R.string.photo_face_failed_generic))
                                        }
                                    }
                                )
                            }
                        }
                        .padding(vertical = 13.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Outlined.Watch,
                        contentDescription = null,
                        tint = if (installEnabled) CmfOnPrimary else CmfOnSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(if (canInstall) R.string.photo_face_install else R.string.photo_face_connect_first),
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = if (installEnabled) CmfOnPrimary else CmfOnSurfaceVariant
                    )
                }
            }
        }
    }
}

private fun createDefaultGradientBitmap(): Bitmap {
    val size = PhotoWatchfaceEncoder.FULL_WIDTH
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            0f, 0f, size.toFloat(), size.toFloat(),
            intArrayOf(0xFF141824.toInt(), 0xFF2B1C19.toInt(), 0xFFE84C22.toInt()),
            floatArrayOf(0f, 0.58f, 1f),
            Shader.TileMode.CLAMP
        )
    }
    canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
    return bmp
}
