package io.github.zsozso01.platen.photo

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class PhotoSheetLayoutTest {
    @Test
    fun `passport 35x45mm fits 8 copies on 4x6 photo paper`() {
        val result = PhotoSheetLayout.compute(
            paper = PaperPreset.PHOTO_4X6,
            photoWidthMm = PhotoSizePreset.PASSPORT_IN_EU.widthMm,
            photoHeightMm = PhotoSizePreset.PASSPORT_IN_EU.heightMm,
            copies = 8,
            gapMm = 2.0,
            marginMm = 3.0,
        )
        assertEquals(8, result.maxPerSheet)
        assertEquals(8, result.placements.size)
        // Starts from top-left corner (marginMm, marginMm)
        assertEquals(3.0, result.placements.first().x)
        assertEquals(3.0, result.placements.first().y)
    }

    @Test
    fun `single photo starts at top-left corner to avoid wasting paper`() {
        val result = PhotoSheetLayout.compute(
            paper = PaperPreset.A4,
            photoWidthMm = 35.0,
            photoHeightMm = 45.0,
            copies = 1,
            gapMm = 2.0,
            marginMm = 4.0,
        )
        assertEquals(1, result.placements.size)
        assertEquals(4.0, result.placements.first().x)
        assertEquals(4.0, result.placements.first().y)
    }

    @Test
    fun `postcard 4x6 fits 2 copies on A4 paper`() {
        val result = PhotoSheetLayout.compute(
            paper = PaperPreset.A4,
            photoWidthMm = PhotoSizePreset.POSTCARD.widthMm,
            photoHeightMm = PhotoSizePreset.POSTCARD.heightMm,
            copies = 2,
            gapMm = 2.0,
            marginMm = 3.0,
        )
        assertEquals(2, result.maxPerSheet)
        assertEquals(2, result.placements.size)
    }
}
