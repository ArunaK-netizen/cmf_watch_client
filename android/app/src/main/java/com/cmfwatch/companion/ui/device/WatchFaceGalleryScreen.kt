package com.cmfwatch.companion.ui.device

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cmfwatch.companion.R
import com.cmfwatch.companion.features.FmcCatalog
import com.cmfwatch.companion.features.FmcFace
import com.cmfwatch.companion.storage.WatchFaceFavoritesStore
import com.cmfwatch.companion.ui.components.CmfConfirmPopup
import com.cmfwatch.companion.ui.components.CmfDetailScaffold
import com.cmfwatch.companion.ui.components.CmfPillShape
import com.cmfwatch.companion.ui.components.CmfSegmented
import com.cmfwatch.companion.ui.components.cmfCard
import com.cmfwatch.companion.ui.theme.CmfBackground
import com.cmfwatch.companion.ui.theme.CmfError
import com.cmfwatch.companion.ui.theme.CmfOnSurface
import com.cmfwatch.companion.ui.theme.CmfOnSurfaceVariant
import com.cmfwatch.companion.ui.theme.CmfOutlineVariant
import com.cmfwatch.companion.ui.theme.CmfPrimary
import com.cmfwatch.companion.ui.theme.CmfPrimaryContainer
import com.cmfwatch.companion.ui.theme.CmfSurfaceContainer
import com.cmfwatch.companion.ui.theme.CmfSurfaceLowest
import com.cmfwatch.companion.ui.theme.CmfTertiary
import com.cmfwatch.companion.ui.theme.HeadlineFontFamily
import com.cmfwatch.companion.ui.theme.InterFontFamily
import kotlinx.coroutines.launch
import java.time.Instant
import java.util.Locale

private enum class FaceSource { COMMUNITY, FILE }

internal enum class FaceSortOrder(val label: String, val labelRes: Int) {
    MOST_DOWNLOADED("Most downloads", R.string.faces_sort_most_dl),
    LEAST_DOWNLOADED("Fewest downloads", R.string.faces_sort_least_dl),
    NEWEST("Newest", R.string.faces_sort_newest),
    OLDEST("Oldest", R.string.faces_sort_oldest),
    MOST_LIKED("Most liked", R.string.faces_sort_most_liked),
    NAME_AZ("Name A-Z", R.string.faces_sort_name)
}

internal fun sortWatchFaces(faces: List<FmcFace>, order: FaceSortOrder): List<FmcFace> {
    val byName = compareBy<FmcFace> { it.name.lowercase(Locale.ROOT) }.thenBy { it.id }
    return when (order) {
        FaceSortOrder.MOST_DOWNLOADED -> faces.sortedWith(compareByDescending<FmcFace> { it.downloads }.thenBy { it.name.lowercase(Locale.ROOT) }.thenBy { it.id })
        FaceSortOrder.LEAST_DOWNLOADED -> faces.sortedWith(compareBy<FmcFace> { it.downloads }.thenBy { it.name.lowercase(Locale.ROOT) }.thenBy { it.id })
        FaceSortOrder.NEWEST -> faces.sortedWith(compareByDescending<FmcFace> { it.createdEpochMillis() ?: Long.MIN_VALUE }.then(byName))
        FaceSortOrder.OLDEST -> faces.sortedWith(compareBy<FmcFace> { it.createdEpochMillis() ?: Long.MAX_VALUE }.then(byName))
        FaceSortOrder.MOST_LIKED -> faces.sortedWith(compareByDescending<FmcFace> { it.likes }.then(byName))
        FaceSortOrder.NAME_AZ -> faces.sortedWith(byName)
    }
}

private fun FmcFace.createdEpochMillis(): Long? =
    created.trim().replaceFirst(" ", "T").takeIf { it.isNotEmpty() }?.let {
        runCatching { Instant.parse(it).toEpochMilli() }.getOrNull()
    }

private sealed interface GalleryInstall {
    data object Idle : GalleryInstall
    data object Downloading : GalleryInstall
    data class Installing(val progress: Float) : GalleryInstall
    data object Done : GalleryInstall
    data class Failed(val reason: String) : GalleryInstall
}

/**
 * Watch faces: browse the FMC community catalogue (fmc.tools) and install a face in one tap,
 * or install a .bin file from the phone.
 */
@Composable
fun WatchFaceGalleryScreen(
    canInstall: Boolean,
    onBack: () -> Unit,
    onFlashWatchface: (ByteArray, (Float) -> Unit, (Boolean) -> Unit) -> Unit
) {
    val context = LocalContext.current
    val catalog = remember { FmcCatalog.getInstance(context) }
    val favoritesStore = remember { WatchFaceFavoritesStore.getInstance(context) }
    val favorites by favoritesStore.favorites.collectAsState()
    var source by rememberSaveable { mutableStateOf(FaceSource.COMMUNITY) }
    var showingFavorites by rememberSaveable { mutableStateOf(false) }
    var sortOrder by rememberSaveable { mutableStateOf(FaceSortOrder.MOST_DOWNLOADED) }
    var showSortMenu by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var shown by rememberSaveable { mutableIntStateOf(PAGE) }
    var reload by remember { mutableIntStateOf(0) }
    var faces by remember { mutableStateOf<List<FmcFace>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var opened by remember { mutableStateOf<FmcFace?>(null) }
    var showFileDialog by remember { mutableStateOf(false) }

    LaunchedEffect(canInstall) {
        if (canInstall) com.cmfwatch.companion.ble.CmfBleManager.getInstance(context).refreshWatchfaces()
    }

    LaunchedEffect(reload) {
        error = null
        runCatching { catalog.faces(refresh = reload > 0) }
            .onSuccess {
                faces = it
                com.cmfwatch.companion.ble.CmfBleManager.getInstance(context).refreshKnownFaceNames()
            }
            .onFailure { error = "Couldn't load the catalogue. Check your internet connection." }
    }

    val visible = remember(faces, query, showingFavorites, favorites, sortOrder) {
        val q = query.trim().lowercase()
        val filtered = (faces ?: emptyList())
            .filter { (!showingFavorites || it.id in favorites) && (q.isEmpty() || it.name.lowercase().contains(q) || it.creator.lowercase().contains(q)) }
        sortWatchFaces(filtered, if (showingFavorites) FaceSortOrder.MOST_DOWNLOADED else sortOrder)
    }

    CmfDetailScaffold(
        title = stringResource(R.string.device_watch_faces),
        eyebrow = stringResource(R.string.nav_device),
        backLabel = stringResource(R.string.nav_device),
        onBack = onBack
    ) {
        item { OnYourWatch(canInstall) }
        item {
            val communityLbl = stringResource(R.string.faces_source_community)
            val fileLbl = stringResource(R.string.faces_source_file)
            CmfSegmented(
                options = FaceSource.entries,
                selected = source,
                label = { if (it == FaceSource.COMMUNITY) communityLbl else fileLbl },
                onSelect = { source = it }
            )
        }

        if (source == FaceSource.FILE) {
            item {
                Column(Modifier.fillMaxWidth().cmfCard().padding(20.dp)) {
                    Icon(Icons.Outlined.FileOpen, null, tint = CmfPrimary, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.height(10.dp))
                    Text(stringResource(R.string.faces_install_bin), fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = CmfOnSurface)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.faces_install_bin_sub),
                        fontFamily = InterFontFamily, fontSize = 13.sp, lineHeight = 18.sp, color = CmfOnSurfaceVariant
                    )
                    Spacer(Modifier.height(16.dp))
                    PillButton(stringResource(R.string.faces_choose_file), enabled = true, onClick = { showFileDialog = true })
                }
            }
            return@CmfDetailScaffold
        }

        item {
            SearchField(query) { query = it; shown = PAGE }
        }
        item {
            val allLabel = stringResource(R.string.faces_all)
            val favLabel = "${stringResource(R.string.faces_favorites)} (${favorites.size})"
            CmfSegmented(
                options = listOf(false, true),
                selected = showingFavorites,
                label = { if (it) favLabel else allLabel },
                onSelect = { showingFavorites = it; shown = PAGE }
            )
        }
        if (!showingFavorites) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.faces_sort_by), fontFamily = InterFontFamily, fontSize = 13.sp, color = CmfOnSurfaceVariant)
                    Box {
                        Row(
                            modifier = Modifier.clip(CmfPillShape).background(CmfSurfaceContainer)
                                .clickable { showSortMenu = true }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(stringResource(sortOrder.labelRes), fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = CmfOnSurface)
                            Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = null, tint = CmfOnSurfaceVariant, modifier = Modifier.size(18.dp))
                        }
                        DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                            FaceSortOrder.entries.forEach { order ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(order.labelRes), fontFamily = InterFontFamily) },
                                    onClick = {
                                        sortOrder = order
                                        showSortMenu = false
                                        shown = PAGE
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        when {
            error != null && faces == null -> item {
                Column(Modifier.fillMaxWidth().cmfCard().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(error!!, fontFamily = InterFontFamily, fontSize = 14.sp, color = CmfOnSurfaceVariant, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(12.dp))
                    PillButton("Try again", enabled = true, onClick = { reload++ })
                }
            }
            faces == null -> item {
                Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = CmfPrimaryContainer)
                }
            }
            visible.isEmpty() -> item {
                Text(
                    if (showingFavorites && query.isBlank()) stringResource(R.string.faces_favorites_empty)
                    else "No faces match \"$query\".",
                    fontFamily = InterFontFamily, fontSize = 14.sp, color = CmfOnSurfaceVariant, modifier = Modifier.padding(8.dp)
                )
            }
            else -> {
                val rows = visible.take(shown).chunked(2)
                rows.forEachIndexed { i, row ->
                    item(key = "row$i-${row.first().id}") {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { face ->
                                FaceTile(
                                    face = face,
                                    catalog = catalog,
                                    modifier = Modifier.weight(1f),
                                    isFavorite = face.id in favorites,
                                    onToggleFavorite = { favoritesStore.toggle(face.id) },
                                    onClick = { opened = face }
                                )
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
                if (visible.size > shown) {
                    item {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            PillButton("Show more (${visible.size - shown})", enabled = true, onClick = { shown += PAGE })
                        }
                    }
                }
            }
        }

        item {
            Text(
                "Community faces come from FMC (fmc.tools), an open-source community project. Each face belongs to its creator. Not made by Nothing or CMF.",
                fontFamily = InterFontFamily, fontSize = 11.sp, lineHeight = 15.sp, color = CmfOnSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }

    opened?.let { face ->
        FaceSheet(
            face = face,
            catalog = catalog,
            canInstall = canInstall,
            isFavorite = face.id in favorites,
            onToggleFavorite = { favoritesStore.toggle(face.id) },
            onDismiss = { opened = null }
        )
    }
    if (showFileDialog) {
        WatchFaceManagerDialog(canInstall = canInstall, onDismiss = { showFileDialog = false }, onFlashWatchface = onFlashWatchface)
    }
}

private const val PAGE = 12

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(CmfPillShape).background(CmfSurfaceLowest).border(1.dp, CmfOutlineVariant.copy(alpha = 0.5f), CmfPillShape)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Outlined.Search, null, tint = CmfOnSurfaceVariant, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(stringResource(R.string.faces_search_hint), fontFamily = InterFontFamily, fontSize = 14.sp, color = CmfOnSurfaceVariant)
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(fontFamily = InterFontFamily, fontSize = 14.sp, color = CmfOnSurface),
                cursorBrush = SolidColor(CmfPrimaryContainer),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun FacePreview(url: String?, catalog: FmcCatalog, size: Dp? = null, modifier: Modifier = Modifier) {
    var image by remember(url) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    LaunchedEffect(url) {
        image = url?.let { catalog.image(it) }
    }
    Box(
        modifier.then(if (size != null) Modifier.size(size) else Modifier.fillMaxWidth().aspectRatio(1f))
            .clip(CircleShape)
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        val img = image
        if (img != null) Image(img, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().aspectRatio(1f))
        else CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = CmfSurfaceContainer)
    }
}

@Composable
private fun FaceTile(
    face: FmcFace,
    catalog: FmcCatalog,
    modifier: Modifier,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onClick: () -> Unit
) {
    Column(modifier.cmfCard().clickable(onClick = onClick).padding(12.dp)) {
        FacePreview(face.previewUrl, catalog)
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(face.name, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = CmfOnSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            FavoriteButton(isFavorite, onToggleFavorite)
        }
        Text(
            listOfNotNull(face.creator.ifBlank { null }, if (face.downloads > 0) "${face.downloads} installs" else null).joinToString(" · "),
            fontFamily = InterFontFamily, fontSize = 11.sp, color = CmfOnSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FaceSheet(
    face: FmcFace,
    catalog: FmcCatalog,
    canInstall: Boolean,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ble = remember { com.cmfwatch.companion.ble.CmfBleManager.getInstance(context) }
    val installedFaces by ble.installedFaces.collectAsState()
    val reportedCount by ble.reportedFaceCount.collectAsState()
    val installedList = installedFaces.orEmpty()
    val usedSlots = maxOf(installedList.size, reportedCount ?: 0)
    val needsSlotPick = canInstall && installedList.isNotEmpty() && usedSlots >= com.cmfwatch.companion.ble.CmfBleManager.FACE_CAPACITY
    var replaceId by remember(face.id, installedList) {
        mutableStateOf(
            installedList.firstOrNull { it.fromThisApp }?.id ?: installedList.lastOrNull()?.id
        )
    }
    var state by remember { mutableStateOf<GalleryInstall>(GalleryInstall.Idle) }
    val busy = state is GalleryInstall.Downloading || state is GalleryInstall.Installing

    ModalBottomSheet(
        onDismissRequest = { if (!busy) onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { !busy }),
        containerColor = CmfBackground
    ) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            FacePreview(face.previewUrl, catalog, size = 180.dp)
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.width(48.dp))
                Text(face.name, fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = CmfOnSurface, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                FavoriteButton(isFavorite, onToggleFavorite)
            }
            if (face.creator.isNotBlank()) Text("by ${face.creator}", fontFamily = InterFontFamily, fontSize = 13.sp, color = CmfOnSurfaceVariant)
            if (face.description.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(face.description, fontFamily = InterFontFamily, fontSize = 13.sp, lineHeight = 18.sp, color = CmfOnSurfaceVariant, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            if (needsSlotPick && state != GalleryInstall.Done) {
                Spacer(Modifier.height(14.dp))
                Column(Modifier.fillMaxWidth()) {
                    Text(
                        "Watch is full (${com.cmfwatch.companion.ble.CmfBleManager.FACE_CAPACITY} slots) — choose a face to replace:",
                        fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = CmfOnSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    installedList.forEach { slotFace ->
                        val selected = replaceId == slotFace.id
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                                .clip(CmfPillShape)
                                .background(if (selected) CmfPrimaryContainer.copy(alpha = 0.14f) else CmfSurfaceContainer)
                                .border(1.dp, if (selected) CmfPrimaryContainer else Color.Transparent, CmfPillShape)
                                .clickable(enabled = !busy) { replaceId = slotFace.id }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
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
            Spacer(Modifier.height(16.dp))

            when (val s = state) {
                GalleryInstall.Downloading -> Progress("Downloading…", null)
                is GalleryInstall.Installing -> Progress("Installing on your watch… ${(s.progress * 100).toInt()}%", s.progress)
                GalleryInstall.Done -> Text("Installed. Your watch is showing ${face.name}.", fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = CmfTertiary, textAlign = TextAlign.Center)
                is GalleryInstall.Failed -> Text(s.reason, fontFamily = InterFontFamily, fontSize = 13.sp, color = CmfError, textAlign = TextAlign.Center)
                GalleryInstall.Idle -> Unit
            }
            if (state !is GalleryInstall.Idle) Spacer(Modifier.height(14.dp))

            if (state != GalleryInstall.Done) {
                val chosenReplace = if (needsSlotPick) replaceId else null
                PillButton(
                    text = when {
                        !canInstall -> "Connect your watch to install"
                        needsSlotPick -> "Replace & install"
                        else -> "Install on watch"
                    },
                    enabled = canInstall && !busy && (!needsSlotPick || chosenReplace != null),
                    icon = Icons.Outlined.Download,
                    onClick = {
                        state = GalleryInstall.Downloading
                        scope.launch {
                            val bytes = runCatching { catalog.download(face) }.getOrElse {
                                state = GalleryInstall.Failed("Couldn't download this face. Check your connection and try again.")
                                return@launch
                            }
                            state = GalleryInstall.Installing(0f)
                            val cachedPreview = face.previewUrl?.let { catalog.image(it) }?.asAndroidBitmap()
                            val onDone: (Boolean) -> Unit = { ok ->
                                state = if (ok) GalleryInstall.Done else GalleryInstall.Failed(ble.lastWatchfaceError ?: "The watch didn't accept this face. Keep the watch close and try again.")
                                if (ok) scope.launch { catalog.countInstall(face) }
                            }
                            ble.flashWatchface(
                                binBytes = bytes,
                                onProgress = { p -> state = GalleryInstall.Installing(p) },
                                onComplete = onDone,
                                replaceFaceId = chosenReplace,
                                seed = face.id,
                                previewBitmap = cachedPreview,
                                displayName = face.name
                            )
                        }
                    }
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "View on fmc.tools",
                fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = CmfPrimary,
                modifier = Modifier.clip(CmfPillShape).clickable {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(FmcCatalog.pageUrl(face)))) }
                }.padding(10.dp)
            )
        }
    }
}

@Composable
private fun FavoriteButton(isFavorite: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
            contentDescription = if (isFavorite) "Remove from favorites" else "Add to favorites",
            tint = if (isFavorite) CmfError else CmfOnSurfaceVariant
        )
    }
}

@Composable
private fun Progress(label: String, progress: Float?) {
    Column(Modifier.fillMaxWidth()) {
        if (progress == null) {
            LinearProgressIndicator(Modifier.fillMaxWidth().height(6.dp).clip(CmfPillShape), color = CmfPrimaryContainer, trackColor = CmfSurfaceContainer)
        } else {
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(CmfPillShape), color = CmfPrimaryContainer, trackColor = CmfSurfaceContainer)
        }
        Spacer(Modifier.height(6.dp))
        Text(label, fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurfaceVariant)
    }
}

@Composable
private fun PillButton(text: String, enabled: Boolean, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, onClick: () -> Unit) {
    Row(
        Modifier.clip(CmfPillShape).background(if (enabled) CmfPrimaryContainer else CmfSurfaceContainer)
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 22.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, null, tint = if (enabled) Color.White else CmfOnSurfaceVariant, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = if (enabled) Color.White else CmfOnSurfaceVariant)
    }
}

/**
 * The faces currently on the watch, with Remove. The watch holds a fixed number of faces and
 * refuses new ones when full, so this is where room is made.
 */
@Composable
private fun OnYourWatch(connected: Boolean) {
    val context = LocalContext.current
    val ble = remember { com.cmfwatch.companion.ble.CmfBleManager.getInstance(context) }
    val faces by ble.installedFaces.collectAsState()
    val reportedCount by ble.reportedFaceCount.collectAsState()
    val busy by ble.faceTransferBusy.collectAsState()
    var confirm by remember { mutableStateOf<com.cmfwatch.companion.ble.InstalledFace?>(null) }
    var removingId by remember { mutableStateOf<Int?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val capacity = com.cmfwatch.companion.ble.CmfBleManager.FACE_CAPACITY

    Column(Modifier.fillMaxWidth().cmfCard().padding(horizontal = 18.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.faces_on_watch), fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = CmfOnSurface, modifier = Modifier.weight(1f))
            faces?.let { list ->
                val used = maxOf(list.size, reportedCount ?: 0)
                val free = (capacity - used).coerceAtLeast(0)
                Text(
                    if (free == 0) stringResource(R.string.faces_full, used) else stringResource(R.string.faces_slots, used, free),
                    fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp,
                    color = if (free == 0) CmfError else CmfOnSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        when {
            faces == null -> Text(
                stringResource(if (connected) R.string.faces_waiting_watch else R.string.faces_connect_watch),
                fontFamily = InterFontFamily, fontSize = 13.sp, color = CmfOnSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp)
            )
            faces!!.isEmpty() -> Text(stringResource(R.string.faces_none_reported), fontFamily = InterFontFamily, fontSize = 13.sp, color = CmfOnSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
            else -> faces!!.forEachIndexed { i, face ->
                if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(CmfOutlineVariant.copy(alpha = 0.35f)))
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(face.name, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = CmfOnSurface)
                        Text(face.detail, fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurfaceVariant)
                    }
                    if (removingId == face.id) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = CmfPrimaryContainer)
                    } else {
                        val enabled = connected && !busy
                        Text(
                            stringResource(R.string.faces_remove),
                            fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                            color = if (enabled) CmfError else CmfOnSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.clip(CmfPillShape).clickable(enabled = enabled) { confirm = face }.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
        message?.let {
            Spacer(Modifier.height(6.dp))
            Text(it, fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurfaceVariant)
        }
    }

    confirm?.let { face ->
        CmfConfirmPopup(
            title = "Remove ${face.name}?",
            body = "Deletes this watch face from your watch to free up a dial slot. You can always install it again later.",
            icon = Icons.Outlined.DeleteOutline,
            confirmText = "Remove",
            destructive = true,
            onConfirm = {
                confirm = null
                removingId = face.id
                message = null
                ble.deleteWatchface(face.id) { ok, why ->
                    removingId = null
                    message = if (ok) "Removed ${face.name}." else why
                }
            },
            onDismiss = { confirm = null }
        )
    }
}
