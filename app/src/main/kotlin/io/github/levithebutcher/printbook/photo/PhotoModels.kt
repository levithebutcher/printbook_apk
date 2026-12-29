package io.github.levithebutcher.printbook.photo

import androidx.compose.ui.graphics.Color
import kotlin.math.floor

const val MM_PER_INCH = 25.4
const val PT_PER_MM = 72.0 / MM_PER_INCH

enum class PaperPreset(val label: String, val widthMm: Double, val heightMm: Double) {
    PHOTO_4X6("4×6\"", 4.0 * MM_PER_INCH, 6.0 * MM_PER_INCH),
    PHOTO_5X7("5×7\"", 5.0 * MM_PER_INCH, 7.0 * MM_PER_INCH),
    A4("A4", 210.0, 297.0),
    LETTER("Letter", 8.5 * MM_PER_INCH, 11.0 * MM_PER_INCH),
}

enum class PaperOrientation(val label: String) {
    PORTRAIT("Portrait"),
    LANDSCAPE("Landscape"),
}

enum class PhotoSizePreset(val label: String, val widthMm: Double, val heightMm: Double) {
    PASSPORT_IN_EU("Passport", 35.0, 45.0),
    VISA_US("Visa 2×2\"", 2.0 * MM_PER_INCH, 2.0 * MM_PER_INCH),
    STAMP("Stamp", 20.0, 25.0),
    WALLET("Wallet", 2.5 * MM_PER_INCH, 3.5 * MM_PER_INCH),
    POSTCARD("Postcard", 4.0 * MM_PER_INCH, 6.0 * MM_PER_INCH),
    CUSTOM("Custom", 35.0, 45.0),
}

enum class CropAspectPreset(val label: String, val ratio: Float?) {
    FREE("Free", null),
    PASSPORT("35×45", 35f / 45f),
    SQUARE("1:1", 1f),
    PHOTO_4X6("4×6", 4f / 6f),
}

enum class CutGuideStyle(val label: String) {
    OFF("Off"),
    BOX("Box"),
    CORNERS("Corners"),
    DASHED("Dashed"),
}

enum class PhotoBorderStyle(val label: String, val colorInt: Int?) {
    NONE("None", null),
    GREY("Grey", 0xFF9CA3AF.toInt()),
    BLACK("Black", 0xFF111827.toInt()),
}

enum class SheetExportFormat(val title: String, val subtitle: String, val ext: String) {
    PDF("PDF Document", "Exact mm size • Ready to print", "pdf"),
    JPG("JPG Image", "Compact file • Easy to share", "jpg"),
    PNG("PNG Image", "Lossless • Sharpest text & edges", "png"),
}

enum class TextStripMode(val label: String) {
    OVERLAY("Overlay"),
    BELOW("Below"),
}

enum class TextBgPreset(val label: String, val rgb: Int, val swatch: Color) {
    WHITE("White", 0xFFFFFF, Color(0xFFFFFFFF)),
    CREAM("Cream", 0xFFF7E7, Color(0xFFFFF7E7)),
    BLACK("Black", 0x111827, Color(0xFF111827)),
}

enum class TextColorPreset(val label: String, val colorInt: Int, val swatch: Color) {
    BLACK("Black", 0xFF000000.toInt(), Color(0xFF000000)),
    NAVY("Navy", 0xFF0F2957.toInt(), Color(0xFF0F2957)),
    WHITE("White", 0xFFFFFFFF.toInt(), Color(0xFFFFFFFF)),
}

enum class PhotoBgPreset(val label: String, val colorInt: Int?, val swatch: Color?) {
    ORIGINAL("Raw", null, null),
    WHITE("White", 0xFFFFFFFF.toInt(), Color(0xFFFFFFFF)),
    BLUE("Blue", 0xFFD9ECFF.toInt(), Color(0xFFD9ECFF)),
    RED("Red", 0xFFFDE2E2.toInt(), Color(0xFFFDE2E2)),
    GREY("Grey", 0xFFE5E7EB.toInt(), Color(0xFFE5E7EB)),
    DARK("Dark", 0xFF1F2937.toInt(), Color(0xFF1F2937)),
}

enum class PhotoFilterPreset(val label: String) {
    ORIGINAL("Original"),
    STUDIO("Studio"),
    PRINT_CRISP("Print Crisp"),
    NATURAL("Natural"),
    FAIR_STUDIO("Fair Studio"),
    VIVID("Vivid"),
    WARM("Warm"),
    COOL("Cool"),
    SOFT("Soft"),
    BW("B&W"),
    HIGH_BW("High B&W"),
}

data class NormalizedCropRect(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f,
) {
    val width: Float get() = (right - left).coerceAtLeast(0.05f)
    val height: Float get() = (bottom - top).coerceAtLeast(0.05f)
    val isFull: Boolean get() = left <= 0.001f && top <= 0.001f && right >= 0.999f && bottom >= 0.999f
}

/** Strict stage-scoped Adjust state (Filter + Intensity + 15 Light/Color/Detail controls). */
data class AdjustState(
    val filter: PhotoFilterPreset = PhotoFilterPreset.ORIGINAL,
    val filterIntensity: Float = 1f,
    // Light
    val exposure: Float = 0f,
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val midtones: Float = 1f,
    // Color
    val saturation: Float = 1f,
    val vibrance: Float = 0f,
    val warmth: Float = 0f,
    val tint: Float = 0f,
    // Detail & Finish
    val clarity: Float = 0f,
    val sharpness: Float = 0f,
    val smooth: Float = 0f,
    val fade: Float = 0f,
    val vignette: Float = 0f,
) {
    val isDefault: Boolean
        get() = this == AdjustState()

    fun autoEnhanced(): AdjustState = copy(
        exposure = 0.08f,
        contrast = 1.08f,
        highlights = -0.22f,
        shadows = 0.20f,
        vibrance = 0.16f,
        sharpness = 0.28f,
    )
}

/** Strict stage-scoped Text overlay state with continuous [labelTextScale] slider. */
data class TextState(
    val showLabelStrip: Boolean = false,
    val labelMode: TextStripMode = TextStripMode.OVERLAY,
    val labelName: String = "",
    val labelDate: String = "",
    val labelBg: TextBgPreset = TextBgPreset.WHITE,
    val labelTextColor: TextColorPreset = TextColorPreset.BLACK,
    val labelOpacity: Float = 0.92f,
    val labelHeightFactor: Float = 1.0f,
    val labelTextScale: Float = 1.0f, // 0.60 .. 1.50 continuous slider
    val labelDivider: Boolean = true,
    val labelUppercase: Boolean = true,
    val labelBold: Boolean = true,
) {
    val isDefault: Boolean
        get() = this == TextState()
}

data class SheetRectMm(val x: Double, val y: Double, val width: Double, val height: Double, val rotated: Boolean)

data class SheetSlotMm(
    val index: Int,
    val x: Double,
    val y: Double,
    val width: Double,
    val height: Double,
    val rotated: Boolean,
)

data class SheetGridResult(
    val paperWidthMm: Double,
    val paperHeightMm: Double,
    val slots: List<SheetSlotMm>,
    val maxPerSheet: Int,
)

data class SheetPlacement(
    val slot: SheetSlotMm,
    val photoIndex: Int, // 0 = Photo 1, 1 = Photo 2
)

data class SheetLayoutResult(
    val paperWidthMm: Double,
    val paperHeightMm: Double,
    val placements: List<SheetRectMm>,
    val maxPerSheet: Int,
)

/**
 * Exact-mm grid packer for person/passport/postcard photo sheets.
 * Supports Portrait/Landscape paper, custom margin, tap-to-skip used slots, and multi-photo combo sheets.
 */
object PhotoSheetLayout {
    fun computeGrid(
        paper: PaperPreset,
        orientation: PaperOrientation,
        photoWidthMm: Double,
        photoHeightMm: Double,
        gapMm: Double = 2.0,
        marginMm: Double = 3.0,
    ): SheetGridResult {
        val pw = if (orientation == PaperOrientation.LANDSCAPE) paper.heightMm else paper.widthMm
        val ph = if (orientation == PaperOrientation.LANDSCAPE) paper.widthMm else paper.heightMm
        val safeMargin = marginMm.coerceIn(0.0, 15.0)
        val safeW = photoWidthMm.coerceIn(10.0, pw)
        val safeH = photoHeightMm.coerceIn(10.0, ph)
        val usableW = (pw - safeMargin * 2.0).coerceAtLeast(safeW)
        val usableH = (ph - safeMargin * 2.0).coerceAtLeast(safeH)
        val gap = gapMm.coerceIn(0.0, 10.0)

        fun capacity(w: Double, h: Double): Triple<Int, Int, Int> {
            val cols = floor((usableW + gap) / (w + gap)).toInt().coerceAtLeast(0)
            val rows = floor((usableH + gap) / (h + gap)).toInt().coerceAtLeast(0)
            return Triple(cols, rows, cols * rows)
        }

        val normal = capacity(safeW, safeH)
        val turned = capacity(safeH, safeW)
        val useRotated = turned.third > normal.third
        val (cols, _, maxCount) = if (useRotated) turned else normal
        val cellW = if (useRotated) safeH else safeW
        val cellH = if (useRotated) safeW else safeH

        if (maxCount == 0) return SheetGridResult(pw, ph, emptyList(), 0)

        val slots = ArrayList<SheetSlotMm>(maxCount)
        for (i in 0 until maxCount) {
            val r = i / cols
            val c = i % cols
            val x = safeMargin + c * (cellW + gap)
            val y = safeMargin + r * (cellH + gap)
            slots += SheetSlotMm(index = i, x = x, y = y, width = cellW, height = cellH, rotated = useRotated)
        }
        return SheetGridResult(pw, ph, slots, maxCount)
    }

    /** Assigns Photo 1 copies and optional Photo 2 copies sequentially into non-skipped slots. */
    fun assignSlots(
        grid: SheetGridResult,
        skippedIndices: Set<Int>,
        copiesPhoto1: Int,
        copiesPhoto2: Int = 0,
    ): List<SheetPlacement> {
        val free = grid.slots.filter { it.index !in skippedIndices }
        val q1 = copiesPhoto1.coerceIn(0, free.size)
        val q2 = copiesPhoto2.coerceIn(0, (free.size - q1).coerceAtLeast(0))
        val out = ArrayList<SheetPlacement>(q1 + q2)
        for (i in 0 until q1) out += SheetPlacement(free[i], 0)
        for (i in 0 until q2) out += SheetPlacement(free[q1 + i], 1)
        return out
    }

    /** Backward-compatible top-left packer used by unit tests and simple callers. */
    fun compute(
        paper: PaperPreset,
        photoWidthMm: Double,
        photoHeightMm: Double,
        copies: Int,
        gapMm: Double = 2.0,
        marginMm: Double = 3.0,
    ): SheetLayoutResult {
        val grid = computeGrid(paper, PaperOrientation.PORTRAIT, photoWidthMm, photoHeightMm, gapMm, marginMm)
        val placed = assignSlots(grid, emptySet(), copies.coerceAtLeast(1), 0)
            .map { SheetRectMm(it.slot.x, it.slot.y, it.slot.width, it.slot.height, it.slot.rotated) }
        return SheetLayoutResult(grid.paperWidthMm, grid.paperHeightMm, placed, grid.maxPerSheet)
    }
}
