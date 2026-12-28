package io.github.zsozso01.platen.photo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Offline photo processing pipeline:
 * - Upright EXIF-safe decoding
 * - On-device ML Kit Selfie Segmentation for background removal
 * - ColorMatrix filters + full Adjust suite (Exposure, Brightness, Contrast, Shadows, Saturation, Warmth, Tint, Sharpness)
 * - Optional Indian-exam style Name & DOB/Date bottom white strip
 * - Exact physical-mm PDF sheet writer via Android PdfDocument
 */
object PhotoProcessor {
    private val segmenter by lazy {
        val options = SelfieSegmenterOptions.Builder()
            .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
            .build()
        Segmentation.getClient(options)
    }

    suspend fun decodeUpright(context: Context, uri: Uri, maxDimension: Int = 1800): Bitmap = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(resolver, uri)
            val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.isMutableRequired = true
                val longest = max(info.size.width, info.size.height)
                if (longest > maxDimension) {
                    val scale = maxDimension.toDouble() / longest
                    decoder.setTargetSize(
                        (info.size.width * scale).roundToInt().coerceAtLeast(1),
                        (info.size.height * scale).roundToInt().coerceAtLeast(1),
                    )
                }
            }
            if (decoded.config == Bitmap.Config.ARGB_8888) decoded else decoded.copy(Bitmap.Config.ARGB_8888, true).also { decoded.recycle() }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                ?: throw IOException("Cannot read image")
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / sample > maxDimension * 1.25) sample *= 2
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                ?: throw IOException("Cannot decode image")
            val orientation = resolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL
            applyExif(raw, orientation, maxDimension)
        }
    }

    private fun applyExif(bitmap: Bitmap, orientation: Int, maxDim: Int): Bitmap {
        val m = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
            else -> Unit
        }
        val longest = max(bitmap.width, bitmap.height)
        if (longest > maxDim) {
            val s = maxDim.toFloat() / longest
            m.postScale(s, s)
        }
        if (m.isIdentity) return bitmap
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true).also {
            if (it != bitmap) bitmap.recycle()
        }
    }

    /** Generates an on-device alpha mask (0..255) for foreground person segmentation. */
    suspend fun buildForegroundMask(bitmap: Bitmap): Bitmap = withContext(Dispatchers.Default) {
        val image = InputImage.fromBitmap(bitmap, 0)
        val maskResult = suspendCancellableCoroutine { cont ->
            segmenter.process(image)
                .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
                .addOnFailureListener { if (cont.isActive) cont.resumeWithException(it) }
        }
        val mw = maskResult.width
        val mh = maskResult.height
        val buf = maskResult.buffer
        buf.rewind()
        val pixels = IntArray(mw * mh)
        for (i in pixels.indices) {
            val conf = buf.float.coerceIn(0f, 1f)
            val alpha = ((conf - 0.35f) / 0.4f).coerceIn(0f, 1f)
            val a = (alpha * 255f).roundToInt()
            pixels[i] = (a shl 24) or 0x00FFFFFF
        }
        val smallMask = Bitmap.createBitmap(pixels, mw, mh, Bitmap.Config.ARGB_8888)
        if (mw == bitmap.width && mh == bitmap.height) {
            smallMask
        } else {
            Bitmap.createScaledBitmap(smallMask, bitmap.width, bitmap.height, true).also { smallMask.recycle() }
        }
    }

    /** Returns the oriented (rotated + flipped) bitmap with optional background replacement, before cropping. */
    fun renderOrientedBase(source: Bitmap, foregroundMask: Bitmap?, state: PhotoEditState): Bitmap {
        val composited = if (state.bg.colorInt != null && foregroundMask != null) {
            val bgOut = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            val c = Canvas(bgOut)
            c.drawColor(state.bg.colorInt)
            val fgLayer = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            val fc = Canvas(fgLayer)
            fc.drawBitmap(source, 0f, 0f, null)
            val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN)
            }
            fc.drawBitmap(foregroundMask, 0f, 0f, maskPaint)
            c.drawBitmap(fgLayer, 0f, 0f, null)
            fgLayer.recycle()
            bgOut
        } else {
            source
        }

        val m = Matrix().apply {
            if (state.flipHorizontal) postScale(-1f, 1f)
            if (state.rotationDeg != 0) postRotate(state.rotationDeg.toFloat())
        }
        if (m.isIdentity) return composited
        return Bitmap.createBitmap(composited, 0, 0, composited.width, composited.height, m, true).also {
            if (it !== composited && composited !== source) composited.recycle()
        }
    }

    /**
     * Renders the edited image using [state.cropRect], ColorMatrix adjustments/filters,
     * optional fast sharpness pass, and optional bottom Name & DOB white strip.
     */
    fun renderEdited(
        source: Bitmap,
        foregroundMask: Bitmap?,
        state: PhotoEditState,
        targetWidth: Int,
        targetHeight: Int,
        applyCrop: Boolean = true,
        includeLabel: Boolean = true,
    ): Bitmap {
        val oriented = renderOrientedBase(source, foregroundMask, state)
        val out = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(state.bg.colorInt ?: Color.WHITE)

        val labelActive = includeLabel && state.showLabelStrip &&
            (state.labelName.isNotBlank() || state.labelDate.isNotBlank())
        val stripFraction = if (labelActive) (0.16f * state.labelSize.scale).coerceIn(0.11f, 0.24f) else 0f
        val photoHeight = (targetHeight * (1f - stripFraction)).roundToInt().coerceAtLeast(1)

        // Source crop rectangle
        val crop = if (applyCrop) state.cropRect else NormalizedCropRect()
        val sLeft = (crop.left.coerceIn(0f, 0.95f) * oriented.width).roundToInt()
        val sTop = (crop.top.coerceIn(0f, 0.95f) * oriented.height).roundToInt()
        val sRight = (crop.right.coerceIn(crop.left + 0.05f, 1f) * oriented.width).roundToInt()
        val sBottom = (crop.bottom.coerceIn(crop.top + 0.05f, 1f) * oriented.height).roundToInt()
        val srcRect = Rect(sLeft, sTop, sRight.coerceAtLeast(sLeft + 1), sBottom.coerceAtLeast(sTop + 1))

        // Aspect-fit crop cleanly (fill inside photo area without stretching)
        val srcAspect = srcRect.width().toFloat() / srcRect.height().toFloat()
        val dstAspect = targetWidth.toFloat() / photoHeight.toFloat()
        val finalSrc = if (applyCrop && !crop.isFull) {
            srcRect
        } else {
            val baseW: Float
            val baseH: Float
            if (srcAspect > dstAspect) {
                baseH = srcRect.height().toFloat()
                baseW = baseH * dstAspect
            } else {
                baseW = srcRect.width().toFloat()
                baseH = baseW / dstAspect
            }
            val cx = srcRect.exactCenterX()
            val cy = srcRect.exactCenterY()
            Rect(
                (cx - baseW / 2f).roundToInt().coerceIn(0, oriented.width - 1),
                (cy - baseH / 2f).roundToInt().coerceIn(0, oriented.height - 1),
                (cx + baseW / 2f).roundToInt().coerceIn(1, oriented.width),
                (cy + baseH / 2f).roundToInt().coerceIn(1, oriented.height),
            )
        }

        val dstRect = RectF(0f, 0f, targetWidth.toFloat(), photoHeight.toFloat())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(buildColorMatrix(state))
        }
        canvas.drawBitmap(oriented, finalSrc, dstRect, paint)
        if (oriented !== source) oriented.recycle()

        // Optional lightweight sharpness pass on the photo area
        val sharpened = if (state.sharpness > 0.02f) {
            applyFastSharpen(out, photoHeight, state.sharpness)
        } else {
            out
        }

        // Optional bottom Name & DOB / Date white strip
        if (labelActive) {
            drawLabelStrip(
                canvas = Canvas(sharpened),
                width = targetWidth.toFloat(),
                top = photoHeight.toFloat(),
                height = (targetHeight - photoHeight).toFloat(),
                state = state,
            )
        }
        return sharpened
    }

    private fun drawLabelStrip(canvas: Canvas, width: Float, top: Float, height: Float, state: PhotoEditState) {
        val bgPaint = Paint().apply { color = Color.WHITE; style = Paint.Style.FILL }
        canvas.drawRect(0f, top, width, top + height, bgPaint)

        val linePaint = Paint().apply { color = 0xFFD1D5DB.toInt(); strokeWidth = (height * 0.025f).coerceAtLeast(1f) }
        canvas.drawLine(0f, top, width, top, linePaint)

        val rawName = state.labelName.trim().let { if (state.labelUppercase) it.uppercase() else it }
        val rawDate = state.labelDate.trim().let { if (state.labelUppercase) it.uppercase() else it }
        val lines = listOfNotNull(rawName.ifEmpty { null }, rawDate.ifEmpty { null })
        if (lines.isEmpty()) return

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textAlign = Paint.Align.CENTER
            typeface = if (state.labelBold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.DEFAULT
            val baseSize = (height / (if (lines.size == 2) 2.5f else 1.8f)) * state.labelSize.scale.coerceIn(0.85f, 1.12f)
            textSize = baseSize.coerceAtLeast(8f)
        }

        // Shrink text if wider than photo
        val maxLineW = width * 0.92f
        val widest = lines.maxOf { textPaint.measureText(it) }
        if (widest > maxLineW && widest > 0f) {
            textPaint.textSize *= (maxLineW / widest)
        }

        val fm = textPaint.fontMetrics
        val lineHeight = fm.descent - fm.ascent
        val totalTextH = lineHeight * lines.size
        var y = top + (height - totalTextH) / 2f - fm.ascent
        lines.forEach { line ->
            canvas.drawText(line, width / 2f, y, textPaint)
            y += lineHeight
        }
    }

    /** Fast 3x3 unsharp kernel applied only up to [photoHeight] rows. */
    private fun applyFastSharpen(src: Bitmap, photoHeight: Int, amount: Float): Bitmap {
        val w = src.width
        val h = src.height
        val limitY = photoHeight.coerceIn(2, h - 1)
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        val dst = pixels.copyOf()
        val k = amount.coerceIn(0f, 1f) * 0.65f
        val centerW = 1f + 4f * k

        for (y in 1 until limitY - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val idx = row + x
                val c = pixels[idx]
                val l = pixels[idx - 1]
                val r = pixels[idx + 1]
                val u = pixels[idx - w]
                val d = pixels[idx + w]

                val red = (centerW * ((c shr 16) and 0xFF) - k * (((l shr 16) and 0xFF) + ((r shr 16) and 0xFF) + ((u shr 16) and 0xFF) + ((d shr 16) and 0xFF))).roundToInt().coerceIn(0, 255)
                val green = (centerW * ((c shr 8) and 0xFF) - k * (((l shr 8) and 0xFF) + ((r shr 8) and 0xFF) + ((u shr 8) and 0xFF) + ((d shr 8) and 0xFF))).roundToInt().coerceIn(0, 255)
                val blue = (centerW * (c and 0xFF) - k * ((l and 0xFF) + (r and 0xFF) + (u and 0xFF) + (d and 0xFF))).roundToInt().coerceIn(0, 255)
                dst[idx] = (c and 0xFF000000.toInt()) or (red shl 16) or (green shl 8) or blue
            }
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(dst, 0, w, 0, 0, w, h)
        src.recycle()
        return out
    }

    fun buildColorMatrix(state: PhotoEditState): ColorMatrix {
        val m = ColorMatrix()

        when (state.filter) {
            PhotoFilterPreset.ORIGINAL -> Unit
            PhotoFilterPreset.STUDIO -> {
                m.postConcat(contrastBrightnessMatrix(1.08f, 10f))
                m.postConcat(ColorMatrix().apply { setSaturation(1.06f) })
            }
            PhotoFilterPreset.VIVID -> {
                m.postConcat(ColorMatrix().apply { setSaturation(1.32f) })
                m.postConcat(contrastBrightnessMatrix(1.12f, 4f))
            }
            PhotoFilterPreset.WARM -> {
                m.postConcat(ColorMatrix(floatArrayOf(
                    1.08f, 0f, 0f, 0f, 6f,
                    0f, 1.02f, 0f, 0f, 2f,
                    0f, 0f, 0.90f, 0f, -4f,
                    0f, 0f, 0f, 1f, 0f,
                )))
            }
            PhotoFilterPreset.COOL -> {
                m.postConcat(ColorMatrix(floatArrayOf(
                    0.92f, 0f, 0f, 0f, -4f,
                    0f, 1.01f, 0f, 0f, 2f,
                    0f, 0f, 1.12f, 0f, 8f,
                    0f, 0f, 0f, 1f, 0f,
                )))
            }
            PhotoFilterPreset.SOFT -> {
                m.postConcat(ColorMatrix().apply { setSaturation(0.9f) })
                m.postConcat(contrastBrightnessMatrix(0.94f, 12f))
            }
            PhotoFilterPreset.BW -> {
                m.postConcat(ColorMatrix().apply { setSaturation(0f) })
                m.postConcat(contrastBrightnessMatrix(1.12f, 4f))
            }
        }

        // Exposure multiplier
        if (state.exposure != 0f) {
            val exp = 2f.pow(state.exposure * 1.4f)
            m.postConcat(ColorMatrix(floatArrayOf(
                exp, 0f, 0f, 0f, 0f,
                0f, exp, 0f, 0f, 0f,
                0f, 0f, exp, 0f, 0f,
                0f, 0f, 0f, 1f, 0f,
            )))
        }

        // Shadows lift (gently raises blacks & lowers contrast slightly for detail recovery)
        if (state.shadows > 0.001f) {
            val lift = state.shadows * 36f
            val scale = 1f - state.shadows * 0.14f
            m.postConcat(ColorMatrix(floatArrayOf(
                scale, 0f, 0f, 0f, lift,
                0f, scale, 0f, 0f, lift,
                0f, 0f, scale, 0f, lift,
                0f, 0f, 0f, 1f, 0f,
            )))
        }

        // Warmth (temperature)
        if (state.warmth != 0f) {
            val w = state.warmth * 22f
            m.postConcat(ColorMatrix(floatArrayOf(
                1f, 0f, 0f, 0f, w,
                0f, 1f, 0f, 0f, w * 0.2f,
                0f, 0f, 1f, 0f, -w,
                0f, 0f, 0f, 1f, 0f,
            )))
        }

        // Tint (green <-> magenta)
        if (state.tint != 0f) {
            val t = state.tint * 18f
            m.postConcat(ColorMatrix(floatArrayOf(
                1f, 0f, 0f, 0f, t * 0.5f,
                0f, 1f, 0f, 0f, -t,
                0f, 0f, 1f, 0f, t * 0.5f,
                0f, 0f, 0f, 1f, 0f,
            )))
        }

        // Saturation, Contrast, Brightness
        if (state.saturation != 1f) {
            m.postConcat(ColorMatrix().apply { setSaturation(state.saturation) })
        }
        if (state.contrast != 1f || state.brightness != 0f) {
            m.postConcat(contrastBrightnessMatrix(state.contrast, state.brightness * 120f))
        }
        return m
    }

    private fun contrastBrightnessMatrix(contrast: Float, brightness: Float): ColorMatrix {
        val translate = (-0.5f * contrast + 0.5f) * 255f + brightness
        return ColorMatrix(floatArrayOf(
            contrast, 0f, 0f, 0f, translate,
            0f, contrast, 0f, 0f, translate,
            0f, 0f, contrast, 0f, translate,
            0f, 0f, 0f, 1f, 0f,
        ))
    }

    suspend fun exportSheetPdf(
        photo: Bitmap,
        layout: SheetLayoutResult,
        cutLines: Boolean,
        outFile: File,
    ): File = withContext(Dispatchers.IO) {
        val doc = PdfDocument()
        try {
            val pageWpt = (layout.paperWidthMm * PT_PER_MM).roundToInt().coerceAtLeast(1)
            val pageHpt = (layout.paperHeightMm * PT_PER_MM).roundToInt().coerceAtLeast(1)
            val pageInfo = PdfDocument.PageInfo.Builder(pageWpt, pageHpt, 1).create()
            val page = doc.startPage(pageInfo)
            val canvas = page.canvas
            canvas.drawColor(Color.WHITE)

            val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF9CA3AF.toInt()
                style = Paint.Style.STROKE
                strokeWidth = 0.6f
            }

            val rotatedPhoto: Bitmap? = if (layout.placements.any { it.rotated }) {
                val m = Matrix().apply { postRotate(90f) }
                Bitmap.createBitmap(photo, 0, 0, photo.width, photo.height, m, true)
            } else {
                null
            }

            for (p in layout.placements) {
                val dst = RectF(
                    (p.x * PT_PER_MM).toFloat(),
                    (p.y * PT_PER_MM).toFloat(),
                    ((p.x + p.width) * PT_PER_MM).toFloat(),
                    ((p.y + p.height) * PT_PER_MM).toFloat(),
                )
                val bmp = if (p.rotated && rotatedPhoto != null) rotatedPhoto else photo
                canvas.drawBitmap(bmp, null, dst, imgPaint)
                if (cutLines) {
                    canvas.drawRect(dst, borderPaint)
                }
            }
            rotatedPhoto?.recycle()
            doc.finishPage(page)

            outFile.parentFile?.mkdirs()
            val tmp = File(outFile.parentFile, outFile.name + ".tmp")
            FileOutputStream(tmp).use { doc.writeTo(it) }
            if (!tmp.renameTo(outFile)) {
                tmp.copyTo(outFile, overwrite = true)
                tmp.delete()
            }
            outFile
        } finally {
            doc.close()
        }
    }
}
