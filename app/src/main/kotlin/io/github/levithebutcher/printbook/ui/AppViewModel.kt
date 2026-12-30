package io.github.levithebutcher.printbook.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.levithebutcher.printbook.AppContainer
import io.github.levithebutcher.printbook.idcard.IdArrangeMode
import io.github.levithebutcher.printbook.idcard.IdCardSizePreset
import io.github.levithebutcher.printbook.idcard.IdCleanupFilter
import io.github.levithebutcher.printbook.idcard.IdPaperOrientation
import io.github.levithebutcher.printbook.idcard.IdPaperPreset
import io.github.levithebutcher.printbook.idcard.IdSourceKind
import io.github.levithebutcher.printbook.idcard.NormalizedQuad
import io.github.levithebutcher.printbook.photo.AdjustState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import io.github.levithebutcher.printbook.photo.CropAspectPreset
import io.github.levithebutcher.printbook.photo.CutGuideStyle
import io.github.levithebutcher.printbook.photo.PaperOrientation
import io.github.levithebutcher.printbook.photo.PaperPreset
import io.github.levithebutcher.printbook.photo.PhotoBgPreset
import io.github.levithebutcher.printbook.photo.PhotoBorderStyle
import io.github.levithebutcher.printbook.photo.PhotoSizePreset
import io.github.levithebutcher.printbook.photo.TextState
import io.github.levithebutcher.printbook.core.model.PrinterIssue
import io.github.levithebutcher.printbook.core.model.PrinterState
import io.github.levithebutcher.printbook.data.PrintBookPrefs
import io.github.levithebutcher.printbook.data.RecentFile
import io.github.levithebutcher.printbook.data.SavedPrinter
import io.github.levithebutcher.printbook.data.SavedUsb
import io.github.levithebutcher.printbook.ui.theme.PrintBookThemeId
import io.github.levithebutcher.printbook.job.RefCountedDocument
import io.github.levithebutcher.printbook.platform.usb.AttachedUsbPrinter
import io.github.levithebutcher.printbook.platform.render.DocumentOpenException
import io.github.levithebutcher.printbook.route.ipp.AddressProbeException
import io.github.levithebutcher.printbook.route.ipp.IppAddressProbe
import io.github.levithebutcher.printbook.transport.network.DiscoveredPrinter
import io.github.levithebutcher.printbook.transport.network.PrinterAddress
import io.github.levithebutcher.printbook.transport.network.TcpConnector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Live status of a saved printer, shown on the home screen. */
sealed interface PrinterStatus {
    data object Checking : PrinterStatus
    data class Online(val state: PrinterState, val issues: List<PrinterIssue>) : PrinterStatus
    data object Unreachable : PrinterStatus

    /** A USB printer that is not plugged in. */
    data object Disconnected : PrinterStatus

    /** A USB printer that is plugged in but not yet allowed: Android asks the user once per plug-in. */
    data object NeedsPermission : PrinterStatus
}

/** The outcome of adding a USB printer. */
sealed interface AddUsbResult {
    data class Added(val printer: SavedPrinter) : AddUsbResult
    data object PermissionDenied : AddUsbResult
    data object Unsupported : AddUsbResult
    data class Failed(val message: String) : AddUsbResult
}

/** The outcome of trying to add a printer. */
sealed interface AddResult {
    data class Added(val printer: SavedPrinter) : AddResult
    data object InvalidAddress : AddResult
    data class Failed(val reason: AddressProbeException.Reason) : AddResult
}

sealed interface OpenResult {
    data object Opened : OpenResult
    data object NoPrinter : OpenResult
    data class Failed(val reason: DocumentOpenException.Reason) : OpenResult
}

class AppViewModel(private val container: AppContainer) : ViewModel() {
    /** Persists Photo Studio work across bottom-nav tab switches (Photo -> ID -> Home -> Print -> Photo). */
    val photoStudio = PhotoStudioStateHolder()

    /** Persists ID Card Studio work across bottom-nav tab switches. */
    val idStudio = IdStudioStateHolder()

    val printers: StateFlow<List<SavedPrinter>> = container.printerStore.printers
    val prefs: StateFlow<PrintBookPrefs> = container.prefsStore.prefs
    val recentFiles: StateFlow<List<RecentFile>> = container.recentFilesStore.items
    val job = container.jobManager.state

    private val _statuses = MutableStateFlow<Map<String, PrinterStatus>>(emptyMap())
    val statuses: StateFlow<Map<String, PrinterStatus>> = _statuses.asStateFlow()

    private val _session = MutableStateFlow<PrintSession?>(null)
    val session: StateFlow<PrintSession?> = _session.asStateFlow()

    private val _openError = MutableStateFlow<DocumentOpenException.Reason?>(null)
    val openError: StateFlow<DocumentOpenException.Reason?> = _openError.asStateFlow()

    /** The printer used for the next document: the one the user chose last, else the first. */
    private val _selectedPrinterId = MutableStateFlow<String?>(null)
    val selectedPrinterId: StateFlow<String?> = _selectedPrinterId.asStateFlow()

    private val _discovered = MutableStateFlow<List<DiscoveredPrinter>>(emptyList())

    /** Printers found by mDNS that are not saved yet. Empty unless [startDiscovery] is running. */
    val discovered: StateFlow<List<DiscoveredPrinter>> = _discovered.asStateFlow()
    private var discoveryJob: Job? = null

    /** USB printers that are plugged in now. */
    val usbPrinters: StateFlow<List<AttachedUsbPrinter>> = container.usbMonitor.attached

    init {
        photoStudio.loadSheetPrefs(container.prefsStore.prefs.value)
        idStudio.loadPrefs(container.prefsStore.prefs.value)
        refreshStatuses()
        // A cable plugged in or pulled out, or a permission granted, changes what the USB printers can do.
        viewModelScope.launch {
            container.usbMonitor.attached.drop(1).collect { refreshStatuses() }
        }
    }

    fun persistIdPrefs() {
        container.prefsStore.update { cur ->
            cur.copy(
                idLastSource = idStudio.lastSource.name,
                idFilter = idStudio.filter.name,
                idArrange = idStudio.arrange.name,
                idPaper = idStudio.paper.name,
                idOrientation = idStudio.orientation.name,
                idCardSize = idStudio.cardSize.name,
                idCustomW = idStudio.customW,
                idCustomH = idStudio.customH,
                idPairs = idStudio.pairs,
                idGapMm = idStudio.gapMm,
                idMarginMm = idStudio.marginMm,
                idCutStyle = idStudio.cutStyle.name,
                idExportDpi = idStudio.exportDpi,
                idWatermarkEnabled = idStudio.watermarkEnabled,
                idWatermarkText = idStudio.watermarkText,
            )
        }
    }

    fun persistSheetPrefs() {
        container.prefsStore.update { cur ->
            cur.copy(
                sheetPaper = photoStudio.paper.name,
                sheetOrientation = photoStudio.orientation.name,
                sheetSize = photoStudio.sizePreset.name,
                sheetCustomW = photoStudio.customW,
                sheetCustomH = photoStudio.customH,
                sheetGapMm = photoStudio.gapMm,
                sheetMarginMm = photoStudio.marginMm,
                sheetCutStyle = photoStudio.cutStyle.name,
                sheetBorderStyle = photoStudio.borderStyle.name,
                sheetExportDpi = photoStudio.exportDpi,
            )
        }
    }

    fun startDiscovery() {
        if (discoveryJob?.isActive == true) return
        discoveryJob = viewModelScope.launch {
            container.discovery.discover().collect { found ->
                val saved = printers.value.map { it.hostHeader to it.path }.toSet()
                _discovered.value = found.filterNot { (if (it.port == 631) it.host else "${it.host}:${it.port}") to it.path in saved }
            }
        }
    }

    fun stopDiscovery() {
        discoveryJob?.cancel()
        discoveryJob = null
        _discovered.value = emptyList()
    }

    fun selectPrinter(id: String) {
        _selectedPrinterId.value = id
    }

    private fun chosenPrinter(): SavedPrinter? = printers.value.firstOrNull { it.id == _selectedPrinterId.value } ?: printers.value.firstOrNull()

    // --- printers ---------------------------------------------------------------------------------

    fun refreshStatuses() {
        // A USB printer in the middle of a job must not be opened a second time just to look at it.
        val busy = container.jobManager.isBusy
        val list = printers.value.filterNot { it.isUsb && busy }
        _statuses.update { old -> old + list.associate { it.id to PrinterStatus.Checking } }
        viewModelScope.launch {
            list.map { printer ->
                async(Dispatchers.IO) { _statuses.update { it + (printer.id to statusOf(printer)) } }
            }.awaitAll()
        }
    }

    private fun statusOf(printer: SavedPrinter): PrinterStatus {
        if (printer.isUsb) {
            val attached = container.printerRouter.attachedFor(printer) ?: return PrinterStatus.Disconnected
            if (!attached.hasPermission) return PrinterStatus.NeedsPermission
        }
        return runCatching { container.printerRouter.open(printer, connectTimeoutMillis = 3_000).use { it.protocol.probe() } }
            .fold({ PrinterStatus.Online(it.state, it.issues) }, { PrinterStatus.Unreachable })
    }

    suspend fun addPrinter(text: String): AddResult {
        val address = PrinterAddress.parse(text) ?: return AddResult.InvalidAddress
        return withContext(Dispatchers.IO) {
            try {
                val found = IppAddressProbe.probe(address) { TcpConnector(it.host, it.port, connectTimeoutMillis = 4_000) }
                val saved = SavedPrinter(
                    id = "ipp:${address.hostHeader}${found.path}",
                    name = found.probe.makeAndModel?.takeIf { it.isNotBlank() } ?: address.host,
                    host = address.host,
                    port = address.port,
                    path = found.path,
                    makeAndModel = found.probe.makeAndModel,
                )
                container.printerStore.add(saved)
                _selectedPrinterId.value = saved.id
                _statuses.update { it + (saved.id to PrinterStatus.Online(found.probe.state, found.probe.issues)) }
                AddResult.Added(saved)
            } catch (e: AddressProbeException) {
                AddResult.Failed(e.reason)
            }
        }
    }

    /**
     * Adds a USB printer that is plugged in: asks Android for permission, asks the printer what it is, and
     * saves it. Must be called while the app is in the foreground (the permission dialog needs it).
     */
    suspend fun addUsbPrinter(attached: AttachedUsbPrinter): AddUsbResult {
        if (!attached.usable) return AddUsbResult.Unsupported
        if (!attached.hasPermission && !container.usbMonitor.requestPermission(attached)) return AddUsbResult.PermissionDenied
        // Permission makes the serial number readable, so take the device as it is now.
        val now = container.usbMonitor.attached.value.firstOrNull { it.deviceName == attached.deviceName } ?: return AddUsbResult.Failed("The printer was unplugged")
        val info = now.info
        val saved = SavedPrinter(
            id = SavedPrinter.usbId(info.vendorId, info.productId, info.serialNumber),
            name = info.displayName,
            usb = SavedUsb(info.vendorId, info.productId, info.serialNumber),
        )
        return withContext(Dispatchers.IO) {
            try {
                val probe = container.printerRouter.open(saved).use { it.protocol.probe() }
                val named = saved.copy(name = probe.makeAndModel?.takeIf { it.isNotBlank() } ?: saved.name, makeAndModel = probe.makeAndModel)
                container.printerStore.add(named)
                _selectedPrinterId.value = named.id
                _statuses.update { it + (named.id to PrinterStatus.Online(probe.state, probe.issues)) }
                AddUsbResult.Added(named)
            } catch (e: java.io.IOException) {
                container.diagnostics.log("add usb printer failed: ${e.message}")
                AddUsbResult.Failed(e.message ?: "The printer did not answer")
            }
        }
    }

    /** Asks Android to let PrintBook use a saved USB printer that is plugged in (the card's "Allow" button). */
    fun allowUsb(printer: SavedPrinter) {
        val attached = container.printerRouter.attachedFor(printer) ?: return
        viewModelScope.launch { container.usbMonitor.requestPermission(attached) }
    }

    /** True if a USB printer is plugged in that has not been added yet. Used when the cable is plugged in while the app is closed. */
    fun hasUnsavedUsbPrinter(): Boolean {
        container.usbMonitor.refresh()
        val saved = printers.value.mapNotNull { it.usb }
        return usbPrinters.value.any { a -> a.usable && saved.none { a.matches(it.vendorId, it.productId, it.serialNumber) } }
    }

    /** The text of the diagnostics report, for the user to share. */
    fun diagnosticsReport(context: android.content.Context): String = container.diagnostics.report(context, container.usbMonitor.attached.value)

    fun removePrinter(id: String) {
        container.printerStore.remove(id)
        _statuses.update { it - id }
    }

    // --- documents --------------------------------------------------------------------------------

    fun openDocument(uri: Uri): OpenResult {
        val printer = chosenPrinter()
        if (printer == null) return OpenResult.NoPrinter
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { container.documentOpener.open(uri) } }
            result.onSuccess { doc ->
                if (prefs.value.autoSaveRecent) {
                    val kind = if (doc.pdf != null) "PDF" else "IMG"
                    container.recentFilesStore.record(
                        RecentFile(
                            uriString = uri.toString(),
                            name = doc.name,
                            kind = kind,
                            subtitle = if (kind == "PDF") "${doc.pageCount} page(s) • Saved locally" else "Image • Saved locally",
                            timestampMs = System.currentTimeMillis(),
                        ),
                    )
                }
                _session.value?.close()
                _session.value = PrintSession(container, RefCountedDocument(doc), printers.value, printer)
            }.onFailure { e ->
                _openError.value = (e as? DocumentOpenException)?.reason ?: DocumentOpenException.Reason.UNREADABLE
            }
        }
        return OpenResult.Opened
    }

    // --- PrintBook preferences & recent files -----------------------------------------------------

    fun setTheme(themeId: PrintBookThemeId) {
        container.prefsStore.update { it.copy(themeKey = themeId.name) }
    }

    fun setGlassmorphicNav(enabled: Boolean) {
        container.prefsStore.update { it.copy(glassmorphicNav = enabled) }
    }

    fun setAutoSaveRecent(enabled: Boolean) {
        container.prefsStore.update { it.copy(autoSaveRecent = enabled) }
    }

    fun removeRecentFile(uriString: String) {
        container.recentFilesStore.remove(uriString)
    }

    fun clearRecentFiles() {
        container.recentFilesStore.clear()
    }

    fun recordSavedExport(uri: Uri, name: String, subtitle: String, kind: String = "PDF") {
        container.recentFilesStore.record(
            RecentFile(
                uriString = uri.toString(),
                name = name,
                kind = kind,
                subtitle = subtitle,
                timestampMs = System.currentTimeMillis(),
            ),
        )
    }

    fun cancelJob() = container.jobManager.cancel()

    fun confirmReloaded() = container.jobManager.confirmReloaded()

    fun dismissJob() = container.jobManager.dismiss()

    fun clearOpenError() {
        _openError.value = null
    }

    fun closeSession() {
        _session.value?.close()
        _session.value = null
        refreshStatuses()
    }

    override fun onCleared() {
        _session.value?.close()
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = AppViewModel(container) as T
    }
}

enum class StudioStage { PICK, EDIT, SHEET }
enum class EditTool(val label: String) { CROP("Crop"), BG("BG"), ADJUST("Adjust"), TEXT("Text") }
enum class BgBrushMode(val label: String) { VIEW("View"), RESTORE("Restore"), ERASE("Erase") }

data class BgSnapshot(val preset: PhotoBgPreset, val mask: Bitmap?)

/**
 * ViewModel-scoped Photo Studio state holder with bounded bitmap undo stacks (max 6)
 * to prevent OutOfMemoryError while keeping edits intact across tab switches.
 */
class PhotoStudioStateHolder {
    companion object {
        const val MAX_BITMAP_HISTORY = 6
        const val MAX_STATE_HISTORY = 20
    }

    var stage by mutableStateOf(StudioStage.PICK)
    var activeTool by mutableStateOf(EditTool.CROP)

    var sourceBitmap by mutableStateOf<Bitmap?>(null)
    var croppedBitmap by mutableStateOf<Bitmap?>(null)
    var autoMaskBitmap by mutableStateOf<Bitmap?>(null)
    var maskBitmap by mutableStateOf<Bitmap?>(null)
    var bgBitmap by mutableStateOf<Bitmap?>(null)
    var previewAdjustedBitmap by mutableStateOf<Bitmap?>(null)
    var previewFinalBitmap by mutableStateOf<Bitmap?>(null)
    var comboPhotoBitmap by mutableStateOf<Bitmap?>(null)

    var cropAspect by mutableStateOf(CropAspectPreset.FREE)
    val cropUndo = mutableStateListOf<Bitmap>()
    val cropRedo = mutableStateListOf<Bitmap>()

    var bgPreset by mutableStateOf(PhotoBgPreset.ORIGINAL)
    var bgBrushMode by mutableStateOf(BgBrushMode.VIEW)
    var brushRadius by mutableFloatStateOf(0.055f)
    val bgUndo = mutableStateListOf<BgSnapshot>()
    val bgRedo = mutableStateListOf<BgSnapshot>()

    var adjustState by mutableStateOf(AdjustState())
    val adjustUndo = mutableStateListOf<AdjustState>()
    val adjustRedo = mutableStateListOf<AdjustState>()

    var textState by mutableStateOf(TextState())
    val textUndo = mutableStateListOf<TextState>()
    val textRedo = mutableStateListOf<TextState>()

    // Sheet settings
    var paper by mutableStateOf(PaperPreset.PHOTO_4X6)
    var orientation by mutableStateOf(PaperOrientation.PORTRAIT)
    var sizePreset by mutableStateOf(PhotoSizePreset.PASSPORT_IN_EU)
    var customW by mutableStateOf("35")
    var customH by mutableStateOf("45")
    var copies1 by mutableIntStateOf(6)
    var copies2 by mutableIntStateOf(2)
    var gapMm by mutableDoubleStateOf(2.0)
    var marginMm by mutableDoubleStateOf(3.0)
    var cutStyle by mutableStateOf(CutGuideStyle.BOX)
    var borderStyle by mutableStateOf(PhotoBorderStyle.NONE)
    var moreOptionsOpen by mutableStateOf(false)
    var exportDpi by mutableIntStateOf(300)
    var skippedSlots by mutableStateOf<Set<Int>>(emptySet())

    fun loadSheetPrefs(p: PrintBookPrefs) {
        paper = runCatching { PaperPreset.valueOf(p.sheetPaper) }.getOrDefault(PaperPreset.PHOTO_4X6)
        orientation = runCatching { PaperOrientation.valueOf(p.sheetOrientation) }.getOrDefault(PaperOrientation.PORTRAIT)
        sizePreset = runCatching { PhotoSizePreset.valueOf(p.sheetSize) }.getOrDefault(PhotoSizePreset.PASSPORT_IN_EU)
        customW = p.sheetCustomW.ifBlank { "35" }
        customH = p.sheetCustomH.ifBlank { "45" }
        gapMm = p.sheetGapMm.coerceIn(0.0, 10.0)
        marginMm = p.sheetMarginMm.coerceIn(0.0, 15.0)
        cutStyle = runCatching { CutGuideStyle.valueOf(p.sheetCutStyle) }.getOrDefault(CutGuideStyle.BOX)
        borderStyle = runCatching { PhotoBorderStyle.valueOf(p.sheetBorderStyle) }.getOrDefault(PhotoBorderStyle.NONE)
        exportDpi = if (p.sheetExportDpi == 600) 600 else 300
    }

    fun <T> push(undo: MutableList<T>, redo: MutableList<T>, snap: T, maxItems: Int) {
        undo.add(snap)
        while (undo.size > maxItems) undo.removeAt(0)
        redo.clear()
    }

    fun resetForNewPhoto(bmp: Bitmap) {
        sourceBitmap = bmp
        croppedBitmap = bmp
        autoMaskBitmap = null
        maskBitmap = null
        bgBitmap = bmp
        previewAdjustedBitmap = bmp
        previewFinalBitmap = bmp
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
}

enum class IdStage { PICK, STUDIO }

/** ViewModel-scoped ID Card Studio state so Front/Back scans survive tab switches. */
class IdStudioStateHolder {
    var stage by mutableStateOf(IdStage.PICK)

    var frontSource by mutableStateOf<Bitmap?>(null)
    var frontQuad by mutableStateOf(NormalizedQuad())
    var frontFlat by mutableStateOf<Bitmap?>(null)
    var frontPreview by mutableStateOf<Bitmap?>(null)

    var backSource by mutableStateOf<Bitmap?>(null)
    var backQuad by mutableStateOf(NormalizedQuad())
    var backFlat by mutableStateOf<Bitmap?>(null)
    var backPreview by mutableStateOf<Bitmap?>(null)

    var lastSource by mutableStateOf(IdSourceKind.GALLERY)
    var filter by mutableStateOf(IdCleanupFilter.MAGIC)
    var brightness by mutableFloatStateOf(0f)
    var contrast by mutableFloatStateOf(1f)
    var sharpness by mutableFloatStateOf(0f)

    var arrange by mutableStateOf(IdArrangeMode.STACKED)
    var paper by mutableStateOf(IdPaperPreset.A4)
    var orientation by mutableStateOf(IdPaperOrientation.PORTRAIT)
    var cardSize by mutableStateOf(IdCardSizePreset.STANDARD)
    var customW by mutableStateOf("85.6")
    var customH by mutableStateOf("54.0")
    var pairs by mutableIntStateOf(1)
    var gapMm by mutableDoubleStateOf(4.0)
    var marginMm by mutableDoubleStateOf(8.0)
    var cutStyle by mutableStateOf(CutGuideStyle.BOX)
    var exportDpi by mutableIntStateOf(300)

    var watermarkEnabled by mutableStateOf(false)
    var watermarkText by mutableStateOf(
        "FOR KYC ONLY • ${SimpleDateFormat("dd/MM/yyyy", Locale.ROOT).format(Date())}",
    )

    fun loadPrefs(p: PrintBookPrefs) {
        lastSource = runCatching { IdSourceKind.valueOf(p.idLastSource) }.getOrDefault(IdSourceKind.GALLERY)
        filter = runCatching { IdCleanupFilter.valueOf(p.idFilter) }.getOrDefault(IdCleanupFilter.MAGIC)
        arrange = runCatching { IdArrangeMode.valueOf(p.idArrange) }.getOrDefault(IdArrangeMode.STACKED)
        paper = runCatching { IdPaperPreset.valueOf(p.idPaper) }.getOrDefault(IdPaperPreset.A4)
        orientation = runCatching { IdPaperOrientation.valueOf(p.idOrientation) }.getOrDefault(IdPaperOrientation.PORTRAIT)
        cardSize = runCatching { IdCardSizePreset.valueOf(p.idCardSize) }.getOrDefault(IdCardSizePreset.STANDARD)
        customW = p.idCustomW.ifBlank { "85.6" }
        customH = p.idCustomH.ifBlank { "54.0" }
        pairs = p.idPairs.coerceIn(1, 20)
        gapMm = p.idGapMm.coerceIn(0.0, 12.0)
        marginMm = p.idMarginMm.coerceIn(0.0, 16.0)
        cutStyle = runCatching { CutGuideStyle.valueOf(p.idCutStyle) }.getOrDefault(CutGuideStyle.BOX)
        exportDpi = if (p.idExportDpi == 600) 600 else 300
        watermarkEnabled = p.idWatermarkEnabled
        if (p.idWatermarkText.isNotBlank()) watermarkText = p.idWatermarkText
    }

    fun resetAll() {
        frontSource = null; frontFlat = null; frontPreview = null; frontQuad = NormalizedQuad()
        backSource = null; backFlat = null; backPreview = null; backQuad = NormalizedQuad()
        brightness = 0f; contrast = 1f; sharpness = 0f
        stage = IdStage.PICK
    }
}
