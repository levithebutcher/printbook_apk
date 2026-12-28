package io.github.zsozso01.platen.ui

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
import androidx.compose.runtime.mutableIntStateOf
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
import io.github.zsozso01.platen.ui.theme.LocalPrintBookPalette
import kotlinx.coroutines.Dispatchers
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

/**
 * Minimal offline Person Photo & Print Sheet Studio (Photo tab — Phase 2):
 * - 4 clean tools: Crop | BG | Adjust (Filters + rich sliders) | Text (optional Name & DOB strip)
 * - RememberSaveable camera path so System Camera photos reliably return even after recreation
 * - Top-left corner sheet packing to avoid wasting expensive photo paper on 1–2 photos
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
    var maskBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var editState by remember { mutableStateOf(PhotoEditState()) }
    var cropBaseBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isSegmenting by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // Survives Activity pause/recreation while the phone's System Camera is open
    var pendingCameraPath by rememberSaveable { mutableStateOf<String?>(null) }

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
        if (sheetLayout.maxPerSheet in 1 until copies) {
            copies = sheetLayout.maxPerSheet
        }
    }

    fun loadUri(uri: Uri) {
        errorMessage = null
        statusMessage = null
        scope.launch {
            runCatching { PhotoProcessor.decodeUpright(context, uri, maxDimension = 1800) }
                .onSuccess { bmp ->
                    sourceBitmap?.recycle()
                    maskBitmap?.recycle()
                    sourceBitmap = bmp
                    maskBitmap = null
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

    // Regenerate oriented uncropped bitmap for the interactive Crop tool
    LaunchedEffect(sourceBitmap, maskBitmap, editState.bg, editState.rotationDeg, editState.flipHorizontal) {
        val src = sourceBitmap ?: return@LaunchedEffect
        val base = withContext(Dispatchers.Default) {
            PhotoProcessor.renderOrientedBase(src, maskBitmap, editState)
        }
        val old = cropBaseBitmap
        cropBaseBitmap = base
        if (old != null && old !== base && old !== sourceBitmap) old.recycle()
    }

    // Regenerate cropped + filtered + labeled preview bitmap
    LaunchedEffect(sourceBitmap, maskBitmap, editState, targetWmm, targetHmm) {
        val src = sourceBitmap ?: return@LaunchedEffect
        val aspect = if (!editState.cropRect.isFull) {
            val orientW = if (editState.rotationDeg % 180 == 0) src.width else src.height
            val orientH = if (editState.rotationDeg % 180 == 0) src.height else src.width
            ((editState.cropRect.width * orientW) / (editState.cropRect.height * orientH)).coerceIn(0.35f, 2.8f)
        } else {
            (targetWmm / targetHmm).toFloat().coerceIn(0.35f, 2.8f)
        }
        val prevW = if (aspect >= 1f) 720 else (720 * aspect).roundToInt().coerceAtLeast(180)
        val prevH = if (aspect >= 1f) (720 / aspect).roundToInt().coerceAtLeast(180) else 720
        val rendered = withContext(Dispatchers.Default) {
            PhotoProcessor.renderEdited(src, maskBitmap, editState, prevW, prevH, applyCrop = true, includeLabel = true)
        }
        val old = previewBitmap
        previewBitmap = rendered
        if (old != null && old !== rendered) old.recycle()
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
        editState = editState.copy(cropRect = rect)
    }

    fun selectBackground(bg: PhotoBgPreset) {
        if (bg == PhotoBgPreset.ORIGINAL) {
            editState = editState.copy(bg = bg)
            return
        }
        val src = sourceBitmap ?: return
        if (maskBitmap != null) {
            editState = editState.copy(bg = bg)
            return
        }
        if (isSegmenting) return
        isSegmenting = true
        errorMessage = null
        scope.launch {
            runCatching { PhotoProcessor.buildForegroundMask(src) }
                .onSuccess { mask ->
                    maskBitmap = mask
                    editState = editState.copy(bg = bg)
                }
                .onFailure {
                    errorMessage = "Background removal failed on this image."
                }
            isSegmenting = false
        }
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
                try {
                    PhotoProcessor.exportSheetPdf(hiRes, sheetLayout, cutLines, outFile)
                } finally {
                    hiRes.recycle()
                }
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

            // ── STAGE 2: 4-TAB PHOTO EDITOR (Crop | BG | Adjust | Text) ──────────────
            StudioStage.EDIT -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 110.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Top bar with Change | Reset | Sheet
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(onClick = { stage = StudioStage.PICK }) {
                                Text("Change", color = p.textMuted, fontSize = 13.sp)
                            }
                            TextButton(
                                onClick = {
                                    cropAspect = CropAspectPreset.FREE
                                    editState = PhotoEditState()
                                },
                                enabled = !editState.isDefault,
                            ) {
                                Text(
                                    "Reset",
                                    color = if (!editState.isDefault) p.accent1 else p.textMuted.copy(alpha = 0.4f),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            Button(
                                onClick = { stage = StudioStage.SHEET },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = p.accent1),
                            ) {
                                Text("Sheet", color = if (p.isLight) Color.White else Color(0xFF081018), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    // Live Canvas (Interactive 4-corner Crop box when on Crop tab; final preview otherwise)
                    item {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (activeTool == EditTool.CROP && cropBaseBitmap != null) {
                                    val base = cropBaseBitmap!!
                                    val baseAspect = (base.width.toFloat() / base.height.toFloat()).coerceIn(0.45f, 2.0f)
                                    InteractiveCropView(
                                        bitmap = base,
                                        cropRect = editState.cropRect,
                                        onCropChange = { editState = editState.copy(cropRect = it) },
                                        modifier = Modifier.height(270.dp).aspectRatio(baseAspect),
                                    )
                                } else {
                                    val prev = previewBitmap
                                    val aspect = if (prev != null) (prev.width.toFloat() / prev.height.toFloat()).coerceIn(0.45f, 2.0f) else (targetWmm / targetHmm).toFloat()
                                    Box(
                                        modifier = Modifier
                                            .height(270.dp)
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
                                        if (isSegmenting) {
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
                    }

                    errorMessage?.let { msg ->
                        item { Text(msg, color = p.error, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp)) }
                    }

                    // 4 Minimal tool tabs: Crop | BG | Adjust | Text
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            EditTool.entries.forEach { tool ->
                                val selected = tool == activeTool
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(CircleShape)
                                        .background(if (selected) p.accent1.copy(alpha = 0.22f) else p.glassCard)
                                        .border(1.dp, if (selected) p.accent1 else p.glassBorder, CircleShape)
                                        .clickable { activeTool = tool }
                                        .padding(vertical = 9.dp),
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
                    }

                    // Tool control card
                    item {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                when (activeTool) {
                                    EditTool.CROP -> {
                                        Text("Drag corners to crop or drag box to move", color = p.textMuted, fontSize = 11.sp)
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            CropAspectPreset.entries.forEach { preset ->
                                                ChipPill(preset.label, cropAspect == preset, Modifier.weight(1f)) {
                                                    applyCropPreset(preset)
                                                }
                                            }
                                        }
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            ChipPill("Rotate 90°", false, Modifier.weight(1f)) {
                                                editState = editState.copy(
                                                    rotationDeg = (editState.rotationDeg + 90) % 360,
                                                    cropRect = NormalizedCropRect(),
                                                )
                                            }
                                            ChipPill("Flip", editState.flipHorizontal, Modifier.weight(1f)) {
                                                editState = editState.copy(flipHorizontal = !editState.flipHorizontal)
                                            }
                                            ChipPill("Full", editState.cropRect.isFull, Modifier.weight(1f)) {
                                                cropAspect = CropAspectPreset.FREE
                                                editState = editState.copy(cropRect = NormalizedCropRect())
                                            }
                                        }
                                    }

                                    EditTool.BG -> {
                                        Text("Tap a color to remove background on-device", color = p.textMuted, fontSize = 11.sp)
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
                                                            .size(38.dp)
                                                            .clip(CircleShape)
                                                            .background(bg.swatch ?: p.surfaceElevated)
                                                            .border(
                                                                width = if (selected) 2.dp else 1.dp,
                                                                color = if (selected) p.accent1 else p.glassBorder,
                                                                shape = CircleShape,
                                                            ),
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        if (bg.swatch == null) {
                                                            Text("Raw", color = p.textMuted, fontSize = 10.sp)
                                                        }
                                                    }
                                                    Text(bg.label, color = if (selected) p.textPrimary else p.textMuted, fontSize = 11.sp)
                                                }
                                            }
                                        }
                                    }

                                    EditTool.ADJUST -> {
                                        // Merged Filter Presets on top
                                        Text("Filters", color = p.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                        Row(
                                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            PhotoFilterPreset.entries.forEach { f ->
                                                ChipPill(f.label, editState.filter == f) {
                                                    editState = editState.copy(filter = f)
                                                }
                                            }
                                        }
                                        // Rich Color & Tone Sliders (no Reset button inside Adjust)
                                        MinimalSlider("Exposure", editState.exposure, -0.5f..0.5f) { editState = editState.copy(exposure = it) }
                                        MinimalSlider("Brightness", editState.brightness, -0.4f..0.4f) { editState = editState.copy(brightness = it) }
                                        MinimalSlider("Contrast", editState.contrast, 0.65f..1.55f) { editState = editState.copy(contrast = it) }
                                        MinimalSlider("Shadows", editState.shadows, 0f..1f) { editState = editState.copy(shadows = it) }
                                        MinimalSlider("Saturation", editState.saturation, 0f..1.8f) { editState = editState.copy(saturation = it) }
                                        MinimalSlider("Warmth", editState.warmth, -1f..1f) { editState = editState.copy(warmth = it) }
                                        MinimalSlider("Tint", editState.tint, -1f..1f) { editState = editState.copy(tint = it) }
                                        MinimalSlider("Sharpness", editState.sharpness, 0f..1f) { editState = editState.copy(sharpness = it) }
                                    }

                                    EditTool.TEXT -> {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().clickable { editState = editState.copy(showLabelStrip = !editState.showLabelStrip) },
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text("Name & Date Strip", color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                                Text("Optional white strip at bottom (for exam forms)", color = p.textMuted, fontSize = 11.sp)
                                            }
                                            Switch(checked = editState.showLabelStrip, onCheckedChange = { editState = editState.copy(showLabelStrip = it) })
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
                                                LabelSizePreset.entries.forEach { sz ->
                                                    ChipPill(sz.label, editState.labelSize == sz, Modifier.weight(1f)) {
                                                        editState = editState.copy(labelSize = sz)
                                                    }
                                                }
                                            }
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                ChipPill("UPPERCASE", editState.labelUppercase, Modifier.weight(1f)) {
                                                    editState = editState.copy(labelUppercase = !editState.labelUppercase)
                                                }
                                                ChipPill("Bold", editState.labelBold, Modifier.weight(1f)) {
                                                    editState = editState.copy(labelBold = !editState.labelBold)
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

                    // Live Top-Left Sheet Preview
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
                                        drawRect(
                                            color = Color(0xFFE5E7EB),
                                            topLeft = Offset(left, top),
                                            size = Size(w, h),
                                        )
                                        if (bmp != null) {
                                            if (r.rotated) {
                                                rotate(
                                                    degrees = 90f,
                                                    pivot = Offset(left + w / 2f, top + h / 2f),
                                                ) {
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
                                            drawRect(
                                                color = Color(0xFF6B7280),
                                                topLeft = Offset(left, top),
                                                size = Size(w, h),
                                                style = Stroke(width = 1.2f),
                                            )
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

                    // Paper, Size, Copies, Gap, Cut lines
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

                    statusMessage?.let { msg ->
                        item { Text(msg, color = p.success, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp)) }
                    }
                    errorMessage?.let { msg ->
                        item { Text(msg, color = p.error, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp)) }
                    }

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

/** Interactive manual 4-corner crop view with dimmed outer mask and rule-of-thirds guides. */
@Composable
private fun InteractiveCropView(
    bitmap: Bitmap,
    cropRect: NormalizedCropRect,
    onCropChange: (NormalizedCropRect) -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestCrop by rememberUpdatedState(cropRect)
    val latestOnChange by rememberUpdatedState(onCropChange)
    var dragMode by remember { mutableStateOf(DragMode.NONE) }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black),
    ) {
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
                                DragMode.TL -> c.copy(
                                    left = (c.left + dx).coerceIn(0f, c.right - minSize),
                                    top = (c.top + dy).coerceIn(0f, c.bottom - minSize),
                                )
                                DragMode.TR -> c.copy(
                                    right = (c.right + dx).coerceIn(c.left + minSize, 1f),
                                    top = (c.top + dy).coerceIn(0f, c.bottom - minSize),
                                )
                                DragMode.BL -> c.copy(
                                    left = (c.left + dx).coerceIn(0f, c.right - minSize),
                                    bottom = (c.bottom + dy).coerceIn(c.top + minSize, 1f),
                                )
                                DragMode.BR -> c.copy(
                                    right = (c.right + dx).coerceIn(c.left + minSize, 1f),
                                    bottom = (c.bottom + dy).coerceIn(c.top + minSize, 1f),
                                )
                                DragMode.MOVE -> {
                                    val cw = c.width
                                    val ch = c.height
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

            // Outer dimmed bars
            drawRect(dim, Offset.Zero, Size(size.width, t))
            drawRect(dim, Offset(0f, b), Size(size.width, size.height - b))
            drawRect(dim, Offset(0f, t), Size(l, ch))
            drawRect(dim, Offset(r, t), Size(size.width - r, ch))

            // Crop border + subtle rule-of-thirds grid
            drawRect(Color.White.copy(alpha = 0.9f), Offset(l, t), Size(cw, ch), style = Stroke(width = 2.5f))
            val guideColor = Color.White.copy(alpha = 0.35f)
            drawLine(guideColor, Offset(l + cw / 3f, t), Offset(l + cw / 3f, b), strokeWidth = 1f)
            drawLine(guideColor, Offset(l + cw * 2f / 3f, t), Offset(l + cw * 2f / 3f, b), strokeWidth = 1f)
            drawLine(guideColor, Offset(l, t + ch / 3f), Offset(r, t + ch / 3f), strokeWidth = 1f)
            drawLine(guideColor, Offset(l, t + ch * 2f / 3f), Offset(r, t + ch * 2f / 3f), strokeWidth = 1f)

            // Bold corner handles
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
            .padding(horizontal = 12.dp, vertical = 7.dp),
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
