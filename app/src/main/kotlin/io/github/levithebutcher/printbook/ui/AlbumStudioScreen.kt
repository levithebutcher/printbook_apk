package io.github.levithebutcher.printbook.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.core.content.FileProvider
import io.github.levithebutcher.printbook.photo.ALBUM_CAPTION_COLORS
import io.github.levithebutcher.printbook.photo.ALBUM_NUP_COUNTS
import io.github.levithebutcher.printbook.photo.AdjustState
import io.github.levithebutcher.printbook.photo.AlbumBgFit
import io.github.levithebutcher.printbook.photo.AlbumBgPreset
import io.github.levithebutcher.printbook.photo.AlbumCaptionBgMode
import io.github.levithebutcher.printbook.photo.AlbumCaptionFont
import io.github.levithebutcher.printbook.photo.AlbumCaptionItem
import io.github.levithebutcher.printbook.photo.AlbumExporter
import io.github.levithebutcher.printbook.photo.AlbumFonts
import io.github.levithebutcher.printbook.photo.AlbumFrameStyle
import io.github.levithebutcher.printbook.photo.AlbumLayoutTemplates
import io.github.levithebutcher.printbook.photo.AlbumPagePattern
import io.github.levithebutcher.printbook.photo.AlbumPhotoItem
import io.github.levithebutcher.printbook.photo.AlbumTemplate
import io.github.levithebutcher.printbook.photo.AlbumTextGradient
import io.github.levithebutcher.printbook.photo.LocalExportStorage
import io.github.levithebutcher.printbook.photo.MAX_ALBUM_CAPTIONS
import io.github.levithebutcher.printbook.photo.MAX_ALBUM_PAGES
import io.github.levithebutcher.printbook.photo.MAX_ALBUM_PHOTOS
import io.github.levithebutcher.printbook.photo.PaperOrientation
import io.github.levithebutcher.printbook.photo.PaperPreset
import io.github.levithebutcher.printbook.photo.PhotoFilterPreset
import io.github.levithebutcher.printbook.photo.PhotoProcessor
import io.github.levithebutcher.printbook.photo.SheetExportFormat
import io.github.levithebutcher.printbook.ui.theme.LocalPrintBookPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private enum class AlbumSubTab(val label: String) {
    LAYOUT("Layout"),
    PHOTO("Photo"),
    FRAME("Frame"),
    TEXT("Text"),
}

/**
 * Album Studio v2:
 * - Multi-page PDF album with Undo/Redo & auto-saved JSON draft (`filesDir/album_draft.json`)
 * - Clean interchangeable `2-Up` button cycling `2 / 3 / 4 / 6 / 8-Up` (no `↻` symbol) + Scatter/Mag/Heart/Grid
 * - Exact Photo Studio 11 filters reused per photo (`PhotoProcessor.applyAdjust`) + Polaroid note + Swap/Dup/Del
 * - 7 Frame styles (`None`, `Border`, `Polaroid`, `Rounded`, `Circle`, `Film Strip`, `Tape`) + Shadow toggle
 * - Custom Page Background image import (`+`) with `Cover / Fit` & `Overlay Dim` + 4 vector patterns
 * - Advanced multi-captions: 8 bundled offline calligraphy fonts + Sans/Serif/Mono, solid & 8 gradient text colors,
 *   Bold/Italic, Size/Angle/Alpha, rounded Text Pill (`Off / Light / Dark`), smart pink center snap hairlines
 * - Clean full-screen print preview modal (`👁`) & Gallery/Camera photo import.
 */
@Composable
fun PrintBookAlbumStudioScreen(
    album: AlbumStudioStateHolder,
    onBack: () -> Unit,
    onExportSaved: (uri: Uri, fileName: String, summary: String, isPdf: Boolean) -> Unit,
    onPrintTempPdf: (File) -> Unit,
) {
    val p = LocalPrintBookPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var activeTab by remember { mutableStateOf(AlbumSubTab.LAYOUT) }
    var isLoadingPhotos by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }
    var showAddMenu by remember { mutableStateOf(false) }
    var showSavePopup by remember { mutableStateOf(false) }
    var showCleanPreview by remember { mutableStateOf(false) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var pendingSwapPhotoId by remember { mutableStateOf<Int?>(null) }
    var snapCenterV by remember { mutableStateOf(false) }
    var snapCenterH by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val pg = album.currentPage

    LaunchedEffect(Unit) {
        album.loadDraftIfNeeded(context)
    }

    // Debounced auto-save draft whenever layout, frames, backgrounds, pages or captions change
    val draftSig = remember(
        album.paper,
        album.orientation,
        album.exportDpi,
        album.activePageIndex,
        album.pages.size,
        pg.bgPreset,
        pg.customBgUri,
        pg.customBgFit,
        pg.customBgDim,
        pg.pattern,
        pg.frameStyle,
        pg.shadowEnabled,
        pg.activeTemplate,
        pg.nupIndex,
        pg.items.toList(),
        pg.captions.toList(),
    ) {
        System.identityHashCode(pg) to (pg.items.hashCode() * 31 + pg.captions.hashCode() + pg.bgPreset.ordinal * 7 + pg.frameStyle.ordinal * 13 + pg.pattern.ordinal * 17 + (pg.customBgDim * 100).roundToInt() + (pg.customBgUri?.hashCode() ?: 0) + pg.customBgFit.ordinal * 3 + if (pg.shadowEnabled) 1 else 0)
    }
    LaunchedEffect(draftSig) {
        if (!album.draftLoaded) return@LaunchedEffect
        delay(450L)
        album.saveDraft(context)
    }

    LaunchedEffect(statusMessage) {
        if (statusMessage != null) { delay(2200L); statusMessage = null }
    }
    LaunchedEffect(errorMessage) {
        if (errorMessage != null) { delay(3200L); errorMessage = null }
    }

    fun updatePhoto(id: Int, transform: (AlbumPhotoItem) -> AlbumPhotoItem) {
        val idx = pg.items.indexOfFirst { it.id == id }
        if (idx >= 0) pg.items[idx] = transform(pg.items[idx])
    }

    fun updateCaption(id: Int, transform: (AlbumCaptionItem) -> AlbumCaptionItem) {
        val idx = pg.captions.indexOfFirst { it.id == id }
        if (idx >= 0) pg.captions[idx] = transform(pg.captions[idx])
    }

    suspend fun appendUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        isLoadingPhotos = true
        val remaining = (MAX_ALBUM_PHOTOS - pg.items.size).coerceAtLeast(0)
        if (remaining == 0) {
            errorMessage = "Max $MAX_ALBUM_PHOTOS photos per page."
            isLoadingPhotos = false
            return
        }
        val toLoad = uris.take(remaining)
        val newItems = ArrayList<AlbumPhotoItem>(toLoad.size)
        var nextZ = (pg.items.maxOfOrNull { it.zIndex } ?: 0) + 1
        for (uri in toLoad) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val thumb = runCatching { PhotoProcessor.decodeUpright(context, uri, maxDimension = 760) }.getOrNull() ?: continue
            val id = album.nextId++
            val aspect = (thumb.width.toFloat() / thumb.height.toFloat().coerceAtLeast(1f)).coerceIn(0.4f, 2.5f)
            val slotOffset = (pg.items.size + newItems.size)
            newItems += AlbumPhotoItem(
                id = id,
                uriString = uri.toString(),
                thumb = thumb,
                aspect = aspect,
                cx = (0.24f + ((slotOffset * 0.19f) % 0.54f)).coerceIn(0.18f, 0.82f),
                cy = (0.26f + ((slotOffset * 0.21f) % 0.44f)).coerceIn(0.20f, 0.78f),
                widthFrac = 0.29f,
                rotationDeg = if (slotOffset % 2 == 0) -6f else 6f,
                zIndex = nextZ++,
            )
        }
        if (newItems.isNotEmpty()) {
            album.pushUndo()
            val wasEmpty = pg.items.isEmpty()
            pg.items.addAll(newItems)
            if (wasEmpty && newItems.size >= 2) {
                val arranged = AlbumLayoutTemplates.applyTemplate(pg.items.toList(), pg.activeTemplate, pg.nupCount)
                pg.items.clear()
                pg.items.addAll(arranged)
            }
            album.selectedPhotoId = newItems.last().id
            statusMessage = if (uris.size > remaining) {
                "Added $remaining (max $MAX_ALBUM_PHOTOS/page)"
            } else {
                "Added ${newItems.size} photo${if (newItems.size == 1) "" else "s"}"
            }
        } else {
            errorMessage = "Could not load selected images."
        }
        isLoadingPhotos = false
    }

    val multiPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        scope.launch { appendUris(uris) }
    }

    val swapPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val targetId = pendingSwapPhotoId
        pendingSwapPhotoId = null
        if (uri == null || targetId == null) return@rememberLauncherForActivityResult
        scope.launch {
            isLoadingPhotos = true
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val thumb = runCatching { PhotoProcessor.decodeUpright(context, uri, maxDimension = 760) }.getOrNull()
            if (thumb != null) {
                val existing = pg.items.firstOrNull { it.id == targetId }
                if (existing != null) {
                    album.pushUndo()
                    val aspect = (thumb.width.toFloat() / thumb.height.toFloat().coerceAtLeast(1f)).coerceIn(0.4f, 2.5f)
                    val filtered = if (existing.filter != PhotoFilterPreset.ORIGINAL) {
                        withContext(Dispatchers.Default) {
                            runCatching { PhotoProcessor.applyAdjust(thumb, AdjustState(filter = existing.filter)) }.getOrNull()
                        }
                    } else null
                    updatePhoto(targetId) {
                        it.copy(
                            uriString = uri.toString(),
                            thumb = thumb,
                            filteredThumb = filtered,
                            cachedFilter = existing.filter,
                            aspect = aspect,
                        )
                    }
                    statusMessage = "Photo replaced"
                }
            } else {
                errorMessage = "Could not load replacement image."
            }
            isLoadingPhotos = false
        }
    }

    val customBgPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isLoadingPhotos = true
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val bmp = runCatching { PhotoProcessor.decodeUpright(context, uri, maxDimension = 1024) }.getOrNull()
            if (bmp != null) {
                album.pushUndo()
                pg.customBgUri = uri.toString()
                pg.customBgThumb = bmp
                pg.customBgFit = AlbumBgFit.COVER
                statusMessage = "Background imported"
            } else {
                errorMessage = "Could not load background image."
            }
            isLoadingPhotos = false
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (ok && uri != null) {
            scope.launch { appendUris(listOf(uri)) }
        }
    }

    fun launchCamera() {
        runCatching {
            val dir = File(context.cacheDir, "camera_photos").apply { mkdirs() }
            val f = File(dir, "album_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
            pendingCameraUri = uri
            cameraLauncher.launch(uri)
        }.onFailure {
            errorMessage = "Camera unavailable."
        }
    }

    fun applyFilter(item: AlbumPhotoItem, preset: PhotoFilterPreset) {
        if (item.filter == preset) return
        album.pushUndo()
        updatePhoto(item.id) { it.copy(filter = preset) }
        if (preset == PhotoFilterPreset.ORIGINAL) return
        scope.launch {
            val filtered = withContext(Dispatchers.Default) {
                runCatching { PhotoProcessor.applyAdjust(item.thumb, AdjustState(filter = preset)) }.getOrNull()
            }
            if (filtered != null) {
                updatePhoto(item.id) { cur ->
                    if (cur.filter == preset) cur.copy(filteredThumb = filtered, cachedFilter = preset) else cur
                }
            }
        }
    }

    fun exportAlbum(format: SheetExportFormat, thenPrint: Boolean, thenShare: Boolean = false) {
        val hasAnyContent = album.pages.any { it.items.isNotEmpty() || it.captions.isNotEmpty() }
        if (!hasAnyContent || isExporting) return
        isExporting = true
        showSavePopup = false
        errorMessage = null
        scope.launch {
            runCatching {
                val targetDpi = if (thenPrint) 300 else album.exportDpi
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(Date())
                val fileName = "Album_${album.paper.label.replace("\"", "")}_${stamp}.${format.ext}"
                val subDir = when {
                    thenPrint -> "print_temp"
                    thenShare -> "shared_exports"
                    else -> "staging_export"
                }
                val tmpFile = File(context.cacheDir, "$subDir/$fileName")
                val exportPages = album.pages.map { it.toExportData() }
                AlbumExporter.exportAlbum(
                    context = context,
                    pages = exportPages,
                    paper = album.paper,
                    orientation = album.orientation,
                    format = format,
                    dpi = targetDpi,
                    outFile = tmpFile,
                    singlePageIndex = album.activePageIndex,
                )
                val pageInfo = if (format == SheetExportFormat.PDF && album.pages.size > 1) "${album.pages.size} pages" else "${pg.items.size} photo(s)"
                val summary = "${album.paper.label} ${album.orientation.label} • $pageInfo • ${format.ext.uppercase()}"
                if (thenPrint || thenShare) {
                    Triple(tmpFile, null, summary)
                } else {
                    val saved = LocalExportStorage.saveToDevice(context, tmpFile, fileName, format)
                    runCatching { tmpFile.delete() }
                    Triple(null, saved, summary)
                }
            }.onSuccess { (tmpFile, saved, summary) ->
                when {
                    thenPrint && tmpFile != null -> onPrintTempPdf(tmpFile)
                    thenShare && tmpFile != null -> {
                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", tmpFile)
                        val mime = when (format) {
                            SheetExportFormat.PDF -> "application/pdf"
                            SheetExportFormat.JPG -> "image/jpeg"
                            SheetExportFormat.PNG -> "image/png"
                        }
                        val send = Intent(Intent.ACTION_SEND)
                            .setType(mime)
                            .putExtra(Intent.EXTRA_STREAM, uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        context.startActivity(Intent.createChooser(send, "Share Album"))
                    }
                    saved != null -> {
                        onExportSaved(saved.uri, saved.fileName, summary, saved.isPdf)
                        statusMessage = "Saved to ${saved.folderLabel}"
                    }
                }
            }.onFailure {
                errorMessage = "Could not export album."
            }
            isExporting = false
        }
    }

    val pwMm = if (album.orientation == PaperOrientation.LANDSCAPE) album.paper.heightMm else album.paper.widthMm
    val phMm = if (album.orientation == PaperOrientation.LANDSCAPE) album.paper.widthMm else album.paper.heightMm
    val sheetAspect = (pwMm / phMm).toFloat()
    val selectedPhoto = pg.items.firstOrNull { it.id == album.selectedPhotoId }
    val selectedCaption = pg.captions.firstOrNull { it.id == album.selectedCaptionId } ?: pg.captions.firstOrNull()

    Box(Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header: Back | Undo/Redo | Album Studio | Clean Preview | + Photo
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onBack, contentPadding = PaddingValues(horizontal = 4.dp)) {
                        Text("‹", color = p.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Medium)
                    }
                    RoundIconPill("↶", enabled = album.canUndo) { album.undo() }
                    RoundIconPill("↷", enabled = album.canRedo) { album.redo() }
                }
                Text("Album Studio", color = p.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RoundIconPill("👁", enabled = true) { showCleanPreview = true }
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(p.accent1.copy(alpha = 0.22f))
                            .border(1.dp, p.accent1.copy(alpha = 0.72f), CircleShape)
                            .clickable { showAddMenu = true }
                            .padding(horizontal = 11.dp, vertical = 6.dp),
                    ) {
                        Text("+ Photo", color = p.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // Multi-page strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                album.pages.forEachIndexed { idx, _ ->
                    val sel = idx == album.activePageIndex
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (sel) p.accent1.copy(alpha = 0.22f) else p.surfaceElevated.copy(alpha = 0.50f))
                            .border(1.dp, if (sel) p.accent1.copy(alpha = 0.78f) else p.glassBorder, CircleShape)
                            .clickable {
                                album.activePageIndex = idx
                                album.selectedPhotoId = null
                                album.selectedCaptionId = album.currentPage.captions.firstOrNull()?.id
                            }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text("Page ${idx + 1}", color = if (sel) p.textPrimary else p.textMuted, fontSize = 11.sp, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium)
                        if (sel && album.pages.size > 1) {
                            Text(
                                "×",
                                color = p.textMuted,
                                fontSize = 12.sp,
                                modifier = Modifier.clickable { album.deleteCurrentPage() },
                            )
                        }
                    }
                }
                if (album.pages.size < MAX_ALBUM_PAGES) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(p.surfaceElevated.copy(alpha = 0.45f))
                            .border(1.dp, p.glassBorder, CircleShape)
                            .clickable {
                                album.addPage()
                                statusMessage = "Added Page ${album.pages.size}"
                            }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text("+ Page", color = p.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }

            // Sticky interactive paper canvas
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 3.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(p.surfaceElevated.copy(alpha = 0.42f))
                    .border(1.dp, p.glassBorder, RoundedCornerShape(18.dp))
                    .padding(10.dp),
                contentAlignment = Alignment.Center,
            ) {
                val maxW = (maxWidth.value - 2f).coerceAtLeast(100f)
                val maxH = 236f
                val boardWdp = min(maxW, maxH * sheetAspect)
                val boardHdp = boardWdp / sheetAspect

                AlbumSheetBoard(
                    page = pg,
                    boardWdp = boardWdp,
                    boardHdp = boardHdp,
                    interactive = true,
                    selectedPhotoId = album.selectedPhotoId,
                    selectedCaptionId = if (activeTab == AlbumSubTab.TEXT) selectedCaption?.id else null,
                    snapV = snapCenterV,
                    snapH = snapCenterH,
                    onEmptyTap = { showAddMenu = true },
                    onBoardTap = { album.selectedPhotoId = null },
                    onSelectPhoto = { id ->
                        album.selectedPhotoId = id
                        activeTab = AlbumSubTab.PHOTO
                        val topZ = (pg.items.maxOfOrNull { it.zIndex } ?: 0)
                        val cur = pg.items.firstOrNull { it.id == id }
                        if (cur != null && cur.zIndex < topZ) updatePhoto(id) { it.copy(zIndex = topZ + 1) }
                    },
                    onTransformPhoto = { id, panX, panY, zoom, rot, bwPx, bhPx ->
                        updatePhoto(id) { cur ->
                            val rad = Math.toRadians(cur.rotationDeg.toDouble())
                            val rx = (panX * cos(rad) - panY * sin(rad)).toFloat()
                            val ry = (panX * sin(rad) + panY * cos(rad)).toFloat()
                            var ncx = (cur.cx + rx / bwPx).coerceIn(0.05f, 0.95f)
                            var ncy = (cur.cy + ry / bhPx).coerceIn(0.05f, 0.95f)
                            val sv = abs(ncx - 0.50f) < 0.022f && abs(zoom - 1f) < 0.01f
                            val sh = abs(ncy - 0.50f) < 0.022f && abs(zoom - 1f) < 0.01f
                            if (sv) ncx = 0.50f
                            if (sh) ncy = 0.50f
                            snapCenterV = sv
                            snapCenterH = sh
                            cur.copy(
                                cx = ncx,
                                cy = ncy,
                                widthFrac = (cur.widthFrac * zoom).coerceIn(0.14f, 0.92f),
                                rotationDeg = (cur.rotationDeg + rot).coerceIn(-180f, 180f),
                            )
                        }
                    },
                    onTransformEnd = {
                        snapCenterV = false
                        snapCenterH = false
                    },
                    onSelectCaption = { cid ->
                        album.selectedCaptionId = cid
                        album.selectedPhotoId = null
                        activeTab = AlbumSubTab.TEXT
                    },
                    onDragCaption = { cid, dx, dy, bwPx, bhPx ->
                        updateCaption(cid) { cur ->
                            var ncx = (cur.cx + dx / bwPx).coerceIn(0.06f, 0.94f)
                            var ncy = (cur.cy + dy / bhPx).coerceIn(0.06f, 0.94f)
                            val sv = abs(ncx - 0.50f) < 0.022f
                            val sh = abs(ncy - 0.50f) < 0.022f
                            if (sv) ncx = 0.50f
                            if (sh) ncy = 0.50f
                            snapCenterV = sv
                            snapCenterH = sh
                            cur.copy(cx = ncx, cy = ncy)
                        }
                    },
                )
            }

            // 4 compact sub-tabs: Layout | Photo | Frame | Text
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)) {
                AlbumCapsule(
                    items = AlbumSubTab.entries,
                    selected = activeTab,
                    labelOf = { it.label },
                    onSelect = { activeTab = it },
                )
            }

            // Scrollable sub-tab panel
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 110.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (activeTab) {
                    AlbumSubTab.LAYOUT -> {
                        item {
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("Layout Starter", color = p.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                        Text("${pg.items.size} / $MAX_ALBUM_PHOTOS photos", color = p.textMuted, fontSize = 11.sp)
                                    }
                                    AlbumCapsule(
                                        items = AlbumTemplate.entries,
                                        selected = pg.activeTemplate,
                                        labelOf = { if (it == AlbumTemplate.MULTI_UP) "${pg.nupCount}-Up" else it.label },
                                        onSelect = { tpl ->
                                            album.pushUndo()
                                            if (tpl == AlbumTemplate.MULTI_UP && pg.activeTemplate == AlbumTemplate.MULTI_UP) {
                                                pg.nupIndex = (pg.nupIndex + 1) % ALBUM_NUP_COUNTS.size
                                                statusMessage = "${pg.nupCount}-Up layout"
                                            }
                                            pg.activeTemplate = tpl
                                            if (pg.items.isNotEmpty()) {
                                                val arranged = AlbumLayoutTemplates.applyTemplate(pg.items.toList(), tpl, pg.nupCount)
                                                pg.items.clear()
                                                pg.items.addAll(arranged)
                                            }
                                        },
                                    )
                                    Text(
                                        "Tap ${pg.nupCount}-Up again to switch: 2 / 3 / 4 / 6 / 8-Up.",
                                        color = p.textMuted,
                                        fontSize = 10.sp,
                                    )
                                }
                            }
                        }

                        // Paper + Orientation
                        item {
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    AlbumCapsule(
                                        items = PaperPreset.entries,
                                        selected = album.paper,
                                        labelOf = { if (it == PaperPreset.LETTER) "Ltr" else it.label },
                                        onSelect = { album.paper = it },
                                        modifier = Modifier.weight(1f),
                                    )
                                    val port = album.orientation == PaperOrientation.PORTRAIT
                                    Row(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(p.surfaceElevated.copy(alpha = 0.65f))
                                            .border(1.dp, p.glassBorder, CircleShape)
                                            .clickable {
                                                album.orientation = if (port) PaperOrientation.LANDSCAPE else PaperOrientation.PORTRAIT
                                            }
                                            .padding(3.dp),
                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(if (port) p.accent1.copy(alpha = 0.22f) else Color.Transparent)
                                                .border(if (port) 1.dp else 0.dp, if (port) p.accent1.copy(alpha = 0.78f) else Color.Transparent, CircleShape)
                                                .padding(horizontal = 8.dp, vertical = 5.dp),
                                        ) { Text("▯", color = if (port) p.textPrimary else p.textMuted, fontSize = 12.sp) }
                                        Box(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(if (!port) p.accent1.copy(alpha = 0.22f) else Color.Transparent)
                                                .border(if (!port) 1.dp else 0.dp, if (!port) p.accent1.copy(alpha = 0.78f) else Color.Transparent, CircleShape)
                                                .padding(horizontal = 8.dp, vertical = 5.dp),
                                        ) { Text("▭", color = if (!port) p.textPrimary else p.textMuted, fontSize = 12.sp) }
                                    }
                                }
                            }
                        }

                        // Save | Print
                        item {
                            val canExport = album.pages.any { it.items.isNotEmpty() || it.captions.isNotEmpty() }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(
                                    onClick = { showSavePopup = true },
                                    enabled = !isExporting && canExport,
                                    modifier = Modifier.weight(1f).height(50.dp),
                                    shape = RoundedCornerShape(16.dp),
                                ) {
                                    Text("Save", color = p.textPrimary, fontWeight = FontWeight.SemiBold)
                                }
                                Button(
                                    onClick = { exportAlbum(SheetExportFormat.PDF, thenPrint = true) },
                                    enabled = !isExporting && canExport,
                                    modifier = Modifier.weight(1f).height(50.dp),
                                    shape = RoundedCornerShape(16.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = p.accent1),
                                ) {
                                    if (isExporting) {
                                        CircularProgressIndicator(strokeWidth = 2.dp, color = if (p.isLight) Color.White else Color(0xFF081018), modifier = Modifier.size(18.dp))
                                    } else {
                                        Text("Print", color = if (p.isLight) Color.White else Color(0xFF081018), fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }

                    AlbumSubTab.PHOTO -> {
                        if (selectedPhoto == null) {
                            item {
                                GlassCard(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        "Tap a photo on the sheet to edit its filter, size, angle, swap, or Polaroid note.",
                                        color = p.textMuted,
                                        fontSize = 12.sp,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth().padding(20.dp),
                                    )
                                }
                            }
                        } else {
                            item {
                                GlassCard(modifier = Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text("Photo #${selectedPhoto.id}", color = p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                MiniActionChip("↺") {
                                                    album.pushUndo()
                                                    updatePhoto(selectedPhoto.id) { it.copy(rotationDeg = (it.rotationDeg - 15f).coerceIn(-180f, 180f)) }
                                                }
                                                MiniActionChip("↻") {
                                                    album.pushUndo()
                                                    updatePhoto(selectedPhoto.id) { it.copy(rotationDeg = (it.rotationDeg + 15f).coerceIn(-180f, 180f)) }
                                                }
                                                MiniActionChip("0°") {
                                                    album.pushUndo()
                                                    updatePhoto(selectedPhoto.id) { it.copy(rotationDeg = 0f) }
                                                }
                                                MiniActionChip("↑") {
                                                    val topZ = (pg.items.maxOfOrNull { it.zIndex } ?: 0) + 1
                                                    updatePhoto(selectedPhoto.id) { it.copy(zIndex = topZ) }
                                                }
                                                MiniActionChip("Swap") {
                                                    pendingSwapPhotoId = selectedPhoto.id
                                                    swapPicker.launch(arrayOf("image/*"))
                                                }
                                                MiniActionChip("⧉") {
                                                    if (pg.items.size < MAX_ALBUM_PHOTOS) {
                                                        album.pushUndo()
                                                        val nid = album.nextId++
                                                        val topZ = (pg.items.maxOfOrNull { it.zIndex } ?: 0) + 1
                                                        pg.items.add(
                                                            selectedPhoto.copy(
                                                                id = nid,
                                                                cx = (selectedPhoto.cx + 0.06f).coerceAtMost(0.92f),
                                                                cy = (selectedPhoto.cy + 0.06f).coerceAtMost(0.90f),
                                                                zIndex = topZ,
                                                            ),
                                                        )
                                                        album.selectedPhotoId = nid
                                                    } else {
                                                        errorMessage = "Max $MAX_ALBUM_PHOTOS photos per page."
                                                    }
                                                }
                                                MiniActionChip("✕", tint = p.error) {
                                                    album.pushUndo()
                                                    pg.items.removeAll { it.id == selectedPhoto.id }
                                                    album.selectedPhotoId = null
                                                }
                                            }
                                        }
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                            Column(Modifier.weight(1f)) {
                                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                    Text("Size", color = p.textMuted, fontSize = 11.sp)
                                                    Text("${(selectedPhoto.widthFrac * 100).roundToInt()}%", color = p.textPrimary, fontSize = 11.sp)
                                                }
                                                Slider(
                                                    value = selectedPhoto.widthFrac,
                                                    onValueChange = { v -> updatePhoto(selectedPhoto.id) { it.copy(widthFrac = v) } },
                                                    valueRange = 0.14f..0.90f,
                                                    colors = SliderDefaults.colors(thumbColor = p.accent1, activeTrackColor = p.accent1),
                                                )
                                            }
                                            Column(Modifier.weight(1f)) {
                                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                    Text("Angle", color = p.textMuted, fontSize = 11.sp)
                                                    Text("${selectedPhoto.rotationDeg.roundToInt()}°", color = p.textPrimary, fontSize = 11.sp)
                                                }
                                                Slider(
                                                    value = selectedPhoto.rotationDeg.coerceIn(-45f, 45f),
                                                    onValueChange = { v -> updatePhoto(selectedPhoto.id) { it.copy(rotationDeg = snapAngle(v)) } },
                                                    valueRange = -45f..45f,
                                                    colors = SliderDefaults.colors(thumbColor = p.accent1, activeTrackColor = p.accent1),
                                                )
                                            }
                                        }
                                        OutlinedTextField(
                                            value = selectedPhoto.note,
                                            onValueChange = { v -> updatePhoto(selectedPhoto.id) { it.copy(note = v.take(28)) } },
                                            label = { Text("Polaroid note / date") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                            }

                            // Reused Photo Studio 11 filters
                            item {
                                GlassCard(modifier = Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("Photo Filters", color = p.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                            Text(selectedPhoto.filter.label, color = p.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            PhotoFilterPreset.entries.forEach { preset ->
                                                val sel = preset == selectedPhoto.filter
                                                Box(
                                                    modifier = Modifier
                                                        .clip(CircleShape)
                                                        .background(if (sel) p.accent1.copy(alpha = 0.22f) else p.surfaceElevated.copy(alpha = 0.55f))
                                                        .border(1.dp, if (sel) p.accent1.copy(alpha = 0.78f) else p.glassBorder, CircleShape)
                                                        .clickable { applyFilter(selectedPhoto, preset) }
                                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                                ) {
                                                    Text(preset.label, color = if (sel) p.textPrimary else p.textMuted, fontSize = 11.sp, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    AlbumSubTab.FRAME -> {
                        // 7 Frame Styles + Shadow toggle
                        item {
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text("Frame / Shape", color = p.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text("Shadow", color = p.textMuted, fontSize = 11.sp)
                                            Switch(checked = pg.shadowEnabled, onCheckedChange = { pg.shadowEnabled = it })
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        AlbumFrameStyle.entries.forEach { style ->
                                            val sel = style == pg.frameStyle
                                            Box(
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(if (sel) p.accent1.copy(alpha = 0.22f) else p.surfaceElevated.copy(alpha = 0.55f))
                                                    .border(1.dp, if (sel) p.accent1.copy(alpha = 0.78f) else p.glassBorder, CircleShape)
                                                    .clickable {
                                                        album.pushUndo()
                                                        pg.frameStyle = style
                                                    }
                                                    .padding(horizontal = 13.dp, vertical = 7.dp),
                                            ) {
                                                Text(style.label, color = if (sel) p.textPrimary else p.textMuted, fontSize = 11.sp, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Page Background colors + '+' custom image import + pattern bar
                        item {
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("Page Background", color = p.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                        Text(if (pg.customBgUri != null) "Custom Image" else "Color or + Photo", color = p.textMuted, fontSize = 10.sp)
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        AlbumBgPreset.entries.forEach { preset ->
                                            val sel = pg.customBgUri == null && preset == pg.bgPreset
                                            Box(
                                                modifier = Modifier
                                                    .size(30.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(preset.colorInt))
                                                    .border(if (sel) 2.dp else 1.dp, if (sel) Color(0xFF38BDF8) else p.glassBorder, CircleShape)
                                                    .clickable {
                                                        album.pushUndo()
                                                        pg.bgPreset = preset
                                                        pg.customBgUri = null
                                                        pg.customBgThumb = null
                                                    },
                                            )
                                        }
                                        // '+' Import custom background image
                                        val hasCustom = pg.customBgThumb != null
                                        Box(
                                            modifier = Modifier
                                                .size(30.dp)
                                                .clip(CircleShape)
                                                .background(p.surfaceElevated.copy(alpha = 0.65f))
                                                .border(
                                                    width = if (hasCustom) 2.dp else 1.dp,
                                                    color = if (hasCustom) Color(0xFF38BDF8) else p.textMuted.copy(alpha = 0.65f),
                                                    shape = CircleShape,
                                                )
                                                .clickable { customBgPicker.launch(arrayOf("image/*")) },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            val thumb = pg.customBgThumb
                                            if (thumb != null) {
                                                Image(
                                                    bitmap = remember(thumb) { thumb.asImageBitmap() },
                                                    contentDescription = "Custom background",
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize(),
                                                )
                                            } else {
                                                Text("+", color = p.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                    }

                                    if (pg.customBgThumb != null) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(p.surfaceElevated.copy(alpha = 0.40f))
                                                .border(1.dp, p.glassBorder, RoundedCornerShape(12.dp))
                                                .padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Row(
                                                Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                AlbumCapsule(
                                                    items = AlbumBgFit.entries,
                                                    selected = pg.customBgFit,
                                                    labelOf = { it.label },
                                                    onSelect = { pg.customBgFit = it },
                                                    modifier = Modifier.width(150.dp),
                                                )
                                                TextButton(
                                                    onClick = {
                                                        album.pushUndo()
                                                        pg.customBgUri = null
                                                        pg.customBgThumb = null
                                                        pg.customBgDim = 0f
                                                    },
                                                    contentPadding = PaddingValues(horizontal = 8.dp),
                                                ) {
                                                    Text("Remove", color = p.error, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                                }
                                            }
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text("Overlay Dim", color = p.textMuted, fontSize = 11.sp)
                                                Text("${(pg.customBgDim * 100).roundToInt()}%", color = p.textPrimary, fontSize = 11.sp)
                                            }
                                            Slider(
                                                value = pg.customBgDim,
                                                onValueChange = { pg.customBgDim = it },
                                                valueRange = 0f..0.65f,
                                                colors = SliderDefaults.colors(thumbColor = p.accent1, activeTrackColor = p.accent1),
                                            )
                                        }
                                    }

                                    AlbumCapsule(
                                        items = AlbumPagePattern.entries,
                                        selected = pg.pattern,
                                        labelOf = { it.label },
                                        onSelect = { pg.pattern = it },
                                    )
                                }
                            }
                        }
                    }

                    AlbumSubTab.TEXT -> {
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(CircleShape)
                                        .background(p.accent1.copy(alpha = 0.22f))
                                        .border(1.dp, p.accent1.copy(alpha = 0.72f), CircleShape)
                                        .clickable {
                                            if (pg.captions.size >= MAX_ALBUM_CAPTIONS) {
                                                errorMessage = "Max $MAX_ALBUM_CAPTIONS notes per page."
                                                return@clickable
                                            }
                                            album.pushUndo()
                                            val nid = album.nextId++
                                            val defaultColor = if (pg.bgPreset.isDark) 0xFFFFFFFF.toInt() else 0xFF18181B.toInt()
                                            pg.captions.add(
                                                AlbumCaptionItem(
                                                    id = nid,
                                                    text = "Sweet Memories",
                                                    cx = 0.50f,
                                                    cy = (0.14f + (pg.captions.size * 0.08f) % 0.72f).coerceIn(0.12f, 0.88f),
                                                    font = AlbumCaptionFont.GREAT_VIBES,
                                                    colorInt = defaultColor,
                                                    sizeSp = 17f,
                                                    bgMode = AlbumCaptionBgMode.NONE,
                                                ),
                                            )
                                            album.selectedCaptionId = nid
                                        }
                                        .padding(vertical = 9.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("+ Add Text Note", color = p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                                if (selectedCaption != null) {
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(p.surfaceElevated.copy(alpha = 0.65f))
                                            .border(1.dp, p.glassBorder, CircleShape)
                                            .clickable {
                                                album.pushUndo()
                                                pg.captions.removeAll { it.id == selectedCaption.id }
                                                album.selectedCaptionId = pg.captions.firstOrNull()?.id
                                            }
                                            .padding(horizontal = 16.dp, vertical = 9.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text("Delete", color = p.error, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                    }
                                }
                            }
                        }

                        if (pg.captions.size > 1) {
                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    pg.captions.forEachIndexed { idx, cap ->
                                        val sel = cap.id == selectedCaption?.id
                                        Box(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(if (sel) p.accent1.copy(alpha = 0.22f) else p.surfaceElevated.copy(alpha = 0.50f))
                                                .border(1.dp, if (sel) p.accent1.copy(alpha = 0.78f) else p.glassBorder, CircleShape)
                                                .clickable { album.selectedCaptionId = cap.id }
                                                .padding(horizontal = 10.dp, vertical = 5.dp),
                                        ) {
                                            Text(
                                                cap.text.ifBlank { "Note ${idx + 1}" }.take(14),
                                                color = if (sel) p.textPrimary else p.textMuted,
                                                fontSize = 11.sp,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (selectedCaption != null) {
                            item {
                                GlassCard(modifier = Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        OutlinedTextField(
                                            value = selectedCaption.text,
                                            onValueChange = { v -> updateCaption(selectedCaption.id) { it.copy(text = v.take(50)) } },
                                            label = { Text("Caption / Date / Title") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth(),
                                        )

                                        // 8 Bundled Calligraphy Fonts + Sans / Serif / Mono
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text("Font Style", color = p.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                                Text(selectedCaption.font.label, color = p.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                AlbumCaptionFont.entries.forEach { f ->
                                                    val sel = selectedCaption.font == f
                                                    val ff = remember(f) { AlbumFonts.fontFamily(context, f) }
                                                    Box(
                                                        modifier = Modifier
                                                            .clip(CircleShape)
                                                            .background(if (sel) p.accent1.copy(alpha = 0.22f) else p.surfaceElevated.copy(alpha = 0.55f))
                                                            .border(1.dp, if (sel) p.accent1.copy(alpha = 0.78f) else p.glassBorder, CircleShape)
                                                            .clickable {
                                                                album.pushUndo()
                                                                updateCaption(selectedCaption.id) { it.copy(font = f) }
                                                            }
                                                            .padding(horizontal = 13.dp, vertical = 6.dp),
                                                    ) {
                                                        Text(
                                                            text = f.label,
                                                            fontFamily = ff,
                                                            color = if (sel) p.textPrimary else p.textMuted,
                                                            fontSize = if (f.isScript) 16.sp else 12.sp,
                                                            maxLines = 1,
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        // Solid colors + B / I toggles
                                        Row(
                                            Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                                                ALBUM_CAPTION_COLORS.forEach { col ->
                                                    val sel = selectedCaption.gradient == AlbumTextGradient.NONE && selectedCaption.colorInt == col
                                                    Box(
                                                        modifier = Modifier
                                                            .size(25.dp)
                                                            .clip(CircleShape)
                                                            .background(Color(col))
                                                            .border(if (sel) 2.dp else 1.dp, if (sel) Color(0xFF38BDF8) else p.glassBorder, CircleShape)
                                                            .clickable {
                                                                updateCaption(selectedCaption.id) {
                                                                    it.copy(colorInt = col, gradient = AlbumTextGradient.NONE)
                                                                }
                                                            },
                                                    )
                                                }
                                            }
                                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                                Box(
                                                    modifier = Modifier
                                                        .clip(CircleShape)
                                                        .background(if (selectedCaption.bold) p.accent1.copy(alpha = 0.24f) else p.surfaceElevated.copy(alpha = 0.55f))
                                                        .border(1.dp, if (selectedCaption.bold) p.accent1.copy(alpha = 0.8f) else p.glassBorder, CircleShape)
                                                        .clickable { updateCaption(selectedCaption.id) { it.copy(bold = !it.bold) } }
                                                        .padding(horizontal = 11.dp, vertical = 5.dp),
                                                ) { Text("B", color = p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                                                Box(
                                                    modifier = Modifier
                                                        .clip(CircleShape)
                                                        .background(if (selectedCaption.italic) p.accent1.copy(alpha = 0.24f) else p.surfaceElevated.copy(alpha = 0.55f))
                                                        .border(1.dp, if (selectedCaption.italic) p.accent1.copy(alpha = 0.8f) else p.glassBorder, CircleShape)
                                                        .clickable { updateCaption(selectedCaption.id) { it.copy(italic = !it.italic) } }
                                                        .padding(horizontal = 12.dp, vertical = 5.dp),
                                                ) { Text("I", color = p.textPrimary, fontSize = 12.sp, fontStyle = FontStyle.Italic) }
                                            }
                                        }

                                        // Gradient Text Color Strip
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text("Gradient Text", color = p.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                                Text(selectedCaption.gradient.label, color = p.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                AlbumTextGradient.entries.forEach { grad ->
                                                    val sel = selectedCaption.gradient == grad
                                                    Column(
                                                        horizontalAlignment = Alignment.CenterHorizontally,
                                                        modifier = Modifier.clickable {
                                                            updateCaption(selectedCaption.id) { it.copy(gradient = grad) }
                                                        },
                                                    ) {
                                                        Box(
                                                            modifier = Modifier
                                                                .size(28.dp)
                                                                .clip(CircleShape)
                                                                .then(
                                                                    if (grad == AlbumTextGradient.NONE) {
                                                                        Modifier.background(Color(selectedCaption.colorInt))
                                                                    } else {
                                                                        Modifier.background(
                                                                            Brush.linearGradient(grad.colors.map { Color(it) }),
                                                                        )
                                                                    },
                                                                )
                                                                .border(
                                                                    if (sel) 2.dp else 1.dp,
                                                                    if (sel) Color(0xFF38BDF8) else p.glassBorder,
                                                                    CircleShape,
                                                                ),
                                                            contentAlignment = Alignment.Center,
                                                        ) {
                                                            if (grad == AlbumTextGradient.NONE) {
                                                                Text(
                                                                    "A",
                                                                    color = if (selectedCaption.colorInt == 0xFFFFFFFF.toInt()) Color.Black else Color.White,
                                                                    fontSize = 11.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                )
                                                            }
                                                        }
                                                        Text(
                                                            text = grad.label,
                                                            color = if (sel) p.textPrimary else p.textMuted,
                                                            fontSize = 9.sp,
                                                            modifier = Modifier.padding(top = 2.dp),
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        // Size / Angle / Alpha sliders
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Column(Modifier.weight(1f)) {
                                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                    Text("Size", color = p.textMuted, fontSize = 10.sp)
                                                    Text("${selectedCaption.sizeSp.roundToInt()}", color = p.textPrimary, fontSize = 10.sp)
                                                }
                                                Slider(
                                                    value = selectedCaption.sizeSp,
                                                    onValueChange = { v -> updateCaption(selectedCaption.id) { it.copy(sizeSp = v) } },
                                                    valueRange = 9f..34f,
                                                    colors = SliderDefaults.colors(thumbColor = p.accent1, activeTrackColor = p.accent1),
                                                )
                                            }
                                            Column(Modifier.weight(1f)) {
                                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                    Text("Angle", color = p.textMuted, fontSize = 10.sp)
                                                    Text("${selectedCaption.angleDeg.roundToInt()}°", color = p.textPrimary, fontSize = 10.sp)
                                                }
                                                Slider(
                                                    value = selectedCaption.angleDeg,
                                                    onValueChange = { v -> updateCaption(selectedCaption.id) { it.copy(angleDeg = snapAngle(v)) } },
                                                    valueRange = -45f..45f,
                                                    colors = SliderDefaults.colors(thumbColor = p.accent1, activeTrackColor = p.accent1),
                                                )
                                            }
                                            Column(Modifier.weight(1f)) {
                                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                    Text("Alpha", color = p.textMuted, fontSize = 10.sp)
                                                    Text("${(selectedCaption.opacity * 100).roundToInt()}%", color = p.textPrimary, fontSize = 10.sp)
                                                }
                                                Slider(
                                                    value = selectedCaption.opacity,
                                                    onValueChange = { v -> updateCaption(selectedCaption.id) { it.copy(opacity = v) } },
                                                    valueRange = 0.25f..1f,
                                                    colors = SliderDefaults.colors(thumbColor = p.accent1, activeTrackColor = p.accent1),
                                                )
                                            }
                                        }

                                        // Text Pill backdrop toggle
                                        Row(
                                            Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text("Text Pill", color = p.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                            AlbumCapsule(
                                                items = AlbumCaptionBgMode.entries,
                                                selected = selectedCaption.bgMode,
                                                labelOf = { it.label },
                                                onSelect = { mode -> updateCaption(selectedCaption.id) { it.copy(bgMode = mode) } },
                                                modifier = Modifier.width(196.dp),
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

        AnimatedVisibility(
            visible = isLoadingPhotos,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xD818181B))
                    .border(1.dp, p.glassBorder, RoundedCornerShape(16.dp))
                    .padding(horizontal = 20.dp, vertical = 14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(strokeWidth = 2.dp, color = p.accent1, modifier = Modifier.size(18.dp))
                    Text("Loading…", color = Color.White, fontSize = 12.sp)
                }
            }
        }

        AnimatedVisibility(
            visible = statusMessage != null || errorMessage != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 50.dp, start = 20.dp, end = 20.dp),
        ) {
            val isErr = errorMessage != null
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color(0xE618181B))
                    .border(1.dp, if (isErr) p.error.copy(alpha = 0.6f) else p.success.copy(alpha = 0.55f), CircleShape)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(errorMessage ?: statusMessage.orEmpty(), color = if (isErr) p.error else p.success, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
        }
    }

    // Add Photo dialog (Gallery multi-select / Camera)
    if (showAddMenu) {
        Dialog(onDismissRequest = { showAddMenu = false }) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.background(p.surfaceElevated.copy(alpha = 0.96f)).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Add Photos", color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                showAddMenu = false
                                multiPicker.launch(arrayOf("image/*"))
                            },
                            modifier = Modifier.weight(1f).height(46.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = p.accent1),
                        ) {
                            Text("Gallery", color = if (p.isLight) Color.White else Color(0xFF081018), fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = {
                                showAddMenu = false
                                launchCamera()
                            },
                            modifier = Modifier.weight(1f).height(46.dp),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Text("Camera", color = p.textPrimary, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }

    // Clean full-screen Print Preview modal
    if (showCleanPreview) {
        Dialog(
            onDismissRequest = { showCleanPreview = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Column(
                modifier = Modifier.fillMaxSize().background(Color(0xF508080A)),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Page ${album.activePageIndex + 1}/${album.pages.size} • ${album.paper.label} ${album.orientation.label}",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                            .clickable { showCleanPreview = false },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("✕", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }

                BoxWithConstraints(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(18.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val wdp = min(maxWidth.value, maxHeight.value * sheetAspect)
                    val hdp = wdp / sheetAspect
                    AlbumSheetBoard(
                        page = album.currentPage,
                        boardWdp = wdp,
                        boardHdp = hdp,
                        interactive = false,
                        selectedPhotoId = null,
                        selectedCaptionId = null,
                        snapV = false,
                        snapH = false,
                        onEmptyTap = {},
                        onBoardTap = {},
                        onSelectPhoto = {},
                        onTransformPhoto = { _, _, _, _, _, _, _ -> },
                        onTransformEnd = {},
                        onSelectCaption = {},
                        onDragCaption = { _, _, _, _, _ -> },
                    )
                }

                if (album.pages.size > 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 22.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RoundIconPill("‹", enabled = album.activePageIndex > 0) { album.activePageIndex-- }
                        Spacer(Modifier.width(18.dp))
                        Text("Page ${album.activePageIndex + 1} of ${album.pages.size}", color = Color.White, fontSize = 12.sp)
                        Spacer(Modifier.width(18.dp))
                        RoundIconPill("›", enabled = album.activePageIndex < album.pages.lastIndex) { album.activePageIndex++ }
                    }
                } else {
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }

    // Save Popup
    if (showSavePopup) {
        Dialog(onDismissRequest = { showSavePopup = false }) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.background(p.surfaceElevated.copy(alpha = 0.96f)).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Save Album As", color = p.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        TextButton(onClick = { showSavePopup = false }, contentPadding = PaddingValues(0.dp)) {
                            Text("✕", color = p.textMuted, fontSize = 15.sp)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Print Quality", color = p.textMuted, fontSize = 12.sp)
                        AlbumCapsule(
                            items = listOf(300, 600),
                            selected = album.exportDpi,
                            labelOf = { "$it DPI" },
                            onSelect = { album.exportDpi = it },
                            modifier = Modifier.width(156.dp),
                        )
                    }
                    SheetExportFormat.entries.forEach { fmt ->
                        val folder = if (fmt == SheetExportFormat.PDF) "Documents/PrintBook" else "Pictures/PrintBook"
                        val extra = if (fmt == SheetExportFormat.PDF && album.pages.size > 1) "${album.pages.size} pages • " else if (album.pages.size > 1) "Page ${album.activePageIndex + 1} • " else ""
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { exportAlbum(fmt, thenPrint = false, thenShare = false) }
                                    .padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(fmt.title, color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    Text("$extra${fmt.subtitle} • $folder", color = p.textMuted, fontSize = 10.sp)
                                }
                                TextButton(onClick = { exportAlbum(fmt, thenPrint = false, thenShare = true) }) {
                                    Text("Share", color = p.accent1, fontSize = 12.sp, fontWeight = FontWeight.Medium)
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
private fun AlbumSheetBoard(
    page: AlbumPageState,
    boardWdp: Float,
    boardHdp: Float,
    interactive: Boolean,
    selectedPhotoId: Int?,
    selectedCaptionId: Int?,
    snapV: Boolean,
    snapH: Boolean,
    onEmptyTap: () -> Unit,
    onBoardTap: () -> Unit,
    onSelectPhoto: (Int) -> Unit,
    onTransformPhoto: (id: Int, panX: Float, panY: Float, zoom: Float, rot: Float, bwPx: Float, bhPx: Float) -> Unit,
    onTransformEnd: () -> Unit,
    onSelectCaption: (Int) -> Unit,
    onDragCaption: (id: Int, dx: Float, dy: Float, bwPx: Float, bhPx: Float) -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val bwPx = with(density) { boardWdp.dp.toPx() }.coerceAtLeast(1f)
    val bhPx = with(density) { boardHdp.dp.toPx() }.coerceAtLeast(1f)
    val minSideDp = min(boardWdp, boardHdp)

    val bgModifier = if (page.pattern == AlbumPagePattern.GRADIENT && page.customBgThumb == null) {
        val endColor = if (page.bgPreset.isDark) Color(0xFF312E81) else Color(0xFFE2E8F0)
        Modifier.background(Brush.linearGradient(listOf(Color(page.bgPreset.colorInt), endColor)))
    } else {
        Modifier.background(Color(page.bgPreset.colorInt))
    }

    Box(
        modifier = Modifier
            .size(boardWdp.dp, boardHdp.dp)
            .shadow(6.dp, RoundedCornerShape(4.dp))
            .clip(RoundedCornerShape(4.dp))
            .clipToBounds()
            .then(bgModifier)
            .then(
                if (interactive) {
                    Modifier.pointerInput(Unit) { detectTapGestures { onBoardTap() } }
                } else Modifier,
            ),
    ) {
        // Imported custom background image + dim overlay
        val bgThumb = page.customBgThumb
        if (bgThumb != null) {
            Image(
                bitmap = remember(bgThumb) { bgThumb.asImageBitmap() },
                contentDescription = "Page background",
                contentScale = if (page.customBgFit == AlbumBgFit.COVER) ContentScale.Crop else ContentScale.Fit,
                modifier = Modifier.fillMaxSize().zIndex(0f),
            )
            if (page.customBgDim > 0.005f) {
                Box(Modifier.fillMaxSize().zIndex(0.2f).background(Color.Black.copy(alpha = page.customBgDim.coerceIn(0f, 0.7f))))
            }
        }

        // Vector Dots pattern
        if (page.pattern == AlbumPagePattern.DOTS) {
            val dotColor = if (page.bgPreset.isDark) Color(0x33FFFFFF) else Color(0x4264748B)
            Canvas(Modifier.fillMaxSize().zIndex(0.4f)) {
                val step = (size.minDimension / 16f).coerceAtLeast(8f)
                val r = (step * 0.08f).coerceAtLeast(1f)
                var y = step * 0.5f
                while (y < size.height) {
                    var x = step * 0.5f
                    while (x < size.width) {
                        drawCircle(dotColor, r, Offset(x, y))
                        x += step
                    }
                    y += step
                }
            }
        }

        // Smart pink center snap hairlines
        if (interactive && snapV) {
            Box(Modifier.fillMaxHeight().width(1.dp).align(Alignment.Center).zIndex(980f).background(Color(0xD9EC4899)))
        }
        if (interactive && snapH) {
            Box(Modifier.fillMaxWidth().height(1.dp).align(Alignment.Center).zIndex(980f).background(Color(0xD9EC4899)))
        }

        if (page.items.isEmpty() && page.captions.isEmpty() && interactive) {
            Box(
                modifier = Modifier.fillMaxSize().zIndex(1f).clickable { onEmptyTap() },
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("+", color = if (page.bgPreset.isDark) Color(0xAAFFFFFF) else Color(0x66000000), fontSize = 26.sp, fontWeight = FontWeight.Light)
                    Text("Tap to add photos", color = if (page.bgPreset.isDark) Color(0xAAFFFFFF) else Color(0x88000000), fontSize = 11.sp)
                }
            }
        }

        // Photos (all 7 frames + shadow + reused filters)
        page.items.sortedBy { it.zIndex }.forEach { item ->
            AlbumDraggablePhoto(
                item = item,
                boardWpx = bwPx,
                boardHpx = bhPx,
                frameStyle = page.frameStyle,
                shadowEnabled = page.shadowEnabled,
                interactive = interactive,
                isSelected = interactive && item.id == selectedPhotoId,
                onSelect = { onSelectPhoto(item.id) },
                onTransform = { px, py, zoom, rot -> onTransformPhoto(item.id, px, py, zoom, rot, bwPx, bhPx) },
                onTransformEnd = onTransformEnd,
            )
        }

        // Vector inset Frame border pattern (above photos, below captions)
        if (page.pattern == AlbumPagePattern.BORDER) {
            val insetDp = (minSideDp * 0.035f).dp
            val borderColor = if (page.bgPreset.isDark) Color(0x70FFFFFF) else Color(0x7564748B)
            Box(
                Modifier
                    .fillMaxSize()
                    .zIndex(900f)
                    .padding(insetDp)
                    .border((minSideDp * 0.006f).coerceAtLeast(1f).dp, borderColor),
            )
        }

        // Multiple draggable calligraphy + gradient captions
        page.captions.forEach { cap ->
            if (cap.text.isBlank()) return@forEach
            val ff = remember(cap.font) { AlbumFonts.fontFamily(context, cap.font) }
            val latestDrag by rememberUpdatedState(onDragCaption)
            val latestSel by rememberUpdatedState(onSelectCaption)
            val latestEnd by rememberUpdatedState(onTransformEnd)
            val sel = interactive && cap.id == selectedCaptionId
            val fontSizeSp = (cap.sizeSp * cap.font.scale * (minSideDp / 240f)).coerceAtLeast(6f).sp
            val effectiveBold = if (!cap.font.isScript) {
                cap.bold
            } else {
                cap.bold && (cap.font == AlbumCaptionFont.DANCING_SCRIPT || cap.font == AlbumCaptionFont.CAVEAT)
            }
            val textStyle = if (cap.gradient != AlbumTextGradient.NONE && cap.gradient.colors.size >= 2) {
                TextStyle(
                    brush = Brush.linearGradient(cap.gradient.colors.map { Color(it) }),
                    fontFamily = ff,
                    fontSize = fontSizeSp,
                    fontWeight = if (effectiveBold) FontWeight.Bold else FontWeight.Normal,
                    fontStyle = if (cap.italic) FontStyle.Italic else FontStyle.Normal,
                )
            } else {
                TextStyle(
                    color = Color(cap.colorInt),
                    fontFamily = ff,
                    fontSize = fontSizeSp,
                    fontWeight = if (effectiveBold) FontWeight.Bold else FontWeight.Normal,
                    fontStyle = if (cap.italic) FontStyle.Italic else FontStyle.Normal,
                )
            }
            val pillBg = when (cap.bgMode) {
                AlbumCaptionBgMode.NONE -> Color.Transparent
                AlbumCaptionBgMode.LIGHT -> Color.White.copy(alpha = 0.85f)
                AlbumCaptionBgMode.DARK -> Color(0xFF0F172A).copy(alpha = 0.82f)
            }
            Box(
                modifier = Modifier
                    .zIndex(950f)
                    .offset {
                        IntOffset((cap.cx * bwPx).roundToInt(), (cap.cy * bhPx).roundToInt())
                    }
                    .graphicsLayer {
                        translationX = -size.width / 2f
                        translationY = -size.height / 2f
                        rotationZ = cap.angleDeg
                        alpha = cap.opacity.coerceIn(0.1f, 1f)
                    }
                    .then(
                        if (interactive) {
                            Modifier
                                .pointerInput(cap.id) { detectTapGestures { latestSel(cap.id) } }
                                .pointerInput(cap.id) {
                                    detectDragGestures(
                                        onDragStart = { latestSel(cap.id) },
                                        onDragEnd = { latestEnd() },
                                        onDragCancel = { latestEnd() },
                                    ) { change, drag ->
                                        change.consume()
                                        latestDrag(cap.id, drag.x, drag.y, bwPx, bhPx)
                                    }
                                }
                        } else Modifier,
                    )
                    .clip(CircleShape)
                    .background(pillBg)
                    .border(if (sel) 1.5.dp else 0.dp, if (sel) Color(0xFF38BDF8) else Color.Transparent, CircleShape)
                    .padding(horizontal = if (cap.bgMode == AlbumCaptionBgMode.NONE) 5.dp else 10.dp, vertical = 2.dp),
            ) {
                Text(text = cap.text, style = textStyle, maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun AlbumDraggablePhoto(
    item: AlbumPhotoItem,
    boardWpx: Float,
    boardHpx: Float,
    frameStyle: AlbumFrameStyle,
    shadowEnabled: Boolean,
    interactive: Boolean,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onTransform: (panX: Float, panY: Float, zoom: Float, rotation: Float) -> Unit,
    onTransformEnd: () -> Unit,
) {
    val density = LocalDensity.current
    val drawWpx = (item.widthFrac * boardWpx).coerceAtLeast(32f)
    val safeAspect = item.aspect.coerceIn(0.35f, 3.0f)
    val photoHpx = drawWpx / safeAspect

    val bmp = remember(item.displayBitmap) { item.displayBitmap.asImageBitmap() }
    val latestSelect by rememberUpdatedState(onSelect)
    val latestTransform by rememberUpdatedState(onTransform)
    val latestEnd by rememberUpdatedState(onTransformEnd)

    val (totalWpx, totalHpx) = when (frameStyle) {
        AlbumFrameStyle.NONE -> drawWpx to photoHpx
        AlbumFrameStyle.WHITE -> (drawWpx * 1.08f) to (photoHpx + drawWpx * 0.08f)
        AlbumFrameStyle.POLAROID -> (drawWpx * 1.10f) to (photoHpx + drawWpx * 0.23f)
        AlbumFrameStyle.ROUNDED -> drawWpx to photoHpx
        AlbumFrameStyle.CIRCLE -> {
            val d = min(drawWpx, photoHpx)
            d to d
        }
        AlbumFrameStyle.FILM -> (drawWpx * 1.22f) to (photoHpx + drawWpx * 0.08f)
        AlbumFrameStyle.TAPE -> (drawWpx * 1.064f) to (photoHpx + drawWpx * 0.064f)
    }

    val totalWdp = with(density) { totalWpx.toDp() }
    val totalHdp = with(density) { totalHpx.toDp() }
    val shape = when (frameStyle) {
        AlbumFrameStyle.ROUNDED -> RoundedCornerShape((min(totalWdp.value, totalHdp.value) * 0.12f).dp)
        AlbumFrameStyle.CIRCLE -> CircleShape
        else -> RoundedCornerShape(2.dp)
    }
    val elev = if (shadowEnabled) (if (frameStyle == AlbumFrameStyle.NONE) 3.dp else 5.dp) else 0.dp

    val interactionMod = if (interactive) {
        Modifier
            .pointerInput(item.id) { detectTapGestures { latestSelect() } }
            .pointerInput(item.id) {
                detectTransformGestures { _, pan, zoom, rotation ->
                    latestSelect()
                    latestTransform(pan.x, pan.y, zoom, rotation)
                }
            }
            .pointerInput(item.id) {
                awaitPointerEventScope {
                    while (true) {
                        val ev = awaitPointerEvent()
                        if (ev.changes.none { it.pressed }) latestEnd()
                    }
                }
            }
    } else Modifier

    Box(
        modifier = Modifier
            .zIndex((item.zIndex + 2).toFloat())
            .offset {
                IntOffset(
                    (item.cx * boardWpx - totalWpx / 2f).roundToInt(),
                    (item.cy * boardHpx - totalHpx / 2f).roundToInt(),
                )
            }
            .size(totalWdp, totalHdp)
            .graphicsLayer { rotationZ = item.rotationDeg }
            .then(interactionMod),
    ) {
        when (frameStyle) {
            AlbumFrameStyle.NONE -> {
                Image(
                    bitmap = bmp,
                    contentDescription = "Album photo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .shadow(elev, shape)
                        .clip(shape)
                        .border(if (isSelected) 2.dp else 0.dp, if (isSelected) Color(0xFF38BDF8) else Color.Transparent, shape),
                )
            }
            AlbumFrameStyle.WHITE -> {
                val pad = with(density) { (drawWpx * 0.04f).toDp() }
                Box(
                    Modifier
                        .fillMaxSize()
                        .shadow(elev, shape)
                        .background(Color.White, shape)
                        .border(if (isSelected) 2.dp else 0.dp, if (isSelected) Color(0xFF38BDF8) else Color.Transparent, shape)
                        .padding(pad),
                ) {
                    Image(bitmap = bmp, contentDescription = "Album photo", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
            }
            AlbumFrameStyle.POLAROID -> {
                val pad = with(density) { (drawWpx * 0.05f).toDp() }
                val bot = with(density) { (drawWpx * 0.18f).toDp() }
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .shadow(elev, shape)
                        .background(Color.White, shape)
                        .border(if (isSelected) 2.dp else 0.dp, if (isSelected) Color(0xFF38BDF8) else Color.Transparent, shape)
                        .padding(start = pad, end = pad, top = pad),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Image(
                        bitmap = bmp,
                        contentDescription = "Album photo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().weight(1f),
                    )
                    Box(Modifier.fillMaxWidth().height(bot), contentAlignment = Alignment.Center) {
                        if (item.note.isNotBlank()) {
                            Text(
                                text = item.note,
                                color = Color(0xFF334155),
                                fontSize = with(density) { (drawWpx * 0.088f).coerceAtLeast(6f).toSp() },
                                fontStyle = FontStyle.Italic,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            AlbumFrameStyle.ROUNDED -> {
                Image(
                    bitmap = bmp,
                    contentDescription = "Album photo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .shadow(elev, shape)
                        .clip(shape)
                        .border(if (isSelected) 2.dp else 0.dp, if (isSelected) Color(0xFF38BDF8) else Color.Transparent, shape),
                )
            }
            AlbumFrameStyle.CIRCLE -> {
                val ringDp = (totalWdp.value * 0.035f).coerceAtLeast(2f).dp
                Box(
                    Modifier
                        .fillMaxSize()
                        .shadow(elev, CircleShape)
                        .background(Color.White, CircleShape)
                        .border(if (isSelected) 2.dp else 0.dp, if (isSelected) Color(0xFF38BDF8) else Color.Transparent, CircleShape)
                        .padding(ringDp)
                        .clip(CircleShape),
                ) {
                    Image(bitmap = bmp, contentDescription = "Album photo", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
            }
            AlbumFrameStyle.FILM -> {
                val sideDp = with(density) { (drawWpx * 0.11f).toDp() }
                val topDp = with(density) { (drawWpx * 0.04f).toDp() }
                Box(
                    Modifier
                        .fillMaxSize()
                        .shadow(elev, shape)
                        .background(Color(0xFF111827), shape)
                        .border(if (isSelected) 2.dp else 0.dp, if (isSelected) Color(0xFF38BDF8) else Color.Transparent, shape),
                ) {
                    // Punched white sprocket holes
                    Canvas(Modifier.fillMaxSize()) {
                        val strip = sideDp.toPx()
                        val holeW = strip * 0.50f
                        val holeH = holeW * 1.1f
                        val pitch = holeH * 2.0f
                        var hy = pitch * 0.65f
                        while (hy + holeH < size.height - topDp.toPx() * 0.4f) {
                            drawRect(Color.White, Offset((strip - holeW) / 2f, hy), androidx.compose.ui.geometry.Size(holeW, holeH))
                            drawRect(Color.White, Offset(size.width - (strip + holeW) / 2f, hy), androidx.compose.ui.geometry.Size(holeW, holeH))
                            hy += pitch
                        }
                    }
                    Image(
                        bitmap = bmp,
                        contentDescription = "Album photo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().padding(horizontal = sideDp, vertical = topDp),
                    )
                }
            }
            AlbumFrameStyle.TAPE -> {
                val pad = with(density) { (drawWpx * 0.032f).toDp() }
                val tapeW = with(density) { (drawWpx * 0.28f).toDp() }
                val tapeH = tapeW * 0.34f
                Box(Modifier.fillMaxSize()) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .shadow(elev, shape)
                            .background(Color.White, shape)
                            .border(if (isSelected) 2.dp else 0.dp, if (isSelected) Color(0xFF38BDF8) else Color.Transparent, shape)
                            .padding(pad),
                    ) {
                        Image(bitmap = bmp, contentDescription = "Album photo", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                    Box(
                        Modifier
                            .align(Alignment.TopStart)
                            .offset(x = -tapeW * 0.26f, y = -tapeH * 0.30f)
                            .size(tapeW, tapeH)
                            .graphicsLayer { rotationZ = -28f }
                            .background(Color(0xCCFEF3C7))
                            .border(0.5.dp, Color(0x35D97706)),
                    )
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = tapeW * 0.26f, y = -tapeH * 0.30f)
                            .size(tapeW, tapeH)
                            .graphicsLayer { rotationZ = 28f }
                            .background(Color(0xCCFEF3C7))
                            .border(0.5.dp, Color(0x35D97706)),
                    )
                }
            }
        }
    }
}

private fun snapAngle(angle: Float): Float {
    val targets = listOf(-180f, -90f, 0f, 90f, 180f)
    for (t in targets) {
        if (abs(angle - t) <= 2.8f) return t
    }
    return angle
}

@Composable
private fun RoundIconPill(label: String, enabled: Boolean, onClick: () -> Unit) {
    val p = LocalPrintBookPalette.current
    Box(
        modifier = Modifier
            .size(30.dp)
            .alpha(if (enabled) 1f else 0.35f)
            .clip(CircleShape)
            .background(p.surfaceElevated.copy(alpha = 0.65f))
            .border(1.dp, p.glassBorder, CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun MiniActionChip(label: String, tint: Color? = null, onClick: () -> Unit) {
    val p = LocalPrintBookPalette.current
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(p.accent1.copy(alpha = 0.14f))
            .border(1.dp, p.glassBorder, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = tint ?: p.textPrimary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun <T> AlbumCapsule(
    items: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
) {
    val p = LocalPrintBookPalette.current
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(p.surfaceElevated.copy(alpha = 0.65f))
            .border(1.dp, p.glassBorder, CircleShape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items.forEach { item ->
            val sel = item == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(if (sel) p.accent1.copy(alpha = 0.22f) else Color.Transparent)
                    .border(if (sel) 1.dp else 0.dp, if (sel) p.accent1.copy(alpha = 0.78f) else Color.Transparent, CircleShape)
                    .clickable { onSelect(item) }
                    .padding(vertical = 6.dp, horizontal = 3.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = labelOf(item),
                    color = if (sel) p.textPrimary else p.textMuted,
                    fontSize = 11.sp,
                    fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}
