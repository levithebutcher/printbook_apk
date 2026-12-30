package io.github.levithebutcher.printbook.idcard

import kotlin.math.floor

data class NormPoint(val x: Float, val y: Float)

/** Normalized (0..1) 4-corner quadrilateral ordered clockwise: TL, TR, BR, BL. */
data class NormalizedQuad(
    val tl: NormPoint = NormPoint(0.06f, 0.08f),
    val tr: NormPoint = NormPoint(0.94f, 0.08f),
    val br: NormPoint = NormPoint(0.94f, 0.92f),
    val bl: NormPoint = NormPoint(0.06f, 0.92f),
) {
    val isFull: Boolean
        get() = tl.x <= 0.005f && tl.y <= 0.005f &&
            tr.x >= 0.995f && tr.y <= 0.005f &&
            br.x >= 0.995f && br.y >= 0.995f &&
            bl.x <= 0.005f && bl.y >= 0.995f

    companion object {
        val FULL = NormalizedQuad(
            tl = NormPoint(0f, 0f),
            tr = NormPoint(1f, 0f),
            br = NormPoint(1f, 1f),
            bl = NormPoint(0f, 1f),
        )
    }
}

enum class IdSide { FRONT, BACK }

enum class IdSourceKind(val label: String) {
    CAMERA("Cam"),
    GALLERY("File"),
}

enum class IdPaperOrientation(val label: String) {
    PORTRAIT("Portrait"),
    LANDSCAPE("Landscape"),
}

enum class IdCleanupFilter(val label: String) {
    ORIGINAL("Original"),
    MAGIC("Magic"),
    SHARP("Sharp"),
    BW("B&W"),
}

enum class IdArrangeMode(val label: String) {
    STACKED("Stacked"),
    SIDE_BY_SIDE("Side-by-Side"),
}

enum class IdPaperPreset(val label: String, val widthMm: Double, val heightMm: Double) {
    A4("A4", 210.0, 297.0),
    PHOTO_4X6("4×6\"", 101.6, 152.4),
    LETTER("Letter", 215.9, 279.4),
}

enum class IdCardSizePreset(val label: String, val widthMm: Double, val heightMm: Double) {
    STANDARD("85.6×54", 85.6, 54.0),
    LARGE("100×64", 100.0, 64.0),
    CUSTOM("Custom", 85.6, 54.0),
}

data class IdPlacementMm(
    val side: IdSide,
    val x: Double,
    val y: Double,
    val width: Double,
    val height: Double,
)

data class IdSheetLayoutResult(
    val paperWidthMm: Double,
    val paperHeightMm: Double,
    val placements: List<IdPlacementMm>,
    val placedPairs: Int,
    val maxPairs: Int,
    val usedStackedFallback: Boolean,
)

/**
 * Exact-mm top-left packer for Aadhaar / PAN / Voter ID / DL front+back copy sheets.
 * Automatically falls back to Stacked on narrow papers (e.g. 4×6") when Side-by-Side exceeds width.
 */
object IdSheetLayout {
    fun compute(
        paper: IdPaperPreset,
        cardWidthMm: Double,
        cardHeightMm: Double,
        arrange: IdArrangeMode,
        hasBack: Boolean,
        requestedPairs: Int,
        gapMm: Double = 4.0,
        pairGapMm: Double = 8.0,
        marginMm: Double = 8.0,
        orientation: IdPaperOrientation = IdPaperOrientation.PORTRAIT,
    ): IdSheetLayoutResult {
        val pw = if (orientation == IdPaperOrientation.LANDSCAPE) paper.heightMm else paper.widthMm
        val ph = if (orientation == IdPaperOrientation.LANDSCAPE) paper.widthMm else paper.heightMm
        val safeMargin = marginMm.coerceIn(0.0, 20.0)
        val safeGap = gapMm.coerceIn(0.0, 15.0)
        val safePairGap = pairGapMm.coerceIn(2.0, 20.0)
        val cw = cardWidthMm.coerceIn(30.0, (pw - safeMargin * 2.0).coerceAtLeast(30.0))
        val ch = cardHeightMm.coerceIn(20.0, (ph - safeMargin * 2.0).coerceAtLeast(20.0))

        val usableW = (pw - safeMargin * 2.0).coerceAtLeast(cw)
        val usableH = (ph - safeMargin * 2.0).coerceAtLeast(ch)

        val sideBySideFits = !hasBack || (cw * 2.0 + safeGap <= usableW + 0.01)
        val effectiveArrange = if (arrange == IdArrangeMode.SIDE_BY_SIDE && !sideBySideFits) {
            IdArrangeMode.STACKED
        } else {
            arrange
        }
        val usedFallback = hasBack && arrange == IdArrangeMode.SIDE_BY_SIDE && effectiveArrange == IdArrangeMode.STACKED

        val pairH = if (!hasBack || effectiveArrange == IdArrangeMode.SIDE_BY_SIDE) {
            ch
        } else {
            ch * 2.0 + safeGap
        }

        val maxPairs = floor((usableH + safePairGap) / (pairH + safePairGap)).toInt().coerceAtLeast(1)
        val count = requestedPairs.coerceIn(1, maxPairs)
        val placements = ArrayList<IdPlacementMm>(count * (if (hasBack) 2 else 1))

        var y = safeMargin
        for (i in 0 until count) {
            placements += IdPlacementMm(IdSide.FRONT, safeMargin, y, cw, ch)
            if (hasBack) {
                if (effectiveArrange == IdArrangeMode.SIDE_BY_SIDE) {
                    placements += IdPlacementMm(IdSide.BACK, safeMargin + cw + safeGap, y, cw, ch)
                } else {
                    placements += IdPlacementMm(IdSide.BACK, safeMargin, y + ch + safeGap, cw, ch)
                }
            }
            y += pairH + safePairGap
        }

        return IdSheetLayoutResult(
            paperWidthMm = pw,
            paperHeightMm = ph,
            placements = placements,
            placedPairs = count,
            maxPairs = maxPairs,
            usedStackedFallback = usedFallback,
        )
    }
}
