package io.github.levithebutcher.printbook.protocol.escpr

import java.io.Closeable
import java.io.OutputStream
import java.time.LocalDateTime

/**
 * Job-level parameters for an ESC/P-R stream.
 * Field IDs and encodings mirror Seiko Epson's `epson-inkjet-printer-escpr` (`lib/epson-escpr-api.c`
 * and `lib/epson-escpr-media.h`).
 */
public data class EscprJobHeader(
    val paperWidthPx: Int,
    val paperHeightPx: Int,
    val topMarginPx: Int = 0,
    val leftMarginPx: Int = 0,
    val printableWidthPx: Int = paperWidthPx,
    val printableHeightPx: Int = paperHeightPx,
    val dpi: Int = 360,
    val mediaTypeId: Int = MEDIA_TYPE_PLAIN,
    val quality: Int = QUALITY_NORMAL,
    val colorMode: Int = COLOR_MODE_COLOR,
    val brightness: Int = 0,
    val contrast: Int = 0,
    val saturation: Int = 0,
    val printDirection: Int = PRINT_DIR_BIDIRECTIONAL,
    val duplex: Boolean = false,
) {
    init {
        require(paperWidthPx > 0 && paperHeightPx > 0) { "Paper dimensions must be positive" }
        require(printableWidthPx > 0 && printableHeightPx > 0) { "Printable dimensions must be positive" }
    }

    public companion object {
        // Media type IDs from epson-escpr-media.h
        public const val MEDIA_TYPE_PLAIN: Int = 0
        public const val MEDIA_TYPE_MATTE: Int = 5
        public const val MEDIA_TYPE_PHOTO: Int = 6
        public const val MEDIA_TYPE_PREMIUM_GLOSSY: Int = 11
        public const val MEDIA_TYPE_SEMIGLOSS: Int = 12
        public const val MEDIA_TYPE_ENVELOPE: Int = 37
        public const val MEDIA_TYPE_ULTRA_GLOSSY: Int = 38
        public const val MEDIA_TYPE_GLOSSY_PHOTO: Int = 43
        public const val MEDIA_TYPE_LCPP: Int = 52

        // Quality byte in `setq` command (MakeQualityCmd)
        public const val QUALITY_DRAFT: Int = 0
        public const val QUALITY_NORMAL: Int = 1
        public const val QUALITY_HIGH: Int = 2

        // Color mode byte in `setq` command (EPS_CM_*)
        public const val COLOR_MODE_COLOR: Int = 0
        public const val COLOR_MODE_MONOCHROME: Int = 1

        // Print direction (EPS_PD_*)
        public const val PRINT_DIR_BIDIRECTIONAL: Int = 0
        public const val PRINT_DIR_UNIDIRECTIONAL: Int = 1

        public fun resolutionCode(dpi: Int): Int = when (dpi) {
            720 -> 0x01
            300 -> 0x02
            600 -> 0x03
            else -> 0x00 // 360 dpi default
        }
    }
}

/**
 * Streaming writer for Epson ESC/P-R (24-bit fullcolor RGB raster with PackBits-style RGB RLE).
 *
 * Byte sequences are derived from Seiko Epson's `epson-inkjet-printer-escpr`:
 *  1. Exit packet mode (`@EJL 1284.4`) + `ESC @` + `REMOTE1` (`TI`, `JS`, `JH`, `HD`, `PP`, optional `DP`) + Exit Remote
 *  2. Enter `ESCPR` mode + `setq` (quality/media/color) + `setj` (geometry/resolution)
 *  3. Per page: `sttp`, non-white RGB24 rows framed with `dsnd`, `endp` (`0x01` if more pages, `0x00` on last)
 *  4. `endj` + `ESC @` + `REMOTE1` (optional `LD`, `JE`) + Exit Remote
 */
public class EscprWriter(
    private val out: OutputStream,
    private val header: EscprJobHeader,
    private val timestamp: LocalDateTime = LocalDateTime.now(),
) : Closeable {
    private var jobStarted = false
    private var pageOpen = false
    private var closed = false
    private val rleScratch = ByteArray(header.printableWidthPx * 3 + 64)

    public fun startJob() {
        check(!jobStarted && !closed) { "ESC/P-R job already started or closed" }
        out.write(EXIT_PACKET_MODE)
        out.write(INIT_PRINTER)
        out.write(ENTER_REMOTE_MODE)
        writeRemoteTi(timestamp)
        out.write(REMOTE_JS)
        out.write(REMOTE_JH)
        out.write(REMOTE_HD_LINUX)
        out.write(REMOTE_PP_AUTO)
        if (header.duplex) out.write(REMOTE_DP_DUPLEX)
        out.write(EXIT_REMOTE_MODE)
        out.write(ENTER_ESCPR_MODE)
        writeSetq()
        writeSetj()
        jobStarted = true
    }

    public fun startPage() {
        if (!jobStarted) startJob()
        check(!pageOpen && !closed) { "ESC/P-R page already open or writer closed" }
        out.write(START_PAGE)
        pageOpen = true
    }

    /**
     * Writes one scanline of packed RGB24 pixels (`widthPixels * 3` bytes) at row [y].
     * Completely white rows (`0xFF`) are skipped just like `PrintBand()` in `epson-escpr-api.c`.
     */
    public fun writeRgbLine(y: Int, rgb: ByteArray, offset: Int = 0, widthPixels: Int = header.printableWidthPx) {
        check(pageOpen && !closed) { "Call startPage() before writing lines" }
        if (y < 0 || y >= header.printableHeightPx) return
        val clampedPixels = minOf(widthPixels, header.printableWidthPx)
        val rawBytes = clampedPixels * 3
        if (isAllWhite(rgb, offset, rawBytes)) return

        val encoded = EscprRle.encodeRgb(rgb, offset, clampedPixels, rleScratch)
        val payloadLen = 7 + encoded.size
        // Header: ESC 'd' + paramLen(LE32) + "dsnd"
        out.write(0x1B)
        out.write('d'.code)
        writeLe32(payloadLen)
        out.write(CMD_DSND)
        // Payload: xOffset(BE16) + yOffset(BE16) + compMode(u8) + dataSize(BE16) + data
        writeBe16(0)
        writeBe16(y)
        out.write(if (encoded.compressed) COMP_RLE else COMP_NONE)
        writeBe16(encoded.size)
        out.write(encoded.data, encoded.offset, encoded.size)
    }

    public fun endPage(hasMorePages: Boolean) {
        check(pageOpen && !closed) { "No open ESC/P-R page to end" }
        out.write(END_PAGE_PREFIX)
        out.write(if (hasMorePages) 0x01 else 0x00)
        pageOpen = false
    }

    public fun endJob() {
        if (closed) return
        if (pageOpen) endPage(hasMorePages = false)
        if (jobStarted) {
            out.write(END_JOB)
            out.write(INIT_PRINTER)
            out.write(ENTER_REMOTE_MODE)
            if (header.duplex) out.write(REMOTE_LD)
            out.write(REMOTE_JE)
            out.write(EXIT_REMOTE_MODE)
        }
        out.flush()
        closed = true
    }

    override fun close() {
        endJob()
    }

    private fun writeRemoteTi(dt: LocalDateTime) {
        out.write(REMOTE_TI_PREFIX)
        writeBe16(dt.year)
        out.write(dt.monthValue)
        out.write(dt.dayOfMonth)
        out.write(dt.hour)
        out.write(dt.minute)
        out.write(dt.second)
    }

    private fun writeSetq() {
        // ESC 'q' + LE32(9) + "setq" + mediaType, quality, colorMode, brightness, contrast, saturation, colorPlane(0=24bit), paletteSize(BE16=0)
        out.write(0x1B)
        out.write('q'.code)
        writeLe32(9)
        out.write(CMD_SETQ)
        out.write(header.mediaTypeId and 0xFF)
        out.write(header.quality and 0xFF)
        out.write(header.colorMode and 0xFF)
        out.write(header.brightness and 0xFF)
        out.write(header.contrast and 0xFF)
        out.write(header.saturation and 0xFF)
        out.write(COLOR_PLANE_FULLCOLOR)
        writeBe16(0)
    }

    private fun writeSetj() {
        // ESC 'j' + LE32(22) + "setj" + paperW(BE32), paperH(BE32), topM(BE16), leftM(BE16), areaW(BE32), areaH(BE32), resCode, printDir
        out.write(0x1B)
        out.write('j'.code)
        writeLe32(22)
        out.write(CMD_SETJ)
        writeBe32(header.paperWidthPx)
        writeBe32(header.paperHeightPx)
        writeBe16(header.topMarginPx)
        writeBe16(header.leftMarginPx)
        writeBe32(header.printableWidthPx)
        writeBe32(header.printableHeightPx)
        out.write(EscprJobHeader.resolutionCode(header.dpi))
        out.write(header.printDirection and 0xFF)
    }

    private fun writeBe16(v: Int) {
        out.write((v ushr 8) and 0xFF)
        out.write(v and 0xFF)
    }

    private fun writeBe32(v: Int) {
        out.write((v ushr 24) and 0xFF)
        out.write((v ushr 16) and 0xFF)
        out.write((v ushr 8) and 0xFF)
        out.write(v and 0xFF)
    }

    private fun writeLe32(v: Int) {
        out.write(v and 0xFF)
        out.write((v ushr 8) and 0xFF)
        out.write((v ushr 16) and 0xFF)
        out.write((v ushr 24) and 0xFF)
    }

    private fun isAllWhite(data: ByteArray, offset: Int, len: Int): Boolean {
        val white = 0xFF.toByte()
        for (i in offset until offset + len) {
            if (data[i] != white) return false
        }
        return true
    }

    public companion object {
        private const val COMP_NONE = 0
        private const val COMP_RLE = 1
        private const val COLOR_PLANE_FULLCOLOR = 0

        public val EXIT_PACKET_MODE: ByteArray = byteArrayOf(
            0x00, 0x00, 0x00, 0x1B, 0x01, '@'.code.toByte(), 'E'.code.toByte(), 'J'.code.toByte(), 'L'.code.toByte(),
            ' '.code.toByte(), '1'.code.toByte(), '2'.code.toByte(), '8'.code.toByte(), '4'.code.toByte(),
            '.'.code.toByte(), '4'.code.toByte(), 0x0A, '@'.code.toByte(), 'E'.code.toByte(), 'J'.code.toByte(),
            'L'.code.toByte(), ' '.code.toByte(), ' '.code.toByte(), ' '.code.toByte(), ' '.code.toByte(),
            ' '.code.toByte(), 0x0A,
        )

        public val INIT_PRINTER: ByteArray = byteArrayOf(0x1B, 0x40)

        public val ENTER_REMOTE_MODE: ByteArray = byteArrayOf(
            0x1B, 0x28, 0x52, 0x08, 0x00, 0x00,
            'R'.code.toByte(), 'E'.code.toByte(), 'M'.code.toByte(), 'O'.code.toByte(),
            'T'.code.toByte(), 'E'.code.toByte(), '1'.code.toByte(),
        )

        private val REMOTE_TI_PREFIX = byteArrayOf('T'.code.toByte(), 'I'.code.toByte(), 0x08, 0x00, 0x00)
        private val REMOTE_JS = byteArrayOf('J'.code.toByte(), 'S'.code.toByte(), 0x04, 0x00, 0x00, 0x00, 0x00, 0x00)
        private val REMOTE_JH = byteArrayOf(
            'J'.code.toByte(), 'H'.code.toByte(), 0x0E, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
            'E'.code.toByte(), 'S'.code.toByte(), 'C'.code.toByte(), 'P'.code.toByte(),
            'R'.code.toByte(), 'L'.code.toByte(), 'i'.code.toByte(), 'b'.code.toByte(),
        )
        private val REMOTE_HD_LINUX = byteArrayOf('H'.code.toByte(), 'D'.code.toByte(), 0x03, 0x00, 0x00, 0x03, 0xFF.toByte())
        private val REMOTE_PP_AUTO = byteArrayOf('P'.code.toByte(), 'P'.code.toByte(), 0x03, 0x00, 0x00, 0x01, 0xFF.toByte())
        private val REMOTE_DP_DUPLEX = byteArrayOf('D'.code.toByte(), 'P'.code.toByte(), 0x02, 0x00, 0x00, 0x02)
        private val REMOTE_LD = byteArrayOf('L'.code.toByte(), 'D'.code.toByte(), 0x00, 0x00)
        private val REMOTE_JE = byteArrayOf('J'.code.toByte(), 'E'.code.toByte(), 0x01, 0x00, 0x00)

        public val EXIT_REMOTE_MODE: ByteArray = byteArrayOf(0x1B, 0x00, 0x00, 0x00)

        public val ENTER_ESCPR_MODE: ByteArray = byteArrayOf(
            0x1B, '('.code.toByte(), 'R'.code.toByte(), 0x06, 0x00, 0x00,
            'E'.code.toByte(), 'S'.code.toByte(), 'C'.code.toByte(), 'P'.code.toByte(), 'R'.code.toByte(),
        )

        private val CMD_SETQ = byteArrayOf('s'.code.toByte(), 'e'.code.toByte(), 't'.code.toByte(), 'q'.code.toByte())
        private val CMD_SETJ = byteArrayOf('s'.code.toByte(), 'e'.code.toByte(), 't'.code.toByte(), 'j'.code.toByte())
        private val CMD_DSND = byteArrayOf('d'.code.toByte(), 's'.code.toByte(), 'n'.code.toByte(), 'd'.code.toByte())

        public val START_PAGE: ByteArray = byteArrayOf(
            0x1B, 'p'.code.toByte(), 0x00, 0x00, 0x00, 0x00,
            's'.code.toByte(), 't'.code.toByte(), 't'.code.toByte(), 'p'.code.toByte(),
        )

        private val END_PAGE_PREFIX = byteArrayOf(
            0x1B, 'p'.code.toByte(), 0x01, 0x00, 0x00, 0x00,
            'e'.code.toByte(), 'n'.code.toByte(), 'd'.code.toByte(), 'p'.code.toByte(),
        )

        public val END_JOB: ByteArray = byteArrayOf(
            0x1B, 'j'.code.toByte(), 0x00, 0x00, 0x00, 0x00,
            'e'.code.toByte(), 'n'.code.toByte(), 'd'.code.toByte(), 'j'.code.toByte(),
        )
    }
}

/** Result of [EscprRle.encodeRgb]. */
public class EncodedLine(
    public val data: ByteArray,
    public val offset: Int,
    public val size: Int,
    public val compressed: Boolean,
)

/**
 * Pixel-level PackBits-style run-length encoder matching `RunLengthEncode()` in
 * `vendor/epson-escpr/lib/epson-escpr-api.c` (with `bpp = 3` for RGB24).
 */
public object EscprRle {
    public fun encodeRgb(src: ByteArray, srcOffset: Int, pixelCount: Int, dst: ByteArray): EncodedLine {
        val rawSize = pixelCount * 3
        var srcIdx = 0
        var dstPos = 0

        while (srcIdx < pixelCount) {
            if (srcIdx + 1 < pixelCount && samePixel(src, srcOffset, srcIdx, srcIdx + 1)) {
                var run = 2
                while (srcIdx + run < pixelCount && run < 0x81 && samePixel(src, srcOffset, srcIdx + run - 1, srcIdx + run)) {
                    run++
                }
                if (dstPos + 4 > rawSize || dstPos + 4 > dst.size) {
                    return EncodedLine(src, srcOffset, rawSize, compressed = false)
                }
                dst[dstPos++] = (0xFF - run + 2).toByte()
                val p = srcOffset + srcIdx * 3
                dst[dstPos++] = src[p]
                dst[dstPos++] = src[p + 1]
                dst[dstPos++] = src[p + 2]
                srcIdx += run
            } else {
                var run = 1
                while (srcIdx + run + 1 < pixelCount && run < 0x80 && !samePixel(src, srcOffset, srcIdx + run, srcIdx + run + 1)) {
                    run++
                }
                val copyBytes = run * 3
                if (dstPos + 1 + copyBytes > rawSize || dstPos + 1 + copyBytes > dst.size) {
                    return EncodedLine(src, srcOffset, rawSize, compressed = false)
                }
                dst[dstPos++] = (run - 1).toByte()
                System.arraycopy(src, srcOffset + srcIdx * 3, dst, dstPos, copyBytes)
                dstPos += copyBytes
                srcIdx += run
            }
        }
        return EncodedLine(dst, 0, dstPos, compressed = true)
    }

    private fun samePixel(src: ByteArray, base: Int, a: Int, b: Int): Boolean {
        val ia = base + a * 3
        val ib = base + b * 3
        return src[ia] == src[ib] && src[ia + 1] == src[ib + 1] && src[ia + 2] == src[ib + 2]
    }
}
