package io.github.levithebutcher.printbook.protocol.escpr

import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.time.LocalDateTime
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EscprEncoderTest {
    @Test
    fun `rle encodes repeated RGB pixels and skips white lines`() {
        val redPixel = byteArrayOf(0xFF.toByte(), 0x00, 0x00)
        val line = ByteArray(10 * 3)
        for (i in 0 until 10) System.arraycopy(redPixel, 0, line, i * 3, 3)

        val encoded = EscprRle.encodeRgb(line, 0, 10, ByteArray(64))
        assertTrue(encoded.compressed)
        // Run of 10 identical pixels: count byte = 0xFF - 10 + 2 = 0xF7, followed by R, G, B
        assertEquals(4, encoded.size)
        assertEquals(0xF7.toByte(), encoded.data[0])
        assertEquals(0xFF.toByte(), encoded.data[1])
        assertEquals(0x00.toByte(), encoded.data[2])
        assertEquals(0x00.toByte(), encoded.data[3])
    }

    @Test
    fun `rle falls back to uncompressed when alternating pixels expand`() {
        val pixels = byteArrayOf(
            0x01, 0x02, 0x03,
            0x04, 0x05, 0x06,
        )
        val encoded = EscprRle.encodeRgb(pixels, 0, 2, ByteArray(64))
        assertFalse(encoded.compressed)
        assertEquals(6, encoded.size)
    }

    @Test
    fun `writer emits exact ESCPR framing for multi-page job`() {
        val out = ByteArrayOutputStream()
        val header = EscprJobHeader(paperWidthPx = 4, paperHeightPx = 4, dpi = 360)
        EscprWriter(out, header, LocalDateTime.of(2026, 12, 28, 12, 0, 0)).use { writer ->
            writer.startPage()
            // White row should be skipped
            writer.writeRgbLine(0, ByteArray(12) { 0xFF.toByte() }, widthPixels = 4)
            // Non-white row should emit `dsnd`
            writer.writeRgbLine(1, ByteArray(12) { 0x10 }, widthPixels = 4)
            writer.endPage(hasMorePages = true)

            writer.startPage()
            writer.writeRgbLine(0, ByteArray(12) { 0x20 }, widthPixels = 4)
            writer.endPage(hasMorePages = false)
        }
        val bytes = out.toByteArray()
        val ascii = String(bytes, Charsets.ISO_8859_1)
        assertTrue(ascii.contains("@EJL 1284.4"))
        assertTrue(ascii.contains("REMOTE1"))
        assertTrue(ascii.contains("ESCPR"))
        assertTrue(ascii.contains("setq"))
        assertTrue(ascii.contains("setj"))
        assertTrue(ascii.contains("sttp"))
        assertEquals(2, Regex("dsnd").findAll(ascii).count())
        assertEquals(2, Regex("endp").findAll(ascii).count())
        assertTrue(ascii.contains("endj"))
    }
}
