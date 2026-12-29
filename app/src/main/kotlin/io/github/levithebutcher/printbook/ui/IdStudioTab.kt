package io.github.levithebutcher.printbook.ui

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
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import io.github.levithebutcher.printbook.idcard.IdArrangeMode
import io.github.levithebutcher.printbook.idcard.IdCardProcessor
import io.github.levithebutcher.printbook.idcard.IdCardSizePreset
import io.github.levithebutcher.printbook.idcard.IdCleanupFilter
import io.github.levithebutcher.printbook.idcard.IdDetectKind
import io.github.levithebutcher.printbook.idcard.IdPaperPreset
import io.github.levithebutcher.printbook.idcard.IdSheetLayout
import io.github.levithebutcher.printbook.idcard.IdSide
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

/**
 * Phase 3 — Offline ID Card Studio (Aadhaar, PAN, Voter ID, Driving License):
 * - Front + Back slots (Gallery or Phone Camera) persisted in [IdStudioStateHolder]
 * - 4-corner perspective flatten cropper with live magnifier loupe (`Matrix.setPolyToPoly`, zero bloat!)
 * - Scan cleanup filters (`Original | Magic | Sharp | B&W`) + collapsible Enhance sliders
 * - Exact-mm sheet layout (`A4 / 4×6" / Letter`, `Stacked / Side-by-Side`, `85.6×54 / 100×64 / Custom`, pairs, Cut Guides, optional KYC Watermark)
 * - Public MediaStore Save (`Documents/PrintBook` PDF, `Pictures/PrintBook` JPG/PNG) + Share + Print (auto-detects A4 • Actual Size!)
 */
@Composable
fun PrintBookIdStudioTab(
    studio: IdStudioStateHolder,
    onPickExistingPdf: () -> Unit,
    onExportSaved: (uri: Uri, fileName: String, summary: String, isPdf: Boolean) -> Unit,
    onPrintTempPdf: (File) -> Unit,
) {
    val p = LocalPrintBookPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var sourcePickFor by remember { mutableStateOf<IdSide?>(null) }
    var croppingSide by remember { mutableStateOf<IdSide?>(null) }
    var enhanceOpen by remember { mutableStateOf(false) }
    var layoutOptsOpen by remember { mutableStateOf(false) }
    var showSavePopup by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var pendingCameraPath by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingCameraSide by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(statusMessage) {
        if (statusMessage != null) { delay(2300L); statusMessage = null }
    }
    LaunchedEffect(errorMessage) {
        if (errorMessage != null) { delay(3500L); errorMessage = null }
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

    val layout = remember(studio.paper, cardW, cardH, studio.arrange, studio.backFlat, studio.pairs, studio.gapMm, studio.marginMm) {
        IdSheetLayout.compute(
            paper = studio.paper,
            cardWidthMm = cardW,
            cardHeightMm = cardH,
            arrange = studio.arrange,
            hasBack = studio.backFlat != null,
            requestedPairs = studio.pairs,
            gapMm = studio.gapMm,
            marginMm = studio.marginMm,
        )
    }

    // Recompute flattened preview bitmaps whenever cleanup filter / sliders change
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

    fun applyLoadedCard(side: IdSide, bmp: Bitmap) {
        scope.launch {
            val detected = withContext(Dispatchers.Default) {
                runCatching { IdCardProcessor.autoDetect(bmp) }.getOrNull()
            }
            val outW = 1012
            val outH = (outW * (cardH / cardW)).roundToInt().coerceIn(400, 1400)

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
                statusMessage = "Front & Back auto-detected"
                return@launch
            }

            val autoQuad = if (detected != null && detected.kind == IdDetectKind.SINGLE_CARD) {
                detected.primaryQuad
            } else {
                NormalizedQuad.FULL
            }
            if (side == IdSide.FRONT) {
                studio.frontSource = bmp
                studio.frontQuad = autoQuad
                studio.frontFlat = bmp
            } else {
                studio.backSource = bmp
                studio.backQuad = autoQuad
                studio.backFlat = bmp
            }
            croppingSide = side
            studio.stage = IdStage.STUDIO
            if (detected != null && detected.kind == IdDetectKind.SINGLE_CARD && !autoQuad.isFull) {
                statusMessage = "Card edges detected"
            }
        }
    }

    fun loadUri(side: IdSide, uri: Uri) {
        scope.launch {
            runCatching { PhotoProcessor.decodeUpright(context, uri, maxDimension = 1800) }
                .onSuccess { bmp -> applyLoadedCard(side, bmp) }
                .onFailure { errorMessage = "Could not load image." }
        }
    }

    var activeGallerySide by rememberSaveable { mutableStateOf("FRONT") }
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

    fun exportId(format: SheetExportFormat, thenPrint: Boolean, thenShare: Boolean = false) {
        val frontRaw = studio.frontFlat ?: return
        if (isExporting) return
        isExporting = true
        showSavePopup = false
        errorMessage = null
        scope.launch {
            runCatching {
                val hiFront = withContext(Dispatchers.Default) {
                    IdCardProcessor.applyCleanup(frontRaw, studio.filter, studio.brightness, studio.contrast, studio.sharpness)
                }
                val hiBack = studio.backFlat?.let { b ->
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
                    borderStyle = studio.borderStyle,
                    watermarkEnabled = studio.watermarkEnabled,
                    watermarkText = studio.watermarkText,
                    format = format,
                    dpi = studio.exportDpi,
                    outFile = tmpFile,
                )
                val summary = "${studio.paper.label} • ${layout.placedPairs} set(s) • ${format.ext.uppercase()}"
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

    Box(Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = if (studio.frontFlat == null) IdStage.PICK else studio.stage,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "id-stage",
        ) { currentStage ->
            when (currentStage) {
                // ── STAGE 1: PICKER (Front + Back Side Cards) ────────────────
                IdStage.PICK -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 110.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("ID Card Studio", color = p.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                Text("Aadhaar, PAN, Voter ID & card copy sheet", color = p.textMuted, fontSize = 12.sp)
                            }
                        }
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                IdSlotPickerCard(
                                    title = "Front Side",
                                    subtitle = "Tap to scan or pick",
                                    badge = "Front",
                                    modifier = Modifier.weight(1f).height(156.dp),
                                    onClick = { sourcePickFor = IdSide.FRONT },
                                )
                                IdSlotPickerCard(
                                    title = "Back Side",
                                    subtitle = "Optional",
                                    badge = "Back",
                                    modifier = Modifier.weight(1f).height(156.dp),
                                    onClick = { sourcePickFor = IdSide.BACK },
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

                // ── STAGE 2: MAIN ID STUDIO ──────────────────────────────────
                IdStage.STUDIO -> {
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
                                TextButton(onClick = { studio.resetAll() }) {
                                    Text("Change", color = p.textMuted, fontSize = 12.sp)
                                }
                                Text("ID Card Studio", color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = if (layout.placedPairs == 1) "1 pair" else "${layout.placedPairs} pairs",
                                    color = p.accent1,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }

                        // Live Exact-mm Paper Preview + Front/Back Crop Chips
                        item {
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    val aspect = (layout.paperWidthMm / layout.paperHeightMm).toFloat()
                                    val frontBmp = studio.frontPreview ?: studio.frontFlat
                                    val backBmp = studio.backPreview ?: studio.backFlat

                                    BoxWithConstraints(
                                        modifier = Modifier.fillMaxWidth(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        val maxH = 228.dp
                                        val maxW = maxWidth - 12.dp
                                        val fitW = min(maxW.value, maxH.value * aspect).dp
                                        val fitH = (fitW.value / aspect).dp

                                        Canvas(
                                            modifier = Modifier
                                                .size(fitW, fitH)
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(Color.White),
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
                                                if (studio.watermarkEnabled && studio.watermarkText.isNotBlank()) {
                                                    clipRect(l, t, l + w, t + h) {
                                                        rotate(-22f, Offset(l + w / 2f, t + h / 2f)) {
                                                            drawRect(Color(0x180F172A), Offset(l + w * 0.1f, t + h * 0.42f), Size(w * 0.8f, h * 0.16f))
                                                        }
                                                    }
                                                }
                                                studio.borderStyle.colorInt?.let { c ->
                                                    drawRect(Color(c), Offset(l, t), Size(w, h), style = Stroke(width = 2f))
                                                }
                                                when (studio.cutStyle) {
                                                    CutGuideStyle.OFF -> Unit
                                                    CutGuideStyle.BOX -> drawRect(Color(0xFF52525B), Offset(l, t), Size(w, h), style = Stroke(width = 1.1f))
                                                    CutGuideStyle.DASHED -> drawRect(Color(0xFF52525B), Offset(l, t), Size(w, h), style = Stroke(width = 1.1f, pathEffect = dashed))
                                                    CutGuideStyle.CORNERS -> {
                                                        val mk = (min(w, h) * 0.16f).coerceIn(5f, 12f)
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
                                    }

                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        GlassActionPill("Crop Front", Modifier.weight(1f)) {
                                            if (studio.frontSource != null) croppingSide = IdSide.FRONT else sourcePickFor = IdSide.FRONT
                                        }
                                        GlassActionPill(if (studio.backSource != null) "Crop Back" else "+ Add Back", Modifier.weight(1f)) {
                                            if (studio.backSource != null) croppingSide = IdSide.BACK else sourcePickFor = IdSide.BACK
                                        }
                                    }
                                    if (layout.usedStackedFallback) {
                                        Text("Narrow paper — switched to Stacked automatically.", color = p.textMuted, fontSize = 11.sp)
                                    }
                                }
                            }
                        }

                        // Scan Cleanup Capsule + Collapsible Enhance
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
                                    Row(
                                        modifier = Modifier.fillMaxWidth().clickable { enhanceOpen = !enhanceOpen },
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text("Enhance", color = p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                        val isCustom = studio.brightness != 0f || studio.contrast != 1f || studio.sharpness > 0.01f
                                        Text(
                                            text = if (isCustom) "Custom ${if (enhanceOpen) "▴" else "▾"}" else if (enhanceOpen) "▴" else "▾",
                                            color = if (isCustom) p.accent1 else p.textMuted,
                                            fontSize = 11.sp,
                                        )
                                    }
                                    AnimatedVisibility(visible = enhanceOpen) {
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            IdSlider("Brightness", studio.brightness, -0.35f..0.35f) { studio.brightness = it }
                                            IdSlider("Contrast", studio.contrast, 0.70f..1.80f) { studio.contrast = it }
                                            IdSlider("Sharpness", studio.sharpness, 0f..1f) { studio.sharpness = it }
                                        }
                                    }
                                }
                            }
                        }

                        // Layout, Paper, Card Size & Sets
                        item {
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("Layout", color = p.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                        GlassCapsule(
                                            items = IdArrangeMode.entries,
                                            selected = studio.arrange,
                                            labelOf = { it.label },
                                            onSelect = { studio.arrange = it },
                                            modifier = Modifier.width(196.dp),
                                        )
                                    }
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("Paper", color = p.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                        GlassCapsule(
                                            items = IdPaperPreset.entries,
                                            selected = studio.paper,
                                            labelOf = { it.label },
                                            onSelect = { studio.paper = it },
                                            modifier = Modifier.width(196.dp),
                                        )
                                    }
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("Card Size", color = p.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                        GlassCapsule(
                                            items = IdCardSizePreset.entries,
                                            selected = studio.cardSize,
                                            labelOf = { it.label },
                                            onSelect = { studio.cardSize = it },
                                            modifier = Modifier.width(210.dp),
                                        )
                                    }
                                    if (studio.cardSize == IdCardSizePreset.CUSTOM) {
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
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("Sets / Copies", color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            GlassMiniRound("−", enabled = layout.placedPairs > 1) { studio.pairs = (layout.placedPairs - 1).coerceAtLeast(1) }
                                            Text(layout.placedPairs.toString(), color = p.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(22.dp), textAlign = TextAlign.Center)
                                            GlassMiniRound("+", enabled = layout.placedPairs < layout.maxPairs) { studio.pairs = (layout.placedPairs + 1).coerceAtMost(layout.maxPairs) }
                                        }
                                    }
                                }
                            }
                        }

                        // Collapsible Layout Options + KYC Watermark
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
                                            IdSlider("Card Gap (${studio.gapMm.toInt()} mm)", studio.gapMm.toFloat(), 0f..12f) {
                                                studio.gapMm = it.roundToInt().toDouble()
                                            }
                                            IdSlider("Edge Margin (${studio.marginMm.toInt()} mm)", studio.marginMm.toFloat(), 0f..16f) {
                                                studio.marginMm = it.roundToInt().toDouble()
                                            }
                                            Text("Cut Guides", color = p.textMuted, fontSize = 11.sp)
                                            GlassCapsule(
                                                items = CutGuideStyle.entries,
                                                selected = studio.cutStyle,
                                                labelOf = { it.label },
                                                onSelect = { studio.cutStyle = it },
                                            )
                                            Text("Border", color = p.textMuted, fontSize = 11.sp)
                                            GlassCapsule(
                                                items = PhotoBorderStyle.entries,
                                                selected = studio.borderStyle,
                                                labelOf = { it.label },
                                                onSelect = { studio.borderStyle = it },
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
                                    enabled = !isExporting && studio.frontFlat != null,
                                    modifier = Modifier.weight(1f).height(50.dp),
                                    shape = RoundedCornerShape(16.dp),
                                ) {
                                    Text("Save", color = p.textPrimary, fontWeight = FontWeight.SemiBold)
                                }
                                Button(
                                    onClick = { exportId(SheetExportFormat.PDF, thenPrint = true) },
                                    enabled = !isExporting && studio.frontFlat != null,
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

        // Transient floating toast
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

    // Source Picker Popup (Gallery / Camera)
    sourcePickFor?.let { side ->
        Dialog(onDismissRequest = { sourcePickFor = null }) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.background(p.surfaceElevated.copy(alpha = 0.95f)).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(if (side == IdSide.FRONT) "Add Front Side" else "Add Back Side", color = p.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    GlassActionPill("Camera", Modifier.fillMaxWidth()) {
                        sourcePickFor = null
                        launchCamera(side)
                    }
                    GlassActionPill("Gallery", Modifier.fillMaxWidth()) {
                        sourcePickFor = null
                        activeGallerySide = side.name
                        galleryLauncher.launch(arrayOf("image/*"))
                    }
                }
            }
        }
    }

    // 4-Corner Perspective Crop Dialog (with magnifier loupe!)
    croppingSide?.let { side ->
        val src = if (side == IdSide.FRONT) studio.frontSource else studio.backSource
        val initialQuad = if (side == IdSide.FRONT) studio.frontQuad else studio.backQuad
        if (src != null) {
            FourCornerCropDialog(
                title = if (side == IdSide.FRONT) "Crop Front" else "Crop Back",
                side = side,
                source = src,
                initialQuad = initialQuad,
                onRotate90 = {
                    val rotated = IdCardProcessor.rotate90(src)
                    if (side == IdSide.FRONT) {
                        studio.frontSource = rotated
                        studio.frontQuad = NormalizedQuad.FULL
                    } else {
                        studio.backSource = rotated
                        studio.backQuad = NormalizedQuad.FULL
                    }
                },
                onDone = { quad ->
                    croppingSide = null
                    scope.launch {
                        val outW = 1012
                        val outH = (outW * (cardH / cardW)).roundToInt().coerceIn(400, 1400)
                        val flat = withContext(Dispatchers.Default) {
                            IdCardProcessor.perspectiveCrop(src, quad, outputWidth = outW, outputHeight = outH)
                        }
                        if (side == IdSide.FRONT) {
                            studio.frontQuad = quad
                            studio.frontFlat = flat
                        } else {
                            studio.backQuad = quad
                            studio.backFlat = flat
                        }
                    }
                },
                onDismiss = { croppingSide = null },
            )
        }
    }

    // Save / Share Popup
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

@Composable
private fun FourCornerCropDialog(
    title: String,
    side: IdSide,
    source: Bitmap,
    initialQuad: NormalizedQuad,
    onRotate90: () -> Unit,
    onDone: (NormalizedQuad) -> Unit,
    onDismiss: () -> Unit,
) {
    var quad by remember(source, initialQuad) { mutableStateOf(initialQuad) }
    var draggingCorner by remember { mutableIntStateOf(-1) }
    var dragPos by remember { mutableStateOf(Offset.Zero) }
    var detecting by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf<String?>(null) }
    val latestQuad by rememberUpdatedState(quad)
    val scope = rememberCoroutineScope()

    LaunchedEffect(hint) {
        if (hint != null) { delay(2000L); hint = null }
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
                    onClick = { onDone(quad) },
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
                val imgAspect = (source.width.toFloat() / source.height.toFloat().coerceAtLeast(1f)).coerceAtLeast(0.2f)
                val maxW = maxWidth
                val maxH = maxHeight
                val boxW = if (maxW.value / maxH.value.coerceAtLeast(1f) > imgAspect) (maxH.value * imgAspect).dp else maxW
                val boxH = (boxW.value / imgAspect).dp

                Box(modifier = Modifier.size(boxW, boxH).clipToBounds()) {
                    Image(
                        bitmap = remember(source) { source.asImageBitmap() },
                        contentDescription = "ID card crop source",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(source) {
                                detectDragGestures(
                                    onDragStart = { start ->
                                        val w = size.width.toFloat().coerceAtLeast(1f)
                                        val h = size.height.toFloat().coerceAtLeast(1f)
                                        val q = latestQuad
                                        val pts = listOf(q.tl, q.tr, q.br, q.bl).map { Offset(it.x * w, it.y * h) }
                                        val closestIdx = pts.indices.minByOrNull { hypot(start.x - pts[it].x, start.y - pts[it].y) } ?: -1
                                        if (closestIdx >= 0 && hypot(start.x - pts[closestIdx].x, start.y - pts[closestIdx].y) <= 96f) {
                                            draggingCorner = closestIdx
                                            dragPos = start
                                        }
                                    },
                                    onDragEnd = { draggingCorner = -1 },
                                    onDragCancel = { draggingCorner = -1 },
                                    onDrag = { change, _ ->
                                        if (draggingCorner < 0) return@detectDragGestures
                                        change.consume()
                                        val w = size.width.toFloat().coerceAtLeast(1f)
                                        val h = size.height.toFloat().coerceAtLeast(1f)
                                        val nx = (change.position.x / w).coerceIn(0f, 1f)
                                        val ny = (change.position.y / h).coerceIn(0f, 1f)
                                        dragPos = Offset(nx * w, ny * h)
                                        val q = latestQuad
                                        quad = when (draggingCorner) {
                                            0 -> q.copy(tl = NormPoint(nx, ny))
                                            1 -> q.copy(tr = NormPoint(nx, ny))
                                            2 -> q.copy(br = NormPoint(nx, ny))
                                            else -> q.copy(bl = NormPoint(nx, ny))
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

                        val path = Path().apply {
                            moveTo(tl.x, tl.y); lineTo(tr.x, tr.y); lineTo(br.x, br.y); lineTo(bl.x, bl.y); close()
                        }
                        drawPath(path, Color(0x18FFFFFF))
                        drawPath(path, Color.White, style = Stroke(width = 3f))

                        listOf(tl, tr, br, bl).forEachIndexed { idx, pt ->
                            val active = idx == draggingCorner
                            drawCircle(Color(0x55FAFAFA), radius = if (active) 24f else 18f, center = pt)
                            drawCircle(Color.White, radius = if (active) 24f else 18f, center = pt, style = Stroke(width = 3f))
                        }

                        // Circular crosshair loupe above finger while dragging a corner
                        if (draggingCorner >= 0) {
                            val lx = dragPos.x.coerceIn(50f, w - 50f)
                            val ly = (dragPos.y - 105f).coerceAtLeast(52f)
                            drawCircle(Color(0xCC09090B), radius = 44f, center = Offset(lx, ly))
                            drawCircle(Color.White, radius = 44f, center = Offset(lx, ly), style = Stroke(width = 2.5f))
                            drawLine(Color.White, Offset(lx - 12f, ly), Offset(lx + 12f, ly), strokeWidth = 2f)
                            drawLine(Color.White, Offset(lx, ly - 12f), Offset(lx, ly + 12f), strokeWidth = 2f)
                        }
                    }
                }
            }

            hint?.let { msg ->
                Box(
                    modifier = Modifier.fillMaxWidth().background(Color(0xFF0E0E11)).padding(top = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(msg, color = Color(0xFF34D399), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().background(Color(0xFF0E0E11)).padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GlassActionPill("↻ 90°", Modifier.weight(0.9f), onClick = onRotate90)
                GlassActionPill(if (detecting) "Scanning…" else "Auto Detect", Modifier.weight(1.2f)) {
                    if (detecting) return@GlassActionPill
                    detecting = true
                    scope.launch {
                        val res = withContext(Dispatchers.Default) {
                            runCatching { IdCardProcessor.autoDetect(source) }.getOrNull()
                        }
                        when {
                            res == null || res.kind == IdDetectKind.NONE -> {
                                hint = "No clear card edge — drag corners manually"
                            }
                            res.kind == IdDetectKind.AADHAAR_SHEET && res.secondaryQuad != null -> {
                                quad = if (side == IdSide.FRONT) res.primaryQuad else res.secondaryQuad
                                hint = if (side == IdSide.FRONT) "Snapped to Front card" else "Snapped to Back card"
                            }
                            else -> {
                                quad = res.primaryQuad
                                hint = "Card edges detected"
                            }
                        }
                        detecting = false
                    }
                }
                GlassActionPill("Reset", Modifier.weight(0.8f)) { quad = NormalizedQuad.FULL }
            }
        }
    }
}

@Composable
private fun IdSlotPickerCard(title: String, subtitle: String, badge: String, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalPrintBookPalette.current
    GlassCard(modifier = modifier, onClick = onClick) {
        Column(
            modifier = Modifier.fillMaxSize().padding(14.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp, 46.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(p.surfaceElevated.copy(alpha = 0.5f))
                    .border(1.dp, p.glassBorder, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(badge, color = p.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.height(10.dp))
            Text(title, color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = p.textMuted, fontSize = 11.sp)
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
            .padding(vertical = 9.dp, horizontal = 12.dp),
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
private fun IdSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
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
