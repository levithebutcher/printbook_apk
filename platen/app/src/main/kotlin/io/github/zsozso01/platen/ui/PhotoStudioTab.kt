package io.github.zsozso01.platen.ui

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
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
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
import androidx.core.content.FileProvider
import io.github.zsozso01.platen.photo.CropAspectPreset
import io.github.zsozso01.platen.photo.LabelSizePreset
import io.github.zsozso01.platen.photo.NormalizedCropRect
import io.github.zsozso01.platen.photo.PaperPreset
import io.github.zsozso01.platen.photo.PhotoBgPreset
import io.github.zsozso01.platen.photo.PhotoEditState
import io.github.zsozso01.platen.photo.PhotoFilterPreset
import io.github.zsozso01.platen.photo.PhotoProcessor
import io.github.zsozso01.platen.photo.PhotoSheetLayout
import io.github.zsozso01.platen.photo.PhotoSizePreset
import io.github.zsozso01.platen.photo.TextBgPreset
import io.github.zsozso01.platen.photo.TextColorPreset
import io.github.zsozso01.platen.photo.TextStripMode
import io.github.zsozso01.platen.ui.theme.LocalPrintBookPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.roundToInt

private enum class StudioStage { PICK, EDIT, SHEET }
private enum class EditTool(val label: String) { CROP("Crop"), BG("BG"), ADJUST("Adjust"), TEXT("Text") }
private enum class DragMode { NONE, TL, TR, BL, BR, MOVE }
private enum class BgBrushMode(val label: String) { VIEW("View"), RESTORE("Restore"), ERASE("Erase") }

private const val MAX_HISTORY = 25

/**
 * Minimal offline Person Photo & Print Sheet Studio (Photo tab — Phase 2):
 * - Sticky live preview above scrollable controls (never disappears on Sharpness or sliders)
 * - Real Undo/Redo stack + Tab-Wise Reset
 * - Crop: 4-corner manual crop, Auto-Straighten + Angle slider, Rotate 90°, Flip H/V, Open in External Editor
 * - BG: on-device ML Kit removal + Restore / Erase touch-up brush + Reset Mask
 * - Adjust: Filter presets + 8 fine-tune sliders (safe debounced Sharpness)
 * - Text: Overlay bottom Name & DOB strip (zero photo compression!) with full color/opacity/height options
 * - Sheet: Top-left corner packing to save photo paper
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
    var cropAspect by remember { mutableStateOf(CropAspectPreset.FREE) }

    var sourceBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var originalMaskBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var maskBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var bgBrushMode by remember { mutableStateOf(BgBrushMode.VIEW) }
    var brushRadius by remember { mutableFloatStateOf(0.06f) }

    var editState by remember { mutableStateOf(PhotoEditState()) }
    val undoStack = remember { mutableStateListOf<PhotoEditState>() }
    val redoStack = remember { mutableStateListOf<PhotoEditState>() }
    var sliderStartSnapshot by remember { mutableStateOf<PhotoEditState?>(null) }

    var cropBaseBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isSegmenting by remember { mutableStateOf(false) }
    var isStraightening by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var pendingCameraPath by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingExternalPath by rememberSaveable { mutableStateOf<String?>(null) }

    // Sheet settings
    var paper by remember { mutableStateOf(PaperPreset.PHOTO_4X6) }
    var sizePreset by remember { mutableStateOf(PhotoSizePreset.PASSPORT_IN_EU) }
    var customW by remember { mutableStateOf("35") }
    var customH by remember { mutableStateOf("45") }
    var copies by remember { mutableIntStateOf(8) }
    var gapMm by remember { mutableDoubleStateOf(2.0) }
    var cutLines by remember { mutableStateOf(true) }

    val targetWmm = if (sizePreset == PhotoSizePreset.CUSTOM) customW.toDoubleOrNull()?.coerceIn(10.0, 210.0) ?: 35.0 else sizePreset.widthMm
    val targetHmm = if (sizePreset == PhotoSizePreset.CUSTOM) customH.toDoubleOrNull()?.coerceIn(10.0, 297.0) ?: 45.0 else sizePreset.heightMm

    val sheetLayout = remember(paper, targetWmm, targetHmm, copies, gapMm) {
        PhotoSheetLayout.compute(paper, targetWmm, targetHmm, copies, gapMm = gapMm)
    }

    LaunchedEffect(sheetLayout.maxPerSheet) {
        if (sheetLayout.maxPerSheet in 1 until copies) copies = sheetLayout.maxPerSheet
    }

    fun pushUndo(snapshot: PhotoEditState) {
        if (undoStack.lastOrNull() == snapshot) return
        undoStack.add(snapshot)
        if (undoStack.size > MAX_HISTORY) undoStack.removeAt(0)
        redoStack.clear()
    }

    fun commitState(next: PhotoEditState) {
        if (next == editState) return
        pushUndo(editState)
        editState = next
    }

    fun doUndo() {
        val prev = undoStack.removeLastOrNull() ?: return
        redoStack.add(editState)
        editState = prev
    }

    fun doRedo() {
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.add(editState)
        editState = next
    }

    val canResetCurrentTab = when (activeTool) {
        EditTool.CROP -> !editState.isCropDefault
        EditTool.BG -> !editState.isBgDefault || maskBitmap !== originalMaskBitmap
        EditTool.ADJUST -> !editState.isAdjustDefault
        EditTool.TEXT -> !editState.isTextDefault
    }

    fun resetCurrentTab() {
        when (activeTool) {
            EditTool.CROP -> {
                cropAspect = CropAspectPreset.FREE
                commitState(editState.resetCrop())
            }
            EditTool.BG -> {
                bgBrushMode = BgBrushMode.VIEW
                maskBitmap = originalMaskBitmap
                commitState(editState.resetBg())
            }
            EditTool.ADJUST -> commitState(editState.resetAdjust())
            EditTool.TEXT -> commitState(editState.resetText())
        }
    }

    fun loadUri(uri: Uri) {
        errorMessage = null
        statusMessage = null
        scope.launch {
            runCatching { PhotoProcessor.decodeUpright(context, uri, maxDimension = 1800) }
                .onSuccess { bmp ->
                    sourceBitmap = bmp
                    originalMaskBitmap = null
                    maskBitmap = null
                    bgBrushMode = BgBrushMode.VIEW
                    undoStack.clear()
                    redoStack.clear()
                    editState = PhotoEditState()
                    cropAspect = CropAspectPreset.FREE
                    activeTool = EditTool.CROP
                    stage = StudioStage.EDIT
                }
                .onFailure {
                    errorMessage = "Could not load photo. Try another image."
                }
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) loadUri(uri)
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
            loadUri(contentUri)
        } else {
            errorMessage = "Camera did not return a saved photo. Try again."
        }
    }

    val externalEditLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val savedPath = pendingExternalPath
        pendingExternalPath = null
        val returnedUri = result.data?.data
        when {
            returnedUri != null -> loadUri(returnedUri)
            result.resultCode == Activity.RESULT_OK && savedPath != null -> {
                val f = File(savedPath)
                if (f.exists() && f.length() > 0L) {
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
                    loadUri(uri)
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

    fun launchExternalEditor() {
        val src = sourceBitmap ?: return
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

    // Oriented uncropped base bitmap for the interactive Crop & Straighten view (no premature recycling!)
    LaunchedEffect(sourceBitmap, maskBitmap, editState.bg, editState.rotationDeg, editState.straightenDeg, editState.flipHorizontal, editState.flipVertical) {
        val src = sourceBitmap ?: return@LaunchedEffect
        val base = withContext(Dispatchers.Default) {
            PhotoProcessor.renderOrientedBase(src, maskBitmap, editState)
        }
        cropBaseBitmap = base
    }

    // Safe debounced live preview bitmap (never recycled while Image draws it!)
    LaunchedEffect(sourceBitmap, maskBitmap, editState, targetWmm, targetHmm) {
        val src = sourceBitmap ?: return@LaunchedEffect
        if (editState.sharpness > 0.02f) delay(35L)
        val aspect = if (!editState.cropRect.isFull) {
            val orientW = if (editState.rotationDeg % 180 == 0) src.width else src.height
            val orientH = if (editState.rotationDeg % 180 == 0) src.height else src.width
            ((editState.cropRect.width * orientW) / (editState.cropRect.height * orientH)).coerceIn(0.35f, 2.8f)
        } else {
            (targetWmm / targetHmm).toFloat().coerceIn(0.35f, 2.8f)
        }
        val maxSide = if (editState.sharpness > 0.02f) 560 else 680
        val prevW = if (aspect >= 1f) maxSide else (maxSide * aspect).roundToInt().coerceAtLeast(180)
        val prevH = if (aspect >= 1f) (maxSide / aspect).roundToInt().coerceAtLeast(180) else maxSide
        val rendered = withContext(Dispatchers.Default) {
            PhotoProcessor.renderEdited(src, maskBitmap, editState, prevW, prevH, applyCrop = true, includeLabel = true)
        }
        previewBitmap = rendered
    }

    fun applyCropPreset(preset: CropAspectPreset) {
        cropAspect = preset
        val base = cropBaseBitmap ?: return
        val ratio = preset.ratio ?: return
        val imgAspect = base.width.toFloat() / base.height.toFloat()
        val rect = if (imgAspect > ratio) {
            val normW = (ratio / imgAspect).coerceIn(0.15f, 1f)
            val left = (1f - normW) / 2f
            NormalizedCropRect(left = left, top = 0f, right = left + normW, bottom = 1f)
        } else {
            val normH = (imgAspect / ratio).coerceIn(0.15f, 1f)
            val top = (1f - normH) / 2f
            NormalizedCropRect(left = 0f, top = top, right = 1f, bottom = top + normH)
        }
        commitState(editState.copy(cropRect = rect))
    }

    fun runAutoStraighten() {
        val src = sourceBitmap ?: return
        if (isStraightening) return
        isStraightening = true
        statusMessage = null
        errorMessage = null
        scope.launch {
            runCatching { PhotoProcessor.detectAutoStraightenAngle(src) }
                .onSuccess { angle ->
                    commitState(editState.copy(straightenDeg = angle))
                    statusMessage = if (angle == 0f) "Photo already looks straight." else "Auto-straightened by ${"%.1f".format(Locale.ROOT, angle)}°"
                }
                .onFailure {
                    errorMessage = "Could not detect tilt angle."
                }
            isStraightening = false
        }
    }

    fun selectBackground(bg: PhotoBgPreset) {
        if (bg == PhotoBgPreset.ORIGINAL) {
            bgBrushMode = BgBrushMode.VIEW
            commitState(editState.copy(bg = bg))
            return
        }
        val src = sourceBitmap ?: return
        if (maskBitmap != null) {
            commitState(editState.copy(bg = bg))
            return
        }
        if (isSegmenting) return
        isSegmenting = true
        errorMessage = null
        scope.launch {
            runCatching { PhotoProcessor.buildForegroundMask(src) }
                .onSuccess { mask ->
                    originalMaskBitmap = mask
                    maskBitmap = mask
                    commitState(editState.copy(bg = bg))
                }
                .onFailure {
                    errorMessage = "Background removal failed on this image."
                }
            isSegmenting = false
        }
    }

    fun paintMaskAt(viewNormX: Float, viewNormY: Float) {
        val currentMask = maskBitmap ?: return
        val restore = bgBrushMode == BgBrushMode.RESTORE
        // Invert 90°-step rotation & flips so the brush always hits the exact pixel under the finger
        var mx = viewNormX.coerceIn(0f, 1f)
        var my = viewNormY.coerceIn(0f, 1f)
        when (editState.rotationDeg) {
            90 -> { val ox = mx; mx = my; my = 1f - ox }
            180 -> { mx = 1f - mx; my = 1f - my }
            270 -> { val ox = mx; mx = 1f - my; my = ox }
        }
        if (editState.flipHorizontal) mx = 1f - mx
        if (editState.flipVertical) my = 1f - my
        maskBitmap = PhotoProcessor.paintMaskCircle(currentMask, mx, my, brushRadius, restore)
    }

    fun exportPdf(thenPrint: Boolean) {
        val src = sourceBitmap ?: return
        if (isExporting || sheetLayout.placements.isEmpty()) return
        isExporting = true
        errorMessage = null
        statusMessage = null
        scope.launch {
            runCatching {
                val dpiScale = 300.0 / 25.4
                val pxW = (targetWmm * dpiScale).roundToInt().coerceIn(300, 1800)
                val pxH = (targetHmm * dpiScale).roundToInt().coerceIn(300, 1800)
                val hiRes = withContext(Dispatchers.Default) {
                    PhotoProcessor.renderEdited(src, maskBitmap, editState, pxW, pxH, applyCrop = true, includeLabel = true)
                }
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(Date())
                val cleanSize = sizePreset.label.replace(" ", "_").replace("×", "x").replace("\"", "")
                val fileName = "Photo_${cleanSize}_${copies}x_$stamp.pdf"
                val outFile = File(context.filesDir, "exports/$fileName")
                PhotoProcessor.exportSheetPdf(hiRes, sheetLayout, cutLines, outFile)
                val summary = "${paper.label} • ${sizePreset.label} • $copies copy(s)"
                Triple(outFile, summary, fileName)
            }.onSuccess { (file, summary, name) ->
                if (thenPrint) {
                    onPrintPdf(file, summary)
                } else {
                    onPdfSaved(file, summary)
                    statusMessage = "Saved: $name"
                }
            }.onFailure {
                errorMessage = "Could not create PDF sheet."
            }
            isExporting = false
        }
    }

    AnimatedContent(
        targetState = stage,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "photo-stage",
    ) { currentStage ->
        when (currentStage) {
            // ── STAGE 1: CLEAN MINIMAL PICKER (Gallery + Camera ONLY) ────────────────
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

            // ── STAGE 2: STICKY PREVIEW + SCROLLABLE 4-TAB EDITOR ────────────────────
            StudioStage.EDIT -> {
                Column(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Fixed Top Bar: Change | Undo | Redo | Tab Reset | Sheet
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = { stage = StudioStage.PICK }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                            Text("Change", color = p.textMuted, fontSize = 12.sp)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            TextButton(onClick = ::doUndo, enabled = undoStack.isNotEmpty(), contentPadding = PaddingValues(horizontal = 8.dp)) {
                                Text("↶", color = if (undoStack.isNotEmpty()) p.textPrimary else p.textMuted.copy(alpha = 0.35f), fontSize = 18.sp)
                            }
                            TextButton(onClick = ::doRedo, enabled = redoStack.isNotEmpty(), contentPadding = PaddingValues(horizontal = 8.dp)) {
                                Text("↷", color = if (redoStack.isNotEmpty()) p.textPrimary else p.textMuted.copy(alpha = 0.35f), fontSize = 18.sp)
                            }
                            TextButton(onClick = ::resetCurrentTab, enabled = canResetCurrentTab, contentPadding = PaddingValues(horizontal = 8.dp)) {
                                Text("Reset", color = if (canResetCurrentTab) p.accent1 else p.textMuted.copy(alpha = 0.35f), fontSize = 12.sp)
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

                    // STICKY Live Preview Card (always visible even while dragging Sharpness!)
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (activeTool == EditTool.CROP && cropBaseBitmap != null) {
                                val base = cropBaseBitmap!!
                                val baseAspect = (base.width.toFloat() / base.height.toFloat()).coerceIn(0.45f, 2.0f)
                                InteractiveCropView(
                                    bitmap = base,
                                    cropRect = editState.cropRect,
                                    onDragStart = { pushUndo(editState) },
                                    onCropChange = { editState = editState.copy(cropRect = it) },
                                    modifier = Modifier.height(235.dp).aspectRatio(baseAspect),
                                )
                            } else if (activeTool == EditTool.BG && bgBrushMode != BgBrushMode.VIEW && sourceBitmap != null && maskBitmap != null) {
                                // Show full portrait for accurate face/hair Restore or Erase brush painting
                                val base = cropBaseBitmap ?: sourceBitmap!!
                                val baseAspect = (base.width.toFloat() / base.height.toFloat()).coerceIn(0.45f, 2.0f)
                                Box(
                                    modifier = Modifier
                                        .height(235.dp)
                                        .aspectRatio(baseAspect)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color.White)
                                        .border(1.5.dp, p.accent1, RoundedCornerShape(10.dp))
                                        .pointerInput(bgBrushMode, brushRadius) {
                                            detectDragGestures(
                                                onDragStart = { pos ->
                                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                                    val h = size.height.toFloat().coerceAtLeast(1f)
                                                    paintMaskAt(pos.x / w, pos.y / h)
                                                },
                                                onDrag = { change, _ ->
                                                    change.consume()
                                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                                    val h = size.height.toFloat().coerceAtLeast(1f)
                                                    paintMaskAt(change.position.x / w, change.position.y / h)
                                                },
                                            )
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Image(
                                        bitmap = remember(base) { base.asImageBitmap() },
                                        contentDescription = "Mask touch-up preview",
                                        contentScale = ContentScale.FillBounds,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            } else {
                                val prev = previewBitmap
                                val aspect = if (prev != null) (prev.width.toFloat() / prev.height.toFloat()).coerceIn(0.45f, 2.0f) else (targetWmm / targetHmm).toFloat()
                                Box(
                                    modifier = Modifier
                                        .height(235.dp)
                                        .aspectRatio(aspect)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color.White)
                                        .border(1.dp, p.glassBorder, RoundedCornerShape(10.dp)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    prev?.let { bmp ->
                                        Image(
                                            bitmap = remember(bmp) { bmp.asImageBitmap() },
                                            contentDescription = "Edited photo preview",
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
                    }

                    // 4 Minimal tool tabs: Crop | BG | Adjust | Text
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

                    // Scrollable Controls Area ONLY (preview stays fixed above!)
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
                                                    applyCropPreset(preset)
                                                }
                                            }
                                        }
                                        // Angle / Straighten + Auto Straight
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text("Angle  ${"%.1f".format(Locale.ROOT, editState.straightenDeg)}°", color = p.textMuted, fontSize = 11.sp)
                                            ChipPill(if (isStraightening) "Detecting…" else "Auto Straight", false) {
                                                runAutoStraighten()
                                            }
                                        }
                                        Slider(
                                            value = editState.straightenDeg,
                                            onValueChange = {
                                                if (sliderStartSnapshot == null) sliderStartSnapshot = editState
                                                editState = editState.copy(straightenDeg = it)
                                            },
                                            onValueChangeFinished = {
                                                sliderStartSnapshot?.let(::pushUndo)
                                                sliderStartSnapshot = null
                                            },
                                            valueRange = -45f..45f,
                                            colors = SliderDefaults.colors(thumbColor = p.accent1, activeTrackColor = p.accent1),
                                        )
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            ChipPill("Rotate 90°", false, Modifier.weight(1f)) {
                                                commitState(editState.copy(rotationDeg = (editState.rotationDeg + 90) % 360, cropRect = NormalizedCropRect()))
                                            }
                                            ChipPill("Flip H", editState.flipHorizontal, Modifier.weight(1f)) {
                                                commitState(editState.copy(flipHorizontal = !editState.flipHorizontal))
                                            }
                                            ChipPill("Flip V", editState.flipVertical, Modifier.weight(1f)) {
                                                commitState(editState.copy(flipVertical = !editState.flipVertical))
                                            }
                                            ChipPill("Full", editState.cropRect.isFull, Modifier.weight(1f)) {
                                                cropAspect = CropAspectPreset.FREE
                                                commitState(editState.copy(cropRect = NormalizedCropRect()))
                                            }
                                        }
                                    }

                                    EditTool.BG -> {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            PhotoBgPreset.entries.forEach { bg ->
                                                val selected = editState.bg == bg
                                                Column(
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .clickable { selectBackground(bg) }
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

                                        if (maskBitmap != null && editState.bg != PhotoBgPreset.ORIGINAL) {
                                            Text("Face distorted? Paint with Restore to recover original pixels.", color = p.textMuted, fontSize = 11.sp)
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                BgBrushMode.entries.forEach { mode ->
                                                    ChipPill(mode.label, bgBrushMode == mode, Modifier.weight(1f)) {
                                                        bgBrushMode = mode
                                                    }
                                                }
                                            }
                                            if (bgBrushMode != BgBrushMode.VIEW) {
                                                MinimalSlider("Brush Size", brushRadius, 0.02f..0.16f, { brushRadius = it })
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    maskBitmap = originalMaskBitmap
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
                                        Text("Filters", color = p.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                        Row(
                                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            PhotoFilterPreset.entries.forEach { f ->
                                                ChipPill(f.label, editState.filter == f) {
                                                    commitState(editState.copy(filter = f))
                                                }
                                            }
                                        }
                                        UndoableSlider("Exposure", editState.exposure, -0.5f..0.5f, {
                                            if (sliderStartSnapshot == null) sliderStartSnapshot = editState
                                            editState = editState.copy(exposure = it)
                                        }) {
                                            sliderStartSnapshot?.let(::pushUndo); sliderStartSnapshot = null
                                        }
                                        UndoableSlider("Brightness", editState.brightness, -0.4f..0.4f, {
                                            if (sliderStartSnapshot == null) sliderStartSnapshot = editState
                                            editState = editState.copy(brightness = it)
                                        }) {
                                            sliderStartSnapshot?.let(::pushUndo); sliderStartSnapshot = null
                                        }
                                        UndoableSlider("Contrast", editState.contrast, 0.65f..1.55f, {
                                            if (sliderStartSnapshot == null) sliderStartSnapshot = editState
                                            editState = editState.copy(contrast = it)
                                        }) {
                                            sliderStartSnapshot?.let(::pushUndo); sliderStartSnapshot = null
                                        }
                                        UndoableSlider("Shadows", editState.shadows, 0f..1f, {
                                            if (sliderStartSnapshot == null) sliderStartSnapshot = editState
                                            editState = editState.copy(shadows = it)
                                        }) {
                                            sliderStartSnapshot?.let(::pushUndo); sliderStartSnapshot = null
                                        }
                                        UndoableSlider("Saturation", editState.saturation, 0f..1.8f, {
                                            if (sliderStartSnapshot == null) sliderStartSnapshot = editState
                                            editState = editState.copy(saturation = it)
                                        }) {
                                            sliderStartSnapshot?.let(::pushUndo); sliderStartSnapshot = null
                                        }
                                        UndoableSlider("Warmth", editState.warmth, -1f..1f, {
                                            if (sliderStartSnapshot == null) sliderStartSnapshot = editState
                                            editState = editState.copy(warmth = it)
                                        }) {
                                            sliderStartSnapshot?.let(::pushUndo); sliderStartSnapshot = null
                                        }
                                        UndoableSlider("Tint", editState.tint, -1f..1f, {
                                            if (sliderStartSnapshot == null) sliderStartSnapshot = editState
                                            editState = editState.copy(tint = it)
                                        }) {
                                            sliderStartSnapshot?.let(::pushUndo); sliderStartSnapshot = null
                                        }
                                        UndoableSlider("Sharpness", editState.sharpness, 0f..1f, {
                                            if (sliderStartSnapshot == null) sliderStartSnapshot = editState
                                            editState = editState.copy(sharpness = it)
                                        }) {
                                            sliderStartSnapshot?.let(::pushUndo); sliderStartSnapshot = null
                                        }
                                    }

                                    EditTool.TEXT -> {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().clickable { commitState(editState.copy(showLabelStrip = !editState.showLabelStrip)) },
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text("Name & Date Strip", color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                                Text("Overlay keeps full photo height", color = p.textMuted, fontSize = 11.sp)
                                            }
                                            Switch(checked = editState.showLabelStrip, onCheckedChange = { commitState(editState.copy(showLabelStrip = it)) })
                                        }
                                        if (editState.showLabelStrip) {
                                            OutlinedTextField(
                                                value = editState.labelName,
                                                onValueChange = { editState = editState.copy(labelName = it.take(32)) },
                                                label = { Text("Name") },
                                                placeholder = { Text("RAHUL SHARMA") },
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                            OutlinedTextField(
                                                value = editState.labelDate,
                                                onValueChange = { editState = editState.copy(labelDate = it.take(28)) },
                                                label = { Text("DOB / Date") },
                                                placeholder = { Text("DOB: 12/05/2004") },
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                TextStripMode.entries.forEach { m ->
                                                    ChipPill(m.label, editState.labelMode == m, Modifier.weight(1f)) {
                                                        commitState(editState.copy(labelMode = m))
                                                    }
                                                }
                                            }
                                            Text("Strip Color", color = p.textMuted, fontSize = 11.sp)
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                TextBgPreset.entries.forEach { bg ->
                                                    ChipPill(bg.label, editState.labelBg == bg, Modifier.weight(1f)) {
                                                        commitState(editState.copy(labelBg = bg))
                                                    }
                                                }
                                            }
                                            Text("Text Color", color = p.textMuted, fontSize = 11.sp)
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                TextColorPreset.entries.forEach { tc ->
                                                    ChipPill(tc.label, editState.labelTextColor == tc, Modifier.weight(1f)) {
                                                        commitState(editState.copy(labelTextColor = tc))
                                                    }
                                                }
                                            }
                                            UndoableSlider("Opacity", editState.labelOpacity, 0.35f..1f, {
                                                if (sliderStartSnapshot == null) sliderStartSnapshot = editState
                                                editState = editState.copy(labelOpacity = it)
                                            }) {
                                                sliderStartSnapshot?.let(::pushUndo); sliderStartSnapshot = null
                                            }
                                            UndoableSlider("Strip Height", editState.labelHeightFactor, 0.7f..1.45f, {
                                                if (sliderStartSnapshot == null) sliderStartSnapshot = editState
                                                editState = editState.copy(labelHeightFactor = it)
                                            }) {
                                                sliderStartSnapshot?.let(::pushUndo); sliderStartSnapshot = null
                                            }
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                LabelSizePreset.entries.forEach { sz ->
                                                    ChipPill(sz.label, editState.labelSize == sz, Modifier.weight(1f)) {
                                                        commitState(editState.copy(labelSize = sz))
                                                    }
                                                }
                                            }
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                ChipPill("UPPER", editState.labelUppercase, Modifier.weight(1f)) {
                                                    commitState(editState.copy(labelUppercase = !editState.labelUppercase))
                                                }
                                                ChipPill("Bold", editState.labelBold, Modifier.weight(1f)) {
                                                    commitState(editState.copy(labelBold = !editState.labelBold))
                                                }
                                                ChipPill("Line", editState.labelDivider, Modifier.weight(1f)) {
                                                    commitState(editState.copy(labelDivider = !editState.labelDivider))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // External Editing Apps card inside Crop tab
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

            // ── STAGE 3: SHEET LAYOUT (Starts from Top-Left Corner!) ─────────────────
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
                            Text("${sheetLayout.placements.size} / ${sheetLayout.maxPerSheet}", color = p.accent1, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }

                    item {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                val sheetAspect = (sheetLayout.paperWidthMm / sheetLayout.paperHeightMm).toFloat()
                                val bmp = previewBitmap
                                Canvas(
                                    modifier = Modifier
                                        .height(225.dp)
                                        .aspectRatio(sheetAspect)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color.White),
                                ) {
                                    val sx = size.width / sheetLayout.paperWidthMm.toFloat()
                                    val sy = size.height / sheetLayout.paperHeightMm.toFloat()
                                    sheetLayout.placements.forEach { r ->
                                        val left = (r.x * sx).toFloat()
                                        val top = (r.y * sy).toFloat()
                                        val w = (r.width * sx).toFloat()
                                        val h = (r.height * sy).toFloat()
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
                                        if (cutLines) {
                                            drawRect(Color(0xFF6B7280), Offset(left, top), Size(w, h), style = Stroke(width = 1.2f))
                                        }
                                    }
                                }
                                Text(
                                    text = "${paper.label} • ${targetWmm.roundToInt()}×${targetHmm.roundToInt()} mm • Top-left start",
                                    color = p.textMuted,
                                    fontSize = 11.sp,
                                )
                            }
                        }
                    }

                    item {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("Paper", color = p.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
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
                                            val fit = PhotoSheetLayout.compute(paper, preset.widthMm, preset.heightMm, 999, gapMm)
                                            copies = when (preset) {
                                                PhotoSizePreset.POSTCARD -> minOf(2, fit.maxPerSheet.coerceAtLeast(1))
                                                else -> minOf(copies, fit.maxPerSheet.coerceAtLeast(1)).coerceAtLeast(1)
                                            }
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

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text("Copies", color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        ChipPill("−", false) { copies = (copies - 1).coerceAtLeast(1) }
                                        Text(copies.toString(), color = p.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(24.dp), textAlign = TextAlign.Center)
                                        ChipPill("+", false) { copies = (copies + 1).coerceAtMost(sheetLayout.maxPerSheet.coerceAtLeast(1)) }
                                        ChipPill("Max", copies == sheetLayout.maxPerSheet) { copies = sheetLayout.maxPerSheet.coerceAtLeast(1) }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text("Gap", color = p.textMuted, fontSize = 12.sp)
                                        listOf(0.0, 2.0, 4.0).forEach { g ->
                                            ChipPill("${g.toInt()}mm", gapMm == g) { gapMm = g }
                                        }
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text("Cut lines", color = p.textMuted, fontSize = 12.sp)
                                        Switch(checked = cutLines, onCheckedChange = { cutLines = it })
                                    }
                                }
                            }
                        }
                    }

                    statusMessage?.let { msg -> item { Text(msg, color = p.success, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp)) } }
                    errorMessage?.let { msg -> item { Text(msg, color = p.error, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp)) } }

                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { exportPdf(thenPrint = false) },
                                enabled = !isExporting && sheetLayout.placements.isNotEmpty(),
                                modifier = Modifier.weight(1f).height(50.dp),
                                shape = RoundedCornerShape(16.dp),
                            ) {
                                Text("Save PDF", color = p.textPrimary, fontWeight = FontWeight.SemiBold)
                            }
                            Button(
                                onClick = { exportPdf(thenPrint = true) },
                                enabled = !isExporting && sheetLayout.placements.isNotEmpty(),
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
}

@Composable
private fun InteractiveCropView(
    bitmap: Bitmap,
    cropRect: NormalizedCropRect,
    onDragStart: () -> Unit,
    onCropChange: (NormalizedCropRect) -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestCrop by rememberUpdatedState(cropRect)
    val latestOnStart by rememberUpdatedState(onDragStart)
    val latestOnChange by rememberUpdatedState(onCropChange)
    var dragMode by remember { mutableStateOf(DragMode.NONE) }

    Box(modifier = modifier.clip(RoundedCornerShape(8.dp)).background(Color.Black)) {
        Image(
            bitmap = remember(bitmap) { bitmap.asImageBitmap() },
            contentDescription = "Crop preview",
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize(),
        )
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    val touchRadius = 64f
                    val minSize = 0.14f
                    detectDragGestures(
                        onDragStart = { start ->
                            val c = latestCrop
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            val l = c.left * w
                            val t = c.top * h
                            val r = c.right * w
                            val b = c.bottom * h
                            dragMode = when {
                                hypot(start.x - l, start.y - t) <= touchRadius -> DragMode.TL
                                hypot(start.x - r, start.y - t) <= touchRadius -> DragMode.TR
                                hypot(start.x - l, start.y - b) <= touchRadius -> DragMode.BL
                                hypot(start.x - r, start.y - b) <= touchRadius -> DragMode.BR
                                start.x in l..r && start.y in t..b -> DragMode.MOVE
                                else -> DragMode.NONE
                            }
                            if (dragMode != DragMode.NONE) latestOnStart()
                        },
                        onDragEnd = { dragMode = DragMode.NONE },
                        onDragCancel = { dragMode = DragMode.NONE },
                        onDrag = { change, drag ->
                            if (dragMode == DragMode.NONE) return@detectDragGestures
                            change.consume()
                            val c = latestCrop
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            val dx = drag.x / w
                            val dy = drag.y / h
                            val next = when (dragMode) {
                                DragMode.TL -> c.copy(left = (c.left + dx).coerceIn(0f, c.right - minSize), top = (c.top + dy).coerceIn(0f, c.bottom - minSize))
                                DragMode.TR -> c.copy(right = (c.right + dx).coerceIn(c.left + minSize, 1f), top = (c.top + dy).coerceIn(0f, c.bottom - minSize))
                                DragMode.BL -> c.copy(left = (c.left + dx).coerceIn(0f, c.right - minSize), bottom = (c.bottom + dy).coerceIn(c.top + minSize, 1f))
                                DragMode.BR -> c.copy(right = (c.right + dx).coerceIn(c.left + minSize, 1f), bottom = (c.bottom + dy).coerceIn(c.top + minSize, 1f))
                                DragMode.MOVE -> {
                                    val cw = c.width; val ch = c.height
                                    val nl = (c.left + dx).coerceIn(0f, 1f - cw)
                                    val nt = (c.top + dy).coerceIn(0f, 1f - ch)
                                    NormalizedCropRect(nl, nt, nl + cw, nt + ch)
                                }
                                DragMode.NONE -> c
                            }
                            latestOnChange(next)
                        },
                    )
                },
        ) {
            val l = cropRect.left * size.width
            val t = cropRect.top * size.height
            val r = cropRect.right * size.width
            val b = cropRect.bottom * size.height
            val cw = r - l
            val ch = b - t
            val dim = Color.Black.copy(alpha = 0.52f)

            drawRect(dim, Offset.Zero, Size(size.width, t))
            drawRect(dim, Offset(0f, b), Size(size.width, size.height - b))
            drawRect(dim, Offset(0f, t), Size(l, ch))
            drawRect(dim, Offset(r, t), Size(size.width - r, ch))

            drawRect(Color.White.copy(alpha = 0.9f), Offset(l, t), Size(cw, ch), style = Stroke(width = 2.5f))
            val guideColor = Color.White.copy(alpha = 0.35f)
            drawLine(guideColor, Offset(l + cw / 3f, t), Offset(l + cw / 3f, b), strokeWidth = 1f)
            drawLine(guideColor, Offset(l + cw * 2f / 3f, t), Offset(l + cw * 2f / 3f, b), strokeWidth = 1f)
            drawLine(guideColor, Offset(l, t + ch / 3f), Offset(r, t + ch / 3f), strokeWidth = 1f)
            drawLine(guideColor, Offset(l, t + ch * 2f / 3f), Offset(r, t + ch * 2f / 3f), strokeWidth = 1f)

            val arm = 22f
            val thick = 6f
            listOf(
                Offset(l, t) to Pair(Offset(arm, 0f), Offset(0f, arm)),
                Offset(r, t) to Pair(Offset(-arm, 0f), Offset(0f, arm)),
                Offset(l, b) to Pair(Offset(arm, 0f), Offset(0f, -arm)),
                Offset(r, b) to Pair(Offset(-arm, 0f), Offset(0f, -arm)),
            ).forEach { (corner, dirs) ->
                drawLine(Color.White, corner, corner + dirs.first, strokeWidth = thick)
                drawLine(Color.White, corner, corner + dirs.second, strokeWidth = thick)
            }
        }
    }
}

@Composable
private fun ChipPill(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val p = LocalPrintBookPalette.current
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(if (selected) p.accent1.copy(alpha = 0.22f) else p.surfaceElevated)
            .border(1.dp, if (selected) p.accent1 else p.glassBorder, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) p.textPrimary else p.textMuted,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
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
            Text("%.2f".format(Locale.ROOT, value), color = p.textPrimary, fontSize = 11.sp)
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
    onFinished: () -> Unit,
) {
    val p = LocalPrintBookPalette.current
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = p.textMuted, fontSize = 11.sp)
            Text("%.2f".format(Locale.ROOT, value), color = p.textPrimary, fontSize = 11.sp)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            onValueChangeFinished = onFinished,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = p.accent1, activeTrackColor = p.accent1),
        )
    }
}
