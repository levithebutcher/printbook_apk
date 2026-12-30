package io.github.levithebutcher.printbook.idcard

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IdSheetLayoutTest {
    @Test
    fun `A4 fits stacked CR80 front and back pair from top-left`() {
        val r = IdSheetLayout.compute(
            paper = IdPaperPreset.A4,
            cardWidthMm = 85.6,
            cardHeightMm = 54.0,
            arrange = IdArrangeMode.STACKED,
            hasBack = true,
            requestedPairs = 1,
            gapMm = 4.0,
            marginMm = 8.0,
        )
        assertEquals(2, r.placements.size)
        assertEquals(IdSide.FRONT, r.placements[0].side)
        assertEquals(IdSide.BACK, r.placements[1].side)
        assertEquals(8.0, r.placements[0].x)
        assertEquals(8.0, r.placements[0].y)
        assertEquals(66.0, r.placements[1].y)
        assertFalse(r.usedStackedFallback)
    }

    @Test
    fun `A4 fits side-by-side CR80 pair horizontally`() {
        val r = IdSheetLayout.compute(
            paper = IdPaperPreset.A4,
            cardWidthMm = 85.6,
            cardHeightMm = 54.0,
            arrange = IdArrangeMode.SIDE_BY_SIDE,
            hasBack = true,
            requestedPairs = 2,
            gapMm = 6.0,
            marginMm = 8.0,
        )
        assertEquals(4, r.placements.size)
        assertEquals(8.0 + 85.6 + 6.0, r.placements[1].x)
        assertEquals(r.placements[0].y, r.placements[1].y)
        assertFalse(r.usedStackedFallback)
    }

    @Test
    fun `4x6 paper auto-falls back from side-by-side to stacked`() {
        val r = IdSheetLayout.compute(
            paper = IdPaperPreset.PHOTO_4X6,
            cardWidthMm = 85.6,
            cardHeightMm = 54.0,
            arrange = IdArrangeMode.SIDE_BY_SIDE,
            hasBack = true,
            requestedPairs = 1,
            gapMm = 4.0,
            marginMm = 6.0,
        )
        assertTrue(r.usedStackedFallback)
        assertEquals(2, r.placements.size)
        assertEquals(r.placements[0].x, r.placements[1].x)
    }

    @Test
    fun `A4 landscape swaps dimensions and fits 3 side-by-side pairs`() {
        val r = IdSheetLayout.compute(
            paper = IdPaperPreset.A4,
            cardWidthMm = 85.6,
            cardHeightMm = 54.0,
            arrange = IdArrangeMode.SIDE_BY_SIDE,
            hasBack = true,
            requestedPairs = 3,
            gapMm = 4.0,
            pairGapMm = 8.0,
            marginMm = 8.0,
            orientation = IdPaperOrientation.LANDSCAPE,
        )
        assertEquals(297.0, r.paperWidthMm)
        assertEquals(210.0, r.paperHeightMm)
        assertEquals(3, r.maxPairs)
        assertEquals(6, r.placements.size)
        assertFalse(r.usedStackedFallback)
    }

    @Test
    fun `4x6 landscape swaps paper to 152_4 by 101_6`() {
        val r = IdSheetLayout.compute(
            paper = IdPaperPreset.PHOTO_4X6,
            cardWidthMm = 85.6,
            cardHeightMm = 54.0,
            arrange = IdArrangeMode.STACKED,
            hasBack = false,
            requestedPairs = 1,
            gapMm = 4.0,
            marginMm = 6.0,
            orientation = IdPaperOrientation.LANDSCAPE,
        )
        assertEquals(152.4, r.paperWidthMm)
        assertEquals(101.6, r.paperHeightMm)
        assertEquals(1, r.placedPairs)
    }
}
