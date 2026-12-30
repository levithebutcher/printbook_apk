package io.github.levithebutcher.printbook.ui

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.yalantis.ucrop.UCrop
import com.yalantis.ucrop.UCropActivity
import com.yalantis.ucrop.model.AspectRatio
import io.github.levithebutcher.printbook.photo.AdjustState
import io.github.levithebutcher.printbook.photo.CropAspectPreset
import io.github.levithebutcher.printbook.photo.CutGuideStyle
import io.github.levithebutcher.printbook.photo.LocalExportStorage
import io.github.levithebutcher.printbook.photo.PaperOrientation
import io.github.levithebutcher.printbook.photo.PaperPreset
import io.github.levithebutcher.printbook.photo.PhotoBgPreset
import io.github.levithebutcher.printbook.photo.PhotoBorderStyle
import io.github.levithebutcher.printbook.photo.PhotoFilterPreset
import io.github.levithebutcher.printbook.photo.PhotoProcessor
import io.github.levithebutcher.printbook.photo.PhotoSheetLayout
import io.github.levithebutcher.printbook.photo.PhotoSizePreset
import io.github.levithebutcher.printbook.photo.SheetExportFormat
import io.github.levithebutcher.printbook.photo.TextBgPreset
import io.github.levithebutcher.printbook.photo.TextColorPreset
import io.github.levithebutcher.printbook.photo.TextState
import io.github.levithebutcher.printbook.photo.TextStripMode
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
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private enum class AdjustSection { LIGHT, COLOR, DETAIL }
private enum class TextSection { STRIP, STYLE }
private enum class SheetLayoutSection { SPACING, GUIDES }

/**
 * Offline Person Photo & Print Sheet Studio (Photo tab):
 * - Persistent ViewModel state across bottom-nav tab switches + remembered Sheet preferences
 * - Crop: tap photo or aspect pill (Free / 35×45 / 1:1 / 4×6) opens full-screen Crop with free corner drag + pan/zoom/rotate
 * - BG: U2NetP ONNX on cropped photo + single View|Restore|Erase capsule + compact Auto pill + brush size ring
 * - Adjust: collapsible Light / Color / Detail accordions with modified counts
 * - Text: collapsible Strip / Text accordions + 0% Opacity hides strip & divider completely (floating text!)
 * - Sheet: single Portrait|Landscape capsule, collapsible Spacing (0–10mm Gap / 0–15mm Margin sliders) & Guides & Border
 * - Save exports to public `Pictures/PrintBook/` (JPG/PNG) or `Documents/PrintBook/` (PDF) via MediaStore; Print & Share use temp cache!
 */
@Composable
fun PrintBookPhotoStudioTab(
    studio: PhotoStudioStateHolder,
    albumStudio: AlbumStudioStateHolder,
    onSheetPrefsChanged: () -> Unit,
    onExportSaved: (uri: Uri, fileName: String, summary: String, isPdf: Boolean) -> Unit,
    onPrintTempPdf: (File) -> Unit,
) {
    val p = LocalPrintBookPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showFullscreen by remember { mutableStateOf(false) }
    var openAdjustSection by remember { mutableStateOf<AdjustSection?>(null) }
    var openTextSection by remember { mutableStateOf<TextSection?>(null) }
    var openLayoutSection by remember { mutableStateOf<SheetLayoutSection?>(null) }
    var showBrushRing by remember { mutableStateOf(false) }

    var adjustDragSnap by remember { mutableStateOf<AdjustState?>(null) }
    var textDragSnap by remember { mutableStateOf<TextState?>(null) }
    var textTypingActive by remember { mutableStateOf(false) }

    var isSegmenting by remember { mutableStateOf(false) }
    var isStraightening by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }
    var showSavePopup by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var pendingCameraPath by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingExternalPath by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingCropOutPath by rememberSaveable { mutableStateOf<String?>(null) }

    // Auto-dismiss transient floating toast pill
    LaunchedEffect(statusMessage) {
        if (statusMessage != null) {
            delay(2300L)
            statusMessage = null
        }
    }
    LaunchedEffect(errorMessage) {
        if (errorMessage != null) {
            delay(3500L)
            errorMessage = null
        }
    }
    LaunchedEffect(studio.activeTool, studio.stage) {
        statusMessage = null
    }

    val targetWmm = if (studio.sizePreset == PhotoSizePreset.CUSTOM) {
        studio.customW.toDoubleOrNull()?.coerceIn(10.0, 210.0) ?: 35.0
    } else {
        studio.sizePreset.widthMm
    }
    val targetHmm = if (studio.sizePreset == PhotoSizePreset.CUSTOM) {
        studio.customH.toDoubleOrNull()?.coerceIn(10.0, 297.0) ?: 45.0
    } else {
        studio.sizePreset.heightMm
    }

    val sheetGrid = remember(studio.paper, studio.orientation, targetWmm, targetHmm, studio.gapMm, studio.marginMm) {
        PhotoSheetLayout.computeGrid(studio.paper, studio.orientation, targetWmm, targetHmm, gapMm = studio.gapMm, marginMm = studio.marginMm)
    }

    LaunchedEffect(sheetGrid.maxPerSheet) {
        studio.skippedSlots = studio.skippedSlots.filter { it < sheetGrid.maxPerSheet }.toSet()
    }

    val freeSlotCount = (sheetGrid.maxPerSheet - studio.skippedSlots.size).coerceAtLeast(0)
    val effectiveCopies1 = studio.copies1.coerceIn(if (freeSlotCount > 0) 1 else 0, freeSlotCount)
    val effectiveCopies2 = if (studio.comboPhotoBitmap != null) {
        studio.copies2.coerceIn(0, (freeSlotCount - effectiveCopies1).coerceAtLeast(0))
    } else {
        0
    }
    val sheetPlacements = remember(sheetGrid, studio.skippedSlots, effectiveCopies1, effectiveCopies2) {
        PhotoSheetLayout.assignSlots(sheetGrid, studio.skippedSlots, effectiveCopies1, effectiveCopies2)
    }

    fun applyNewCroppedBitmap(next: Bitmap, pushCurrent: Boolean = true) {
        if (pushCurrent) {
            studio.croppedBitmap?.let {
                studio.push(studio.cropUndo, studio.cropRedo, it, PhotoStudioStateHolder.MAX_BITMAP_HISTORY)
            }
        }
        studio.croppedBitmap = next
        studio.autoMaskBitmap = null
        studio.maskBitmap = null
    }

    fun refreshMaskIfNeeded(bmp: Bitmap, keepPreset: PhotoBgPreset) {
        if (keepPreset == PhotoBgPreset.ORIGINAL || isSegmenting) return
        isSegmenting = true
        errorMessage = null
        scope.launch {
            runCatching { PhotoProcessor.buildForegroundMask(context, bmp) }
                .onSuccess { m ->
                    studio.autoMaskBitmap = m
                    studio.maskBitmap = m
                }
                .onFailure {
                    errorMessage = "Background cutout failed on this photo."
                }
            isSegmenting = false
        }
    }

    // Stage 2: BG strictly consumes croppedBitmap
    LaunchedEffect(studio.croppedBitmap, studio.maskBitmap, studio.bgPreset) {
        val c = studio.croppedBitmap ?: run {
            studio.bgBitmap = null
            return@LaunchedEffect
        }
        if (studio.bgPreset != PhotoBgPreset.ORIGINAL && studio.maskBitmap == null && !isSegmenting) {
            studio.bgBitmap = c
            refreshMaskIfNeeded(c, studio.bgPreset)
            return@LaunchedEffect
        }
        studio.bgBitmap = withContext(Dispatchers.Default) {
            PhotoProcessor.compositeBackground(c, studio.maskBitmap, studio.bgPreset)
        }
    }

    // Stage 3: Adjust strictly consumes bgBitmap
    LaunchedEffect(studio.bgBitmap, studio.adjustState) {
        val b = studio.bgBitmap ?: run {
            studio.previewAdjustedBitmap = null
            return@LaunchedEffect
        }
        if (studio.adjustState.sharpness > 0.02f || studio.adjustState.smooth > 0.02f) delay(35L)
        studio.previewAdjustedBitmap = withContext(Dispatchers.Default) {
            PhotoProcessor.applyAdjust(b, studio.adjustState, maxPreviewSide = 680)
        }
    }

    // Stage 4: Text strictly consumes previewAdjustedBitmap
    LaunchedEffect(studio.previewAdjustedBitmap, studio.textState) {
        val a = studio.previewAdjustedBitmap ?: run {
            studio.previewFinalBitmap = null
            return@LaunchedEffect
        }
        studio.previewFinalBitmap = withContext(Dispatchers.Default) {
            PhotoProcessor.applyTextOverlay(a, studio.textState)
        }
    }

    fun loadUriAsNewSource(uri: Uri) {
        errorMessage = null
        statusMessage = null
        scope.launch {
            runCatching { PhotoProcessor.decodeUpright(context, uri, maxDimension = 1800) }
                .onSuccess { bmp -> studio.resetForNewPhoto(bmp) }
                .onFailure { errorMessage = "Could not load photo. Try another image." }
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) loadUriAsNewSource(uri)
    }

    val comboPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching { PhotoProcessor.decodeUpright(context, uri, maxDimension = 1400) }
                    .onSuccess { bmp ->
                        studio.comboPhotoBitmap = bmp
                        val half = max(1, freeSlotCount / 2)
                        studio.copies1 = studio.copies1.coerceAtMost(half)
                        studio.copies2 = (freeSlotCount - studio.copies1).coerceAtLeast(1)
                    }
                    .onFailure { errorMessage = "Could not load second photo." }
            }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val path = pendingCameraPath
        pendingCameraPath = null
        if (!ok) return@rememberLauncherForActivityResult
        val file = path?.let(::File)
        if (file != null && file.exists() && file.length() > 0L) {
            val contentUri = runCatching {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            }.getOrElse { Uri.fromFile(file) }
            loadUriAsNewSource(contentUri)
        } else {
            errorMessage = "Camera did not return a saved photo. Try again."
        }
    }

    val cropLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val outPath = pendingCropOutPath
        pendingCropOutPath = null
        if (result.resultCode == Activity.RESULT_OK) {
            val resultUri = result.data?.let(UCrop::getOutput) ?: outPath?.let { Uri.fromFile(File(it)) }
            if (resultUri != null) {
                scope.launch {
                    runCatching { PhotoProcessor.decodeUpright(context, resultUri, maxDimension = 1800) }
                        .onSuccess { bmp ->
                            val hadBg = studio.bgPreset != PhotoBgPreset.ORIGINAL
                            applyNewCroppedBitmap(bmp, pushCurrent = true)
                            if (hadBg) statusMessage = "Crop updated — refreshing background"
                        }
                        .onFailure { errorMessage = "Could not apply crop." }
                }
            }
        } else if (result.resultCode == UCrop.RESULT_ERROR) {
            errorMessage = "Crop failed. Try again."
        }
    }

    val externalEditLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val savedPath = pendingExternalPath
        pendingExternalPath = null
        val returnedUri = result.data?.data
        when {
            returnedUri != null -> loadUriAsNewSource(returnedUri)
            result.resultCode == Activity.RESULT_OK && savedPath != null -> {
                val f = File(savedPath)
                if (f.exists() && f.length() > 0L) {
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
                    loadUriAsNewSource(uri)
                } else {
                    statusMessage = "If the editor saved a copy, pick it from Gallery."
                }
            }
        }
    }

    fun launchCamera() {
        errorMessage = null
        runCatching {
            val dir = File(context.cacheDir, "camera_photos").apply { mkdirs() }
            val file = File(dir, "photo_${System.currentTimeMillis()}.jpg")
            pendingCameraPath = file.absolutePath
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            cameraLauncher.launch(uri)
        }.onFailure {
            pendingCameraPath = null
            errorMessage = "Could not open camera."
        }
    }

    /**
     * Full-screen Cropper with pinch-zoom, drag left/right/up/down, rotate wheel & aspect ratio switcher.
     * In Free mode, enables freestyle corner handles AND keeps all gestures (scale/rotate/pan) active.
     */
    fun launchCropper(preset: CropAspectPreset = studio.cropAspect, useSource: Boolean = false) {
        val base = if (useSource) (studio.sourceBitmap ?: studio.croppedBitmap) else (studio.croppedBitmap ?: studio.sourceBitmap)
        base ?: return
        errorMessage = null
        scope.launch {
            runCatching {
                val dir = File(context.cacheDir, "crop_cache").apply { mkdirs() }
                val inFile = File(dir, "in_${System.currentTimeMillis()}.jpg")
                val outFile = File(dir, "out_${System.currentTimeMillis()}.jpg")
                withContext(Dispatchers.IO) { PhotoProcessor.writeBitmapTempFile(base, inFile, quality = 98) }
                pendingCropOutPath = outFile.absolutePath

                val defaultIdx = when (preset) {
                    CropAspectPreset.FREE -> 0
                    CropAspectPreset.PASSPORT -> 1
                    CropAspectPreset.SQUARE -> 2
                    CropAspectPreset.PHOTO_4X6 -> 3
                }
                val options = UCrop.Options().apply {
                    setToolbarTitle("Crop")
                    setToolbarColor(0xFF0E0E11.toInt())
                    setToolbarWidgetColor(0xFFFAFAFA.toInt())
                    setActiveControlsWidgetColor(0xFFE4E4E7.toInt())
                    setRootViewBackgroundColor(0xFF050506.toInt())
                    setHideBottomControls(false)
                    setFreeStyleCropEnabled(preset == CropAspectPreset.FREE)
                    setShowCropGrid(true)
                    setAllowedGestures(UCropActivity.ALL, UCropActivity.ALL, UCropActivity.ALL)
                    setAspectRatioOptions(
                        defaultIdx,
                        AspectRatio("Free", 0f, 0f),
                        AspectRatio("35×45", 35f, 45f),
                        AspectRatio("1:1", 1f, 1f),
                        AspectRatio("4×6", 4f, 6f),
                    )
                    setCompressionQuality(96)
                }
                val builder = UCrop.of(Uri.fromFile(inFile), Uri.fromFile(outFile)).withOptions(options)
                val ratio = preset.ratio
                if (ratio != null) builder.withAspectRatio(ratio, 1f)
                builder.getIntent(context)
            }.onSuccess { intent ->
                cropLauncher.launch(intent)
            }.onFailure {
                pendingCropOutPath = null
                errorMessage = "Could not open Crop tool."
            }
        }
    }

    fun launchExternalEditor() {
        val src = studio.croppedBitmap ?: studio.sourceBitmap ?: return
        errorMessage = null
        scope.launch {
            runCatching {
                val dir = File(context.cacheDir, "external_edit").apply { mkdirs() }
                val file = File(dir, "edit_${System.currentTimeMillis()}.jpg")
                withContext(Dispatchers.IO) { PhotoProcessor.writeBitmapTempFile(src, file) }
                pendingExternalPath = file.absolutePath
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val editIntent = Intent(Intent.ACTION_EDIT).apply {
                    setDataAndType(uri, "image/jpeg")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                }
                Intent.createChooser(editIntent, "Edit photo with")
            }.onSuccess { chooser ->
                runCatching { externalEditLauncher.launch(chooser) }
                    .onFailure {
                        pendingExternalPath = null
                        errorMessage = "No compatible photo editor app found."
                    }
            }.onFailure {
                pendingExternalPath = null
                errorMessage = "Could not prepare photo for external editor."
            }
        }
    }

    fun selectBgPreset(preset: PhotoBgPreset) {
        studio.push(studio.bgUndo, studio.bgRedo, BgSnapshot(studio.bgPreset, studio.maskBitmap), PhotoStudioStateHolder.MAX_BITMAP_HISTORY)
        studio.bgPreset = preset
        if (preset == PhotoBgPreset.ORIGINAL) {
            studio.bgBrushMode = BgBrushMode.VIEW
        } else if (studio.maskBitmap == null) {
            studio.croppedBitmap?.let { refreshMaskIfNeeded(it, preset) }
        }
    }

    val undoEnabled = when (studio.activeTool) {
        EditTool.CROP -> studio.cropUndo.isNotEmpty()
        EditTool.BG -> studio.bgUndo.isNotEmpty()
        EditTool.ADJUST -> studio.adjustUndo.isNotEmpty()
        EditTool.TEXT -> studio.textUndo.isNotEmpty()
    }
    val redoEnabled = when (studio.activeTool) {
        EditTool.CROP -> studio.cropRedo.isNotEmpty()
        EditTool.BG -> studio.bgRedo.isNotEmpty()
        EditTool.ADJUST -> studio.adjustRedo.isNotEmpty()
        EditTool.TEXT -> studio.textRedo.isNotEmpty()
    }
    val resetEnabled = when (studio.activeTool) {
        EditTool.CROP -> studio.sourceBitmap != null && studio.croppedBitmap !== studio.sourceBitmap
        EditTool.BG -> studio.bgPreset != PhotoBgPreset.ORIGINAL || studio.maskBitmap !== studio.autoMaskBitmap
        EditTool.ADJUST -> !studio.adjustState.isDefault
        EditTool.TEXT -> !studio.textState.isDefault
    }

    fun doUndo() {
        when (studio.activeTool) {
            EditTool.CROP -> {
                val prev = studio.cropUndo.removeLastOrNull() ?: return
                studio.croppedBitmap?.let { studio.cropRedo.add(it) }
                studio.croppedBitmap = prev
                studio.autoMaskBitmap = null
                studio.maskBitmap = null
            }
            EditTool.BG -> {
                val prev = studio.bgUndo.removeLastOrNull() ?: return
                studio.bgRedo.add(BgSnapshot(studio.bgPreset, studio.maskBitmap))
                studio.bgPreset = prev.preset
                studio.maskBitmap = prev.mask
            }
            EditTool.ADJUST -> {
                val prev = studio.adjustUndo.removeLastOrNull() ?: return
                studio.adjustRedo.add(studio.adjustState)
                studio.adjustState = prev
            }
            EditTool.TEXT -> {
                textTypingActive = false
                val prev = studio.textUndo.removeLastOrNull() ?: return
                studio.textRedo.add(studio.textState)
                studio.textState = prev
            }
        }
    }

    fun doRedo() {
        when (studio.activeTool) {
            EditTool.CROP -> {
                val next = studio.cropRedo.removeLastOrNull() ?: return
                studio.croppedBitmap?.let { studio.cropUndo.add(it) }
                studio.croppedBitmap = next
                studio.autoMaskBitmap = null
                studio.maskBitmap = null
            }
            EditTool.BG -> {
                val next = studio.bgRedo.removeLastOrNull() ?: return
                studio.bgUndo.add(BgSnapshot(studio.bgPreset, studio.maskBitmap))
                studio.bgPreset = next.preset
                studio.maskBitmap = next.mask
            }
            EditTool.ADJUST -> {
                val next = studio.adjustRedo.removeLastOrNull() ?: return
                studio.adjustUndo.add(studio.adjustState)
                studio.adjustState = next
            }
            EditTool.TEXT -> {
                textTypingActive = false
                val next = studio.textRedo.removeLastOrNull() ?: return
                studio.textUndo.add(studio.textState)
                studio.textState = next
            }
        }
    }

    fun doResetTab() {
        when (studio.activeTool) {
            EditTool.CROP -> {
                val src = studio.sourceBitmap ?: return
                studio.cropAspect = CropAspectPreset.FREE
                applyNewCroppedBitmap(src, pushCurrent = true)
            }
            EditTool.BG -> {
                studio.push(studio.bgUndo, studio.bgRedo, BgSnapshot(studio.bgPreset, studio.maskBitmap), PhotoStudioStateHolder.MAX_BITMAP_HISTORY)
                studio.bgPreset = PhotoBgPreset.ORIGINAL
                studio.bgBrushMode = BgBrushMode.VIEW
                studio.maskBitmap = studio.autoMaskBitmap
            }
            EditTool.ADJUST -> {
                studio.push(studio.adjustUndo, studio.adjustRedo, studio.adjustState, PhotoStudioStateHolder.MAX_STATE_HISTORY)
                studio.adjustState = AdjustState()
            }
            EditTool.TEXT -> {
                textTypingActive = false
                studio.push(studio.textUndo, studio.textRedo, studio.textState, PhotoStudioStateHolder.MAX_STATE_HISTORY)
                studio.textState = TextState()
            }
        }
    }

    /**
     * Unified sheet export:
     * - [thenPrint] = true  -> writes temp PDF in `cacheDir/print_temp/` (no Gallery clutter)
     * - [thenShare] = true  -> writes temp file in `cacheDir/shared_exports/` (no Gallery clutter)
     * - Otherwise (Save)    -> publishes straight to `Pictures/PrintBook/` or `Documents/PrintBook/` via MediaStore!
     */
    fun exportSheetFile(format: SheetExportFormat, thenPrint: Boolean, thenShare: Boolean = false) {
        val baseBg = studio.bgBitmap ?: return
        if (isExporting || sheetPlacements.isEmpty()) return
        isExporting = true
        showSavePopup = false
        errorMessage = null
        scope.launch {
            runCatching {
                val hiAdjusted = withContext(Dispatchers.Default) {
                    PhotoProcessor.applyAdjust(baseBg, studio.adjustState, maxPreviewSide = null)
                }
                val hiFinal1 = withContext(Dispatchers.Default) {
                    PhotoProcessor.applyTextOverlay(hiAdjusted, studio.textState)
                }
                val photos = buildList {
                    add(hiFinal1)
                    studio.comboPhotoBitmap?.let { add(it) }
                }
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(Date())
                val cleanSize = studio.sizePreset.label.replace(" ", "_").replace("×", "x").replace("\"", "")
                val totalCount = sheetPlacements.size
                val fileName = "Photo_${cleanSize}_${totalCount}x_$stamp.${format.ext}"
                val subDir = when {
                    thenPrint -> "print_temp"
                    thenShare -> "shared_exports"
                    else -> "staging_export"
                }
                val tmpFile = File(context.cacheDir, "$subDir/$fileName")
                PhotoProcessor.exportSheet(
                    photos = photos,
                    grid = sheetGrid,
                    placements = sheetPlacements,
                    cutStyle = studio.cutStyle,
                    borderStyle = studio.borderStyle,
                    format = format,
                    dpi = studio.exportDpi,
                    outFile = tmpFile,
                )
                val summary = "${studio.paper.label} • ${studio.sizePreset.label} • $totalCount copy(s) • ${format.ext.uppercase()}"
                if (thenPrint) {
                    Triple(tmpFile, null, summary)
                } else if (thenShare) {
                    Triple(tmpFile, null, summary)
                } else {
                    val saved = LocalExportStorage.saveToDevice(context, tmpFile, fileName, format)
                    runCatching { tmpFile.delete() }
                    Triple(null, saved, summary)
                }
            }.onSuccess { (tempFile, savedLocal, summary) ->
                when {
                    thenPrint && tempFile != null -> onPrintTempPdf(tempFile)
                    thenShare && tempFile != null -> {
                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", tempFile)
                        val mime = when (format) {
                            SheetExportFormat.PDF -> "application/pdf"
                            SheetExportFormat.JPG -> "image/jpeg"
                            SheetExportFormat.PNG -> "image/png"
                        }
                        val send = Intent(Intent.ACTION_SEND)
                            .setType(mime)
                            .putExtra(Intent.EXTRA_STREAM, uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        context.startActivity(Intent.createChooser(send, "Share sheet"))
                    }
                    savedLocal != null -> {
                        onExportSaved(savedLocal.uri, savedLocal.fileName, summary, savedLocal.isPdf)
                        statusMessage = "Saved to ${savedLocal.folderLabel}"
                    }
                }
            }.onFailure {
                errorMessage = "Could not export sheet."
            }
            isExporting = false
        }
    }

    val activePreviewBitmap = when (studio.activeTool) {
        EditTool.CROP -> studio.croppedBitmap
        EditTool.BG -> studio.bgBitmap
        EditTool.ADJUST -> studio.previewAdjustedBitmap
        EditTool.TEXT -> studio.previewFinalBitmap
    }

    val lightModifiedCount = remember(studio.adjustState) {
        val a = studio.adjustState
        listOf(a.exposure != 0f, a.brightness != 0f, a.contrast != 1f, a.highlights != 0f, a.shadows != 0f, a.midtones != 1f).count { it }
    }
    val colorModifiedCount = remember(studio.adjustState) {
        val a = studio.adjustState
        listOf(a.saturation != 1f, a.vibrance != 0f, a.warmth != 0f, a.tint != 0f).count { it }
    }
    val detailModifiedCount = remember(studio.adjustState) {
        val a = studio.adjustState
        listOf(a.clarity != 0f, a.sharpness != 0f, a.smooth != 0f, a.fade != 0f, a.vignette != 0f).count { it }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = studio.stage,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "photo-stage",
        ) { currentStage ->
            when (currentStage) {
                // ── STAGE 1: PICKER ──────────────────────────────────────────
                StudioStage.PICK -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 110.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("Photo Studio", color = p.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                Text("Edit, change background & arrange for print", color = p.textMuted, fontSize = 12.sp)
                            }
                        }
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                GlassCard(
                                    modifier = Modifier.weight(1f).height(152.dp),
                                    onClick = { galleryLauncher.launch(arrayOf("image/*")) },
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxSize().padding(16.dp),
                                        verticalArrangement = Arrangement.Center,
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Text("Gallery", color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                        Spacer(Modifier.height(4.dp))
                                        Text("Pick a photo", color = p.textMuted, fontSize = 12.sp, textAlign = TextAlign.Center)
                                    }
                                }
                                GlassCard(
                                    modifier = Modifier.weight(1f).height(152.dp),
                                    onClick = ::launchCamera,
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxSize().padding(16.dp),
                                        verticalArrangement = Arrangement.Center,
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Text("Camera", color = p.accent1, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                        Spacer(Modifier.height(4.dp))
                                        Text("Take photo", color = p.textMuted, fontSize = 12.sp, textAlign = TextAlign.Center)
                                    }
                                }
                            }
                        }
                        item {
                            GlassCard(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { studio.stage = StudioStage.ALBUM },
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    Box(modifier = Modifier.size(54.dp, 46.dp)) {
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp, 34.dp)
                                                .align(Alignment.CenterStart)
                                                .graphicsLayer { rotationZ = -9f }
                                                .clip(RoundedCornerShape(3.dp))
                                                .background(Color.White)
                                                .padding(start = 2.dp, end = 2.dp, top = 2.dp, bottom = 7.dp),
                                        ) {
                                            Box(Modifier.fillMaxSize().background(p.accent1.copy(alpha = 0.72f)))
                                        }
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp, 34.dp)
                                                .align(Alignment.CenterEnd)
                                                .graphicsLayer { rotationZ = 8f }
                                                .clip(RoundedCornerShape(3.dp))
                                                .background(Color.White)
                                                .padding(start = 2.dp, end = 2.dp, top = 2.dp, bottom = 7.dp),
                                        ) {
                                            Box(Modifier.fillMaxSize().background(p.accent2.copy(alpha = 0.80f)))
                                        }
                                    }
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text("Album", color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                            Text(
                                                "Freeform",
                                                color = p.textMuted,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Medium,
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .border(1.dp, p.glassBorder, CircleShape)
                                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                                            )
                                        }
                                        Text(
                                            "Multiple photos, drag, rotate & memories sheet",
                                            color = p.textMuted,
                                            fontSize = 12.sp,
                                        )
                                    }
                                    Text("›", color = p.textMuted, fontSize = 20.sp)
                                }
                            }
                        }
                    }
                }

                // ── DEDICATED FREEFORM ALBUM STUDIO ──────────────────────────
                StudioStage.ALBUM -> {
                    PrintBookAlbumStudioScreen(
                        album = albumStudio,
                        onBack = { studio.stage = StudioStage.PICK },
                        onExportSaved = onExportSaved,
                        onPrintTempPdf = onPrintTempPdf,
                    )
                }

                // ── STAGE 2: CLEAN STICKY PREVIEW + 4 TABS ───────────────────
                StudioStage.EDIT -> {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(onClick = { studio.stage = StudioStage.PICK }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                                Text("Change", color = p.textMuted, fontSize = 12.sp)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                TextButton(onClick = ::doUndo, enabled = undoEnabled, contentPadding = PaddingValues(horizontal = 8.dp)) {
                                    Text("↶", color = if (undoEnabled) p.textPrimary else p.textMuted.copy(alpha = 0.35f), fontSize = 18.sp)
                                }
                                TextButton(onClick = ::doRedo, enabled = redoEnabled, contentPadding = PaddingValues(horizontal = 8.dp)) {
                                    Text("↷", color = if (redoEnabled) p.textPrimary else p.textMuted.copy(alpha = 0.35f), fontSize = 18.sp)
                                }
                                TextButton(onClick = ::doResetTab, enabled = resetEnabled, contentPadding = PaddingValues(horizontal = 8.dp)) {
                                    Text("Reset", color = if (resetEnabled) p.accent1 else p.textMuted.copy(alpha = 0.35f), fontSize = 12.sp)
                                }
                            }
                            Button(
                                onClick = { studio.stage = StudioStage.SHEET },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = p.accent1),
                            ) {
                                Text("Sheet", color = if (p.isLight) Color.White else Color(0xFF081018), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }

                        // Clean Sticky Preview
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                val bmp = activePreviewBitmap
                                val aspect = if (bmp != null) {
                                    (bmp.width.toFloat() / bmp.height.toFloat().coerceAtLeast(1f)).coerceIn(0.45f, 2.0f)
                                } else {
                                    (targetWmm / targetHmm).toFloat().coerceIn(0.45f, 2.0f)
                                }
                                val paintingInline = studio.activeTool == EditTool.BG &&
                                    studio.bgPreset != PhotoBgPreset.ORIGINAL &&
                                    studio.maskBitmap != null &&
                                    studio.bgBrushMode != BgBrushMode.VIEW
                                val latestBrushMode by rememberUpdatedState(studio.bgBrushMode)
                                val latestMask by rememberUpdatedState(studio.maskBitmap)
                                val latestBrushRadius by rememberUpdatedState(studio.brushRadius)

                                Box(
                                    modifier = Modifier
                                        .height(232.dp)
                                        .aspectRatio(aspect)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color.White)
                                        .border(1.dp, if (paintingInline) p.accent1 else p.glassBorder, RoundedCornerShape(10.dp))
                                        .pointerInput(studio.activeTool, studio.bgBrushMode, studio.bgPreset) {
                                            if (paintingInline) {
                                                detectDragGestures(
                                                    onDragStart = { pos ->
                                                        val w = size.width.toFloat().coerceAtLeast(1f)
                                                        val h = size.height.toFloat().coerceAtLeast(1f)
                                                        latestMask?.let { m ->
                                                            studio.push(studio.bgUndo, studio.bgRedo, BgSnapshot(studio.bgPreset, m), PhotoStudioStateHolder.MAX_BITMAP_HISTORY)
                                                            studio.maskBitmap = PhotoProcessor.paintMaskCircle(
                                                                m, pos.x / w, pos.y / h, latestBrushRadius, latestBrushMode == BgBrushMode.RESTORE,
                                                            )
                                                        }
                                                    },
                                                    onDrag = { change, _ ->
                                                        change.consume()
                                                        val w = size.width.toFloat().coerceAtLeast(1f)
                                                        val h = size.height.toFloat().coerceAtLeast(1f)
                                                        latestMask?.let { m ->
                                                            studio.maskBitmap = PhotoProcessor.paintMaskCircle(
                                                                m, change.position.x / w, change.position.y / h, latestBrushRadius, latestBrushMode == BgBrushMode.RESTORE,
                                                            )
                                                        }
                                                    },
                                                )
                                            } else {
                                                detectTapGestures {
                                                    if (studio.activeTool == EditTool.CROP) {
                                                        launchCropper(studio.cropAspect, useSource = false)
                                                    } else if (bmp != null) {
                                                        showFullscreen = true
                                                    }
                                                }
                                            }
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    bmp?.let {
                                        Image(
                                            bitmap = remember(it) { it.asImageBitmap() },
                                            contentDescription = "Photo preview",
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                    if (paintingInline && showBrushRing) {
                                        Canvas(Modifier.fillMaxSize()) {
                                            val r = (studio.brushRadius * max(size.width, size.height)).coerceAtLeast(6f)
                                            drawCircle(Color.White.copy(alpha = 0.85f), radius = r, center = center, style = Stroke(width = 2.5f))
                                            drawCircle(Color.Black.copy(alpha = 0.45f), radius = r + 1.5f, center = center, style = Stroke(width = 1.5f))
                                        }
                                    }
                                    if (isSegmenting || isStraightening) {
                                        Box(
                                            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                                        }
                                    }
                                }
                            }
                        }

                        // 4 Clean Tabs
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            EditTool.entries.forEach { tool ->
                                val selected = tool == studio.activeTool
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(CircleShape)
                                        .background(if (selected) p.accent1.copy(alpha = 0.22f) else p.glassCard)
                                        .border(1.dp, if (selected) p.accent1 else p.glassBorder, CircleShape)
                                        .clickable {
                                            if (tool != EditTool.BG) studio.bgBrushMode = BgBrushMode.VIEW
                                            studio.activeTool = tool
                                        }
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        tool.label,
                                        color = if (selected) p.textPrimary else p.textMuted,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    )
                                }
                            }
                        }

                        // Scrollable Controls Area
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(bottom = 104.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    when (studio.activeTool) {
                                        // ── CROP (Merged Free/Aspect cropper + single 4-button row; duplicate Full removed!) ──
                                        EditTool.CROP -> {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                CropAspectPreset.entries.forEach { preset ->
                                                    ChipPill(preset.label, studio.cropAspect == preset, Modifier.weight(1f)) {
                                                        studio.cropAspect = preset
                                                        launchCropper(preset, useSource = true)
                                                    }
                                                }
                                            }

                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                ChipPill(if (isStraightening) "…" else "Auto", false, Modifier.weight(1f)) {
                                                    val cur = studio.croppedBitmap ?: return@ChipPill
                                                    if (!isStraightening) {
                                                        isStraightening = true
                                                        scope.launch {
                                                            runCatching { PhotoProcessor.detectAutoStraightenAngle(cur) }
                                                                .onSuccess { angle ->
                                                                    if (abs(angle) > 0.2f) {
                                                                        val straightened = withContext(Dispatchers.Default) {
                                                                            PhotoProcessor.transformBitmap(cur, rotateDeg = angle)
                                                                        }
                                                                        applyNewCroppedBitmap(straightened, pushCurrent = true)
                                                                        statusMessage = "Straightened by ${"%.1f".format(Locale.ROOT, angle)}°"
                                                                    } else {
                                                                        statusMessage = "Photo already looks straight."
                                                                    }
                                                                }
                                                                .onFailure { errorMessage = "Could not detect tilt angle." }
                                                            isStraightening = false
                                                        }
                                                    }
                                                }
                                                ChipPill("↻ 90°", false, Modifier.weight(1f)) {
                                                    val cur = studio.croppedBitmap ?: return@ChipPill
                                                    applyNewCroppedBitmap(PhotoProcessor.transformBitmap(cur, rotateDeg = 90f), pushCurrent = true)
                                                }
                                                ChipPill("Flip H", false, Modifier.weight(1f)) {
                                                    val cur = studio.croppedBitmap ?: return@ChipPill
                                                    applyNewCroppedBitmap(PhotoProcessor.transformBitmap(cur, flipH = true), pushCurrent = true)
                                                }
                                                ChipPill("Flip V", false, Modifier.weight(1f)) {
                                                    val cur = studio.croppedBitmap ?: return@ChipPill
                                                    applyNewCroppedBitmap(PhotoProcessor.transformBitmap(cur, flipV = true), pushCurrent = true)
                                                }
                                            }
                                        }

                                        // ── BG (Single View|Restore|Erase capsule + compact Auto pill) ──
                                        EditTool.BG -> {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text("Background Color", color = p.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                                if (studio.maskBitmap !== studio.autoMaskBitmap && studio.bgPreset != PhotoBgPreset.ORIGINAL && studio.bgBrushMode == BgBrushMode.VIEW) {
                                                    Text(
                                                        text = "Auto Mask",
                                                        color = p.accent1,
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        modifier = Modifier.clickable {
                                                            studio.push(studio.bgUndo, studio.bgRedo, BgSnapshot(studio.bgPreset, studio.maskBitmap), PhotoStudioStateHolder.MAX_BITMAP_HISTORY)
                                                            studio.maskBitmap = studio.autoMaskBitmap
                                                        },
                                                    )
                                                }
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                PhotoBgPreset.entries.forEach { bg ->
                                                    val selected = studio.bgPreset == bg
                                                    Column(
                                                        horizontalAlignment = Alignment.CenterHorizontally,
                                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(12.dp))
                                                            .clickable { selectBgPreset(bg) }
                                                            .padding(horizontal = 4.dp, vertical = 2.dp),
                                                    ) {
                                                        Box(
                                                            modifier = Modifier
                                                                .size(36.dp)
                                                                .clip(CircleShape)
                                                                .background(bg.swatch ?: p.surfaceElevated)
                                                                .border(if (selected) 2.dp else 1.dp, if (selected) p.accent1 else p.glassBorder, CircleShape),
                                                            contentAlignment = Alignment.Center,
                                                        ) {
                                                            if (bg.swatch == null) Text("Raw", color = p.textMuted, fontSize = 10.sp)
                                                        }
                                                        Text(bg.label, color = if (selected) p.textPrimary else p.textMuted, fontSize = 11.sp)
                                                    }
                                                }
                                            }

                                            if (studio.maskBitmap != null && studio.bgPreset != PhotoBgPreset.ORIGINAL) {
                                                SegmentedCapsule(
                                                    items = BgBrushMode.entries,
                                                    selected = studio.bgBrushMode,
                                                    labelOf = { it.label },
                                                    onSelect = { studio.bgBrushMode = it },
                                                    modifier = Modifier.fillMaxWidth(),
                                                )
                                                if (studio.bgBrushMode != BgBrushMode.VIEW) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    ) {
                                                        Column(Modifier.weight(1f)) {
                                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                                Text("Brush Size", color = p.textMuted, fontSize = 11.sp)
                                                                Text("${(studio.brushRadius * 100).roundToInt()}%", color = p.textPrimary, fontSize = 11.sp)
                                                            }
                                                            Slider(
                                                                value = studio.brushRadius,
                                                                onValueChange = { showBrushRing = true; studio.brushRadius = it },
                                                                onValueChangeFinished = { showBrushRing = false },
                                                                valueRange = 0.015f..0.16f,
                                                                colors = SliderDefaults.colors(thumbColor = p.accent1, activeTrackColor = p.accent1),
                                                            )
                                                        }
                                                        ChipPill("Auto", false) {
                                                            studio.push(studio.bgUndo, studio.bgRedo, BgSnapshot(studio.bgPreset, studio.maskBitmap), PhotoStudioStateHolder.MAX_BITMAP_HISTORY)
                                                            studio.maskBitmap = studio.autoMaskBitmap
                                                            studio.bgBrushMode = BgBrushMode.VIEW
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        // ── ADJUST (Collapsible Light / Color / Detail accordions) ──
                                        EditTool.ADJUST -> {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text("Filters", color = p.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                                ChipPill("Auto Enhance", false) {
                                                    studio.push(studio.adjustUndo, studio.adjustRedo, studio.adjustState, PhotoStudioStateHolder.MAX_STATE_HISTORY)
                                                    studio.adjustState = studio.adjustState.autoEnhanced()
                                                }
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                PhotoFilterPreset.entries.forEach { f ->
                                                    ChipPill(f.label, studio.adjustState.filter == f) {
                                                        studio.push(studio.adjustUndo, studio.adjustRedo, studio.adjustState, PhotoStudioStateHolder.MAX_STATE_HISTORY)
                                                        studio.adjustState = studio.adjustState.copy(filter = f)
                                                    }
                                                }
                                            }
                                            if (studio.adjustState.filter != PhotoFilterPreset.ORIGINAL) {
                                                UndoableSlider("Filter Intensity", studio.adjustState.filterIntensity, 0f..1f, {
                                                    if (adjustDragSnap == null) adjustDragSnap = studio.adjustState
                                                    studio.adjustState = studio.adjustState.copy(filterIntensity = it)
                                                }) { adjustDragSnap?.let { studio.push(studio.adjustUndo, studio.adjustRedo, it, PhotoStudioStateHolder.MAX_STATE_HISTORY) }; adjustDragSnap = null }
                                            }

                                            AccordionHeader("Light", if (lightModifiedCount > 0) "$lightModifiedCount set" else null, openAdjustSection == AdjustSection.LIGHT) {
                                                openAdjustSection = if (openAdjustSection == AdjustSection.LIGHT) null else AdjustSection.LIGHT
                                            }
                                            AnimatedVisibility(visible = openAdjustSection == AdjustSection.LIGHT) {
                                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    UndoableSlider("Exposure", studio.adjustState.exposure, -0.5f..0.5f, {
                                                        if (adjustDragSnap == null) adjustDragSnap = studio.adjustState
                                                        studio.adjustState = studio.adjustState.copy(exposure = it)
                                                    }) { adjustDragSnap?.let { studio.push(studio.adjustUndo, studio.adjustRedo, it, PhotoStudioStateHolder.MAX_STATE_HISTORY) }; adjustDragSnap = null }
                                                    UndoableSlider("Brightness", studio.adjustState.brightness, -0.35f..0.35f, {
                                                        if (adjustDragSnap == null) adjustDragSnap = studio.adjustState
                                                        studio.adjustState = studio.adjustState.copy(brightness = it)
                                                    }) { adjustDragSnap?.let { studio.push(studio.adjustUndo, studio.adjustRedo, it, PhotoStudioStateHolder.MAX_STATE_HISTORY) }; adjustDragSnap = null }
                                                    UndoableSlider("Contrast", studio.adjustState.contrast, 0.65f..1.55f, {
                                                        if (adjustDragSnap == null) adjustDragSnap = studio.adjustState
                                                        studio.adjustState = studio.adjustState.copy(contrast = it)
                                                    }) { adjustDragSnap?.let { studio.push(studio.adjustUndo, studio.adjustRedo, it, PhotoStudioStateHolder.MAX_STATE_HISTORY) }; adjustDragSnap = null }
                                                    UndoableSlider("Highlights", studio.adjustState.highlights, -0.8f..0.8f, {
                                                        if (adjustDragSnap == null) adjustDragSnap = studio.adjustState
                                                        studio.adjustState = studio.adjustState.copy(highlights = it)
                                                    }) { adjustDragSnap?.let { studio.push(studio.adjustUndo, studio.adjustRedo, it, PhotoStudioStateHolder.MAX_STATE_HISTORY) }; adjustDragSnap = null }
                                                    UndoableSlider("Shadows", studio.adjustState.shadows, 0f..1f, {
                                                        if (adjustDragSnap == null) adjustDragSnap = studio.adjustState
                                                        studio.adjustState = studio.adjustState.copy(shadows = it)
                                                    }) { adjustDragSnap?.let { studio.push(studio.adjustUndo, studio.adjustRedo, it, PhotoStudioStateHolder.MAX_STATE_HISTORY) }; adjustDragSnap = null }
                                                    UndoableSlider("Midtones", studio.adjustState.midtones, 0.65f..1.45f, {
                                                        if (adjustDragSnap == null) adjustDragSnap = studio.adjustState
                                                        studio.adjustState = studio.adjustState.copy(midtones = it)
                                                    }) { adjustDragSnap?.let { studio.push(studio.adjustUndo, studio.adjustRedo, it, PhotoStudioStateHolder.MAX_STATE_HISTORY) }; adjustDragSnap = null }
                                                }
                                            }

                                            AccordionHeader("Color", if (colorModifiedCount > 0) "$colorModifiedCount set" else null, openAdjustSection == AdjustSection.COLOR) {
                                                openAdjustSection = if (openAdjustSection == AdjustSection.COLOR) null else AdjustSection.COLOR
                                            }
                                            AnimatedVisibility(visible = openAdjustSection == AdjustSection.COLOR) {
                                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    UndoableSlider("Saturation", studio.adjustState.saturation, 0f..1.8f, {
                                                        if (adjustDragSnap == null) adjustDragSnap = studio.adjustState
                                                        studio.adjustState = studio.adjustState.copy(saturation = it)
                                                    }) { adjustDragSnap?.let { studio.push(studio.adjustUndo, studio.adjustRedo, it, PhotoStudioStateHolder.MAX_STATE_HISTORY) }; adjustDragSnap = null }
                                                    UndoableSlider("Vibrance", studio.adjustState.vibrance, -0.6f..1f, {
                                                        if (adjustDragSnap == null) adjustDragSnap = studio.adjustState
                                                        studio.adjustState = studio.adjustState.copy(vibrance = it)
                                                    }) { adjustDragSnap?.let { studio.push(studio.adjustUndo, studio.adjustRedo, it, PhotoStudioStateHolder.MAX_STATE_HISTORY) }; adjustDragSnap = null }
                                                    UndoableSlider("Warmth", studio.adjustState.warmth, -1f..1f, {
                                                        if (adjustDragSnap == null) adjustDragSnap = studio.adjustState
                                                        studio.adjustState = studio.adjustState.copy(warmth = it)
                                                    }) { adjustDragSnap?.let { studio.push(studio.adjustUndo, studio.adjustRedo, it, PhotoStudioStateHolder.MAX_STATE_HISTORY) }; adjustDragSnap = null }
                                                    UndoableSlider("Tint", studio.adjustState.tint, -1f..1f, {
                                                        if (adjustDragSnap == null) adjustDragSnap = studio.adjustState
                                                        studio.adjustState = studio.adjustState.copy(tint = it)
                                                    }) { adjustDragSnap?.let { studio.push(studio.adjustUndo, studio.adjustRedo, it, PhotoStudioStateHolder.MAX_STATE_HISTORY) }; adjustDragSnap = null }
                                                }
                                            }

                                            AccordionHeader("Detail & Finish", if (detailModifiedCount > 0) "$detailModifiedCount set" else null, openAdjustSection == AdjustSection.DETAIL) {
                                                openAdjustSection = if (openAdjustSection == AdjustSection.DETAIL) null else AdjustSection.DETAIL
                                            }
                                            AnimatedVisibility(visible = openAdjustSection == AdjustSection.DETAIL) {
                                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    UndoableSlider("Clarity", studio.adjustState.clarity, 0f..1f, {
                                                        if (adjustDragSnap == null) adjustDragSnap = studio.adjustState
                                                        studio.adjustState = studio.adjustState.copy(clarity = it)
                                                    }) { adjustDragSnap?.let { studio.push(studio.adjustUndo, studio.adjustRedo, it, PhotoStudioStateHolder.MAX_STATE_HISTORY) }; adjustDragSnap = null }
                                                    UndoableSlider("Sharpness", studio.adjustState.sharpness, 0f..1f, {
                                                        if (adjustDragSnap == null) adjustDragSnap = studio.adjustState
                                                        studio.adjustState = studio.adjustState.copy(sharpness = it)
                                                    }) { adjustDragSnap?.let { studio.push(studio.adjustUndo, studio.adjustRedo, it, PhotoStudioStateHolder.MAX_STATE_HISTORY) }; adjustDragSnap = null }
                                                    UndoableSlider("Skin Smooth", studio.adjustState.smooth, 0f..1f, {
                                                        if (adjustDragSnap == null) adjustDragSnap = studio.adjustState
                                                        studio.adjustState = studio.adjustState.copy(smooth = it)
                                                    }) { adjustDragSnap?.let { studio.push(studio.adjustUndo, studio.adjustRedo, it, PhotoStudioStateHolder.MAX_STATE_HISTORY) }; adjustDragSnap = null }
                                                    UndoableSlider("Fade / Matte", studio.adjustState.fade, 0f..0.6f, {
                                                        if (adjustDragSnap == null) adjustDragSnap = studio.adjustState
                                                        studio.adjustState = studio.adjustState.copy(fade = it)
                                                    }) { adjustDragSnap?.let { studio.push(studio.adjustUndo, studio.adjustRedo, it, PhotoStudioStateHolder.MAX_STATE_HISTORY) }; adjustDragSnap = null }
                                                    UndoableSlider("Vignette", studio.adjustState.vignette, 0f..1f, {
                                                        if (adjustDragSnap == null) adjustDragSnap = studio.adjustState
                                                        studio.adjustState = studio.adjustState.copy(vignette = it)
                                                    }) { adjustDragSnap?.let { studio.push(studio.adjustUndo, studio.adjustRedo, it, PhotoStudioStateHolder.MAX_STATE_HISTORY) }; adjustDragSnap = null }
                                                }
                                            }
                                        }

                                        // ── TEXT (Collapsible Strip & Text accordions + 0% Opacity hides strip completely!) ──
                                        EditTool.TEXT -> {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().clickable {
                                                    textTypingActive = false
                                                    studio.push(studio.textUndo, studio.textRedo, studio.textState, PhotoStudioStateHolder.MAX_STATE_HISTORY)
                                                    studio.textState = studio.textState.copy(showLabelStrip = !studio.textState.showLabelStrip)
                                                },
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                            ) {
                                                Text("Name & Date", color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                                Switch(
                                                    checked = studio.textState.showLabelStrip,
                                                    onCheckedChange = {
                                                        textTypingActive = false
                                                        studio.push(studio.textUndo, studio.textRedo, studio.textState, PhotoStudioStateHolder.MAX_STATE_HISTORY)
                                                        studio.textState = studio.textState.copy(showLabelStrip = it)
                                                    },
                                                )
                                            }
                                            if (studio.textState.showLabelStrip) {
                                                OutlinedTextField(
                                                    value = studio.textState.labelName,
                                                    onValueChange = {
                                                        if (!textTypingActive) {
                                                            studio.push(studio.textUndo, studio.textRedo, studio.textState, PhotoStudioStateHolder.MAX_STATE_HISTORY)
                                                            textTypingActive = true
                                                        }
                                                        studio.textState = studio.textState.copy(labelName = it.take(32))
                                                    },
                                                    label = { Text("Name") },
                                                    placeholder = { Text("RAHUL SHARMA") },
                                                    singleLine = true,
                                                    modifier = Modifier.fillMaxWidth(),
                                                )
                                                OutlinedTextField(
                                                    value = studio.textState.labelDate,
                                                    onValueChange = {
                                                        if (!textTypingActive) {
                                                            studio.push(studio.textUndo, studio.textRedo, studio.textState, PhotoStudioStateHolder.MAX_STATE_HISTORY)
                                                            textTypingActive = true
                                                        }
                                                        studio.textState = studio.textState.copy(labelDate = it.take(28))
                                                    },
                                                    label = { Text("DOB / Date") },
                                                    placeholder = { Text("DOB: 12/05/2004") },
                                                    singleLine = true,
                                                    modifier = Modifier.fillMaxWidth(),
                                                )

                                                // Accordion 1: Strip
                                                val stripBadge = if (studio.textState.labelOpacity <= 0.01f) "Hidden" else "${(studio.textState.labelOpacity * 100).roundToInt()}%"
                                                AccordionHeader("Strip", stripBadge, openTextSection == TextSection.STRIP) {
                                                    openTextSection = if (openTextSection == TextSection.STRIP) null else TextSection.STRIP
                                                }
                                                AnimatedVisibility(visible = openTextSection == TextSection.STRIP) {
                                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        SegmentedCapsule(
                                                            items = TextStripMode.entries,
                                                            selected = studio.textState.labelMode,
                                                            labelOf = { it.label },
                                                            onSelect = {
                                                                textTypingActive = false
                                                                studio.push(studio.textUndo, studio.textRedo, studio.textState, PhotoStudioStateHolder.MAX_STATE_HISTORY)
                                                                studio.textState = studio.textState.copy(labelMode = it)
                                                            },
                                                            modifier = Modifier.fillMaxWidth(),
                                                        )
                                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                            TextBgPreset.entries.forEach { bg ->
                                                                ChipPill(bg.label, studio.textState.labelBg == bg, Modifier.weight(1f)) {
                                                                    textTypingActive = false
                                                                    studio.push(studio.textUndo, studio.textRedo, studio.textState, PhotoStudioStateHolder.MAX_STATE_HISTORY)
                                                                    studio.textState = studio.textState.copy(labelBg = bg)
                                                                }
                                                            }
                                                        }
                                                        UndoableSlider(
                                                            label = "Opacity",
                                                            value = studio.textState.labelOpacity,
                                                            range = 0f..1f,
                                                            formatValue = { if (it <= 0.01f) "0% (No strip)" else "${(it * 100).roundToInt()}%" },
                                                            onChange = {
                                                                if (textDragSnap == null) textDragSnap = studio.textState
                                                                studio.textState = studio.textState.copy(labelOpacity = it)
                                                            },
                                                            onFinish = { textDragSnap?.let { studio.push(studio.textUndo, studio.textRedo, it, PhotoStudioStateHolder.MAX_STATE_HISTORY) }; textDragSnap = null },
                                                        )
                                                        UndoableSlider("Strip Height", studio.textState.labelHeightFactor, 0.7f..1.45f, {
                                                            if (textDragSnap == null) textDragSnap = studio.textState
                                                            studio.textState = studio.textState.copy(labelHeightFactor = it)
                                                        }) { textDragSnap?.let { studio.push(studio.textUndo, studio.textRedo, it, PhotoStudioStateHolder.MAX_STATE_HISTORY) }; textDragSnap = null }
                                                        if (studio.textState.labelOpacity > 0.01f) {
                                                            ChipPill("Divider Line", studio.textState.labelDivider, Modifier.fillMaxWidth()) {
                                                                textTypingActive = false
                                                                studio.push(studio.textUndo, studio.textRedo, studio.textState, PhotoStudioStateHolder.MAX_STATE_HISTORY)
                                                                studio.textState = studio.textState.copy(labelDivider = !studio.textState.labelDivider)
                                                            }
                                                        }
                                                    }
                                                }

                                                // Accordion 2: Text Style
                                                val textBadge = "${"%.2f".format(Locale.ROOT, studio.textState.labelTextScale)}×"
                                                AccordionHeader("Text", textBadge, openTextSection == TextSection.STYLE) {
                                                    openTextSection = if (openTextSection == TextSection.STYLE) null else TextSection.STYLE
                                                }
                                                AnimatedVisibility(visible = openTextSection == TextSection.STYLE) {
                                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                            TextColorPreset.entries.forEach { tc ->
                                                                ChipPill(tc.label, studio.textState.labelTextColor == tc, Modifier.weight(1f)) {
                                                                    textTypingActive = false
                                                                    studio.push(studio.textUndo, studio.textRedo, studio.textState, PhotoStudioStateHolder.MAX_STATE_HISTORY)
                                                                    studio.textState = studio.textState.copy(labelTextColor = tc)
                                                                }
                                                            }
                                                        }
                                                        UndoableSlider("Text Size", studio.textState.labelTextScale, 0.60f..1.50f, {
                                                            if (textDragSnap == null) textDragSnap = studio.textState
                                                            studio.textState = studio.textState.copy(labelTextScale = it)
                                                        }) { textDragSnap?.let { studio.push(studio.textUndo, studio.textRedo, it, PhotoStudioStateHolder.MAX_STATE_HISTORY) }; textDragSnap = null }
                                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                            ChipPill("UPPER", studio.textState.labelUppercase, Modifier.weight(1f)) {
                                                                textTypingActive = false
                                                                studio.push(studio.textUndo, studio.textRedo, studio.textState, PhotoStudioStateHolder.MAX_STATE_HISTORY)
                                                                studio.textState = studio.textState.copy(labelUppercase = !studio.textState.labelUppercase)
                                                            }
                                                            ChipPill("Bold", studio.textState.labelBold, Modifier.weight(1f)) {
                                                                textTypingActive = false
                                                                studio.push(studio.textUndo, studio.textRedo, studio.textState, PhotoStudioStateHolder.MAX_STATE_HISTORY)
                                                                studio.textState = studio.textState.copy(labelBold = !studio.textState.labelBold)
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (studio.activeTool == EditTool.CROP) {
                                GlassCard(modifier = Modifier.fillMaxWidth(), onClick = ::launchExternalEditor) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text("Edit in Installed App", color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                            Text("Open in Snapseed, Lightroom, Gallery or other editors", color = p.textMuted, fontSize = 11.sp)
                                        }
                                        Text("Open ›", color = p.accent1, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                }

                // ── STAGE 3: PRINT SHEET ─────────────────────────────────────
                StudioStage.SHEET -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 110.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TextButton(onClick = { studio.stage = StudioStage.EDIT }) {
                                    Text("‹ Edit", color = p.textMuted, fontSize = 13.sp)
                                }
                                Text("Print Sheet", color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                Text("${sheetPlacements.size} / $freeSlotCount", color = p.accent1, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            }
                        }

                        // Interactive Paper Grid
                        item {
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    val sheetAspect = (sheetGrid.paperWidthMm / sheetGrid.paperHeightMm).toFloat()
                                    val placementMap = remember(sheetPlacements) { sheetPlacements.associateBy { it.slot.index } }
                                    val img1 = studio.previewFinalBitmap
                                    val img2 = studio.comboPhotoBitmap

                                    BoxWithConstraints(
                                        modifier = Modifier.fillMaxWidth(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        val maxW = maxWidth - 8.dp
                                        val maxH = 225.dp
                                        val fitW = min(maxW.value, maxH.value * sheetAspect).dp
                                        val fitH = (fitW.value / sheetAspect).dp

                                        Canvas(
                                            modifier = Modifier
                                                .size(fitW, fitH)
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(Color.White)
                                                .pointerInput(sheetGrid, studio.skippedSlots) {
                                                    detectTapGestures { tap ->
                                                        val sx = size.width / sheetGrid.paperWidthMm.toFloat()
                                                        val sy = size.height / sheetGrid.paperHeightMm.toFloat()
                                                        val hit = sheetGrid.slots.firstOrNull { r ->
                                                            val l = (r.x * sx).toFloat()
                                                            val t = (r.y * sy).toFloat()
                                                            val w = (r.width * sx).toFloat()
                                                            val h = (r.height * sy).toFloat()
                                                            tap.x in l..(l + w) && tap.y in t..(t + h)
                                                        }
                                                        if (hit != null) {
                                                            studio.skippedSlots = if (hit.index in studio.skippedSlots) {
                                                                studio.skippedSlots - hit.index
                                                            } else {
                                                                studio.skippedSlots + hit.index
                                                            }
                                                        }
                                                    }
                                                },
                                        ) {
                                            val sx = size.width / sheetGrid.paperWidthMm.toFloat()
                                            val sy = size.height / sheetGrid.paperHeightMm.toFloat()
                                            val dashedEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f)

                                            sheetGrid.slots.forEach { r ->
                                                val left = (r.x * sx).toFloat()
                                                val top = (r.y * sy).toFloat()
                                                val w = (r.width * sx).toFloat()
                                                val h = (r.height * sy).toFloat()
                                                val isSkipped = r.index in studio.skippedSlots
                                                val pl = placementMap[r.index]

                                                if (isSkipped) {
                                                    drawRect(Color(0xFFE4E4E7), Offset(left, top), Size(w, h))
                                                    drawRect(Color(0xFF71717A), Offset(left, top), Size(w, h), style = Stroke(width = 1.4f, pathEffect = dashedEffect))
                                                    drawLine(Color(0xFF52525B), Offset(left + 6f, top + 6f), Offset(left + w - 6f, top + h - 6f), strokeWidth = 2f)
                                                    drawLine(Color(0xFF52525B), Offset(left + w - 6f, top + 6f), Offset(left + 6f, top + h - 6f), strokeWidth = 2f)
                                                } else if (pl != null) {
                                                    val bmp = if (pl.photoIndex == 0) img1 else img2
                                                    drawRect(Color(0xFFE5E7EB), Offset(left, top), Size(w, h))
                                                    if (bmp != null) {
                                                        val targetDstW = if (r.rotated) h else w
                                                        val targetDstH = if (r.rotated) w else h
                                                        val srcAspect = bmp.width.toFloat() / bmp.height.toFloat().coerceAtLeast(1f)
                                                        val dstAspect = targetDstW / targetDstH.coerceAtLeast(1f)
                                                        val srcOff: IntOffset
                                                        val srcSz: IntSize
                                                        if (srcAspect > dstAspect) {
                                                            val cw = (bmp.height * dstAspect).roundToInt().coerceIn(1, bmp.width)
                                                            srcOff = IntOffset(((bmp.width - cw) / 2f).roundToInt(), 0)
                                                            srcSz = IntSize(cw, bmp.height)
                                                        } else {
                                                            val ch = (bmp.width / dstAspect).roundToInt().coerceIn(1, bmp.height)
                                                            srcOff = IntOffset(0, ((bmp.height - ch) / 2f).roundToInt())
                                                            srcSz = IntSize(bmp.width, ch)
                                                        }
                                                        if (r.rotated) {
                                                            rotate(90f, Offset(left + w / 2f, top + h / 2f)) {
                                                                drawImage(
                                                                    image = bmp.asImageBitmap(),
                                                                    srcOffset = srcOff,
                                                                    srcSize = srcSz,
                                                                    dstOffset = IntOffset((left + (w - h) / 2f).roundToInt(), (top + (h - w) / 2f).roundToInt()),
                                                                    dstSize = IntSize(h.roundToInt().coerceAtLeast(1), w.roundToInt().coerceAtLeast(1)),
                                                                )
                                                            }
                                                        } else {
                                                            drawImage(
                                                                image = bmp.asImageBitmap(),
                                                                srcOffset = srcOff,
                                                                srcSize = srcSz,
                                                                dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                                                                dstSize = IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1)),
                                                            )
                                                        }
                                                    }
                                                    studio.borderStyle.colorInt?.let { c ->
                                                        drawRect(Color(c), Offset(left, top), Size(w, h), style = Stroke(width = 2.2f))
                                                    }
                                                    when (studio.cutStyle) {
                                                        CutGuideStyle.OFF -> Unit
                                                        CutGuideStyle.BOX -> drawRect(Color(0xFF52525B), Offset(left, top), Size(w, h), style = Stroke(width = 1.1f))
                                                        CutGuideStyle.DASHED -> drawRect(Color(0xFF52525B), Offset(left, top), Size(w, h), style = Stroke(width = 1.1f, pathEffect = dashedEffect))
                                                        CutGuideStyle.CORNERS -> {
                                                            val mk = (min(w, h) * 0.16f).coerceIn(5f, 12f)
                                                            val col = Color(0xFF18181B)
                                                            drawLine(col, Offset(left, top), Offset(left + mk, top), 1.6f)
                                                            drawLine(col, Offset(left, top), Offset(left, top + mk), 1.6f)
                                                            drawLine(col, Offset(left + w - mk, top), Offset(left + w, top), 1.6f)
                                                            drawLine(col, Offset(left + w, top), Offset(left + w, top + mk), 1.6f)
                                                            drawLine(col, Offset(left, top + h), Offset(left + mk, top + h), 1.6f)
                                                            drawLine(col, Offset(left, top + h - mk), Offset(left, top + h), 1.6f)
                                                            drawLine(col, Offset(left + w - mk, top + h), Offset(left + w, top + h), 1.6f)
                                                            drawLine(col, Offset(left + w, top + h - mk), Offset(left + w, top + h), 1.6f)
                                                        }
                                                    }
                                                } else {
                                                    drawRect(Color(0xFFF4F4F5), Offset(left, top), Size(w, h))
                                                    drawRect(Color(0xFFA1A1AA), Offset(left, top), Size(w, h), style = Stroke(width = 1.1f, pathEffect = dashedEffect))
                                                }
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = if (studio.skippedSlots.isNotEmpty()) "${studio.skippedSlots.size} skipped • tap to restore" else "Tap any slot to skip used paper",
                                            color = p.textMuted,
                                            fontSize = 11.sp,
                                        )
                                        if (studio.skippedSlots.isNotEmpty()) {
                                            TextButton(
                                                onClick = { studio.skippedSlots = emptySet() },
                                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                            ) {
                                                Text("Clear skipped", color = p.accent1, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Paper (Single Portrait | Landscape Capsule!) / Size / Combo
                        item {
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text("Paper", color = p.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                        SegmentedCapsule(
                                            items = PaperOrientation.entries,
                                            selected = studio.orientation,
                                            labelOf = { it.label },
                                            onSelect = {
                                                studio.orientation = it
                                                onSheetPrefsChanged()
                                            },
                                            modifier = Modifier.width(168.dp),
                                        )
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        PaperPreset.entries.forEach { preset ->
                                            ChipPill(preset.label, preset == studio.paper, Modifier.weight(1f)) {
                                                studio.paper = preset
                                                onSheetPrefsChanged()
                                            }
                                        }
                                    }

                                    Text("Photo Size", color = p.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                    Row(
                                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        PhotoSizePreset.entries.forEach { preset ->
                                            ChipPill(preset.label, preset == studio.sizePreset) {
                                                studio.sizePreset = preset
                                                if (preset == PhotoSizePreset.POSTCARD) studio.copies1 = 2
                                                onSheetPrefsChanged()
                                            }
                                        }
                                    }

                                    if (studio.sizePreset == PhotoSizePreset.CUSTOM) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            OutlinedTextField(
                                                value = studio.customW,
                                                onValueChange = {
                                                    studio.customW = it.filter(Char::isDigit).take(3)
                                                    onSheetPrefsChanged()
                                                },
                                                label = { Text("Width (mm)") },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                modifier = Modifier.weight(1f),
                                            )
                                            OutlinedTextField(
                                                value = studio.customH,
                                                onValueChange = {
                                                    studio.customH = it.filter(Char::isDigit).take(3)
                                                    onSheetPrefsChanged()
                                                },
                                                label = { Text("Height (mm)") },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text("Photos & Copies", color = p.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                        ChipPill(if (studio.comboPhotoBitmap != null) "Remove 2nd" else "+ Add Photo", false) {
                                            if (studio.comboPhotoBitmap != null) studio.comboPhotoBitmap = null
                                            else comboPickerLauncher.launch(arrayOf("image/*"))
                                        }
                                    }

                                    ComboPhotoRow(
                                        bitmap = studio.previewFinalBitmap,
                                        label = "Photo 1",
                                        count = effectiveCopies1,
                                        showMax = studio.comboPhotoBitmap == null,
                                        isMax = effectiveCopies1 == freeSlotCount && freeSlotCount > 0,
                                        onDec = { studio.copies1 = (effectiveCopies1 - 1).coerceAtLeast(1) },
                                        onInc = {
                                            val maxFor1 = (freeSlotCount - (if (studio.comboPhotoBitmap != null) effectiveCopies2 else 0)).coerceAtLeast(1)
                                            studio.copies1 = (effectiveCopies1 + 1).coerceAtMost(maxFor1)
                                        },
                                        onMax = { studio.copies1 = freeSlotCount.coerceAtLeast(1) },
                                    )

                                    studio.comboPhotoBitmap?.let { secondBmp ->
                                        ComboPhotoRow(
                                            bitmap = secondBmp,
                                            label = "Photo 2",
                                            count = effectiveCopies2,
                                            showMax = false,
                                            isMax = false,
                                            onDec = { studio.copies2 = (effectiveCopies2 - 1).coerceAtLeast(0) },
                                            onInc = {
                                                val maxFor2 = (freeSlotCount - effectiveCopies1).coerceAtLeast(0)
                                                studio.copies2 = (effectiveCopies2 + 1).coerceAtMost(maxFor2)
                                            },
                                            onMax = {},
                                        )
                                    }
                                }
                            }
                        }

                        // Collapsible Layout Options with nested Spacing & Guides sub-accordions + full mm sliders!
                        item {
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Column {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { studio.moreOptionsOpen = !studio.moreOptionsOpen }
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text("Layout Options", color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                        Text(
                                            "Gap ${studio.gapMm.toInt()} • Margin ${studio.marginMm.toInt()} • ${studio.cutStyle.label} ${if (studio.moreOptionsOpen) "▴" else "▾"}",
                                            color = p.textMuted,
                                            fontSize = 11.sp,
                                        )
                                    }
                                    AnimatedVisibility(visible = studio.moreOptionsOpen) {
                                        Column(
                                            modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            AccordionHeader(
                                                title = "Spacing",
                                                badge = "${studio.gapMm.toInt()} / ${studio.marginMm.toInt()} mm",
                                                expanded = openLayoutSection == SheetLayoutSection.SPACING,
                                            ) {
                                                openLayoutSection = if (openLayoutSection == SheetLayoutSection.SPACING) null else SheetLayoutSection.SPACING
                                            }
                                            AnimatedVisibility(visible = openLayoutSection == SheetLayoutSection.SPACING) {
                                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    Column {
                                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                            Text("Photo Gap (between photos)", color = p.textMuted, fontSize = 11.sp)
                                                            Text("${studio.gapMm.toInt()} mm", color = p.textPrimary, fontSize = 11.sp)
                                                        }
                                                        Slider(
                                                            value = studio.gapMm.toFloat(),
                                                            onValueChange = { studio.gapMm = it.roundToInt().toDouble() },
                                                            onValueChangeFinished = onSheetPrefsChanged,
                                                            valueRange = 0f..10f,
                                                            steps = 9,
                                                            colors = SliderDefaults.colors(thumbColor = p.accent1, activeTrackColor = p.accent1),
                                                        )
                                                    }
                                                    Column {
                                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                            Text("Edge Margin (paper border)", color = p.textMuted, fontSize = 11.sp)
                                                            Text("${studio.marginMm.toInt()} mm", color = p.textPrimary, fontSize = 11.sp)
                                                        }
                                                        Slider(
                                                            value = studio.marginMm.toFloat(),
                                                            onValueChange = { studio.marginMm = it.roundToInt().toDouble() },
                                                            onValueChangeFinished = onSheetPrefsChanged,
                                                            valueRange = 0f..15f,
                                                            steps = 14,
                                                            colors = SliderDefaults.colors(thumbColor = p.accent1, activeTrackColor = p.accent1),
                                                        )
                                                    }
                                                }
                                            }

                                            AccordionHeader(
                                                title = "Guides & Border",
                                                badge = studio.cutStyle.label,
                                                expanded = openLayoutSection == SheetLayoutSection.GUIDES,
                                            ) {
                                                openLayoutSection = if (openLayoutSection == SheetLayoutSection.GUIDES) null else SheetLayoutSection.GUIDES
                                            }
                                            AnimatedVisibility(visible = openLayoutSection == SheetLayoutSection.GUIDES) {
                                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Text("Cut Guides", color = p.textMuted, fontSize = 11.sp)
                                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                        CutGuideStyle.entries.forEach { st ->
                                                            ChipPill(st.label, studio.cutStyle == st, Modifier.weight(1f)) {
                                                                studio.cutStyle = st
                                                                onSheetPrefsChanged()
                                                            }
                                                        }
                                                    }
                                                    Text("Photo Border", color = p.textMuted, fontSize = 11.sp)
                                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        PhotoBorderStyle.entries.forEach { bd ->
                                                            ChipPill(bd.label, studio.borderStyle == bd, Modifier.weight(1f)) {
                                                                studio.borderStyle = bd
                                                                onSheetPrefsChanged()
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Save | Print
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(
                                    onClick = { showSavePopup = true },
                                    enabled = !isExporting && sheetPlacements.isNotEmpty(),
                                    modifier = Modifier.weight(1f).height(50.dp),
                                    shape = RoundedCornerShape(16.dp),
                                ) {
                                    Text("Save", color = p.textPrimary, fontWeight = FontWeight.SemiBold)
                                }
                                Button(
                                    onClick = { exportSheetFile(SheetExportFormat.PDF, thenPrint = true) },
                                    enabled = !isExporting && sheetPlacements.isNotEmpty(),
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
                }
            }
        }

        // Transient floating toast pill
        AnimatedVisibility(
            visible = statusMessage != null || errorMessage != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 48.dp, start = 20.dp, end = 20.dp),
        ) {
            val isErr = errorMessage != null
            val msg = errorMessage ?: statusMessage.orEmpty()
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color(0xE618181B))
                    .border(1.dp, if (isErr) p.error.copy(alpha = 0.6f) else p.success.copy(alpha = 0.55f), CircleShape)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(msg, color = if (isErr) p.error else p.success, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
        }
    }

    // Full-screen pinch-zoom viewer (no Zoom slider!)
    if (showFullscreen && activePreviewBitmap != null) {
        FullscreenPhotoDialog(
            activeTool = studio.activeTool,
            bitmap = activePreviewBitmap,
            beforeAdjustBitmap = studio.bgBitmap,
            bgPreset = studio.bgPreset,
            maskBitmap = studio.maskBitmap,
            bgBrushMode = studio.bgBrushMode,
            brushRadius = studio.brushRadius,
            undoEnabled = studio.bgUndo.isNotEmpty(),
            redoEnabled = studio.bgRedo.isNotEmpty(),
            onBrushModeChange = { studio.bgBrushMode = it },
            onBrushRadiusChange = { studio.brushRadius = it },
            onStrokeStart = {
                studio.maskBitmap?.let {
                    studio.push(studio.bgUndo, studio.bgRedo, BgSnapshot(studio.bgPreset, it), PhotoStudioStateHolder.MAX_BITMAP_HISTORY)
                }
            },
            onPaint = { nx, ny ->
                studio.maskBitmap?.let { m ->
                    studio.maskBitmap = PhotoProcessor.paintMaskCircle(
                        m, nx, ny, studio.brushRadius, studio.bgBrushMode == BgBrushMode.RESTORE,
                    )
                }
            },
            onUndo = { if (studio.activeTool == EditTool.BG) doUndo() },
            onRedo = { if (studio.activeTool == EditTool.BG) doRedo() },
            onResetMask = {
                studio.push(studio.bgUndo, studio.bgRedo, BgSnapshot(studio.bgPreset, studio.maskBitmap), PhotoStudioStateHolder.MAX_BITMAP_HISTORY)
                studio.maskBitmap = studio.autoMaskBitmap
                studio.bgBrushMode = BgBrushMode.VIEW
            },
            onDismiss = { showFullscreen = false },
        )
    }

    // Save / Share Popup (saves publicly to Pictures/PrintBook or Documents/PrintBook!)
    if (showSavePopup) {
        Dialog(onDismissRequest = { showSavePopup = false }) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .background(p.surfaceElevated.copy(alpha = 0.96f))
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Save Sheet As", color = p.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        TextButton(onClick = { showSavePopup = false }, contentPadding = PaddingValues(0.dp)) {
                            Text("✕", color = p.textMuted, fontSize = 15.sp)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Print Quality", color = p.textMuted, fontSize = 12.sp)
                        SegmentedCapsule(
                            items = listOf(300, 600),
                            selected = studio.exportDpi,
                            labelOf = { "$it DPI" },
                            onSelect = {
                                studio.exportDpi = it
                                onSheetPrefsChanged()
                            },
                            modifier = Modifier.width(156.dp),
                        )
                    }

                    SheetExportFormat.entries.forEach { fmt ->
                        val folderHint = if (fmt == SheetExportFormat.PDF) "Documents/PrintBook" else "Pictures/PrintBook"
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { exportSheetFile(fmt, thenPrint = false, thenShare = false) }
                                    .padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(fmt.title, color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    Text("${fmt.subtitle} • $folderHint", color = p.textMuted, fontSize = 10.sp)
                                }
                                TextButton(onClick = { exportSheetFile(fmt, thenPrint = false, thenShare = true) }) {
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
private fun <T> SegmentedCapsule(
    items: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalPrintBookPalette.current
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(p.surfaceElevated.copy(alpha = 0.72f))
            .border(1.dp, p.glassBorder, CircleShape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items.forEach { item ->
            val isSel = item == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(if (isSel) p.accent1.copy(alpha = 0.22f) else Color.Transparent)
                    .border(
                        width = if (isSel) 1.dp else 0.dp,
                        color = if (isSel) p.accent1.copy(alpha = 0.78f) else Color.Transparent,
                        shape = CircleShape,
                    )
                    .clickable { onSelect(item) }
                    .padding(vertical = 6.dp, horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = labelOf(item),
                    color = if (isSel) p.textPrimary else p.textMuted,
                    fontSize = 11.sp,
                    fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun AccordionHeader(
    title: String,
    badge: String?,
    expanded: Boolean,
    onClick: () -> Unit,
) {
    val p = LocalPrintBookPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (expanded) p.accent1.copy(alpha = 0.14f) else p.surfaceElevated.copy(alpha = 0.45f))
            .border(1.dp, if (expanded) p.accent1.copy(alpha = 0.45f) else p.glassBorder, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Text(
            text = if (badge != null) "$badge ${if (expanded) "▴" else "▾"}" else if (expanded) "▴" else "▾",
            color = if (badge != null) p.accent1 else p.textMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun FullscreenPhotoDialog(
    activeTool: EditTool,
    bitmap: Bitmap,
    beforeAdjustBitmap: Bitmap?,
    bgPreset: PhotoBgPreset,
    maskBitmap: Bitmap?,
    bgBrushMode: BgBrushMode,
    brushRadius: Float,
    undoEnabled: Boolean,
    redoEnabled: Boolean,
    onBrushModeChange: (BgBrushMode) -> Unit,
    onBrushRadiusChange: (Float) -> Unit,
    onStrokeStart: () -> Unit,
    onPaint: (Float, Float) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onResetMask: () -> Unit,
    onDismiss: () -> Unit,
) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var showFsRing by remember { mutableStateOf(false) }
    val compareInteraction = remember { MutableInteractionSource() }
    val comparing by compareInteraction.collectIsPressedAsState()

    val isBgEditable = activeTool == EditTool.BG && bgPreset != PhotoBgPreset.ORIGINAL && maskBitmap != null
    val shownBitmap = if (activeTool == EditTool.ADJUST && comparing && beforeAdjustBitmap != null) beforeAdjustBitmap else bitmap

    val latestZoom by rememberUpdatedState(zoom)
    val latestPan by rememberUpdatedState(pan)
    val latestBrushMode by rememberUpdatedState(bgBrushMode)
    val latestIsBgEditable by rememberUpdatedState(isBgEditable)
    val latestOnStrokeStart by rememberUpdatedState(onStrokeStart)
    val latestOnPaint by rememberUpdatedState(onPaint)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(modifier = Modifier.fillMaxSize().background(Color(0xFF050506))) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0E0E11))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss) {
                    Text("← Back", color = Color(0xFFE4E4E7), fontSize = 13.sp)
                }
                if (zoom > 1.05f) {
                    TextButton(onClick = { zoom = 1f; pan = Offset.Zero }) {
                        Text("Reset (${"%.1f".format(Locale.ROOT, zoom)}×)", color = Color(0xFFA1A1AA), fontSize = 12.sp)
                    }
                } else {
                    Spacer(Modifier.width(48.dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (isBgEditable) {
                        TextButton(onClick = onUndo, enabled = undoEnabled, contentPadding = PaddingValues(horizontal = 8.dp)) {
                            Text("↶", color = if (undoEnabled) Color.White else Color(0xFF52525B), fontSize = 18.sp)
                        }
                        TextButton(onClick = onRedo, enabled = redoEnabled, contentPadding = PaddingValues(horizontal = 8.dp)) {
                            Text("↷", color = if (redoEnabled) Color.White else Color(0xFF52525B), fontSize = 18.sp)
                        }
                    }
                    Button(
                        onClick = onDismiss,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF4F4F5)),
                    ) {
                        Text("Done", color = Color(0xFF09090B), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            BoxWithConstraints(
                modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds(),
                contentAlignment = Alignment.Center,
            ) {
                val aspect = (shownBitmap.width.toFloat() / shownBitmap.height.toFloat().coerceAtLeast(1f)).coerceAtLeast(0.1f)
                val maxW = maxWidth
                val maxH = maxHeight
                val boxW = if (maxW.value / maxH.value.coerceAtLeast(1f) > aspect) (maxH.value * aspect).dp else maxW
                val boxH = (boxW.value / aspect).dp

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val firstDown = awaitFirstDown(requireUnconsumed = false)
                                var startedStroke = false
                                var activeSinglePointerId = firstDown.id
                                do {
                                    val event = awaitPointerEvent()
                                    val pressed = event.changes.filter { it.pressed }
                                    if (pressed.size >= 2) {
                                        val zChange = event.calculateZoom()
                                        val pChange = event.calculatePan()
                                        val newZ = (latestZoom * zChange).coerceIn(1f, 5f)
                                        zoom = newZ
                                        pan = if (newZ <= 1.01f) Offset.Zero else latestPan + pChange
                                        event.changes.forEach { it.consume() }
                                    } else if (pressed.size == 1) {
                                        val c = pressed.first()
                                        if (latestIsBgEditable && latestBrushMode != BgBrushMode.VIEW) {
                                            val bw = boxW.toPx().coerceAtLeast(1f)
                                            val bh = boxH.toPx().coerceAtLeast(1f)
                                            val cx = size.width / 2f
                                            val cy = size.height / 2f
                                            val localX = (c.position.x - cx - latestPan.x) / latestZoom + bw / 2f
                                            val localY = (c.position.y - cy - latestPan.y) / latestZoom + bh / 2f
                                            if (localX in 0f..bw && localY in 0f..bh) {
                                                if (!startedStroke || c.id != activeSinglePointerId) {
                                                    startedStroke = true
                                                    activeSinglePointerId = c.id
                                                    latestOnStrokeStart()
                                                }
                                                latestOnPaint(localX / bw, localY / bh)
                                            }
                                            c.consume()
                                        } else if (latestZoom > 1.01f) {
                                            pan = latestPan + event.calculatePan()
                                            c.consume()
                                        }
                                    }
                                } while (event.changes.any { it.pressed })
                            }
                        }
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (latestZoom > 1.1f) { zoom = 1f; pan = Offset.Zero } else { zoom = 2.5f }
                                },
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        bitmap = remember(shownBitmap) { shownBitmap.asImageBitmap() },
                        contentDescription = "Full screen photo",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(boxW, boxH)
                            .graphicsLayer {
                                scaleX = zoom
                                scaleY = zoom
                                translationX = pan.x
                                translationY = pan.y
                            },
                    )
                    if (isBgEditable && bgBrushMode != BgBrushMode.VIEW && showFsRing) {
                        Canvas(Modifier.size(boxW, boxH)) {
                            val r = (brushRadius * max(size.width, size.height) * zoom).coerceAtLeast(8f)
                            drawCircle(Color.White.copy(alpha = 0.85f), radius = r, center = center, style = Stroke(width = 2.5f))
                            drawCircle(Color.Black.copy(alpha = 0.45f), radius = r + 1.5f, center = center, style = Stroke(width = 1.5f))
                        }
                    }
                    if (activeTool == EditTool.ADJUST && comparing) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 12.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.72f))
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                        ) {
                            Text("Before Adjust", color = Color.White, fontSize = 12.sp)
                        }
                    }
                }
            }

            if (isBgEditable || (activeTool == EditTool.ADJUST && beforeAdjustBitmap != null)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF0E0E11))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (isBgEditable) {
                        SegmentedCapsule(
                            items = BgBrushMode.entries,
                            selected = bgBrushMode,
                            labelOf = { if (it == BgBrushMode.VIEW) "View / Pan" else it.label },
                            onSelect = onBrushModeChange,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (bgBrushMode != BgBrushMode.VIEW) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text("Brush", color = Color(0xFFA1A1AA), fontSize = 12.sp)
                                Slider(
                                    value = brushRadius,
                                    onValueChange = { showFsRing = true; onBrushRadiusChange(it) },
                                    onValueChangeFinished = { showFsRing = false },
                                    valueRange = 0.015f..0.16f,
                                    modifier = Modifier.weight(1f),
                                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color(0xFFE4E4E7)),
                                )
                                ChipPill("Auto", false) { onResetMask() }
                            }
                        }
                    } else if (activeTool == EditTool.ADJUST && beforeAdjustBitmap != null) {
                        Button(
                            onClick = {},
                            interactionSource = compareInteraction,
                            modifier = Modifier.fillMaxWidth(),
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = if (comparing) Color(0xFFF4F4F5) else Color(0xFF27272A)),
                        ) {
                            Text(
                                "Hold to Compare Before / After",
                                color = if (comparing) Color(0xFF09090B) else Color(0xFFF4F4F5),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ComboPhotoRow(
    bitmap: Bitmap?,
    label: String,
    count: Int,
    showMax: Boolean,
    isMax: Boolean,
    onDec: () -> Unit,
    onInc: () -> Unit,
    onMax: () -> Unit,
) {
    val p = LocalPrintBookPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(p.surfaceElevated.copy(alpha = 0.45f))
            .border(1.dp, p.glassBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .size(30.dp, 36.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.White)
                    .border(1.dp, p.glassBorder, RoundedCornerShape(4.dp)),
                contentAlignment = Alignment.Center,
            ) {
                bitmap?.let {
                    Image(
                        bitmap = remember(it) { it.asImageBitmap() },
                        contentDescription = label,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Text(label, color = p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ChipPill("−", false, onClick = onDec)
            Text(count.toString(), color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(22.dp), textAlign = TextAlign.Center)
            ChipPill("+", false, onClick = onInc)
            if (showMax) {
                ChipPill("Max", isMax, onClick = onMax)
            }
        }
    }
}

@Composable
private fun ChipPill(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val p = LocalPrintBookPalette.current
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(if (selected) p.accent1.copy(alpha = 0.22f) else p.surfaceElevated.copy(alpha = 0.65f))
            .border(1.dp, if (selected) p.accent1 else p.glassBorder, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (selected) p.textPrimary else p.textMuted,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

@Composable
private fun UndoableSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    formatValue: (Float) -> String = { "%.2f".format(Locale.ROOT, it) },
    onFinish: () -> Unit,
) {
    val p = LocalPrintBookPalette.current
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = p.textMuted, fontSize = 11.sp)
            Text(formatValue(value), color = p.textPrimary, fontSize = 11.sp)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            onValueChangeFinished = onFinish,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = p.accent1, activeTrackColor = p.accent1),
        )
    }
}
