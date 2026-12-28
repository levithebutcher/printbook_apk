package io.github.zsozso01.platen.photo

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

enum class LabelSizePreset(val label: String, val scale: Float) {
    SMALL("Small", 0.78f),
    MEDIUM("Medium", 1.0f),
    LARGE("Large", 1.22f),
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
    VIVID("Vivid"),
    WARM("Warm"),
    COOL("Cool"),
    SOFT("Soft"),
    BW("B&W"),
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

data class PhotoEditState(
    val bg: PhotoBgPreset = PhotoBgPreset.ORIGINAL,
    val filter: PhotoFilterPreset = PhotoFilterPreset.ORIGINAL,
    // Expanded Adjust controls
    val exposure: Float = 0f, // -0.5 .. +0.5
    val brightness: Float = 0f, // -0.4 .. +0.4
    val contrast: Float = 1f, // 0.65 .. 1.55
    val shadows: Float = 0f, // 0.0 .. 1.0 (lifts dark regions)
    val saturation: Float = 1f, // 0.0 .. 1.8
    val warmth: Float = 0f, // -1.0 (cool) .. +1.0 (warm)
    val tint: Float = 0f, // -1.0 (green) .. +1.0 (magenta)
    val sharpness: Float = 0f, // 0.0 .. 1.0
    // Transform controls (in Crop tab)
    val rotationDeg: Int = 0, // 0, 90, 180, 270
    val flipHorizontal: Boolean = false,
    val cropRect: NormalizedCropRect = NormalizedCropRect(),
    // Optional Name & DOB / Date strip (in Text tab, OFF by default)
    val showLabelStrip: Boolean = false,
    val labelName: String = "",
    val labelDate: String = "",
    val labelSize: LabelSizePreset = LabelSizePreset.MEDIUM,
    val labelUppercase: Boolean = true,
    val labelBold: Boolean = true,
) {
    val isDefault: Boolean get() = this == PhotoEditState()
}

data class SheetRectMm(val x: Double, val y: Double, val width: Double, val height: Double, val rotated: Boolean)

data class SheetLayoutResult(
    val paperWidthMm: Double,
    val paperHeightMm: Double,
    val placements: List<SheetRectMm>,
    val maxPerSheet: Int,
)

/**
 * Exact-mm grid packer for person/passport/postcard photo sheets.
 * Packs strictly from the TOP-LEFT corner (`marginMm`, `marginMm`) row-by-row so printing 1–2
 * photos leaves the rest of the photo sheet completely clean and reusable.
 */
object PhotoSheetLayout {
    fun compute(
        paper: PaperPreset,
        photoWidthMm: Double,
        photoHeightMm: Double,
        copies: Int,
        gapMm: Double = 2.0,
        marginMm: Double = 3.0,
    ): SheetLayoutResult {
        val pw = paper.widthMm
        val ph = paper.heightMm
        val safeW = photoWidthMm.coerceIn(10.0, pw)
        val safeH = photoHeightMm.coerceIn(10.0, ph)
        val usableW = (pw - marginMm * 2.0).coerceAtLeast(safeW)
        val usableH = (ph - marginMm * 2.0).coerceAtLeast(safeH)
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

        if (maxCount == 0) {
            return SheetLayoutResult(pw, ph, emptyList(), 0)
        }

        val placedCount = copies.coerceIn(1, maxCount)
        val list = ArrayList<SheetRectMm>(placedCount)
        for (i in 0 until placedCount) {
            val r = i / cols
            val c = i % cols
            val x = marginMm + c * (cellW + gap)
            val y = marginMm + r * (cellH + gap)
            list += SheetRectMm(x, y, cellW, cellH, useRotated)
        }
        return SheetLayoutResult(pw, ph, list, maxCount)
    }
}
