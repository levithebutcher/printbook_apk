package io.github.levithebutcher.printbook.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.levithebutcher.printbook.R
import io.github.levithebutcher.printbook.core.model.PrinterState
import io.github.levithebutcher.printbook.core.model.Severity
import io.github.levithebutcher.printbook.data.RecentFile
import io.github.levithebutcher.printbook.data.SavedPrinter
import io.github.levithebutcher.printbook.photo.PhotoProcessor
import io.github.levithebutcher.printbook.ui.theme.LocalPrintBookPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Tab 1: Home — quick jump cards, compact printer summary (without the Print-tab tagline),
 * and locally recorded Recent & Saved Files.
 */
@Composable
fun PrintBookHomeTab(
    printers: List<SavedPrinter>,
    statuses: Map<String, PrinterStatus>,
    recentFiles: List<RecentFile>,
    onGoTab: (PrintBookTab) -> Unit,
    onOpenRecent: (RecentFile) -> Unit,
    onRemoveRecent: (RecentFile) -> Unit,
    onPickDocument: () -> Unit,
) {
    val p = LocalPrintBookPalette.current
    val firstPrinter = printers.firstOrNull()
    val firstStatus = firstPrinter?.let { statuses[it.id] }
    var previewFile by remember { mutableStateOf<RecentFile?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Printer quick card (click navigates to Print tab)
        item {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                onClick = { onGoTab(PrintBookTab.PRINT) },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(p.accent1.copy(alpha = 0.16f))
                            .border(1.dp, p.accent1.copy(alpha = 0.32f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("PR", color = p.accent1, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = firstPrinter?.name ?: "No printer added",
                            color = p.textPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = when (firstStatus) {
                                is PrinterStatus.Online -> "Ready to print"
                                PrinterStatus.NeedsPermission -> "USB permission required"
                                PrinterStatus.Disconnected -> "Cable disconnected"
                                PrinterStatus.Checking -> "Checking status…"
                                PrinterStatus.Unreachable -> "Not reachable"
                                null -> "Tap to add a USB or Wi-Fi printer"
                            },
                            color = p.textMuted,
                            fontSize = 12.sp,
                        )
                    }
                    val badgeColor = when (firstStatus) {
                        is PrinterStatus.Online -> p.success
                        PrinterStatus.NeedsPermission, PrinterStatus.Unreachable -> p.error
                        else -> p.textMuted
                    }
                    Text(
                        text = if (firstStatus is PrinterStatus.Online) "Ready" else "Manage",
                        color = badgeColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(badgeColor.copy(alpha = 0.14f))
                            .border(1.dp, badgeColor.copy(alpha = 0.28f), CircleShape)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }

        // 3 Quick-launch cards
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                QuickTile("Photo", "Edit & Scan", p.accent1, Modifier.weight(1f)) { onGoTab(PrintBookTab.PHOTO) }
                QuickTile("ID Sheet", "Passport A4", p.accent2, Modifier.weight(1f)) { onGoTab(PrintBookTab.ID) }
                QuickTile("Print PDF", "Direct USB", p.success, Modifier.weight(1f)) {
                    if (printers.isNotEmpty()) onPickDocument() else onGoTab(PrintBookTab.PRINT)
                }
            }
        }

        // Recent & Saved Files header
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "RECENT & SAVED FILES",
                    color = p.textMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp,
                )
                Text(
                    text = "${recentFiles.size} item${if (recentFiles.size == 1) "" else "s"}",
                    color = p.accent1,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        if (recentFiles.isEmpty()) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("No saved work yet", color = p.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Files you open or print stay listed here offline for quick re-printing.",
                            color = p.textMuted,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
        } else {
            items(recentFiles, key = { it.uriString }) { file ->
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { previewFile = file },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val tagColor = when (file.kind) {
                            "ID" -> p.accent2
                            "IMG" -> p.accent1
                            else -> Color(0xFFFB7185)
                        }
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(tagColor.copy(alpha = 0.16f))
                                .border(1.dp, tagColor.copy(alpha = 0.3f), RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(file.kind, color = tagColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(file.name, color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(file.subtitle, color = p.textMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        TextButton(onClick = { onOpenRecent(file) }) {
                            Text("Print", color = p.accent1, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        IconButton(onClick = { onRemoveRecent(file) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Delete, contentDescription = "Remove", tint = p.textMuted, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }

    previewFile?.let { file ->
        RecentFilePreviewDialog(
            file = file,
            onDismiss = { previewFile = null },
            onPrint = {
                previewFile = null
                onOpenRecent(file)
            },
        )
    }
}

@Composable
private fun RecentFilePreviewDialog(
    file: RecentFile,
    onDismiss: () -> Unit,
    onPrint: () -> Unit,
) {
    val context = LocalContext.current
    var pageIndex by remember(file.uriString) { mutableIntStateOf(0) }
    var pageCount by remember(file.uriString) { mutableIntStateOf(1) }
    var previewBmp by remember(file.uriString, pageIndex) { mutableStateOf<Bitmap?>(null) }
    var loadError by remember(file.uriString) { mutableStateOf<String?>(null) }
    var zoom by remember(file.uriString, pageIndex) { mutableFloatStateOf(1f) }
    var pan by remember(file.uriString, pageIndex) { mutableStateOf(Offset.Zero) }

    val isPdf = file.kind.equals("PDF", ignoreCase = true) || file.name.endsWith(".pdf", ignoreCase = true)

    LaunchedEffect(file.uriString, pageIndex) {
        loadError = null
        val uri = Uri.parse(file.uriString)
        runCatching {
            if (isPdf) {
                withContext(Dispatchers.IO) {
                    val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                        ?: error("File unavailable")
                    pfd.use {
                        PdfRenderer(it).use { renderer ->
                            val count = renderer.pageCount.coerceAtLeast(1)
                            val safeIdx = pageIndex.coerceIn(0, count - 1)
                            renderer.openPage(safeIdx).use { page ->
                                val maxSide = 1400f
                                val scale = (maxSide / maxOf(page.width, page.height)).coerceIn(0.5f, 3.0f)
                                val bmp = Bitmap.createBitmap(
                                    (page.width * scale).roundToInt().coerceAtLeast(1),
                                    (page.height * scale).roundToInt().coerceAtLeast(1),
                                    Bitmap.Config.ARGB_8888,
                                )
                                bmp.eraseColor(android.graphics.Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                count to bmp
                            }
                        }
                    }
                }
            } else {
                1 to PhotoProcessor.decodeUpright(context, uri, maxDimension = 1600)
            }
        }.onSuccess { (count, bmp) ->
            pageCount = count
            previewBmp = bmp
        }.onFailure {
            loadError = "Could not open preview. The file may have moved or been deleted."
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(modifier = Modifier.fillMaxSize().background(Color(0xFF050506))) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0E0E11))
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss) {
                    Text("← Back", color = Color(0xFFE4E4E7), fontSize = 13.sp)
                }
                Text(
                    text = file.name,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
                if (zoom > 1.05f) {
                    TextButton(onClick = { zoom = 1f; pan = Offset.Zero }) {
                        Text("Reset", color = Color(0xFFE4E4E7), fontSize = 12.sp)
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, panChange, zoomChange, _ ->
                            val newZ = (zoom * zoomChange).coerceIn(1f, 5f)
                            zoom = newZ
                            pan = if (newZ <= 1.02f) Offset.Zero else pan + panChange
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (zoom > 1.1f) { zoom = 1f; pan = Offset.Zero } else { zoom = 2.5f }
                            },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                when {
                    loadError != null -> Text(loadError!!, color = Color(0xFFA1A1AA), fontSize = 13.sp, modifier = Modifier.padding(24.dp))
                    previewBmp == null -> CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp)
                    else -> Image(
                        bitmap = remember(previewBmp) { previewBmp!!.asImageBitmap() },
                        contentDescription = file.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp)
                            .graphicsLayer {
                                scaleX = zoom
                                scaleY = zoom
                                translationX = pan.x
                                translationY = pan.y
                            },
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0E0E11))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (isPdf && pageCount > 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = { pageIndex = (pageIndex - 1).coerceAtLeast(0) }, enabled = pageIndex > 0) {
                            Text("‹ Prev", color = if (pageIndex > 0) Color.White else Color(0xFF52525B), fontSize = 12.sp)
                        }
                        Text("Page ${pageIndex + 1} / $pageCount", color = Color(0xFFD4D4D8), fontSize = 12.sp, modifier = Modifier.padding(horizontal = 12.dp))
                        TextButton(onClick = { pageIndex = (pageIndex + 1).coerceAtMost(pageCount - 1) }, enabled = pageIndex < pageCount - 1) {
                            Text("Next ›", color = if (pageIndex < pageCount - 1) Color.White else Color(0xFF52525B), fontSize = 12.sp)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                val uri = Uri.parse(file.uriString)
                                val mime = when {
                                    isPdf -> "application/pdf"
                                    file.name.endsWith(".png", ignoreCase = true) -> "image/png"
                                    else -> "image/jpeg"
                                }
                                val send = Intent(Intent.ACTION_SEND)
                                    .setType(mime)
                                    .putExtra(Intent.EXTRA_STREAM, uri)
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                context.startActivity(Intent.createChooser(send, "Share file"))
                            }
                        },
                        modifier = Modifier.weight(1f).height(46.dp),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text("Share", color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = onPrint,
                        modifier = Modifier.weight(1f).height(46.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF4F4F5)),
                    ) {
                        Text("Print", color = Color(0xFF09090B), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickTile(title: String, subtitle: String, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalPrintBookPalette.current
    GlassCard(modifier = modifier, onClick = onClick) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = tint, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = p.textMuted, fontSize = 11.sp)
        }
    }
}

/**
 * Tab 3: ID — Phase 1/2 placeholder updated for the user's confirmed Phase 3 role:
 * Aadhaar / PAN / Voter ID / Driving License front+back card resize & A4 copy sheet.
 */
@Composable
fun PrintBookIdTab(onPickPhotoToPrint: () -> Unit) {
    val p = LocalPrintBookPalette.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("ID Card Studio", color = p.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("Aadhaar, PAN & card copy layout • Phase 3", color = p.textMuted, fontSize = 12.sp)
            }
        }
        // Mini visual preview of front + back ID card on A4 sheet
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .width(146.dp)
                            .height(186.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        repeat(2) { idx ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFFE5E7EB))
                                    .border(1.dp, Color(0xFF9CA3AF), RoundedCornerShape(6.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(if (idx == 0) "Front" else "Back", color = Color(0xFF475569), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    Text("A4 Sheet • 85.6×54 mm Card Size • Phase 3", color = p.textMuted, fontSize = 12.sp)
                }
            }
        }
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Coming in Phase 3", color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("• Front + Back Aadhaar / PAN / Voter ID on one A4 page", color = p.textMuted, fontSize = 12.sp)
                    Text("• 4-corner perspective crop & straighten", color = p.textMuted, fontSize = 12.sp)
                    Text("• Doc Sharp / B&W photocopy cleanup filters", color = p.textMuted, fontSize = 12.sp)
                }
            }
        }
        item {
            OutlinedButton(
                onClick = onPickPhotoToPrint,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(16.dp),
            ) {
                Text("Print an Existing ID PDF", color = p.accent1, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/**
 * Tab 4: Print — the ONLY tab that displays "Epson L3310 • Offline Studio".
 * Hosts PrintBook's real printer management (USB OTG + IPP/Wi-Fi) and document picker.
 */
@Composable
fun PrintBookPrintTab(
    printers: List<SavedPrinter>,
    statuses: Map<String, PrinterStatus>,
    selectedId: String?,
    hasUsbAttached: Boolean,
    onSelect: (String) -> Unit,
    onAddPrinter: () -> Unit,
    onRemove: (SavedPrinter) -> Unit,
    onAllowUsb: (SavedPrinter) -> Unit,
    onPickDocument: () -> Unit,
) {
    val p = LocalPrintBookPalette.current
    val effectiveSelected = selectedId ?: printers.firstOrNull()?.id

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Exclusive Print-tab header with "Epson L3310 • Offline Studio"
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Direct USB Print", color = p.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        val usbColor = if (hasUsbAttached) p.success else p.textMuted
                        Text(
                            text = if (hasUsbAttached) "USB" else "OTG",
                            color = usbColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(usbColor.copy(alpha = 0.14f))
                                .border(1.dp, usbColor.copy(alpha = 0.3f), CircleShape)
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                    Text("Epson L3310 • Offline Studio", color = p.textMuted, fontSize = 12.sp)
                }
            }
        }

        if (printers.isEmpty()) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(stringResource(R.string.home_no_printers_title), color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Connect Epson L3310 via USB OTG cable (ESC/P-R) or add a Wi-Fi IPP printer.",
                            color = p.textMuted,
                            fontSize = 12.sp,
                        )
                        Button(
                            onClick = onAddPrinter,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = p.accent1),
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, tint = if (p.isLight) Color.White else Color(0xFF081018))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.home_add_printer), color = if (p.isLight) Color.White else Color(0xFF081018))
                        }
                    }
                }
            }
        } else {
            items(printers, key = { it.id }) { printer ->
                val status = statuses[printer.id] ?: PrinterStatus.Checking
                val selected = printer.id == effectiveSelected
                GlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (selected) Modifier.border(1.5.dp, p.accent1, RoundedCornerShape(20.dp)) else Modifier),
                    onClick = { onSelect(printer.id) },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected, onClick = { onSelect(printer.id) })
                        Column(Modifier.weight(1f)) {
                            Text(printer.name, color = p.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (printer.isUsb) "USB Cable • ESC/P-R / Auto" else printer.hostHeader,
                                color = p.textMuted,
                                fontSize = 11.sp,
                            )
                            StatusLineMini(status)
                        }
                        if (status == PrinterStatus.NeedsPermission) {
                            TextButton(onClick = { onAllowUsb(printer) }) {
                                Text(stringResource(R.string.printer_usb_allow), color = p.accent1, fontSize = 12.sp)
                            }
                        }
                        IconButton(onClick = { onRemove(printer) }) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.printer_remove), tint = p.textMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            item {
                OutlinedButton(
                    onClick = onAddPrinter,
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, tint = p.accent1, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.home_add_printer), color = p.accent1)
                }
            }

            item {
                Button(
                    onClick = onPickDocument,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.accent1),
                ) {
                    Text(
                        stringResource(R.string.home_print_document),
                        color = if (p.isLight) Color.White else Color(0xFF081018),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusLineMini(status: PrinterStatus) {
    val p = LocalPrintBookPalette.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
        when (status) {
            PrinterStatus.Checking -> {
                CircularProgressIndicator(modifier = Modifier.padding(end = 6.dp).size(12.dp), strokeWidth = 1.5.dp, color = p.accent1)
                Text(stringResource(R.string.printer_checking), color = p.textMuted, fontSize = 11.sp)
            }
            PrinterStatus.Unreachable -> Text(stringResource(R.string.printer_unreachable), color = p.error, fontSize = 11.sp)
            PrinterStatus.Disconnected -> Text(stringResource(R.string.printer_usb_disconnected), color = p.textMuted, fontSize = 11.sp)
            PrinterStatus.NeedsPermission -> Text(stringResource(R.string.printer_usb_needs_permission), color = p.error, fontSize = 11.sp)
            is PrinterStatus.Online -> {
                val problem = status.issues.firstOrNull { it.severity != Severity.INFO }
                when {
                    problem != null -> Text(issueText(problem), color = p.error, fontSize = 11.sp)
                    status.state == PrinterState.PRINTING -> Text(stringResource(R.string.printer_busy), color = p.accent1, fontSize = 11.sp)
                    status.state == PrinterState.STOPPED -> Text(stringResource(R.string.printer_stopped), color = p.error, fontSize = 11.sp)
                    else -> Text(stringResource(R.string.printer_ready), color = p.success, fontSize = 11.sp)
                }
            }
        }
    }
}
