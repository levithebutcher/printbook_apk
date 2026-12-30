package io.github.levithebutcher.printbook.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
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
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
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
import io.github.levithebutcher.printbook.idcard.IdArrangeMode
import io.github.levithebutcher.printbook.idcard.IdCardProcessor
import io.github.levithebutcher.printbook.idcard.IdCardSizePreset
import io.github.levithebutcher.printbook.idcard.IdCleanupFilter
import io.github.levithebutcher.printbook.idcard.IdDetectKind
import io.github.levithebutcher.printbook.idcard.IdPaperOrientation
import io.github.levithebutcher.printbook.idcard.IdPaperPreset
import io.github.levithebutcher.printbook.idcard.IdSheetLayout
import io.github.levithebutcher.printbook.idcard.IdSheetLayoutResult
import io.github.levithebutcher.printbook.idcard.IdSide
import io.github.levithebutcher.printbook.idcard.IdSourceKind
import io.github.levithebutcher.printbook.idcard.NormPoint
import io.github.levithebutcher.printbook.idcard.NormalizedQuad
import io.github.levithebutcher.printbook.photo.CutGuideStyle
import io.github.levithebutcher.printbook.photo.LocalExportStorage
import io.github.levithebutcher.printbook.photo.PhotoBorderStyle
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
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

private data class PendingCropSession(
    val side: IdSide,
    val source: Bitmap,
    val initialQuad: NormalizedQuad,
)

/**
 * Phase 3 (Polished) — Offline ID Card Studio:
 * - Single interchangeable `(File)` / `(Cam)` pill next to title (OTG-style; toggle only, never launches)
 * - Clean `Front` & `Back` cards (tapping launches currently selected source) + `Print an Existing ID PDF`
 * - Direct to Studio after pick/capture with automatic e-Aadhaar split & single-card perspective crop
 * - Sticky live exact-mm preview (no overlay Zoom button) + tap-to-fullscreen pinch-zoom (double-tap reset)
 * - Scanner-style Crop tool: darkened mask, 4 corners + 4 edge midpoints, thirds grid, real magnified loupe
 * - Single-row Paper + Portrait/Landscape toggle, inline Custom size, integer mm sliders, saved prefs
 */
@Composable
fun PrintBookIdStudioTab(
    studio: IdStudioStateHolder,
    onIdPrefsChanged: () -> Unit,
    onPickExistingPdf: () -> Unit,
    onExportSaved: (uri: Uri, fileName: String, summary: String, isPdf: Boolean) -> Unit,
    onPrintTempPdf: (File) -> Unit,
) {
    val p = LocalPrintBookPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var pendingCrop by remember { mutableStateOf<PendingCropSession?>(null) }
    var enhanceOpen by remember { mutableStateOf(false) }
    var layoutOptsOpen by remember { mutableStateOf(false) }
    var showZoomPreview by remember { mutableStateOf(false) }
    var showSavePopup by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }
    var isDetecting by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var pendingCameraPath by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingCameraSide by rememberSaveable { mutableStateOf<String?>(null) }
    var activeGallerySide by rememberSaveable { mutableStateOf("FRONT") }

    LaunchedEffect(statusMessage) {
        if (statusMessage != null) { delay(2300L); statusMessage = null }
    }
    LaunchedEffect(errorMessage) {
        if (errorMessage != null) { delay(3500L); errorMessage = null }
    }

    LaunchedEffect(
        studio.lastSource,
        studio.filter,
        studio.arrange,
        studio.paper,
        studio.orientation,
        studio.cardSize,
        studio.customW,
        studio.customH,
        studio.pairs,
        studio.gapMm,
        studio.marginMm,
        studio.cutStyle,
        studio.exportDpi,
        studio.watermarkEnabled,
        studio.watermarkText,
    ) {
        onIdPrefsChanged()
    }

    val cardW = if (studio.cardSize == IdCardSizePreset.CUSTOM) {
        studio.customW.toDoubleOrNull()?.coerceIn(30.0, 200.0) ?: 85.6
    } else {
        studio.cardSize.widthMm
    }
    val cardH = if (studio.cardSize == IdCardSizePreset.CUSTOM) {
        studio.customH.toDoubleOrNull()?.coerceIn(20.0, 200.0) ?: 54.0
    } else {
        studio.cardSize.heightMm
    }

    val hasAnyCard = studio.frontFlat != null || studio.backFlat != null
    val hasBothCards = studio.frontFlat != null && studio.backFlat != null

    val layout = remember(
        studio.paper,
        studio.orientation,
        cardW,
        cardH,
        studio.arrange,
        hasBothCards,
        studio.pairs,
        studio.gapMm,
        studio.marginMm,
    ) {
        IdSheetLayout.compute(
            paper = studio.paper,
            cardWidthMm = cardW,
            cardHeightMm = cardH,
            arrange = studio.arrange,
            hasBack = hasBothCards,
            requestedPairs = studio.pairs,
            gapMm = studio.gapMm,
            marginMm = studio.marginMm,
            orientation = studio.orientation,
        )
    }

    LaunchedEffect(layout.maxPairs) {
        if (studio.pairs > layout.maxPairs) studio.pairs = layout.maxPairs
    }

    LaunchedEffect(cardW, cardH) {
        delay(220L)
        val (outW, outH) = IdCardProcessor.cardCropSizeFor(cardW, cardH, dpi = 300)
        studio.frontSource?.let { src ->
            val q = studio.frontQuad
            studio.frontFlat = withContext(Dispatchers.Default) {
                IdCardProcessor.perspectiveCrop(src, q, outputWidth = outW, outputHeight = outH)
            }
        }
        studio.backSource?.let { src ->
            val q = studio.backQuad
            studio.backFlat = withContext(Dispatchers.Default) {
                IdCardProcessor.perspectiveCrop(src, q, outputWidth = outW, outputHeight = outH)
            }
        }
    }

    LaunchedEffect(studio.frontFlat, studio.filter, studio.brightness, studio.contrast, studio.sharpness) {
        val f = studio.frontFlat ?: run { studio.frontPreview = null; return@LaunchedEffect }
        if (studio.sharpness > 0.02f) delay(30L)
        studio.frontPreview = withContext(Dispatchers.Default) {
            IdCardProcessor.applyCleanup(f, studio.filter, studio.brightness, studio.contrast, studio.sharpness, maxSide = 720)
        }
    }
    LaunchedEffect(studio.backFlat, studio.filter, studio.brightness, studio.contrast, studio.sharpness) {
        val b = studio.backFlat ?: run { studio.backPreview = null; return@LaunchedEffect }
        if (studio.sharpness > 0.02f) delay(30L)
        studio.backPreview = withContext(Dispatchers.Default) {
            IdCardProcessor.applyCleanup(b, studio.filter, studio.brightness, studio.contrast, studio.sharpness, maxSide = 720)
        }
    }

    // Direct-to-Studio pipeline: no intermediate crop popup!
    fun applyLoadedCard(side: IdSide, bmp: Bitmap) {
        scope.launch {
            isDetecting = true
            val detected = withContext(Dispatchers.Default) {
                runCatching { IdCardProcessor.autoDetect(bmp) }.getOrNull()
            }
            val (outW, outH) = IdCardProcessor.cardCropSizeFor(cardW, cardH, dpi = 300)

            if (detected != null && detected.kind == IdDetectKind.AADHAAR_SHEET && detected.secondaryQuad != null) {
                val frontFlat = withContext(Dispatchers.Default) {
                    IdCardProcessor.perspectiveCrop(bmp, detected.primaryQuad, outputWidth = outW, outputHeight = outH)
                }
                val backFlat = withContext(Dispatchers.Default) {
                    IdCardProcessor.perspectiveCrop(bmp, detected.secondaryQuad, outputWidth = outW, outputHeight = outH)
                }
                studio.frontSource = bmp
                studio.frontQuad = detected.primaryQuad
                studio.frontFlat = frontFlat
                studio.backSource = bmp
                studio.backQuad = detected.secondaryQuad
                studio.backFlat = backFlat
                studio.stage = IdStage.STUDIO
                isDetecting = false
                statusMessage = "Front & Back detected"
                return@launch
            }

            val autoQuad = if (detected != null && detected.kind == IdDetectKind.SINGLE_CARD) {
                detected.primaryQuad
            } else {
                NormalizedQuad.FULL
            }
            val flat = withContext(Dispatchers.Default) {
                IdCardProcessor.perspectiveCrop(bmp, autoQuad, outputWidth = outW, outputHeight = outH)
            }
            if (side == IdSide.FRONT) {
                studio.frontSource = bmp
                studio.frontQuad = autoQuad
                studio.frontFlat = flat
            } else {
                studio.backSource = bmp
                studio.backQuad = autoQuad
                studio.backFlat = flat
            }
            studio.stage = IdStage.STUDIO
            isDetecting = false
        }
    }

    fun loadUri(side: IdSide, uri: Uri) {
        scope.launch {
            runCatching { PhotoProcessor.decodeUpright(context, uri, maxDimension = 2200) }
                .onSuccess { bmp -> applyLoadedCard(side, bmp) }
                .onFailure { errorMessage = "Could not load image." }
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val side = runCatching { IdSide.valueOf(activeGallerySide) }.getOrDefault(IdSide.FRONT)
            loadUri(side, uri)
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val path = pendingCameraPath
        val sideName = pendingCameraSide
        pendingCameraPath = null
        pendingCameraSide = null
        if (!ok || path == null || sideName == null) return@rememberLauncherForActivityResult
        val file = File(path)
        if (file.exists() && file.length() > 0L) {
            val uri = runCatching {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            }.getOrElse { Uri.fromFile(file) }
            val side = runCatching { IdSide.valueOf(sideName) }.getOrDefault(IdSide.FRONT)
            loadUri(side, uri)
        } else {
            errorMessage = "Camera did not return a saved photo."
        }
    }

    fun launchCamera(side: IdSide) {
        runCatching {
            val dir = File(context.cacheDir, "camera_photos").apply { mkdirs() }
            val file = File(dir, "id_${side.name.lowercase()}_${System.currentTimeMillis()}.jpg")
            pendingCameraPath = file.absolutePath
            pendingCameraSide = side.name
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            cameraLauncher.launch(uri)
        }.onFailure {
            pendingCameraPath = null
            pendingCameraSide = null
            errorMessage = "Could not open camera."
        }
    }

    fun launchCurrentSource(side: IdSide) {
        if (studio.lastSource == IdSourceKind.CAMERA) {
            launchCamera(side)
        } else {
            activeGallerySide = side.name
            galleryLauncher.launch(arrayOf("image/*"))
        }
    }

    fun toggleSourceMode() {
        studio.lastSource = if (studio.lastSource == IdSourceKind.GALLERY) {
            IdSourceKind.CAMERA
        } else {
            IdSourceKind.GALLERY
        }
    }

    fun exportId(format: SheetExportFormat, thenPrint: Boolean, thenShare: Boolean = false) {
        val primaryFlat = studio.frontFlat ?: studio.backFlat ?: return
        val secondaryFlat = if (studio.frontFlat != null) studio.backFlat else null
        if (isExporting) return
        isExporting = true
        showSavePopup = false
        errorMessage = null
        scope.launch {
            runCatching {
                val targetDpi = if (thenPrint) 300 else studio.exportDpi
                val (hiW, hiH) = IdCardProcessor.cardCropSizeFor(cardW, cardH, targetDpi)

                val hiFrontRaw = withContext(Dispatchers.Default) {
                    val src = if (studio.frontFlat != null) studio.frontSource else studio.backSource
                    val q = if (studio.frontFlat != null) studio.frontQuad else studio.backQuad
                    if (src != null) IdCardProcessor.perspectiveCrop(src, q, hiW, hiH) else primaryFlat
                }
                val hiBackRaw = withContext(Dispatchers.Default) {
                    if (secondaryFlat == null) {
                        null
                    } else {
                        val bSrc = studio.backSource
                        if (bSrc != null) IdCardProcessor.perspectiveCrop(bSrc, studio.backQuad, hiW, hiH) else secondaryFlat
                    }
                }
                val hiFront = withContext(Dispatchers.Default) {
                    IdCardProcessor.applyCleanup(hiFrontRaw, studio.filter, studio.brightness, studio.contrast, studio.sharpness)
                }
                val hiBack = hiBackRaw?.let { b ->
                    withContext(Dispatchers.Default) {
                        IdCardProcessor.applyCleanup(b, studio.filter, studio.brightness, studio.contrast, studio.sharpness)
                    }
                }

                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(Date())
                val fileName = "ID_Card_${studio.paper.label.replace("\"", "")}_${stamp}.${format.ext}"
                val subDir = when {
                    thenPrint -> "print_temp"
                    thenShare -> "shared_exports"
                    else -> "staging_export"
                }
                val tmpFile = File(context.cacheDir, "$subDir/$fileName")
                IdCardProcessor.exportIdSheet(
                    front = hiFront,
                    back = hiBack,
                    layout = layout,
                    cutStyle = studio.cutStyle,
                    borderStyle = PhotoBorderStyle.NONE,
                    watermarkEnabled = studio.watermarkEnabled,
                    watermarkText = studio.watermarkText,
                    format = format,
                    dpi = targetDpi,
                    outFile = tmpFile,
                )
                if (hiFront !== hiFrontRaw && !hiFront.isRecycled) hiFront.recycle()
                if (hiFrontRaw !== primaryFlat && !hiFrontRaw.isRecycled) hiFrontRaw.recycle()
                if (hiBack != null && hiBack !== hiBackRaw && !hiBack.isRecycled) hiBack.recycle()
                if (hiBackRaw != null && hiBackRaw !== secondaryFlat && !hiBackRaw.isRecycled) hiBackRaw.recycle()

                val orientTag = if (studio.orientation == IdPaperOrientation.LANDSCAPE) "Landscape" else "Portrait"
                val summary = "${studio.paper.label} $orientTag • ${layout.placedPairs} set(s) • ${format.ext.uppercase()}"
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
                        context.startActivity(Intent.createChooser(send, "Share ID Sheet"))
                    }
                    saved != null -> {
                        onExportSaved(saved.uri, saved.fileName, summary, saved.isPdf)
                        statusMessage = "Saved to ${saved.folderLabel}"
                    }
                }
            }.onFailure {
                errorMessage = "Could not export ID sheet."
            }
            isExporting = false
        }
    }

    val previewFrontBmp = if (studio.frontFlat != null) (studio.frontPreview ?: studio.frontFlat) else (studio.backPreview ?: studio.backFlat)
    val previewBackBmp = if (studio.frontFlat != null) (studio.backPreview ?: studio.backFlat) else null

    Box(Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = if (!hasAnyCard) IdStage.PICK else studio.stage,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "id-stage",
        ) { currentStage ->
            when (currentStage) {
                // ── STAGE 1: PICKER (OTG-style single File/Cam badge + 2 clean cards) ──
                IdStage.PICK -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 110.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text("ID Card Studio", color = p.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                    IdSourceTogglePill(source = studio.lastSource, onToggle = ::toggleSourceMode)
                                }
                                Text("Aadhaar, PAN, Voter ID & card copy sheet", color = p.textMuted, fontSize = 12.sp)
                            }
                        }
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                IdSlotPickerCard(
                                    label = "Front",
                                    preview = studio.frontPreview ?: studio.frontFlat,
                                    modifier = Modifier.weight(1f),
                                    onClick = { launchCurrentSource(IdSide.FRONT) },
                                )
                                IdSlotPickerCard(
                                    label = "Back",
                                    preview = studio.backPreview ?: studio.backFlat,
                                    modifier = Modifier.weight(1f),
                                    onClick = { launchCurrentSource(IdSide.BACK) },
                                )
                            }
                        }
                        item {
                            OutlinedButton(
                                onClick = onPickExistingPdf,
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                                shape = RoundedCornerShape(16.dp),
                            ) {
                                Text("Print an Existing ID PDF", color = p.textPrimary, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }

                // ── STAGE 2: STICKY LIVE PREVIEW + SCROLLABLE CONTROLS ───────────────
                IdStage.STUDIO -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        // Clean header: Change | ID Card Studio (File/Cam)
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(onClick = { studio.resetAll() }) {
                                Text("Change", color = p.textMuted, fontSize = 12.sp)
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                modifier = Modifier.padding(end = 4.dp),
                            ) {
                                Text("ID Card Studio", color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                IdSourceTogglePill(source = studio.lastSource, onToggle = ::toggleSourceMode)
                            }
                            Spacer(Modifier.width(52.dp))
                        }

                        // Sticky Live Paper Preview (tap anywhere on paper -> Full-Screen Zoom; no overlay button!)
                        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { showZoomPreview = true },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        IdSheetCanvas(
                                            layout = layout,
                                            frontBmp = previewFrontBmp,
                                            backBmp = previewBackBmp,
                                            cutStyle = studio.cutStyle,
                                            watermarkEnabled = studio.watermarkEnabled,
                                            watermarkText = studio.watermarkText,
                                            maxHeightDp = 186f,
                                        )
                                    }

                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        val frontSrc = studio.frontSource
                                        if (frontSrc != null) {
                                            GlassActionPill("Crop Front", Modifier.weight(1f)) {
                                                pendingCrop = PendingCropSession(IdSide.FRONT, frontSrc, studio.frontQuad)
                                            }
                                        } else {
                                            GlassActionPill("+ Add Front", Modifier.weight(1f)) {
                                                launchCurrentSource(IdSide.FRONT)
                                            }
                                        }
                                        val backSrc = studio.backSource
                                        if (backSrc != null) {
                                            GlassActionPill("Crop Back", Modifier.weight(1f)) {
                                                pendingCrop = PendingCropSession(IdSide.BACK, backSrc, studio.backQuad)
                                            }
                                        } else {
                                            GlassActionPill("+ Add Back", Modifier.weight(1f)) {
                                                launchCurrentSource(IdSide.BACK)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Scrollable controls below sticky preview
                        LazyColumn(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            // Scan Cleanup + Collapsible Enhance (with Reset)
                            item {
                                GlassCard(modifier = Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text("Scan Cleanup", color = p.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                        GlassCapsule(
                                            items = IdCleanupFilter.entries,
                                            selected = studio.filter,
                                            labelOf = { it.label },
                                            onSelect = { studio.filter = it },
                                        )
                                        HorizontalDivider(color = p.glassBorder)
                                        val isCustom = studio.brightness != 0f || studio.contrast != 1f || studio.sharpness > 0.01f
                                        Row(
                                            modifier = Modifier.fillMaxWidth().clickable { enhanceOpen = !enhanceOpen },
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text("Enhance", color = p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                            Text(
                                                text = if (isCustom) "Custom ${if (enhanceOpen) "▴" else "▾"}" else if (enhanceOpen) "▴" else "▾",
                                                color = if (isCustom) p.accent1 else p.textMuted,
                                                fontSize = 11.sp,
                                            )
                                        }
                                        AnimatedVisibility(visible = enhanceOpen) {
                                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                IdFloatSlider("Brightness", studio.brightness, -0.35f..0.35f) { studio.brightness = it }
                                                IdFloatSlider("Contrast", studio.contrast, 0.70f..1.80f) { studio.contrast = it }
                                                IdFloatSlider("Sharpness", studio.sharpness, 0f..1f) { studio.sharpness = it }
                                                if (isCustom) {
                                                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                                                        TextButton(
                                                            onClick = {
                                                                studio.brightness = 0f
                                                                studio.contrast = 1f
                                                                studio.sharpness = 0f
                                                            },
                                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                        ) {
                                                            Text("Reset", color = p.accent1, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Single-row Paper + Portrait/Landscape toggle, conditional Layout, inline Custom Card Size, Sets
                            item {
                                GlassCard(modifier = Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Row(
                                            Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            GlassCapsule(
                                                items = IdPaperPreset.entries,
                                                selected = studio.paper,
                                                labelOf = { it.label },
                                                onSelect = { studio.paper = it },
                                                modifier = Modifier.weight(1f),
                                            )
                                            IdOrientationCapsule(
                                                selected = studio.orientation,
                                                onToggle = {
                                                    studio.orientation = if (studio.orientation == IdPaperOrientation.PORTRAIT) {
                                                        IdPaperOrientation.LANDSCAPE
                                                    } else {
                                                        IdPaperOrientation.PORTRAIT
                                                    }
                                                },
                                            )
                                        }

                                        if (hasBothCards) {
                                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                                Column {
                                                    Text("Layout", color = p.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                                    if (layout.usedStackedFallback) {
                                                        Text("Auto stacked", color = p.accent1, fontSize = 10.sp)
                                                    }
                                                }
                                                GlassCapsule(
                                                    items = IdArrangeMode.entries,
                                                    selected = studio.arrange,
                                                    labelOf = { it.label },
                                                    onSelect = { studio.arrange = it },
                                                    modifier = Modifier.width(198.dp),
                                                )
                                            }
                                        }

                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text("Card", color = p.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                                GlassCapsule(
                                                    items = IdCardSizePreset.entries,
                                                    selected = studio.cardSize,
                                                    labelOf = { it.label },
                                                    onSelect = { studio.cardSize = it },
                                                    modifier = Modifier.width(214.dp),
                                                )
                                            }
                                            AnimatedVisibility(visible = studio.cardSize == IdCardSizePreset.CUSTOM) {
                                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                    OutlinedTextField(
                                                        value = studio.customW,
                                                        onValueChange = { studio.customW = it.filter { c -> c.isDigit() || c == '.' }.take(5) },
                                                        label = { Text("Width (mm)") },
                                                        singleLine = true,
                                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                    OutlinedTextField(
                                                        value = studio.customH,
                                                        onValueChange = { studio.customH = it.filter { c -> c.isDigit() || c == '.' }.take(5) },
                                                        label = { Text("Height (mm)") },
                                                        singleLine = true,
                                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                }
                                            }
                                        }

                                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                            Column {
                                                Text("Sets / Copies", color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                                Text(
                                                    "Max ${layout.maxPairs} on ${studio.paper.label} ${studio.orientation.label}",
                                                    color = p.textMuted,
                                                    fontSize = 10.sp,
                                                )
                                            }
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                GlassMiniRound("−", enabled = layout.placedPairs > 1) { studio.pairs = (layout.placedPairs - 1).coerceAtLeast(1) }
                                                Text(layout.placedPairs.toString(), color = p.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(22.dp), textAlign = TextAlign.Center)
                                                GlassMiniRound("+", enabled = layout.placedPairs < layout.maxPairs) { studio.pairs = (layout.placedPairs + 1).coerceAtMost(layout.maxPairs) }
                                            }
                                        }
                                    }
                                }
                            }

                            // Collapsible Layout Options (Cut Guides only — duplicate Border removed!)
                            item {
                                GlassCard(modifier = Modifier.fillMaxWidth()) {
                                    Column {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().clickable { layoutOptsOpen = !layoutOptsOpen }.padding(horizontal = 14.dp, vertical = 12.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text("Layout Options", color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                            val summary = listOfNotNull(
                                                studio.cutStyle.label,
                                                if (studio.watermarkEnabled) "Watermark" else null,
                                            ).joinToString(" • ")
                                            Text("$summary ${if (layoutOptsOpen) "▴" else "▾"}", color = p.textMuted, fontSize = 11.sp)
                                        }
                                        AnimatedVisibility(visible = layoutOptsOpen) {
                                            Column(
                                                modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                HorizontalDivider(color = p.glassBorder)
                                                IdIntSlider("Card Gap", studio.gapMm.roundToInt(), 0..12, "mm") {
                                                    studio.gapMm = it.toDouble()
                                                }
                                                IdIntSlider("Edge Margin", studio.marginMm.roundToInt(), 0..16, "mm") {
                                                    studio.marginMm = it.toDouble()
                                                }
                                                Text("Cut Guides", color = p.textMuted, fontSize = 11.sp)
                                                GlassCapsule(
                                                    items = CutGuideStyle.entries,
                                                    selected = studio.cutStyle,
                                                    labelOf = { it.label },
                                                    onSelect = { studio.cutStyle = it },
                                                )
                                                Row(
                                                    modifier = Modifier.fillMaxWidth().clickable { studio.watermarkEnabled = !studio.watermarkEnabled },
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                ) {
                                                    Text("KYC Watermark", color = p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                                    Switch(checked = studio.watermarkEnabled, onCheckedChange = { studio.watermarkEnabled = it })
                                                }
                                                if (studio.watermarkEnabled) {
                                                    OutlinedTextField(
                                                        value = studio.watermarkText,
                                                        onValueChange = { studio.watermarkText = it.take(42) },
                                                        label = { Text("Watermark text") },
                                                        singleLine = true,
                                                        modifier = Modifier.fillMaxWidth(),
                                                    )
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
                                        enabled = !isExporting && hasAnyCard,
                                        modifier = Modifier.weight(1f).height(50.dp),
                                        shape = RoundedCornerShape(16.dp),
                                    ) {
                                        Text("Save", color = p.textPrimary, fontWeight = FontWeight.SemiBold)
                                    }
                                    Button(
                                        onClick = { exportId(SheetExportFormat.PDF, thenPrint = true) },
                                        enabled = !isExporting && hasAnyCard,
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

        AnimatedVisibility(
            visible = isDetecting,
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
                    Text("Detecting card…", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        AnimatedVisibility(
            visible = statusMessage != null || errorMessage != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 48.dp, start = 20.dp, end = 20.dp),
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

    // Scanner-style 4-corner + 4-edge perspective cropper (NO redundant Auto Detect!)
    pendingCrop?.let { session ->
        ScannerPerspectiveCropDialog(
            title = if (session.side == IdSide.FRONT) "Crop Front" else "Crop Back",
            initialSource = session.source,
            initialQuad = session.initialQuad,
            onReplace = {
                val side = session.side
                pendingCrop = null
                launchCurrentSource(side)
            },
            onDone = { finalSource, finalQuad ->
                pendingCrop = null
                scope.launch {
                    val (outW, outH) = IdCardProcessor.cardCropSizeFor(cardW, cardH, dpi = 300)
                    val flat = withContext(Dispatchers.Default) {
                        IdCardProcessor.perspectiveCrop(finalSource, finalQuad, outputWidth = outW, outputHeight = outH)
                    }
                    if (session.side == IdSide.FRONT) {
                        studio.frontSource = finalSource
                        studio.frontQuad = finalQuad
                        studio.frontFlat = flat
                    } else {
                        studio.backSource = finalSource
                        studio.backQuad = finalQuad
                        studio.backFlat = flat
                    }
                    studio.stage = IdStage.STUDIO
                }
            },
            onDismiss = { pendingCrop = null },
        )
    }

    // Minimal Full-Screen Zoom Sheet Dialog (pinch-zoom + double-tap reset; no 1x/1.5x/2.5x buttons!)
    if (showZoomPreview) {
        IdSheetZoomDialog(
            paperLabel = "${studio.paper.label} ${studio.orientation.label} • ${layout.paperWidthMm.roundToInt()}×${layout.paperHeightMm.roundToInt()} mm",
            layout = layout,
            frontBmp = previewFrontBmp,
            backBmp = previewBackBmp,
            cutStyle = studio.cutStyle,
            watermarkEnabled = studio.watermarkEnabled,
            watermarkText = studio.watermarkText,
            onDismiss = { showZoomPreview = false },
        )
    }

    if (showSavePopup) {
        Dialog(onDismissRequest = { showSavePopup = false }) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.background(p.surfaceElevated.copy(alpha = 0.96f)).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Save ID Sheet As", color = p.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        TextButton(onClick = { showSavePopup = false }, contentPadding = PaddingValues(0.dp)) {
                            Text("✕", color = p.textMuted, fontSize = 15.sp)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Print Quality", color = p.textMuted, fontSize = 12.sp)
                        GlassCapsule(
                            items = listOf(300, 600),
                            selected = studio.exportDpi,
                            labelOf = { "$it DPI" },
                            onSelect = { studio.exportDpi = it },
                            modifier = Modifier.width(156.dp),
                        )
                    }
                    SheetExportFormat.entries.forEach { fmt ->
                        val folder = if (fmt == SheetExportFormat.PDF) "Documents/PrintBook" else "Pictures/PrintBook"
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { exportId(fmt, thenPrint = false, thenShare = false) }
                                    .padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(fmt.title, color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    Text("${fmt.subtitle} • $folder", color = p.textMuted, fontSize = 10.sp)
                                }
                                TextButton(onClick = { exportId(fmt, thenPrint = false, thenShare = true) }) {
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

/** OTG-style single interchangeable badge: tap toggles File ↔ Cam (never launches). */
@Composable
private fun IdSourceTogglePill(source: IdSourceKind, onToggle: () -> Unit) {
    val p = LocalPrintBookPalette.current
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(p.accent1.copy(alpha = 0.16f))
            .border(1.dp, p.accent1.copy(alpha = 0.52f), CircleShape)
            .clickable(onClick = onToggle)
            .padding(horizontal = 10.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = source.label,
            color = p.textPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun IdSheetCanvas(
    layout: IdSheetLayoutResult,
    frontBmp: Bitmap?,
    backBmp: Bitmap?,
    cutStyle: CutGuideStyle,
    watermarkEnabled: Boolean,
    watermarkText: String,
    maxHeightDp: Float,
) {
    val aspect = (layout.paperWidthMm / layout.paperHeightMm).toFloat()
    val wmPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x520F172A
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    }

    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        val maxW = (maxWidth.value - 8f).coerceAtLeast(80f)
        val fitW = min(maxW, maxHeightDp * aspect).dp
        val fitH = (fitW.value / aspect).dp

        Canvas(
            modifier = Modifier
                .size(fitW, fitH)
                .clip(RoundedCornerShape(4.dp))
                .background(Color.White),
        ) {
            drawIdSheet(
                layout = layout,
                frontBmp = frontBmp,
                backBmp = backBmp,
                cutStyle = cutStyle,
                watermarkEnabled = watermarkEnabled,
                watermarkText = watermarkText,
                wmPaint = wmPaint,
            )
        }
    }
}

private fun DrawScope.drawIdSheet(
    layout: IdSheetLayoutResult,
    frontBmp: Bitmap?,
    backBmp: Bitmap?,
    cutStyle: CutGuideStyle,
    watermarkEnabled: Boolean,
    watermarkText: String,
    wmPaint: Paint,
) {
    val sx = size.width / layout.paperWidthMm.toFloat()
    val sy = size.height / layout.paperHeightMm.toFloat()
    val dashed = PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f)

    layout.placements.forEach { pl ->
        val bmp = if (pl.side == IdSide.FRONT) frontBmp else backBmp
        val l = (pl.x * sx).toFloat()
        val t = (pl.y * sy).toFloat()
        val w = (pl.width * sx).toFloat()
        val h = (pl.height * sy).toFloat()
        drawRect(Color(0xFFE5E7EB), Offset(l, t), Size(w, h))
        if (bmp != null) {
            drawImage(
                image = bmp.asImageBitmap(),
                dstOffset = IntOffset(l.roundToInt(), t.roundToInt()),
                dstSize = IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1)),
            )
        }
        if (watermarkEnabled && watermarkText.isNotBlank()) {
            clipRect(l, t, l + w, t + h) {
                rotate(-22f, Offset(l + w / 2f, t + h / 2f)) {
                    drawIntoCanvas { canvas ->
                        var textSize = (min(w, h) * 0.16f).coerceAtLeast(6f)
                        wmPaint.textSize = textSize
                        val maxTextW = w * 0.92f
                        val measured = wmPaint.measureText(watermarkText)
                        if (measured > maxTextW && measured > 0f) {
                            textSize *= (maxTextW / measured)
                            wmPaint.textSize = textSize
                        }
                        val fm = wmPaint.fontMetrics
                        val baseline = (t + h / 2f) - (fm.ascent + fm.descent) / 2f
                        canvas.nativeCanvas.drawText(watermarkText, l + w / 2f, baseline, wmPaint)
                    }
                }
            }
        }
        when (cutStyle) {
            CutGuideStyle.OFF -> Unit
            CutGuideStyle.BOX -> drawRect(Color(0xFF52525B), Offset(l, t), Size(w, h), style = Stroke(width = 1.1f))
            CutGuideStyle.DASHED -> drawRect(Color(0xFF52525B), Offset(l, t), Size(w, h), style = Stroke(width = 1.1f, pathEffect = dashed))
            CutGuideStyle.CORNERS -> {
                val mk = (min(w, h) * 0.16f).coerceIn(5f, 14f)
                val col = Color(0xFF18181B)
                drawLine(col, Offset(l, t), Offset(l + mk, t), 1.6f)
                drawLine(col, Offset(l, t), Offset(l, t + mk), 1.6f)
                drawLine(col, Offset(l + w - mk, t), Offset(l + w, t), 1.6f)
                drawLine(col, Offset(l + w, t), Offset(l + w, t + mk), 1.6f)
                drawLine(col, Offset(l, t + h), Offset(l + mk, t + h), 1.6f)
                drawLine(col, Offset(l, t + h - mk), Offset(l, t + h), 1.6f)
                drawLine(col, Offset(l + w - mk, t + h), Offset(l + w, t + h), 1.6f)
                drawLine(col, Offset(l + w, t + h - mk), Offset(l + w, t + h), 1.6f)
            }
        }
    }
}

@Composable
private fun IdSheetZoomDialog(
    paperLabel: String,
    layout: IdSheetLayoutResult,
    frontBmp: Bitmap?,
    backBmp: Bitmap?,
    cutStyle: CutGuideStyle,
    watermarkEnabled: Boolean,
    watermarkText: String,
    onDismiss: () -> Unit,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(modifier = Modifier.fillMaxSize().background(Color(0xF507070A))) {
            Row(
                modifier = Modifier.fillMaxWidth().background(Color(0xFF111115)).padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(paperLabel, color = Color(0xFFE4E4E7), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Color(0x24FFFFFF))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("✕", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1.2f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 2.2f
                                }
                            },
                        )
                    }
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val nextScale = (scale * zoom).coerceIn(1f, 4f)
                            scale = nextScale
                            offset = if (nextScale <= 1.02f) Offset.Zero else offset + pan
                        }
                    }
                    .padding(20.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier.graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
                ) {
                    IdSheetCanvas(
                        layout = layout,
                        frontBmp = frontBmp,
                        backBmp = backBmp,
                        cutStyle = cutStyle,
                        watermarkEnabled = watermarkEnabled,
                        watermarkText = watermarkText,
                        maxHeightDp = 620f,
                    )
                }
            }
        }
    }
}

/**
 * Scanner-style manual crop tool:
 * - Darkened outside mask (`PathFillType.EvenOdd`)
 * - 4 corner handles + 4 edge midpoint handles (slides an entire edge cleanly!)
 * - Subtle rule-of-thirds perspective grid while dragging
 * - Real magnified pixel loupe + bowtie/self-intersecting guard
 * - Bottom bar: `↻ 90°` | `Replace` | `Full` (no redundant Auto Detect)
 */
@Composable
private fun ScannerPerspectiveCropDialog(
    title: String,
    initialSource: Bitmap,
    initialQuad: NormalizedQuad,
    onReplace: () -> Unit,
    onDone: (Bitmap, NormalizedQuad) -> Unit,
    onDismiss: () -> Unit,
) {
    var workingSource by remember(initialSource) { mutableStateOf(initialSource) }
    var quad by remember(initialSource, initialQuad) { mutableStateOf(initialQuad) }
    // Handle indices: 0=TL, 1=TR, 2=BR, 3=BL, 4=TopEdge, 5=RightEdge, 6=BottomEdge, 7=LeftEdge
    var activeHandle by remember { mutableIntStateOf(-1) }
    var dragNorm by remember { mutableStateOf(NormPoint(0.5f, 0.5f)) }
    var dragPos by remember { mutableStateOf(Offset.Zero) }
    var lastDragNorm by remember { mutableStateOf(NormPoint(0.5f, 0.5f)) }
    var errorHint by remember { mutableStateOf<String?>(null) }
    val latestQuad by rememberUpdatedState(quad)
    val latestLastNorm by rememberUpdatedState(lastDragNorm)

    LaunchedEffect(errorHint) {
        if (errorHint != null) { delay(2200L); errorHint = null }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(modifier = Modifier.fillMaxSize().background(Color(0xFF050506))) {
            Row(
                modifier = Modifier.fillMaxWidth().background(Color(0xFF0E0E11)).padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss) { Text("Cancel", color = Color(0xFFE4E4E7), fontSize = 13.sp) }
                Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Button(
                    onClick = {
                        if (!IdCardProcessor.isValidConvexQuad(quad)) {
                            errorHint = "Corners crossed — adjust handles around card"
                        } else {
                            onDone(workingSource, quad)
                        }
                    },
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF4F4F5)),
                ) {
                    Text("Done", color = Color(0xFF09090B), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            BoxWithConstraints(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(18.dp),
                contentAlignment = Alignment.Center,
            ) {
                val imgAspect = (workingSource.width.toFloat() / workingSource.height.toFloat().coerceAtLeast(1f)).coerceAtLeast(0.2f)
                val maxW = maxWidth
                val maxH = maxHeight
                val boxW = if (maxW.value / maxH.value.coerceAtLeast(1f) > imgAspect) (maxH.value * imgAspect).dp else maxW
                val boxH = (boxW.value / imgAspect).dp
                val imgBmp = remember(workingSource) { workingSource.asImageBitmap() }

                Box(modifier = Modifier.size(boxW, boxH).clipToBounds()) {
                    Image(
                        bitmap = imgBmp,
                        contentDescription = "ID card crop source",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(workingSource) {
                                detectDragGestures(
                                    onDragStart = { start ->
                                        val w = size.width.toFloat().coerceAtLeast(1f)
                                        val h = size.height.toFloat().coerceAtLeast(1f)
                                        val q = latestQuad
                                        val corners = listOf(q.tl, q.tr, q.br, q.bl)
                                        val midpoints = listOf(
                                            mid(q.tl, q.tr), // 4 Top
                                            mid(q.tr, q.br), // 5 Right
                                            mid(q.br, q.bl), // 6 Bottom
                                            mid(q.bl, q.tl), // 7 Left
                                        )
                                        val allPts = (corners + midpoints).map { Offset(it.x * w, it.y * h) }
                                        val closestIdx = allPts.indices.minByOrNull { hypot(start.x - allPts[it].x, start.y - allPts[it].y) } ?: -1
                                        if (closestIdx >= 0 && hypot(start.x - allPts[closestIdx].x, start.y - allPts[closestIdx].y) <= 108f) {
                                            activeHandle = closestIdx
                                            val nx = (start.x / w).coerceIn(0f, 1f)
                                            val ny = (start.y / h).coerceIn(0f, 1f)
                                            dragNorm = NormPoint(nx, ny)
                                            lastDragNorm = NormPoint(nx, ny)
                                            dragPos = Offset(nx * w, ny * h)
                                        }
                                    },
                                    onDragEnd = { activeHandle = -1 },
                                    onDragCancel = { activeHandle = -1 },
                                    onDrag = { change, _ ->
                                        if (activeHandle < 0) return@detectDragGestures
                                        change.consume()
                                        val w = size.width.toFloat().coerceAtLeast(1f)
                                        val h = size.height.toFloat().coerceAtLeast(1f)
                                        val nx = (change.position.x / w).coerceIn(0f, 1f)
                                        val ny = (change.position.y / h).coerceIn(0f, 1f)
                                        val dx = nx - latestLastNorm.x
                                        val dy = ny - latestLastNorm.y
                                        lastDragNorm = NormPoint(nx, ny)
                                        dragNorm = NormPoint(nx, ny)
                                        dragPos = Offset(nx * w, ny * h)
                                        val q = latestQuad
                                        quad = when (activeHandle) {
                                            0 -> q.copy(tl = NormPoint(nx, ny))
                                            1 -> q.copy(tr = NormPoint(nx, ny))
                                            2 -> q.copy(br = NormPoint(nx, ny))
                                            3 -> q.copy(bl = NormPoint(nx, ny))
                                            4 -> q.copy(tl = shift(q.tl, dx, dy), tr = shift(q.tr, dx, dy))
                                            5 -> q.copy(tr = shift(q.tr, dx, dy), br = shift(q.br, dx, dy))
                                            6 -> q.copy(br = shift(q.br, dx, dy), bl = shift(q.bl, dx, dy))
                                            else -> q.copy(bl = shift(q.bl, dx, dy), tl = shift(q.tl, dx, dy))
                                        }
                                    },
                                )
                            },
                    ) {
                        val w = size.width
                        val h = size.height
                        val tl = Offset(quad.tl.x * w, quad.tl.y * h)
                        val tr = Offset(quad.tr.x * w, quad.tr.y * h)
                        val br = Offset(quad.br.x * w, quad.br.y * h)
                        val bl = Offset(quad.bl.x * w, quad.bl.y * h)
                        val valid = IdCardProcessor.isValidConvexQuad(quad)
                        val lineCol = if (valid) Color.White else Color(0xFFF87171)

                        // Darkened mask outside the quad so cropped area is unmistakable
                        val maskPath = Path().apply {
                            fillType = PathFillType.EvenOdd
                            addRect(Rect(0f, 0f, w, h))
                            moveTo(tl.x, tl.y); lineTo(tr.x, tr.y); lineTo(br.x, br.y); lineTo(bl.x, bl.y); close()
                        }
                        drawPath(maskPath, Color(0x9A000000))

                        // Subtle rule-of-thirds perspective grid while dragging
                        if (activeHandle >= 0) {
                            val gridCol = Color(0x55FFFFFF)
                            listOf(1f / 3f, 2f / 3f).forEach { t ->
                                drawLine(gridCol, lerp(tl, tr, t), lerp(bl, br, t), 1.2f)
                                drawLine(gridCol, lerp(tl, bl, t), lerp(tr, br, t), 1.2f)
                            }
                        }

                        val quadPath = Path().apply {
                            moveTo(tl.x, tl.y); lineTo(tr.x, tr.y); lineTo(br.x, br.y); lineTo(bl.x, bl.y); close()
                        }
                        drawPath(quadPath, lineCol, style = Stroke(width = 3f))

                        // Corner handles
                        listOf(tl, tr, br, bl).forEachIndexed { idx, pt ->
                            val active = idx == activeHandle
                            drawCircle(if (valid) Color(0x45FFFFFF) else Color(0x55EF4444), radius = if (active) 24f else 17f, center = pt)
                            drawCircle(lineCol, radius = if (active) 24f else 17f, center = pt, style = Stroke(width = 3f))
                        }

                        // Edge midpoint pill bars (slide full side cleanly!)
                        val edgePairs = listOf(tl to tr, tr to br, br to bl, bl to tl)
                        edgePairs.forEachIndexed { idx, (a, b) ->
                            val m = Offset((a.x + b.x) / 2f, (a.y + b.y) / 2f)
                            val len = hypot(b.x - a.x, b.y - a.y).coerceAtLeast(1f)
                            val ux = (b.x - a.x) / len
                            val uy = (b.y - a.y) / len
                            val half = if (activeHandle == idx + 4) 22f else 16f
                            drawLine(
                                color = lineCol,
                                start = Offset(m.x - ux * half, m.y - uy * half),
                                end = Offset(m.x + ux * half, m.y + uy * half),
                                strokeWidth = if (activeHandle == idx + 4) 9f else 7f,
                            )
                        }

                        // Real magnified pixel loupe while dragging a corner or edge
                        if (activeHandle >= 0) {
                            val r = 54f
                            val lx = dragPos.x.coerceIn(r + 6f, (w - r - 6f).coerceAtLeast(r + 6f))
                            val ly = if (dragPos.y > r * 2.4f) dragPos.y - r * 1.9f else (dragPos.y + r * 1.9f).coerceAtMost(h - r - 6f)
                            val loupePath = Path().apply { addOval(Rect(lx - r, ly - r, lx + r, ly + r)) }
                            val halfSrc = (min(workingSource.width, workingSource.height) * 0.085f).roundToInt().coerceAtLeast(24)
                            val cxSrc = (dragNorm.x * workingSource.width).roundToInt()
                            val cySrc = (dragNorm.y * workingSource.height).roundToInt()
                            val srcX = (cxSrc - halfSrc).coerceIn(0, (workingSource.width - halfSrc * 2).coerceAtLeast(0))
                            val srcY = (cySrc - halfSrc).coerceIn(0, (workingSource.height - halfSrc * 2).coerceAtLeast(0))
                            val srcW = min(halfSrc * 2, workingSource.width - srcX).coerceAtLeast(1)
                            val srcH = min(halfSrc * 2, workingSource.height - srcY).coerceAtLeast(1)

                            clipPath(loupePath) {
                                drawRect(Color(0xFF09090B), Offset(lx - r, ly - r), Size(r * 2, r * 2))
                                drawImage(
                                    image = imgBmp,
                                    srcOffset = IntOffset(srcX, srcY),
                                    srcSize = IntSize(srcW, srcH),
                                    dstOffset = IntOffset((lx - r).roundToInt(), (ly - r).roundToInt()),
                                    dstSize = IntSize((r * 2).roundToInt(), (r * 2).roundToInt()),
                                )
                            }
                            drawCircle(Color.White, radius = r, center = Offset(lx, ly), style = Stroke(width = 2.5f))
                            drawLine(Color(0xCC34D399), Offset(lx - 14f, ly), Offset(lx + 14f, ly), strokeWidth = 2f)
                            drawLine(Color(0xCC34D399), Offset(lx, ly - 14f), Offset(lx, ly + 14f), strokeWidth = 2f)
                        }
                    }
                }
            }

            errorHint?.let { msg ->
                Box(
                    modifier = Modifier.fillMaxWidth().background(Color(0xFF0E0E11)).padding(top = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(msg, color = Color(0xFFF87171), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().background(Color(0xFF0E0E11)).padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                GlassActionPill("↻ 90°", Modifier.weight(1f)) {
                    workingSource = IdCardProcessor.rotate90(workingSource)
                    quad = NormalizedQuad.FULL
                }
                GlassActionPill("Replace", Modifier.weight(1f), onClick = onReplace)
                GlassActionPill("Full", Modifier.weight(1f)) { quad = NormalizedQuad.FULL }
            }
        }
    }
}

private fun mid(a: NormPoint, b: NormPoint) = NormPoint((a.x + b.x) * 0.5f, (a.y + b.y) * 0.5f)
private fun shift(p: NormPoint, dx: Float, dy: Float) = NormPoint((p.x + dx).coerceIn(0f, 1f), (p.y + dy).coerceIn(0f, 1f))
private fun lerp(a: Offset, b: Offset, t: Float) = Offset(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)

@Composable
private fun IdSlotPickerCard(
    label: String,
    preview: Bitmap?,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val p = LocalPrintBookPalette.current
    GlassCard(modifier = modifier, onClick = onClick) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.585f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(p.surfaceElevated.copy(alpha = 0.5f))
                    .border(1.dp, if (preview != null) p.accent1.copy(alpha = 0.65f) else p.glassBorder, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (preview != null) {
                    Image(
                        bitmap = remember(preview) { preview.asImageBitmap() },
                        contentDescription = label,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text("+", color = p.textMuted, fontSize = 24.sp, fontWeight = FontWeight.Light)
                }
            }
            Text(label, color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun IdOrientationCapsule(selected: IdPaperOrientation, onToggle: () -> Unit) {
    val p = LocalPrintBookPalette.current
    val port = selected == IdPaperOrientation.PORTRAIT
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(p.surfaceElevated.copy(alpha = 0.65f))
            .border(1.dp, p.glassBorder, CircleShape)
            .clickable(onClick = onToggle)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(if (port) p.accent1.copy(alpha = 0.22f) else Color.Transparent)
                .border(if (port) 1.dp else 0.dp, if (port) p.accent1.copy(alpha = 0.78f) else Color.Transparent, CircleShape)
                .padding(horizontal = 8.dp, vertical = 5.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("▯", color = if (port) p.textPrimary else p.textMuted, fontSize = 12.sp)
        }
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(if (!port) p.accent1.copy(alpha = 0.22f) else Color.Transparent)
                .border(if (!port) 1.dp else 0.dp, if (!port) p.accent1.copy(alpha = 0.78f) else Color.Transparent, CircleShape)
                .padding(horizontal = 8.dp, vertical = 5.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("▭", color = if (!port) p.textPrimary else p.textMuted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun <T> GlassCapsule(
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
                    .padding(vertical = 6.dp, horizontal = 4.dp),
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

@Composable
private fun GlassActionPill(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = LocalPrintBookPalette.current
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(p.surfaceElevated.copy(alpha = 0.65f))
            .border(1.dp, p.glassBorder, CircleShape)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun GlassMiniRound(label: String, enabled: Boolean, onClick: () -> Unit) {
    val p = LocalPrintBookPalette.current
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(p.surfaceElevated.copy(alpha = 0.68f))
            .border(1.dp, p.glassBorder, CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (enabled) p.textPrimary else p.textMuted.copy(alpha = 0.35f), fontSize = 15.sp)
    }
}

@Composable
private fun IdFloatSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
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
private fun IdIntSlider(label: String, value: Int, range: IntRange, unit: String, onChange: (Int) -> Unit) {
    val p = LocalPrintBookPalette.current
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = p.textMuted, fontSize = 11.sp)
            Text("$value $unit", color = p.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.roundToInt()) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = (range.last - range.first - 1).coerceAtLeast(0),
            colors = SliderDefaults.colors(thumbColor = p.accent1, activeTrackColor = p.accent1),
        )
    }
}
