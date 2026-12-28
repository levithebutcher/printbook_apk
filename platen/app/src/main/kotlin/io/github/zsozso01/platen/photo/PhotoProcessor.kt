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
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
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
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Offline photo processing pipeline:
 * - Upright EXIF-safe decoding
 * - On-device ML Kit Selfie Segmentation (softer threshold to preserve faces/ears/hair)
 * - Mutable alpha mask touch-up painting (Restore / Erase brush)
 * - Fast Sobel edge-orientation Auto-Straighten estimator
 * - ColorMatrix filters + full Adjust suite (Exposure, Brightness, Contrast, Shadows, Saturation, Warmth, Tint, Sharpness)
 * - Customizable Name & DOB/Date strip (Overlay without photo compression, or Below)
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
            if (decoded.config == Bitmap.Config.ARGB_8888) decoded else decoded.copy(Bitmap.Config.ARGB_8888, true)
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
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true)
    }

    /** Generates a softer on-device alpha mask (0..255) so faces, ears, and hair are better preserved. */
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
            // Softer threshold (0.25..0.60) prevents clipping cheeks/ears/edges
            val alpha = ((conf - 0.25f) / 0.35f).coerceIn(0f, 1f)
            val a = (alpha * 255f).roundToInt()
            pixels[i] = (a shl 24) or 0x00FFFFFF
        }
        val smallMask = Bitmap.createBitmap(pixels, mw, mh, Bitmap.Config.ARGB_8888)
        if (mw == bitmap.width && mh == bitmap.height) {
            smallMask
        } else {
            Bitmap.createScaledBitmap(smallMask, bitmap.width, bitmap.height, true).copy(Bitmap.Config.ARGB_8888, true)
        }
    }

    /**
     * Paints directly onto a mutable copy of the alpha mask at normalized source coordinates.
     * - [restore] = true restores original photo pixels (alpha = 255)
     * - [restore] = false erases background pixels (alpha = 0)
     */
    fun paintMaskCircle(mask: Bitmap, normX: Float, normY: Float, radiusFraction: Float, restore: Boolean): Bitmap {
        val mutable = mask.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(mutable)
        val cx = normX.coerceIn(0f, 1f) * mutable.width
        val cy = normY.coerceIn(0f, 1f) * mutable.height
        val r = (radiusFraction.coerceIn(0.02f, 0.22f) * max(mutable.width, mutable.height)).coerceAtLeast(8f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            if (restore) {
                color = Color.WHITE
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_OVER)
            } else {
                color = Color.TRANSPARENT
                xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            }
        }
        canvas.drawCircle(cx, cy, r, paint)
        return mutable
    }

    /**
     * Fast 100% offline Auto-Straighten estimator using a Sobel edge-orientation histogram
     * over [-15°, +15°]. Returns the suggested correction angle in degrees (clamped to ±15°),
     * or `0f` when no confident dominant tilt edge exists.
     */
    suspend fun detectAutoStraightenAngle(bitmap: Bitmap): Float = withContext(Dispatchers.Default) {
        val targetW = 180
        val scale = targetW.toFloat() / max(bitmap.width, 1)
        val w = targetW.coerceAtMost(bitmap.width).coerceAtLeast(32)
        val h = (bitmap.height * scale).roundToInt().coerceAtLeast(32)
        val small = Bitmap.createScaledBitmap(bitmap, w, h, true)
        val pixels = IntArray(w * h)
        small.getPixels(pixels, 0, w, 0, 0, w, h)

        val luma = FloatArray(w * h) { i ->
            val p = pixels[i]
            0.299f * ((p shr 16) and 0xFF) + 0.587f * ((p shr 8) and 0xFF) + 0.114f * (p and 0xFF)
        }

        // 61 half-degree bins from -15.0° to +15.0°
        val bins = FloatArray(61)
        var totalWeight = 0f
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val gx = -luma[(y - 1) * w + (x - 1)] + luma[(y - 1) * w + (x + 1)] -
                    2f * luma[y * w + (x - 1)] + 2f * luma[y * w + (x + 1)] -
                    luma[(y + 1) * w + (x - 1)] + luma[(y + 1) * w + (x + 1)]
                val gy = -luma[(y - 1) * w + (x - 1)] - 2f * luma[(y - 1) * w + x] - luma[(y - 1) * w + (x + 1)] +
                    luma[(y + 1) * w + (x - 1)] + 2f * luma[(y + 1) * w + x] + luma[(y + 1) * w + (x + 1)]
                val mag = hypot(gx, gy)
                if (mag < 45f) continue

                val deg = Math.toDegrees(atan2(gy.toDouble(), gx.toDouble())).toFloat()
                // Fold both near-horizontal (edge normal near ±90°) and near-vertical (edge normal near 0°/180°)
                val tilt = when {
                    abs(deg) <= 15f -> deg
                    abs(deg) >= 165f -> if (deg > 0) deg - 180f else deg + 180f
                    deg in 75f..105f -> deg - 90f
                    deg in -105f..-75f -> deg + 90f
                    else -> continue
                }
                val bin = ((tilt + 15f) * 2f).roundToInt().coerceIn(0, 60)
                bins[bin] += mag
                totalWeight += mag
            }
        }
        if (totalWeight <= 1f) return@withContext 0f

        var bestBin = 30
        var bestVal = 0f
        for (i in 1 until 60) {
            val smoothed = bins[i - 1] * 0.25f + bins[i] * 0.5f + bins[i + 1] * 0.25f
            if (smoothed > bestVal) {
                bestVal = smoothed
                bestBin = i
            }
        }
        val peakRatio = bestVal / (totalWeight / 61f)
        if (peakRatio < 2.0f) return@withContext 0f
        val detectedTilt = (bestBin / 2f) - 15f
        if (abs(detectedTilt) < 0.5f) 0f else (-detectedTilt).coerceIn(-15f, 15f)
    }

    /** Returns the oriented (rotated + straightened + flipped) bitmap with optional BG replacement. */
    fun renderOrientedBase(source: Bitmap, foregroundMask: Bitmap?, state: PhotoEditState): Bitmap {
        val composited = if (state.bg.colorInt != null && foregroundMask != null) {
            val bgOut = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            val c = Canvas(bgOut)
            c.drawColor(state.bg.colorInt)
            val fgLayer = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            val fc = Canvas(fgLayer)
            fc.drawBitmap(source, 0f, 0f, null)
            val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            }
            fc.drawBitmap(foregroundMask, 0f, 0f, maskPaint)
            c.drawBitmap(fgLayer, 0f, 0f, null)
            bgOut
        } else {
            source
        }

        val totalAngle = state.rotationDeg.toFloat() + state.straightenDeg
        val m = Matrix().apply {
            if (state.flipHorizontal || state.flipVertical) {
                postScale(if (state.flipHorizontal) -1f else 1f, if (state.flipVertical) -1f else 1f)
            }
            if (abs(totalAngle) > 0.01f) postRotate(totalAngle)
        }
        if (m.isIdentity) return composited
        return Bitmap.createBitmap(composited, 0, 0, composited.width, composited.height, m, true)
    }

    /**
     * Renders the edited image safely without prematurely recycling any caller-held bitmap.
     * In `TextStripMode.OVERLAY`, the photo fills 100% height (ZERO compression!) and the strip
     * overlays the bottom edge cleanly.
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
        val stripFraction = if (labelActive) (0.16f * state.labelHeightFactor).coerceIn(0.10f, 0.28f) else 0f
        val isBelow = labelActive && state.labelMode == TextStripMode.BELOW
        val photoHeight = if (isBelow) {
            (targetHeight * (1f - stripFraction)).roundToInt().coerceAtLeast(1)
        } else {
            targetHeight
        }

        // Source crop rectangle
        val crop = if (applyCrop) state.cropRect else NormalizedCropRect()
        val sLeft = (crop.left.coerceIn(0f, 0.95f) * oriented.width).roundToInt()
        val sTop = (crop.top.coerceIn(0f, 0.95f) * oriented.height).roundToInt()
        val sRight = (crop.right.coerceIn(crop.left + 0.05f, 1f) * oriented.width).roundToInt()
        val sBottom = (crop.bottom.coerceIn(crop.top + 0.05f, 1f) * oriented.height).roundToInt()
        val srcRect = Rect(sLeft, sTop, sRight.coerceAtLeast(sLeft + 1), sBottom.coerceAtLeast(sTop + 1))

        val finalSrc = if (applyCrop && !crop.isFull) {
            srcRect
        } else {
            val srcAspect = srcRect.width().toFloat() / srcRect.height().toFloat()
            val dstAspect = targetWidth.toFloat() / photoHeight.toFloat()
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

        val sharpened = if (state.sharpness > 0.02f) {
            applyFastSharpen(out, photoHeight, state.sharpness)
        } else {
            out
        }

        if (labelActive) {
            val stripH = (targetHeight * stripFraction).coerceAtLeast(18f)
            val stripTop = if (isBelow) photoHeight.toFloat() else (targetHeight - stripH)
            drawLabelStrip(
                canvas = Canvas(sharpened),
                width = targetWidth.toFloat(),
                top = stripTop,
                height = stripH,
                state = state,
            )
        }
        return sharpened
    }

    private fun drawLabelStrip(canvas: Canvas, width: Float, top: Float, height: Float, state: PhotoEditState) {
        val alphaInt = (state.labelOpacity.coerceIn(0.35f, 1f) * 255f).roundToInt()
        val bgColor = (alphaInt shl 24) or (state.labelBg.rgb and 0x00FFFFFF)
        val bgPaint = Paint().apply { color = bgColor; style = Paint.Style.FILL }
        canvas.drawRect(0f, top, width, top + height, bgPaint)

        if (state.labelDivider) {
            val divColor = if (state.labelBg == TextBgPreset.BLACK) 0xFF4B5563.toInt() else 0xFFD1D5DB.toInt()
            val linePaint = Paint().apply { color = divColor; strokeWidth = (height * 0.025f).coerceAtLeast(1f) }
            canvas.drawLine(0f, top, width, top, linePaint)
        }

        val rawName = state.labelName.trim().let { if (state.labelUppercase) it.uppercase() else it }
        val rawDate = state.labelDate.trim().let { if (state.labelUppercase) it.uppercase() else it }
        val lines = listOfNotNull(rawName.ifEmpty { null }, rawDate.ifEmpty { null })
        if (lines.isEmpty()) return

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = state.labelTextColor.colorInt
            textAlign = Paint.Align.CENTER
            typeface = if (state.labelBold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.DEFAULT
            val baseSize = (height / (if (lines.size == 2) 2.5f else 1.85f)) * state.labelSize.scale.coerceIn(0.75f, 1.15f)
            textSize = baseSize.coerceAtLeast(8f)
        }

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

    /** Fast 3x3 unsharp kernel returning a fresh bitmap without recycling the input. */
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

        if (state.exposure != 0f) {
            val exp = 2f.pow(state.exposure * 1.4f)
            m.postConcat(ColorMatrix(floatArrayOf(
                exp, 0f, 0f, 0f, 0f,
                0f, exp, 0f, 0f, 0f,
                0f, 0f, exp, 0f, 0f,
                0f, 0f, 0f, 1f, 0f,
            )))
        }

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

        if (state.warmth != 0f) {
            val w = state.warmth * 22f
            m.postConcat(ColorMatrix(floatArrayOf(
                1f, 0f, 0f, 0f, w,
                0f, 1f, 0f, 0f, w * 0.2f,
                0f, 0f, 1f, 0f, -w,
                0f, 0f, 0f, 1f, 0f,
            )))
        }

        if (state.tint != 0f) {
            val t = state.tint * 18f
            m.postConcat(ColorMatrix(floatArrayOf(
                1f, 0f, 0f, 0f, t * 0.5f,
                0f, 1f, 0f, 0f, -t,
                0f, 0f, 1f, 0f, t * 0.5f,
                0f, 0f, 0f, 1f, 0f,
            )))
        }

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

    fun writeBitmapTempFile(bitmap: Bitmap, outFile: File): File {
        outFile.parentFile?.mkdirs()
        FileOutputStream(outFile).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        return outFile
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
