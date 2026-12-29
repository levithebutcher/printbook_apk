package io.github.levithebutcher.printbook.ui

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import io.github.levithebutcher.printbook.photo.AdjustState
import io.github.levithebutcher.printbook.photo.CropAspectPreset
import io.github.levithebutcher.printbook.photo.CutGuideStyle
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
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private enum class StudioStage { PICK, EDIT, SHEET }
private enum class EditTool(val label: String) { CROP("Crop"), BG("BG"), ADJUST("Adjust"), TEXT("Text") }
private enum class BgBrushMode(val label: String) { VIEW("View"), RESTORE("Restore"), ERASE("Erase") }

private data class BgSnapshot(val preset: PhotoBgPreset, val mask: Bitmap?)

private const val MAX_HISTORY = 20

/**
 * Offline Person Photo & Print Sheet Studio (Photo tab — Phase 2 Option 1):
 * - Clean 4 tabs (`Crop | BG | Adjust | Text`) with zero bracketed engine names
 * - Clean sticky preview (tap photo -> Full-Screen Zoom viewer on ALL 4 tabs; BG supports zoomed Restore/Erase)
 * - Strict forward pipeline: Source -> Crop (uCrop) -> BG (U2NetP ONNX on cropped photo) -> Adjust -> Text -> Sheet
 * - Independent per-tab Undo / Redo / Reset stacks
 * - Expanded offline Adjust (11 filters × intensity + 15 controls + Auto Enhance)
 * - Continuous Text Size slider in Text tab
 * - Upgraded Print Sheet: Orientation, tap-to-skip used slots, combo 2-photo print, Layout Options, Save popup (PDF/JPG/PNG)
 */
@Composable
fun PrintBookPhotoStudioTab(
    onPdfSaved: (File, String) -> Unit,
    onPrintPdf: (File, String) -> Unit,
) {
    val p = LocalPrintBookPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var stage by remember { mutableStateOf(StudioStage.PICK) }
    var activeTool by remember { mutableStateOf(EditTool.CROP) }
    var showFullscreen by remember { mutableStateOf(false) }

    // ── Strict Forward Pipeline Bitmaps ──────────────────────────────────────
    var sourceBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var croppedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var autoMaskBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var maskBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var bgBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var previewAdjustedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var previewFinalBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var comboPhotoBitmap by remember { mutableStateOf<Bitmap?>(null) }

    // ── Per-Tab States & Independent Undo / Redo Stacks ──────────────────────
    var cropAspect by remember { mutableStateOf(CropAspectPreset.FREE) }
    val cropUndo = remember { mutableStateListOf<Bitmap>() }
    val cropRedo = remember { mutableStateListOf<Bitmap>() }

    var bgPreset by remember { mutableStateOf(PhotoBgPreset.ORIGINAL) }
    var bgBrushMode by remember { mutableStateOf(BgBrushMode.VIEW) }
    var brushRadius by remember { mutableFloatStateOf(0.055f) }
    val bgUndo = remember { mutableStateListOf<BgSnapshot>() }
    val bgRedo = remember { mutableStateListOf<BgSnapshot>() }

    var adjustState by remember { mutableStateOf(AdjustState()) }
    var adjustDragSnap by remember { mutableStateOf<AdjustState?>(null) }
    val adjustUndo = remember { mutableStateListOf<AdjustState>() }
    val adjustRedo = remember { mutableStateListOf<AdjustState>() }

    var textState by remember { mutableStateOf(TextState()) }
    var textDragSnap by remember { mutableStateOf<TextState?>(null) }
    val textUndo = remember { mutableStateListOf<TextState>() }
    val textRedo = remember { mutableStateListOf<TextState>() }

    // ── Activity / UI State ──────────────────────────────────────────────────
    var isSegmenting by remember { mutableStateOf(false) }
    var isStraightening by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }
    var showSavePopup by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var pendingCameraPath by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingExternalPath by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingCropOutPath by rememberSaveable { mutableStateOf<String?>(null) }

    // ── Sheet Settings ───────────────────────────────────────────────────────
    var paper by remember { mutableStateOf(PaperPreset.PHOTO_4X6) }
    var orientation by remember { mutableStateOf(PaperOrientation.PORTRAIT) }
    var sizePreset by remember { mutableStateOf(PhotoSizePreset.PASSPORT_IN_EU) }
    var customW by remember { mutableStateOf("35") }
    var customH by remember { mutableStateOf("45") }
    var copies1 by remember { mutableIntStateOf(6) }
    var copies2 by remember { mutableIntStateOf(2) }
    var gapMm by remember { mutableDoubleStateOf(2.0) }
    var marginMm by remember { mutableDoubleStateOf(3.0) }
    var cutStyle by remember { mutableStateOf(CutGuideStyle.BOX) }
    var borderStyle by remember { mutableStateOf(PhotoBorderStyle.NONE) }
    var moreOptionsOpen by remember { mutableStateOf(false) }
    var exportDpi by remember { mutableIntStateOf(300) }
    var skippedSlots by remember { mutableStateOf<Set<Int>>(emptySet()) }

    val targetWmm = if (sizePreset == PhotoSizePreset.CUSTOM) customW.toDoubleOrNull()?.coerceIn(10.0, 210.0) ?: 35.0 else sizePreset.widthMm
    val targetHmm = if (sizePreset == PhotoSizePreset.CUSTOM) customH.toDoubleOrNull()?.coerceIn(10.0, 297.0) ?: 45.0 else sizePreset.heightMm

    val sheetGrid = remember(paper, orientation, targetWmm, targetHmm, gapMm, marginMm) {
        PhotoSheetLayout.computeGrid(paper, orientation, targetWmm, targetHmm, gapMm = gapMm, marginMm = marginMm)
    }

    LaunchedEffect(sheetGrid.maxPerSheet) {
        skippedSlots = skippedSlots.filter { it < sheetGrid.maxPerSheet }.toSet()
    }

    val freeSlotCount = (sheetGrid.maxPerSheet - skippedSlots.size).coerceAtLeast(0)
    val effectiveCopies1 = copies1.coerceIn(if (freeSlotCount > 0) 1 else 0, freeSlotCount)
    val effectiveCopies2 = if (comboPhotoBitmap != null) {
        copies2.coerceIn(0, (freeSlotCount - effectiveCopies1).coerceAtLeast(0))
    } else {
        0
    }
    val sheetPlacements = remember(sheetGrid, skippedSlots, effectiveCopies1, effectiveCopies2) {
        PhotoSheetLayout.assignSlots(sheetGrid, skippedSlots, effectiveCopies1, effectiveCopies2)
    }

    // ── Helper: History Push / Undo / Redo / Reset (Strictly Per Tab!) ───────
    fun <T> pushHistory(undo: MutableList<T>, redo: MutableList<T>, snap: T) {
        undo.add(snap)
        if (undo.size > MAX_HISTORY) undo.removeAt(0)
        redo.clear()
    }

    fun applyNewCroppedBitmap(next: Bitmap, pushCurrent: Boolean = true, preserveMask: Boolean = false) {
        if (pushCurrent) {
            croppedBitmap?.let { pushHistory(cropUndo, cropRedo, it) }
        }
        croppedBitmap = next
        if (!preserveMask) {
            autoMaskBitmap = null
            maskBitmap = null
        }
    }

    fun refreshMaskIfNeeded(bmp: Bitmap, keepPreset: PhotoBgPreset) {
        if (keepPreset == PhotoBgPreset.ORIGINAL) return
        if (isSegmenting) return
        isSegmenting = true
        errorMessage = null
        scope.launch {
            runCatching { PhotoProcessor.buildForegroundMask(context, bmp) }
                .onSuccess { m ->
                    autoMaskBitmap = m
                    maskBitmap = m
                }
                .onFailure {
                    errorMessage = "Background cutout failed on this photo."
                }
            isSegmenting = false
        }
    }

    // Stage 2: BG output strictly consumes croppedBitmap (NEVER sourceBitmap!)
    LaunchedEffect(croppedBitmap, maskBitmap, bgPreset) {
        val c = croppedBitmap ?: run {
            bgBitmap = null
            return@LaunchedEffect
        }
        if (bgPreset != PhotoBgPreset.ORIGINAL && maskBitmap == null && !isSegmenting) {
            bgBitmap = c
            refreshMaskIfNeeded(c, bgPreset)
            return@LaunchedEffect
        }
        bgBitmap = withContext(Dispatchers.Default) {
            PhotoProcessor.compositeBackground(c, maskBitmap, bgPreset)
        }
    }

    // Stage 3: Adjust output strictly consumes bgBitmap
    LaunchedEffect(bgBitmap, adjustState) {
        val b = bgBitmap ?: run {
            previewAdjustedBitmap = null
            return@LaunchedEffect
        }
        if (adjustState.sharpness > 0.02f || adjustState.smooth > 0.02f) delay(35L)
        val rendered = withContext(Dispatchers.Default) {
            PhotoProcessor.applyAdjust(b, adjustState, maxPreviewSide = 680)
        }
        previewAdjustedBitmap = rendered
    }

    // Stage 4: Text output strictly consumes previewAdjustedBitmap
    LaunchedEffect(previewAdjustedBitmap, textState) {
        val a = previewAdjustedBitmap ?: run {
            previewFinalBitmap = null
            return@LaunchedEffect
        }
        previewFinalBitmap = withContext(Dispatchers.Default) {
            PhotoProcessor.applyTextOverlay(a, textState)
        }
    }

    fun loadUriAsNewSource(uri: Uri) {
        errorMessage = null
        statusMessage = null
        scope.launch {
            runCatching { PhotoProcessor.decodeUpright(context, uri, maxDimension = 1800) }
                .onSuccess { bmp ->
                    sourceBitmap = bmp
                    croppedBitmap = bmp
                    autoMaskBitmap = null
                    maskBitmap = null
                    bgBitmap = bmp
                    cropUndo.clear(); cropRedo.clear()
                    bgUndo.clear(); bgRedo.clear()
                    adjustUndo.clear(); adjustRedo.clear()
                    textUndo.clear(); textRedo.clear()
                    cropAspect = CropAspectPreset.FREE
                    bgPreset = PhotoBgPreset.ORIGINAL
                    bgBrushMode = BgBrushMode.VIEW
                    adjustState = AdjustState()
                    textState = TextState()
                    activeTool = EditTool.CROP
                    stage = StudioStage.EDIT
                }
                .onFailure {
                    errorMessage = "Could not load photo. Try another image."
                }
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
                        comboPhotoBitmap = bmp
                        val half = max(1, freeSlotCount / 2)
                        copies1 = copies1.coerceAtMost(half)
                        copies2 = (freeSlotCount - copies1).coerceAtLeast(1)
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
            val resultUri = result.data?.let(UCrop::getOutput)
                ?: outPath?.let { Uri.fromFile(File(it)) }
            if (resultUri != null) {
                scope.launch {
                    runCatching { PhotoProcessor.decodeUpright(context, resultUri, maxDimension = 1800) }
                        .onSuccess { bmp ->
                            applyNewCroppedBitmap(bmp, pushCurrent = true, preserveMask = false)
                            statusMessage = null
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

    fun launchCropper() {
        val src = croppedBitmap ?: sourceBitmap ?: return
        errorMessage = null
        statusMessage = null
        scope.launch {
            runCatching {
                val dir = File(context.cacheDir, "crop_cache").apply { mkdirs() }
                val inFile = File(dir, "in_${System.currentTimeMillis()}.jpg")
                val outFile = File(dir, "out_${System.currentTimeMillis()}.jpg")
                withContext(Dispatchers.IO) { PhotoProcessor.writeBitmapTempFile(src, inFile, quality = 98) }
                pendingCropOutPath = outFile.absolutePath

                val options = UCrop.Options().apply {
                    setToolbarTitle("Crop")
                    setToolbarColor(0xFF0E0E11.toInt())
                    setToolbarWidgetColor(0xFFFAFAFA.toInt())
                    setActiveControlsWidgetColor(0xFFE4E4E7.toInt())
                    setRootViewBackgroundColor(0xFF050506.toInt())
                    setFreeStyleCropEnabled(cropAspect == CropAspectPreset.FREE)
                    setShowCropGrid(true)
                    setAllowedGestures(UCropActivity.SCALE, UCropActivity.ROTATE, UCropActivity.ALL)
                    setCompressionQuality(96)
                }
                val builder = UCrop.of(Uri.fromFile(inFile), Uri.fromFile(outFile)).withOptions(options)
                val ratio = cropAspect.ratio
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
        val src = croppedBitmap ?: sourceBitmap ?: return
        errorMessage = null
        statusMessage = null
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
        pushHistory(bgUndo, bgRedo, BgSnapshot(bgPreset, maskBitmap))
        bgPreset = preset
        if (preset == PhotoBgPreset.ORIGINAL) {
            bgBrushMode = BgBrushMode.VIEW
        } else if (maskBitmap == null) {
            croppedBitmap?.let { refreshMaskIfNeeded(it, preset) }
        }
    }

    fun paintMaskAt(normX: Float, normY: Float, pushUndoFirst: Boolean) {
        val m = maskBitmap ?: return
        if (pushUndoFirst) pushHistory(bgUndo, bgRedo, BgSnapshot(bgPreset, m))
        val restore = bgBrushMode == BgBrushMode.RESTORE
        maskBitmap = PhotoProcessor.paintMaskCircle(m, normX, normY, brushRadius, restore)
    }

    val undoEnabled = when (activeTool) {
        EditTool.CROP -> cropUndo.isNotEmpty()
        EditTool.BG -> bgUndo.isNotEmpty()
        EditTool.ADJUST -> adjustUndo.isNotEmpty()
        EditTool.TEXT -> textUndo.isNotEmpty()
    }
    val redoEnabled = when (activeTool) {
        EditTool.CROP -> cropRedo.isNotEmpty()
        EditTool.BG -> bgRedo.isNotEmpty()
        EditTool.ADJUST -> adjustRedo.isNotEmpty()
        EditTool.TEXT -> textRedo.isNotEmpty()
    }
    val resetEnabled = when (activeTool) {
        EditTool.CROP -> sourceBitmap != null && croppedBitmap !== sourceBitmap
        EditTool.BG -> bgPreset != PhotoBgPreset.ORIGINAL || maskBitmap !== autoMaskBitmap
        EditTool.ADJUST -> !adjustState.isDefault
        EditTool.TEXT -> !textState.isDefault
    }

    fun doUndo() {
        when (activeTool) {
            EditTool.CROP -> {
                val prev = cropUndo.removeLastOrNull() ?: return
                croppedBitmap?.let { cropRedo.add(it) }
                croppedBitmap = prev
                autoMaskBitmap = null
                maskBitmap = null
            }
            EditTool.BG -> {
                val prev = bgUndo.removeLastOrNull() ?: return
                bgRedo.add(BgSnapshot(bgPreset, maskBitmap))
                bgPreset = prev.preset
                maskBitmap = prev.mask
            }
            EditTool.ADJUST -> {
                val prev = adjustUndo.removeLastOrNull() ?: return
                adjustRedo.add(adjustState)
                adjustState = prev
            }
            EditTool.TEXT -> {
                val prev = textUndo.removeLastOrNull() ?: return
                textRedo.add(textState)
                textState = prev
            }
        }
    }

    fun doRedo() {
        when (activeTool) {
            EditTool.CROP -> {
                val next = cropRedo.removeLastOrNull() ?: return
                croppedBitmap?.let { cropUndo.add(it) }
                croppedBitmap = next
                autoMaskBitmap = null
                maskBitmap = null
            }
            EditTool.BG -> {
                val next = bgRedo.removeLastOrNull() ?: return
                bgUndo.add(BgSnapshot(bgPreset, maskBitmap))
                bgPreset = next.preset
                maskBitmap = next.mask
            }
            EditTool.ADJUST -> {
                val next = adjustRedo.removeLastOrNull() ?: return
                adjustUndo.add(adjustState)
                adjustState = next
            }
            EditTool.TEXT -> {
                val next = textRedo.removeLastOrNull() ?: return
                textUndo.add(textState)
                textState = next
            }
        }
    }

    fun doResetTab() {
        when (activeTool) {
            EditTool.CROP -> {
                val src = sourceBitmap ?: return
                cropAspect = CropAspectPreset.FREE
                applyNewCroppedBitmap(src, pushCurrent = true, preserveMask = false)
            }
            EditTool.BG -> {
                pushHistory(bgUndo, bgRedo, BgSnapshot(bgPreset, maskBitmap))
                bgPreset = PhotoBgPreset.ORIGINAL
                bgBrushMode = BgBrushMode.VIEW
                maskBitmap = autoMaskBitmap
            }
            EditTool.ADJUST -> {
                pushHistory(adjustUndo, adjustRedo, adjustState)
                adjustState = AdjustState()
            }
            EditTool.TEXT -> {
                pushHistory(textUndo, textRedo, textState)
                textState = TextState()
            }
        }
    }

    fun exportSheetFile(format: SheetExportFormat, thenPrint: Boolean) {
        val baseBg = bgBitmap ?: return
        if (isExporting || sheetPlacements.isEmpty()) return
        isExporting = true
        showSavePopup = false
        errorMessage = null
        statusMessage = null
        scope.launch {
            runCatching {
                val hiAdjusted = withContext(Dispatchers.Default) {
                    PhotoProcessor.applyAdjust(baseBg, adjustState, maxPreviewSide = null)
                }
                val hiFinal1 = withContext(Dispatchers.Default) {
                    PhotoProcessor.applyTextOverlay(hiAdjusted, textState)
                }
                val photos = buildList {
                    add(hiFinal1)
                    comboPhotoBitmap?.let { add(it) }
                }
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(Date())
                val cleanSize = sizePreset.label.replace(" ", "_").replace("×", "x").replace("\"", "")
                val totalCount = sheetPlacements.size
                val fileName = "Photo_${cleanSize}_${totalCount}x_$stamp.${format.ext}"
                val outFile = File(context.filesDir, "exports/$fileName")
                PhotoProcessor.exportSheet(
                    photos = photos,
                    grid = sheetGrid,
                    placements = sheetPlacements,
                    cutStyle = cutStyle,
                    borderStyle = borderStyle,
                    format = format,
                    dpi = exportDpi,
                    outFile = outFile,
                )
                val summary = "${paper.label} • ${sizePreset.label} • $totalCount copy(s) • ${format.ext.uppercase()}"
                Triple(outFile, summary, fileName)
            }.onSuccess { (file, summary, name) ->
                if (thenPrint) {
                    onPrintPdf(file, summary)
                } else {
                    onPdfSaved(file, summary)
                    statusMessage = "Saved: $name"
                }
            }.onFailure {
                errorMessage = "Could not export sheet."
            }
            isExporting = false
        }
    }

    val activePreviewBitmap = when (activeTool) {
        EditTool.CROP -> croppedBitmap
        EditTool.BG -> bgBitmap
        EditTool.ADJUST -> previewAdjustedBitmap
        EditTool.TEXT -> previewFinalBitmap
    }

    AnimatedContent(
        targetState = stage,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "photo-stage",
    ) { currentStage ->
        when (currentStage) {
            // ── STAGE 1: PICKER ──────────────────────────────────────────────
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
                    errorMessage?.let { msg ->
                        item { Text(msg, color = p.error, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp)) }
                    }
                }
            }

            // ── STAGE 2: CLEAN STICKY PREVIEW + 4 TABS ───────────────────────
            StudioStage.EDIT -> {
                Column(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Fixed Top Bar: Change | Per-Tab Undo / Redo / Reset | Sheet
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = { stage = StudioStage.PICK }, contentPadding = PaddingValues(horizontal = 8.dp)) {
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
                            onClick = { stage = StudioStage.SHEET },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = p.accent1),
                        ) {
                            Text("Sheet", color = if (p.isLight) Color.White else Color(0xFF081018), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    // Clean Sticky Preview (NO captions, NO expand icon, NO extra buttons underneath!)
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
                            val paintingInline = activeTool == EditTool.BG && bgPreset != PhotoBgPreset.ORIGINAL &&
                                maskBitmap != null && bgBrushMode != BgBrushMode.VIEW
                            val latestPainting by rememberUpdatedState(paintingInline)
                            val latestBrushMode by rememberUpdatedState(bgBrushMode)
                            val latestMask by rememberUpdatedState(maskBitmap)
                            val latestBrushRadius by rememberUpdatedState(brushRadius)

                            Box(
                                modifier = Modifier
                                    .height(232.dp)
                                    .aspectRatio(aspect)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White)
                                    .border(1.dp, if (paintingInline) p.accent1 else p.glassBorder, RoundedCornerShape(10.dp))
                                    .pointerInput(activeTool, bgBrushMode, bgPreset) {
                                        if (paintingInline) {
                                            detectDragGestures(
                                                onDragStart = { pos ->
                                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                                    val h = size.height.toFloat().coerceAtLeast(1f)
                                                    if (latestMask != null) {
                                                        pushHistory(bgUndo, bgRedo, BgSnapshot(bgPreset, latestMask))
                                                        maskBitmap = PhotoProcessor.paintMaskCircle(
                                                            latestMask!!,
                                                            pos.x / w,
                                                            pos.y / h,
                                                            latestBrushRadius,
                                                            latestBrushMode == BgBrushMode.RESTORE,
                                                        )
                                                    }
                                                },
                                                onDrag = { change, _ ->
                                                    change.consume()
                                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                                    val h = size.height.toFloat().coerceAtLeast(1f)
                                                    latestMask?.let { cur ->
                                                        maskBitmap = PhotoProcessor.paintMaskCircle(
                                                            cur,
                                                            change.position.x / w,
                                                            change.position.y / h,
                                                            latestBrushRadius,
                                                            latestBrushMode == BgBrushMode.RESTORE,
                                                        )
                                                    }
                                                },
                                            )
                                        } else {
                                            detectTapGestures { if (!latestPainting && bmp != null) showFullscreen = true }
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

                    // Exact 4 clean tabs: Crop | BG | Adjust | Text (NO bracketed names!)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        EditTool.entries.forEach { tool ->
                            val selected = tool == activeTool
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(CircleShape)
                                    .background(if (selected) p.accent1.copy(alpha = 0.22f) else p.glassCard)
                                    .border(1.dp, if (selected) p.accent1 else p.glassBorder, CircleShape)
                                    .clickable {
                                        if (tool != EditTool.BG) bgBrushMode = BgBrushMode.VIEW
                                        activeTool = tool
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
                        statusMessage?.let { msg -> Text(msg, color = p.success, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 4.dp)) }
                        errorMessage?.let { msg -> Text(msg, color = p.error, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 4.dp)) }

                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                when (activeTool) {
                                    EditTool.CROP -> {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            CropAspectPreset.entries.forEach { preset ->
                                                ChipPill(preset.label, cropAspect == preset, Modifier.weight(1f)) {
                                                    cropAspect = preset
                                                    val ratio = preset.ratio
                                                    val cur = croppedBitmap
                                                    if (ratio != null && cur != null) {
                                                        val cropped = PhotoProcessor.transformBitmap(cur, aspectRatio = ratio)
                                                        applyNewCroppedBitmap(cropped, pushCurrent = true, preserveMask = false)
                                                    }
                                                }
                                            }
                                        }

                                        Button(
                                            onClick = ::launchCropper,
                                            modifier = Modifier.fillMaxWidth().height(44.dp),
                                            shape = RoundedCornerShape(14.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = p.accent1),
                                        ) {
                                            Text(
                                                "Crop Photo",
                                                color = if (p.isLight) Color.White else Color(0xFF081018),
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            ChipPill(if (isStraightening) "Detecting…" else "Auto Straight", false, Modifier.weight(1.3f)) {
                                                val cur = croppedBitmap ?: return@ChipPill
                                                if (!isStraightening) {
                                                    isStraightening = true
                                                    scope.launch {
                                                        runCatching { PhotoProcessor.detectAutoStraightenAngle(cur) }
                                                            .onSuccess { angle ->
                                                                if (kotlin.math.abs(angle) > 0.2f) {
                                                                    val straightened = withContext(Dispatchers.Default) {
                                                                        PhotoProcessor.transformBitmap(cur, rotateDeg = angle)
                                                                    }
                                                                    applyNewCroppedBitmap(straightened, pushCurrent = true, preserveMask = false)
                                                                    statusMessage = "Auto-straightened by ${"%.1f".format(Locale.ROOT, angle)}°"
                                                                } else {
                                                                    statusMessage = "Photo already looks straight."
                                                                }
                                                            }
                                                            .onFailure { errorMessage = "Could not detect tilt angle." }
                                                        isStraightening = false
                                                    }
                                                }
                                            }
                                            ChipPill("Full", sourceBitmap === croppedBitmap, Modifier.weight(1f)) {
                                                val src = sourceBitmap ?: return@ChipPill
                                                cropAspect = CropAspectPreset.FREE
                                                applyNewCroppedBitmap(src, pushCurrent = true, preserveMask = false)
                                            }
                                        }

                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            ChipPill("Rotate 90°", false, Modifier.weight(1f)) {
                                                val cur = croppedBitmap ?: return@ChipPill
                                                applyNewCroppedBitmap(PhotoProcessor.transformBitmap(cur, rotateDeg = 90f), pushCurrent = true, preserveMask = false)
                                            }
                                            ChipPill("Flip H", false, Modifier.weight(1f)) {
                                                val cur = croppedBitmap ?: return@ChipPill
                                                applyNewCroppedBitmap(PhotoProcessor.transformBitmap(cur, flipH = true), pushCurrent = true, preserveMask = false)
                                            }
                                            ChipPill("Flip V", false, Modifier.weight(1f)) {
                                                val cur = croppedBitmap ?: return@ChipPill
                                                applyNewCroppedBitmap(PhotoProcessor.transformBitmap(cur, flipV = true), pushCurrent = true, preserveMask = false)
                                            }
                                        }
                                    }

                                    EditTool.BG -> {
                                        Text("Background Color", color = p.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                        Row(
                                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            PhotoBgPreset.entries.forEach { bg ->
                                                val selected = bgPreset == bg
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

                                        if (maskBitmap != null && bgPreset != PhotoBgPreset.ORIGINAL) {
                                            Text("Tap photo in View mode to zoom in for fine touch-up.", color = p.textMuted, fontSize = 11.sp)
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                BgBrushMode.entries.forEach { mode ->
                                                    ChipPill(mode.label, bgBrushMode == mode, Modifier.weight(1f)) {
                                                        bgBrushMode = mode
                                                    }
                                                }
                                            }
                                            if (bgBrushMode != BgBrushMode.VIEW) {
                                                MinimalSlider("Brush Size", brushRadius, 0.015f..0.16f, { brushRadius = it })
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    pushHistory(bgUndo, bgRedo, BgSnapshot(bgPreset, maskBitmap))
                                                    maskBitmap = autoMaskBitmap
                                                    bgBrushMode = BgBrushMode.VIEW
                                                },
                                                modifier = Modifier.fillMaxWidth(),
                                                shape = CircleShape,
                                            ) {
                                                Text("Reset Mask to Auto", color = p.textPrimary, fontSize = 12.sp)
                                            }
                                        }
                                    }

                                    EditTool.ADJUST -> {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text("Filters & Tone", color = p.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                            ChipPill("Auto Enhance", false) {
                                                pushHistory(adjustUndo, adjustRedo, adjustState)
                                                adjustState = adjustState.autoEnhanced()
                                            }
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            PhotoFilterPreset.entries.forEach { f ->
                                                ChipPill(f.label, adjustState.filter == f) {
                                                    pushHistory(adjustUndo, adjustRedo, adjustState)
                                                    adjustState = adjustState.copy(filter = f)
                                                }
                                            }
                                        }
                                        UndoableSlider("Filter Intensity", adjustState.filterIntensity, 0f..1f, {
                                            if (adjustDragSnap == null) adjustDragSnap = adjustState
                                            adjustState = adjustState.copy(filterIntensity = it)
                                        }) { adjustDragSnap?.let { pushHistory(adjustUndo, adjustRedo, it) }; adjustDragSnap = null }

                                        Text("Light", color = p.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                        UndoableSlider("Exposure", adjustState.exposure, -0.5f..0.5f, {
                                            if (adjustDragSnap == null) adjustDragSnap = adjustState
                                            adjustState = adjustState.copy(exposure = it)
                                        }) { adjustDragSnap?.let { pushHistory(adjustUndo, adjustRedo, it) }; adjustDragSnap = null }
                                        UndoableSlider("Brightness", adjustState.brightness, -0.35f..0.35f, {
                                            if (adjustDragSnap == null) adjustDragSnap = adjustState
                                            adjustState = adjustState.copy(brightness = it)
                                        }) { adjustDragSnap?.let { pushHistory(adjustUndo, adjustRedo, it) }; adjustDragSnap = null }
                                        UndoableSlider("Contrast", adjustState.contrast, 0.65f..1.55f, {
                                            if (adjustDragSnap == null) adjustDragSnap = adjustState
                                            adjustState = adjustState.copy(contrast = it)
                                        }) { adjustDragSnap?.let { pushHistory(adjustUndo, adjustRedo, it) }; adjustDragSnap = null }
                                        UndoableSlider("Highlights", adjustState.highlights, -0.8f..0.8f, {
                                            if (adjustDragSnap == null) adjustDragSnap = adjustState
                                            adjustState = adjustState.copy(highlights = it)
                                        }) { adjustDragSnap?.let { pushHistory(adjustUndo, adjustRedo, it) }; adjustDragSnap = null }
                                        UndoableSlider("Shadows", adjustState.shadows, 0f..1f, {
                                            if (adjustDragSnap == null) adjustDragSnap = adjustState
                                            adjustState = adjustState.copy(shadows = it)
                                        }) { adjustDragSnap?.let { pushHistory(adjustUndo, adjustRedo, it) }; adjustDragSnap = null }
                                        UndoableSlider("Midtones", adjustState.midtones, 0.65f..1.45f, {
                                            if (adjustDragSnap == null) adjustDragSnap = adjustState
                                            adjustState = adjustState.copy(midtones = it)
                                        }) { adjustDragSnap?.let { pushHistory(adjustUndo, adjustRedo, it) }; adjustDragSnap = null }

                                        Text("Color", color = p.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                        UndoableSlider("Saturation", adjustState.saturation, 0f..1.8f, {
                                            if (adjustDragSnap == null) adjustDragSnap = adjustState
                                            adjustState = adjustState.copy(saturation = it)
                                        }) { adjustDragSnap?.let { pushHistory(adjustUndo, adjustRedo, it) }; adjustDragSnap = null }
                                        UndoableSlider("Vibrance", adjustState.vibrance, -0.6f..1f, {
                                            if (adjustDragSnap == null) adjustDragSnap = adjustState
                                            adjustState = adjustState.copy(vibrance = it)
                                        }) { adjustDragSnap?.let { pushHistory(adjustUndo, adjustRedo, it) }; adjustDragSnap = null }
                                        UndoableSlider("Warmth", adjustState.warmth, -1f..1f, {
                                            if (adjustDragSnap == null) adjustDragSnap = adjustState
                                            adjustState = adjustState.copy(warmth = it)
                                        }) { adjustDragSnap?.let { pushHistory(adjustUndo, adjustRedo, it) }; adjustDragSnap = null }
                                        UndoableSlider("Tint", adjustState.tint, -1f..1f, {
                                            if (adjustDragSnap == null) adjustDragSnap = adjustState
                                            adjustState = adjustState.copy(tint = it)
                                        }) { adjustDragSnap?.let { pushHistory(adjustUndo, adjustRedo, it) }; adjustDragSnap = null }

                                        Text("Detail & Finish", color = p.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                        UndoableSlider("Clarity", adjustState.clarity, 0f..1f, {
                                            if (adjustDragSnap == null) adjustDragSnap = adjustState
                                            adjustState = adjustState.copy(clarity = it)
                                        }) { adjustDragSnap?.let { pushHistory(adjustUndo, adjustRedo, it) }; adjustDragSnap = null }
                                        UndoableSlider("Sharpness", adjustState.sharpness, 0f..1f, {
                                            if (adjustDragSnap == null) adjustDragSnap = adjustState
                                            adjustState = adjustState.copy(sharpness = it)
                                        }) { adjustDragSnap?.let { pushHistory(adjustUndo, adjustRedo, it) }; adjustDragSnap = null }
                                        UndoableSlider("Skin Smooth", adjustState.smooth, 0f..1f, {
                                            if (adjustDragSnap == null) adjustDragSnap = adjustState
                                            adjustState = adjustState.copy(smooth = it)
                                        }) { adjustDragSnap?.let { pushHistory(adjustUndo, adjustRedo, it) }; adjustDragSnap = null }
                                        UndoableSlider("Fade / Matte", adjustState.fade, 0f..0.6f, {
                                            if (adjustDragSnap == null) adjustDragSnap = adjustState
                                            adjustState = adjustState.copy(fade = it)
                                        }) { adjustDragSnap?.let { pushHistory(adjustUndo, adjustRedo, it) }; adjustDragSnap = null }
                                        UndoableSlider("Vignette", adjustState.vignette, 0f..1f, {
                                            if (adjustDragSnap == null) adjustDragSnap = adjustState
                                            adjustState = adjustState.copy(vignette = it)
                                        }) { adjustDragSnap?.let { pushHistory(adjustUndo, adjustRedo, it) }; adjustDragSnap = null }
                                    }

                                    EditTool.TEXT -> {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().clickable {
                                                pushHistory(textUndo, textRedo, textState)
                                                textState = textState.copy(showLabelStrip = !textState.showLabelStrip)
                                            },
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text("Name & Date Strip", color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                                Text("Overlay keeps full photo height", color = p.textMuted, fontSize = 11.sp)
                                            }
                                            Switch(
                                                checked = textState.showLabelStrip,
                                                onCheckedChange = {
                                                    pushHistory(textUndo, textRedo, textState)
                                                    textState = textState.copy(showLabelStrip = it)
                                                },
                                            )
                                        }
                                        if (textState.showLabelStrip) {
                                            OutlinedTextField(
                                                value = textState.labelName,
                                                onValueChange = { textState = textState.copy(labelName = it.take(32)) },
                                                label = { Text("Name") },
                                                placeholder = { Text("RAHUL SHARMA") },
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                            OutlinedTextField(
                                                value = textState.labelDate,
                                                onValueChange = { textState = textState.copy(labelDate = it.take(28)) },
                                                label = { Text("DOB / Date") },
                                                placeholder = { Text("DOB: 12/05/2004") },
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                TextStripMode.entries.forEach { m ->
                                                    ChipPill(m.label, textState.labelMode == m, Modifier.weight(1f)) {
                                                        pushHistory(textUndo, textRedo, textState)
                                                        textState = textState.copy(labelMode = m)
                                                    }
                                                }
                                            }
                                            Text("Strip Color", color = p.textMuted, fontSize = 11.sp)
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                TextBgPreset.entries.forEach { bg ->
                                                    ChipPill(bg.label, textState.labelBg == bg, Modifier.weight(1f)) {
                                                        pushHistory(textUndo, textRedo, textState)
                                                        textState = textState.copy(labelBg = bg)
                                                    }
                                                }
                                            }
                                            Text("Text Color", color = p.textMuted, fontSize = 11.sp)
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                TextColorPreset.entries.forEach { tc ->
                                                    ChipPill(tc.label, textState.labelTextColor == tc, Modifier.weight(1f)) {
                                                        pushHistory(textUndo, textRedo, textState)
                                                        textState = textState.copy(labelTextColor = tc)
                                                    }
                                                }
                                            }
                                            UndoableSlider("Opacity", textState.labelOpacity, 0.35f..1f, {
                                                if (textDragSnap == null) textDragSnap = textState
                                                textState = textState.copy(labelOpacity = it)
                                            }) { textDragSnap?.let { pushHistory(textUndo, textRedo, it) }; textDragSnap = null }
                                            UndoableSlider("Strip Height", textState.labelHeightFactor, 0.7f..1.45f, {
                                                if (textDragSnap == null) textDragSnap = textState
                                                textState = textState.copy(labelHeightFactor = it)
                                            }) { textDragSnap?.let { pushHistory(textUndo, textRedo, it) }; textDragSnap = null }
                                            UndoableSlider("Text Size", textState.labelTextScale, 0.60f..1.50f, {
                                                if (textDragSnap == null) textDragSnap = textState
                                                textState = textState.copy(labelTextScale = it)
                                            }) { textDragSnap?.let { pushHistory(textUndo, textRedo, it) }; textDragSnap = null }

                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                ChipPill("UPPER", textState.labelUppercase, Modifier.weight(1f)) {
                                                    pushHistory(textUndo, textRedo, textState)
                                                    textState = textState.copy(labelUppercase = !textState.labelUppercase)
                                                }
                                                ChipPill("Bold", textState.labelBold, Modifier.weight(1f)) {
                                                    pushHistory(textUndo, textRedo, textState)
                                                    textState = textState.copy(labelBold = !textState.labelBold)
                                                }
                                                ChipPill("Line", textState.labelDivider, Modifier.weight(1f)) {
                                                    pushHistory(textUndo, textRedo, textState)
                                                    textState = textState.copy(labelDivider = !textState.labelDivider)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // External Editing Apps card inside Crop tab (exact original placement)
                        if (activeTool == EditTool.CROP) {
                            GlassCard(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = ::launchExternalEditor,
                            ) {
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

            // ── STAGE 3: UPGRADED PRINT SHEET ────────────────────────────────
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
                            TextButton(onClick = { stage = StudioStage.EDIT }) {
                                Text("‹ Edit", color = p.textMuted, fontSize = 13.sp)
                            }
                            Text("Print Sheet", color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text("${sheetPlacements.size} / $freeSlotCount", color = p.accent1, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }

                    // Interactive Paper Grid: Tap any slot to mark Used / Skip!
                    item {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                val sheetAspect = (sheetGrid.paperWidthMm / sheetGrid.paperHeightMm).toFloat()
                                val placementMap = remember(sheetPlacements) {
                                    sheetPlacements.associateBy { it.slot.index }
                                }
                                val img1 = previewFinalBitmap
                                val img2 = comboPhotoBitmap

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
                                            .pointerInput(sheetGrid, skippedSlots) {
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
                                                        skippedSlots = if (hit.index in skippedSlots) {
                                                            skippedSlots - hit.index
                                                        } else {
                                                            skippedSlots + hit.index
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
                                            val isSkipped = r.index in skippedSlots
                                            val pl = placementMap[r.index]

                                            if (isSkipped) {
                                                drawRect(Color(0xFFE4E4E7), Offset(left, top), Size(w, h))
                                                drawRect(
                                                    Color(0xFF71717A),
                                                    Offset(left, top),
                                                    Size(w, h),
                                                    style = Stroke(width = 1.4f, pathEffect = dashedEffect),
                                                )
                                                // Cross hatch X
                                                drawLine(Color(0xFF52525B), Offset(left + 6f, top + 6f), Offset(left + w - 6f, top + h - 6f), strokeWidth = 2f)
                                                drawLine(Color(0xFF52525B), Offset(left + w - 6f, top + 6f), Offset(left + 6f, top + h - 6f), strokeWidth = 2f)
                                            } else if (pl != null) {
                                                val bmp = if (pl.photoIndex == 0) img1 else img2
                                                drawRect(Color(0xFFE5E7EB), Offset(left, top), Size(w, h))
                                                if (bmp != null) {
                                                    if (r.rotated) {
                                                        rotate(90f, Offset(left + w / 2f, top + h / 2f)) {
                                                            drawImage(
                                                                image = bmp.asImageBitmap(),
                                                                dstOffset = IntOffset((left + (w - h) / 2f).roundToInt(), (top + (h - w) / 2f).roundToInt()),
                                                                dstSize = IntSize(h.roundToInt().coerceAtLeast(1), w.roundToInt().coerceAtLeast(1)),
                                                            )
                                                        }
                                                    } else {
                                                        drawImage(
                                                            image = bmp.asImageBitmap(),
                                                            dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                                                            dstSize = IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1)),
                                                        )
                                                    }
                                                }
                                                borderStyle.colorInt?.let { c ->
                                                    drawRect(Color(c), Offset(left, top), Size(w, h), style = Stroke(width = 2.2f))
                                                }
                                                when (cutStyle) {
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
                                                // Empty reusable slot
                                                drawRect(Color(0xFFF4F4F5), Offset(left, top), Size(w, h))
                                                drawRect(
                                                    Color(0xFFA1A1AA),
                                                    Offset(left, top),
                                                    Size(w, h),
                                                    style = Stroke(width = 1.1f, pathEffect = dashedEffect),
                                                )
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
                                        text = if (skippedSlots.isNotEmpty()) {
                                            "${skippedSlots.size} skipped • tap to restore"
                                        } else {
                                            "Tap any slot to skip used paper"
                                        },
                                        color = p.textMuted,
                                        fontSize = 11.sp,
                                    )
                                    if (skippedSlots.isNotEmpty()) {
                                        TextButton(
                                            onClick = { skippedSlots = emptySet() },
                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                        ) {
                                            Text("Clear skipped", color = p.accent1, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Main Paper / Size / Combo Copies card
                    item {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("Paper", color = p.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        PaperOrientation.entries.forEach { ori ->
                                            ChipPill(ori.label, orientation == ori) { orientation = ori }
                                        }
                                    }
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PaperPreset.entries.forEach { preset ->
                                        ChipPill(preset.label, preset == paper, Modifier.weight(1f)) { paper = preset }
                                    }
                                }

                                Text("Photo Size", color = p.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    PhotoSizePreset.entries.forEach { preset ->
                                        ChipPill(preset.label, preset == sizePreset) {
                                            sizePreset = preset
                                            if (preset == PhotoSizePreset.POSTCARD) copies1 = 2
                                        }
                                    }
                                }

                                if (sizePreset == PhotoSizePreset.CUSTOM) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        OutlinedTextField(
                                            value = customW,
                                            onValueChange = { customW = it.filter(Char::isDigit).take(3) },
                                            label = { Text("Width (mm)") },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            modifier = Modifier.weight(1f),
                                        )
                                        OutlinedTextField(
                                            value = customH,
                                            onValueChange = { customH = it.filter(Char::isDigit).take(3) },
                                            label = { Text("Height (mm)") },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }

                                // Combo / Copies row
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("Photos & Copies", color = p.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                    ChipPill(if (comboPhotoBitmap != null) "Remove 2nd" else "+ Add Photo", false) {
                                        if (comboPhotoBitmap != null) {
                                            comboPhotoBitmap = null
                                        } else {
                                            comboPickerLauncher.launch(arrayOf("image/*"))
                                        }
                                    }
                                }

                                // Photo 1 row
                                ComboPhotoRow(
                                    bitmap = previewFinalBitmap,
                                    label = "Photo 1",
                                    count = effectiveCopies1,
                                    showMax = comboPhotoBitmap == null,
                                    isMax = effectiveCopies1 == freeSlotCount && freeSlotCount > 0,
                                    onDec = { copies1 = (effectiveCopies1 - 1).coerceAtLeast(1) },
                                    onInc = {
                                        val maxFor1 = (freeSlotCount - (if (comboPhotoBitmap != null) effectiveCopies2 else 0)).coerceAtLeast(1)
                                        copies1 = (effectiveCopies1 + 1).coerceAtMost(maxFor1)
                                    },
                                    onMax = { copies1 = freeSlotCount.coerceAtLeast(1) },
                                )

                                // Optional Photo 2 row
                                comboPhotoBitmap?.let { secondBmp ->
                                    ComboPhotoRow(
                                        bitmap = secondBmp,
                                        label = "Photo 2",
                                        count = effectiveCopies2,
                                        showMax = false,
                                        isMax = false,
                                        onDec = { copies2 = (effectiveCopies2 - 1).coerceAtLeast(0) },
                                        onInc = {
                                            val maxFor2 = (freeSlotCount - effectiveCopies1).coerceAtLeast(0)
                                            copies2 = (effectiveCopies2 + 1).coerceAtMost(maxFor2)
                                        },
                                        onMax = {},
                                    )
                                }
                            }
                        }
                    }

                    // Collapsible Layout Options Card
                    item {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { moreOptionsOpen = !moreOptionsOpen }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("Layout Options", color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                    Text(
                                        "Gap ${gapMm.toInt()} • Margin ${marginMm.toInt()} • ${cutStyle.label} ${if (moreOptionsOpen) "▴" else "▾"}",
                                        color = p.textMuted,
                                        fontSize = 11.sp,
                                    )
                                }
                                if (moreOptionsOpen) {
                                    Column(
                                        modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Text("Gap", color = p.textMuted, fontSize = 12.sp)
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                listOf(0.0, 2.0, 4.0).forEach { g ->
                                                    ChipPill("${g.toInt()}mm", gapMm == g) { gapMm = g }
                                                }
                                            }
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Text("Margin", color = p.textMuted, fontSize = 12.sp)
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                listOf(0.0, 2.0, 3.0, 5.0).forEach { m ->
                                                    ChipPill("${m.toInt()}mm", marginMm == m) { marginMm = m }
                                                }
                                            }
                                        }
                                        Text("Cut Guides", color = p.textMuted, fontSize = 11.sp)
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            CutGuideStyle.entries.forEach { st ->
                                                ChipPill(st.label, cutStyle == st, Modifier.weight(1f)) { cutStyle = st }
                                            }
                                        }
                                        Text("Photo Border", color = p.textMuted, fontSize = 11.sp)
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            PhotoBorderStyle.entries.forEach { bd ->
                                                ChipPill(bd.label, borderStyle == bd, Modifier.weight(1f)) { borderStyle = bd }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    statusMessage?.let { msg -> item { Text(msg, color = p.success, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp)) } }
                    errorMessage?.let { msg -> item { Text(msg, color = p.error, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp)) } }

                    // ONLY 2 clean bottom buttons: Save (opens popup) | Print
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

    // ── FULL-SCREEN ZOOMABLE VIEWER (ALL 4 TABS; BG PINCH+ZOOM+TOUCH-UP; ADJUST COMPARE) ──
    if (showFullscreen && activePreviewBitmap != null) {
        FullscreenPhotoDialog(
            activeTool = activeTool,
            bitmap = activePreviewBitmap,
            beforeAdjustBitmap = bgBitmap,
            bgPreset = bgPreset,
            maskBitmap = maskBitmap,
            bgBrushMode = bgBrushMode,
            brushRadius = brushRadius,
            undoEnabled = bgUndo.isNotEmpty(),
            redoEnabled = bgRedo.isNotEmpty(),
            onBrushModeChange = { bgBrushMode = it },
            onBrushRadiusChange = { brushRadius = it },
            onStrokeStart = {
                maskBitmap?.let { pushHistory(bgUndo, bgRedo, BgSnapshot(bgPreset, it)) }
            },
            onPaint = { nx, ny -> paintMaskAt(nx, ny, pushUndoFirst = false) },
            onUndo = { if (activeTool == EditTool.BG) doUndo() },
            onRedo = { if (activeTool == EditTool.BG) doRedo() },
            onResetMask = {
                pushHistory(bgUndo, bgRedo, BgSnapshot(bgPreset, maskBitmap))
                maskBitmap = autoMaskBitmap
                bgBrushMode = BgBrushMode.VIEW
            },
            onDismiss = { showFullscreen = false },
        )
    }

    // ── SAVE FORMAT POPUP (PDF / JPG / PNG + 300/600 DPI) ────────────────────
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
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(300, 600).forEach { d ->
                                ChipPill("$d DPI", exportDpi == d) { exportDpi = d }
                            }
                        }
                    }

                    SheetExportFormat.entries.forEach { fmt ->
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { exportSheetFile(fmt, thenPrint = false) },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(fmt.title, color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    Text(fmt.subtitle, color = p.textMuted, fontSize = 11.sp)
                                }
                                Text(".${fmt.ext}", color = p.accent1, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
        }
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
    val p = LocalPrintBookPalette.current
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF050506)),
        ) {
            // Top bar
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
                Text("${"%.1f".format(Locale.ROOT, zoom)}×", color = Color(0xFFA1A1AA), fontSize = 12.sp)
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

            // Zoom / Pan / Paint Viewport
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds(),
                contentAlignment = Alignment.Center,
            ) {
                val aspect = (shownBitmap.width.toFloat() / shownBitmap.height.toFloat().coerceAtLeast(1f)).coerceAtLeast(0.1f)
                val maxW = maxWidth
                val maxH = maxHeight
                val boxW = if (maxW.value / maxH.value > aspect) (maxH.value * aspect).dp else maxW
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
                                        // Two-finger pinch ALWAYS zooms & pans cleanly
                                        val zChange = event.calculateZoom()
                                        val pChange = event.calculatePan()
                                        val newZ = (latestZoom * zChange).coerceIn(1f, 5f)
                                        zoom = newZ
                                        pan = if (newZ <= 1.01f) Offset.Zero else latestPan + pChange
                                        event.changes.forEach { it.consume() }
                                    } else if (pressed.size == 1) {
                                        val c = pressed.first()
                                        if (latestIsBgEditable && latestBrushMode != BgBrushMode.VIEW) {
                                            // Map screen point back into unzoomed fitted image normalized coords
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
                                    if (latestZoom > 1.1f) {
                                        zoom = 1f; pan = Offset.Zero
                                    } else {
                                        zoom = 2.5f
                                    }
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

            // Context-aware Bottom Bar
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0E0E11))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Zoom", color = Color(0xFFA1A1AA), fontSize = 12.sp)
                    Slider(
                        value = zoom,
                        onValueChange = {
                            zoom = it
                            if (it <= 1.01f) pan = Offset.Zero
                        },
                        valueRange = 1f..5f,
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color(0xFFE4E4E7)),
                    )
                    ChipPill("Reset", false) { zoom = 1f; pan = Offset.Zero }
                }

                if (isBgEditable) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BgBrushMode.entries.forEach { mode ->
                            ChipPill(
                                text = if (mode == BgBrushMode.VIEW) "View / Pan" else mode.label,
                                selected = bgBrushMode == mode,
                                modifier = Modifier.weight(1f),
                            ) { onBrushModeChange(mode) }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("Brush", color = Color(0xFFA1A1AA), fontSize = 12.sp)
                        Slider(
                            value = brushRadius,
                            onValueChange = onBrushRadiusChange,
                            valueRange = 0.015f..0.16f,
                            modifier = Modifier.weight(1f),
                            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color(0xFFE4E4E7)),
                        )
                        ChipPill("Auto", false) { onResetMask() }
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
private fun MinimalSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    val p = LocalPrintBookPalette.current
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = p.textMuted, fontSize = 11.sp)
            Text("${"%.2f".format(Locale.ROOT, value)}", color = p.textPrimary, fontSize = 11.sp)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = p.accent1, activeTrackColor = p.accent1),
        )
    }
}

@Composable
private fun UndoableSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    onFinish: () -> Unit,
) {
    val p = LocalPrintBookPalette.current
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = p.textMuted, fontSize = 11.sp)
            Text("${"%.2f".format(Locale.ROOT, value)}", color = p.textPrimary, fontSize = 11.sp)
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
