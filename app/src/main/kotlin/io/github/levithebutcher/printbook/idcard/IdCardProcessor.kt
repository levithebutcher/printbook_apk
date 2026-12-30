package io.github.levithebutcher.printbook.idcard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import io.github.levithebutcher.printbook.photo.CutGuideStyle
import io.github.levithebutcher.printbook.photo.MM_PER_INCH
import io.github.levithebutcher.printbook.photo.PT_PER_MM
import io.github.levithebutcher.printbook.photo.PhotoBorderStyle
import io.github.levithebutcher.printbook.photo.SheetExportFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-Kotlin / Android-Canvas offline ID card processor (zero OpenCV / zero NDK bloat):
 * - 4-corner perspective flatten via `Matrix.setPolyToPoly`
 * - Photocopy-grade cleanup filters (`Original`, `Magic`, `Sharp`, `B&W`) + Brightness/Contrast/Sharpness
 * - Exact physical-mm sheet writer (`PDF`, `JPG`, `PNG` at 300/600 DPI) with optional diagonal KYC watermark
 */
object IdCardProcessor {
    /** Runs offline pure-Kotlin auto-detection on [source] without any native/ML bloat. */
    fun autoDetect(source: Bitmap): IdDetectResult {
        val w = source.width
        val h = source.height
        val scale = if (maxOf(w, h) > 1200) 1200f / maxOf(w, h) else 1f
        val work = if (scale < 1f) {
            Bitmap.createScaledBitmap(source, (w * scale).roundToInt().coerceAtLeast(1), (h * scale).roundToInt().coerceAtLeast(1), true)
        } else {
            source
        }
        return try {
            val pixels = IntArray(work.width * work.height)
            work.getPixels(pixels, 0, work.width, 0, 0, work.width, work.height)
            IdCardAutoDetector.detect(pixels, work.width, work.height)
        } finally {
            if (work !== source && !work.isRecycled) work.recycle()
        }
    }

    /** Pixel dimensions matching the requested physical card size (mm) at [dpi] (clamped for safe RAM usage). */
    fun cardCropSizeFor(cardWidthMm: Double, cardHeightMm: Double, dpi: Int): Pair<Int, Int> {
        val safeDpi = if (dpi >= 600) 600 else 300
        val rawW = (cardWidthMm / MM_PER_INCH * safeDpi).roundToInt().coerceIn(400, 2400)
        val rawH = (cardHeightMm / MM_PER_INCH * safeDpi).roundToInt().coerceIn(300, 2400)
        return rawW to rawH
    }

    /** Returns true if [quad] forms a non-degenerate, non-self-intersecting convex quadrilateral. */
    fun isValidConvexQuad(quad: NormalizedQuad): Boolean {
        val pts = listOf(quad.tl, quad.tr, quad.br, quad.bl)
        var sign = 0
        for (i in 0 until 4) {
            val a = pts[i]
            val b = pts[(i + 1) % 4]
            val c = pts[(i + 2) % 4]
            val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            if (kotlin.math.abs(cross) < 0.0002f) return false
            val s = if (cross > 0f) 1 else -1
            if (sign == 0) sign = s else if (s != sign) return false
        }
        // Reject tiny sliver selections
        var area2 = 0f
        for (i in 0 until 4) {
            val a = pts[i]
            val b = pts[(i + 1) % 4]
            area2 += a.x * b.y - b.x * a.y
        }
        return kotlin.math.abs(area2) * 0.5f >= 0.015f
    }

    /** Flattens a tilted card defined by [quad] into an upright rectangle at the requested aspect ratio. */
    fun perspectiveCrop(
        source: Bitmap,
        quad: NormalizedQuad,
        outputWidth: Int = 1012, // ~300 dpi for 85.6 mm card
        outputHeight: Int = 638, // ~300 dpi for 54.0 mm card
    ): Bitmap {
        val sw = source.width.toFloat()
        val sh = source.height.toFloat()
        val src = floatArrayOf(
            quad.tl.x.coerceIn(0f, 1f) * sw, quad.tl.y.coerceIn(0f, 1f) * sh,
            quad.tr.x.coerceIn(0f, 1f) * sw, quad.tr.y.coerceIn(0f, 1f) * sh,
            quad.br.x.coerceIn(0f, 1f) * sw, quad.br.y.coerceIn(0f, 1f) * sh,
            quad.bl.x.coerceIn(0f, 1f) * sw, quad.bl.y.coerceIn(0f, 1f) * sh,
        )
        val dw = outputWidth.toFloat().coerceAtLeast(100f)
        val dh = outputHeight.toFloat().coerceAtLeast(60f)
        val dst = floatArrayOf(
            0f, 0f,
            dw, 0f,
            dw, dh,
            0f, dh,
        )
        val matrix = Matrix()
        val ok = matrix.setPolyToPoly(src, 0, dst, 0, 4)
        val out = Bitmap.createBitmap(outputWidth.coerceAtLeast(100), outputHeight.coerceAtLeast(60), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (ok) {
            canvas.drawBitmap(source, matrix, paint)
        } else {
            canvas.drawBitmap(source, null, RectF(0f, 0f, dw, dh), paint)
        }
        return out
    }

    fun rotate90(bitmap: Bitmap): Bitmap {
        val m = Matrix().apply { postRotate(90f) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true)
    }

    /** Applies document cleanup filter + Brightness/Contrast/Sharpness without mutating [card]. */
    fun applyCleanup(
        card: Bitmap,
        filter: IdCleanupFilter,
        brightness: Float = 0f, // -0.35 .. +0.35
        contrast: Float = 1f,   // 0.70 .. 1.80
        sharpness: Float = 0f,  // 0 .. 1
        maxSide: Int? = null,
    ): Bitmap {
        val working = if (maxSide != null && maxOf(card.width, card.height) > maxSide) {
            val scale = maxSide.toFloat() / maxOf(card.width, card.height)
            Bitmap.createScaledBitmap(
                card,
                (card.width * scale).roundToInt().coerceAtLeast(1),
                (card.height * scale).roundToInt().coerceAtLeast(1),
                true,
            )
        } else {
            card
        }

        if (filter == IdCleanupFilter.ORIGINAL && brightness == 0f && contrast == 1f && sharpness <= 0.02f) {
            return working
        }

        val w = working.width
        val h = working.height
        val src = IntArray(w * h)
        working.getPixels(src, 0, w, 0, 0, w, h)
        val dst = IntArray(w * h)

        val (presetBri, presetCon, sat, whiteLift) = when (filter) {
            IdCleanupFilter.ORIGINAL -> floatArrayOf(0f, 1.0f, 1.0f, 0f)
            IdCleanupFilter.MAGIC -> floatArrayOf(22f, 1.24f, 1.12f, 225f)
            IdCleanupFilter.SHARP -> floatArrayOf(8f, 1.38f, 0.94f, 238f)
            IdCleanupFilter.BW -> floatArrayOf(18f, 1.48f, 0f, 200f)
        }
        val finalCon = (contrast * presetCon).coerceIn(0.5f, 2.5f)
        val finalBri = brightness * 130f + presetBri

        for (i in src.indices) {
            val c = src[i]
            var r = ((c shr 16) and 0xFF).toFloat() + finalBri
            var g = ((c shr 8) and 0xFF).toFloat() + finalBri
            var b = (c and 0xFF).toFloat() + finalBri

            // Slight white-paper background snap for Magic / Sharp / B&W photocopy
            if (whiteLift > 0f) {
                val lum0 = 0.299f * r + 0.587f * g + 0.114f * b
                if (lum0 > whiteLift) {
                    val push = ((lum0 - whiteLift) / (255f - whiteLift)).coerceIn(0f, 1f) * 0.65f
                    r += (255f - r) * push
                    g += (255f - g) * push
                    b += (255f - b) * push
                }
            }

            r = (r - 128f) * finalCon + 128f
            g = (g - 128f) * finalCon + 128f
            b = (b - 128f) * finalCon + 128f

            val l = 0.299f * r + 0.587f * g + 0.114f * b
            r = l + (r - l) * sat
            g = l + (g - l) * sat
            b = l + (b - l) * sat

            val ri = r.roundToInt().coerceIn(0, 255)
            val gi = g.roundToInt().coerceIn(0, 255)
            val bi = b.roundToInt().coerceIn(0, 255)
            dst[i] = 0xFF000000.toInt() or (ri shl 16) or (gi shl 8) or bi
        }

        val sharpEff = when (filter) {
            IdCleanupFilter.SHARP -> (sharpness + 0.35f).coerceAtMost(1f)
            IdCleanupFilter.MAGIC -> (sharpness + 0.18f).coerceAtMost(1f)
            else -> sharpness
        }
        val finalPixels = if (sharpEff > 0.02f) sharpen3x3(dst, w, h, sharpEff) else dst
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(finalPixels, 0, w, 0, 0, w, h)
        return out
    }

    private fun sharpen3x3(pixels: IntArray, w: Int, h: Int, amount: Float): IntArray {
        val out = pixels.copyOf()
        val k = amount.coerceIn(0f, 1f) * 0.55f
        val cw = 1f + 4f * k
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val i = row + x
                val c = pixels[i]; val l = pixels[i - 1]; val r = pixels[i + 1]; val u = pixels[i - w]; val d = pixels[i + w]
                val red = (cw * ((c shr 16) and 0xFF) - k * (((l shr 16) and 0xFF) + ((r shr 16) and 0xFF) + ((u shr 16) and 0xFF) + ((d shr 16) and 0xFF))).roundToInt().coerceIn(0, 255)
                val grn = (cw * ((c shr 8) and 0xFF) - k * (((l shr 8) and 0xFF) + ((r shr 8) and 0xFF) + ((u shr 8) and 0xFF) + ((d shr 8) and 0xFF))).roundToInt().coerceIn(0, 255)
                val blu = (cw * (c and 0xFF) - k * ((l and 0xFF) + (r and 0xFF) + (u and 0xFF) + (d and 0xFF))).roundToInt().coerceIn(0, 255)
                out[i] = 0xFF000000.toInt() or (red shl 16) or (grn shl 8) or blu
            }
        }
        return out
    }

    suspend fun exportIdSheet(
        front: Bitmap,
        back: Bitmap?,
        layout: IdSheetLayoutResult,
        cutStyle: CutGuideStyle,
        borderStyle: PhotoBorderStyle,
        watermarkEnabled: Boolean,
        watermarkText: String,
        format: SheetExportFormat,
        dpi: Int,
        outFile: File,
    ): File = withContext(Dispatchers.IO) {
        outFile.parentFile?.mkdirs()
        val tmp = File(outFile.parentFile, outFile.name + ".tmp")

        if (format == SheetExportFormat.PDF) {
            val doc = PdfDocument()
            try {
                val pw = (layout.paperWidthMm * PT_PER_MM).roundToInt().coerceAtLeast(1)
                val ph = (layout.paperHeightMm * PT_PER_MM).roundToInt().coerceAtLeast(1)
                val page = doc.startPage(PdfDocument.PageInfo.Builder(pw, ph, 1).create())
                drawOnCanvas(
                    canvas = page.canvas,
                    scale = PT_PER_MM.toFloat(),
                    strokeScale = 1f,
                    front = front,
                    back = back,
                    layout = layout,
                    cutStyle = cutStyle,
                    borderStyle = borderStyle,
                    watermarkEnabled = watermarkEnabled,
                    watermarkText = watermarkText,
                )
                doc.finishPage(page)
                FileOutputStream(tmp).use { doc.writeTo(it) }
            } finally {
                doc.close()
            }
        } else {
            val pxPerMm = (dpi.coerceIn(150, 600) / MM_PER_INCH).toFloat()
            val sw = (layout.paperWidthMm * pxPerMm).roundToInt().coerceIn(300, 7200)
            val sh = (layout.paperHeightMm * pxPerMm).roundToInt().coerceIn(300, 7200)
            val sheetBmp = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
            try {
                drawOnCanvas(
                    canvas = Canvas(sheetBmp),
                    scale = pxPerMm,
                    strokeScale = pxPerMm / PT_PER_MM.toFloat(),
                    front = front,
                    back = back,
                    layout = layout,
                    cutStyle = cutStyle,
                    borderStyle = borderStyle,
                    watermarkEnabled = watermarkEnabled,
                    watermarkText = watermarkText,
                )
                FileOutputStream(tmp).use { out ->
                    if (format == SheetExportFormat.JPG) {
                        sheetBmp.compress(Bitmap.CompressFormat.JPEG, 96, out)
                    } else {
                        sheetBmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                    }
                }
            } finally {
                if (!sheetBmp.isRecycled) sheetBmp.recycle()
            }
        }

        if (!tmp.renameTo(outFile)) {
            tmp.copyTo(outFile, overwrite = true)
            tmp.delete()
        }
        outFile
    }

    private fun drawOnCanvas(
        canvas: Canvas,
        scale: Float,
        strokeScale: Float,
        front: Bitmap,
        back: Bitmap?,
        layout: IdSheetLayoutResult,
        cutStyle: CutGuideStyle,
        borderStyle: PhotoBorderStyle,
        watermarkEnabled: Boolean,
        watermarkText: String,
    ) {
        canvas.drawColor(Color.WHITE)
        val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val borderPaint = borderStyle.colorInt?.let { color ->
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                style = Paint.Style.STROKE
                strokeWidth = (0.75f * strokeScale).coerceAtLeast(0.6f)
            }
        }
        val cutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF52525B.toInt()
            style = Paint.Style.STROKE
            strokeWidth = (0.6f * strokeScale).coerceAtLeast(0.5f)
            if (cutStyle == CutGuideStyle.DASHED) {
                val dash = (3f * strokeScale).coerceAtLeast(2f)
                pathEffect = DashPathEffect(floatArrayOf(dash, dash), 0f)
            }
        }
        val wmPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x450F172A
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        for (pl in layout.placements) {
            val bmp = if (pl.side == IdSide.FRONT) front else (back ?: continue)
            val dst = RectF(
                (pl.x * scale).toFloat(),
                (pl.y * scale).toFloat(),
                ((pl.x + pl.width) * scale).toFloat(),
                ((pl.y + pl.height) * scale).toFloat(),
            )
            canvas.drawBitmap(bmp, null, dst, imgPaint)

            if (watermarkEnabled && watermarkText.isNotBlank()) {
                canvas.save()
                canvas.clipRect(dst)
                canvas.rotate(-22f, dst.centerX(), dst.centerY())
                var size = (min(dst.width(), dst.height()) * 0.16f).coerceAtLeast(7f)
                wmPaint.textSize = size
                val maxW = dst.width() * 0.92f
                val measured = wmPaint.measureText(watermarkText)
                if (measured > maxW && measured > 0f) {
                    size *= (maxW / measured)
                    wmPaint.textSize = size
                }
                val fm = wmPaint.fontMetrics
                val baseline = dst.centerY() - (fm.ascent + fm.descent) / 2f
                canvas.drawText(watermarkText, dst.centerX(), baseline, wmPaint)
                canvas.restore()
            }

            borderPaint?.let { canvas.drawRect(dst, it) }
            when (cutStyle) {
                CutGuideStyle.OFF -> Unit
                CutGuideStyle.BOX, CutGuideStyle.DASHED -> canvas.drawRect(dst, cutPaint)
                CutGuideStyle.CORNERS -> {
                    val mark = (2.8f * scale).coerceAtLeast(4f)
                    canvas.drawLine(dst.left, dst.top, dst.left + mark, dst.top, cutPaint)
                    canvas.drawLine(dst.left, dst.top, dst.left, dst.top + mark, cutPaint)
                    canvas.drawLine(dst.right - mark, dst.top, dst.right, dst.top, cutPaint)
                    canvas.drawLine(dst.right, dst.top, dst.right, dst.top + mark, cutPaint)
                    canvas.drawLine(dst.left, dst.bottom, dst.left + mark, dst.bottom, cutPaint)
                    canvas.drawLine(dst.left, dst.bottom - mark, dst.left, dst.bottom, cutPaint)
                    canvas.drawLine(dst.right - mark, dst.bottom, dst.right, dst.bottom, cutPaint)
                    canvas.drawLine(dst.right, dst.bottom - mark, dst.right, dst.bottom, cutPaint)
                }
            }
        }
    }
}
