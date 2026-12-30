package io.github.levithebutcher.printbook.backend.escpr

import io.github.levithebutcher.printbook.core.engine.Backend
import io.github.levithebutcher.printbook.core.engine.BackendJob
import io.github.levithebutcher.printbook.core.engine.RasterPixelFormat
import io.github.levithebutcher.printbook.core.model.ColorMode
import io.github.levithebutcher.printbook.core.model.DocumentFormat
import io.github.levithebutcher.printbook.core.model.JobEvent
import io.github.levithebutcher.printbook.protocol.escpr.EscprJobHeader
import io.github.levithebutcher.printbook.protocol.escpr.EscprProfile
import io.github.levithebutcher.printbook.protocol.escpr.EscprWriter
import java.io.OutputStream

/**
 * Renders planned print faces into Epson ESC/P-R (24-bit RGB raster with RLE compression)
 * using PrintBook's banded [io.github.levithebutcher.printbook.core.engine.SideRasterizer].
 */
public class EscprBackend(private val bandRows: Int = DEFAULT_BAND_ROWS) : Backend {
    override val format: DocumentFormat = DocumentFormat.ESCPR

    override fun write(job: BackendJob, out: OutputStream, progress: (JobEvent) -> Unit) {
        val plan = job.plan
        val raster = requireNotNull(plan.raster) { "EscprBackend needs a raster plan" }
        val rasterizer = requireNotNull(job.rasterizer) { "EscprBackend needs a rasterizer" }
        val sheet = plan.layout.sheet
        val width = sheet.widthPixels(raster.dpi)
        val height = sheet.heightPixels(raster.dpi)
        val colorMode = if (plan.printer.colorMode == ColorMode.MONOCHROME) {
            EscprJobHeader.COLOR_MODE_MONOCHROME
        } else {
            EscprJobHeader.COLOR_MODE_COLOR
        }

        val mediaTypeId = EscprProfile.mediaTypeId(plan.printer.paperType)
        val qualityId = EscprProfile.qualityId(plan.printer.quality)
        // Use unidirectional sweeping for High quality or any photo/matte/glossy paper to eliminate
        // bidirectional dot misalignment / grainy photo output on EcoTank L3xxx printers.
        val printDir = if (qualityId == EscprJobHeader.QUALITY_HIGH || mediaTypeId != EscprJobHeader.MEDIA_TYPE_PLAIN) {
            EscprJobHeader.PRINT_DIR_UNIDIRECTIONAL
        } else {
            EscprJobHeader.PRINT_DIR_BIDIRECTIONAL
        }

        val header = EscprJobHeader(
            paperWidthPx = width,
            paperHeightPx = height,
            topMarginPx = 0,
            leftMarginPx = 0,
            printableWidthPx = width,
            printableHeightPx = height,
            dpi = raster.dpi,
            mediaTypeId = mediaTypeId,
            quality = qualityId,
            colorMode = colorMode,
            printDirection = printDir,
            duplex = false,
        )

        val srcBytesPerLine = width * raster.pixelFormat.bytesPerPixel
        val rgbRow = ByteArray(width * 3)
        val band = ByteArray(bandRows * srcBytesPerLine)

        EscprWriter(out, header).use { writer ->
            writer.startJob()
            job.faces.forEachIndexed { index, face ->
                progress(JobEvent.Preparing(page = index + 1, totalPages = job.faces.size))
                writer.startPage()
                val side = face.side
                if (side != null) {
                    rasterizer.rasterize(side, sheet, raster.dpi, raster.pixelFormat).use { rendered ->
                        check(rendered.widthPx == width && rendered.heightPx == height) {
                            "Rasterizer returned ${rendered.widthPx}x${rendered.heightPx}, expected ${width}x$height"
                        }
                        var row = 0
                        while (row < height) {
                            val n = minOf(bandRows, height - row)
                            rendered.readRows(row, n, band)
                            for (r in 0 until n) {
                                val srcOff = r * srcBytesPerLine
                                if (raster.pixelFormat == RasterPixelFormat.RGB24) {
                                    writer.writeRgbLine(row + r, band, srcOff, width)
                                } else {
                                    expandGrayToRgb(band, srcOff, rgbRow, width)
                                    writer.writeRgbLine(row + r, rgbRow, 0, width)
                                }
                            }
                            row += n
                        }
                    }
                }
                writer.endPage(hasMorePages = index < job.faces.lastIndex)
            }
        }
    }

    private fun expandGrayToRgb(gray: ByteArray, offset: Int, dst: ByteArray, width: Int) {
        var di = 0
        for (i in 0 until width) {
            val g = gray[offset + i]
            dst[di++] = g
            dst[di++] = g
            dst[di++] = g
        }
    }

    public companion object {
        /** 64 rows at 360 dpi A4 RGB24 (~570 KB) keeps memory tight on phones. */
        public const val DEFAULT_BAND_ROWS: Int = 64
    }
}
