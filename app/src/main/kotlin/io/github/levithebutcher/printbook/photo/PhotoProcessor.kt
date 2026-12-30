package io.github.levithebutcher.printbook.photo

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.FloatBuffer
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * 100% offline Photo Studio processing pipeline.
 *
 * Strict stage order (never leaks uncropped original downstream):
 *   Source -> Crop (uCrop / quick rotate+flip+straighten) -> croppedBitmap
 *          -> BG (U2NetP ONNX on croppedBitmap + Restore/Erase brush) -> bgBitmap
 *          -> Adjust (11 filters × intensity + 15 fused sliders) -> adjustedBitmap
 *          -> Text (Overlay / Below Name & DOB with continuous size slider) -> finalBitmap
 *          -> Sheet (Portrait/Landscape, skip-used slots, combo print, PDF/JPG/PNG export)
 */
object PhotoProcessor {
    private const val U2NET_SIZE = 320
    private const val U2NET_ASSET = "u2netp.onnx"

    @Volatile
    private var ortSession: OrtSession? = null
    private val sessionLock = Any()

    private fun getOrCreateSession(context: Context): OrtSession {
        ortSession?.let { return it }
        synchronized(sessionLock) {
            ortSession?.let { return it }
            val env = OrtEnvironment.getEnvironment()
            val bytes = context.assets.open(U2NET_ASSET).use { it.readBytes() }
            val opts = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(2)
            }
            return env.createSession(bytes, opts).also { ortSession = it }
        }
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

    /** Creates a clean cropped/transformed copy (used by quick aspect/rotate/flip/straighten buttons). */
    fun transformBitmap(
        src: Bitmap,
        rotateDeg: Float = 0f,
        flipH: Boolean = false,
        flipV: Boolean = false,
        aspectRatio: Float? = null,
    ): Bitmap {
        var cur = src
        if (abs(rotateDeg) > 0.01f || flipH || flipV) {
            val m = Matrix().apply {
                if (flipH || flipV) postScale(if (flipH) -1f else 1f, if (flipV) -1f else 1f)
                if (abs(rotateDeg) > 0.01f) postRotate(rotateDeg)
            }
            cur = Bitmap.createBitmap(cur, 0, 0, cur.width, cur.height, m, true)
        }
        if (aspectRatio != null && aspectRatio > 0.05f) {
            val srcAspect = cur.width.toFloat() / cur.height.toFloat().coerceAtLeast(1f)
            val cropW: Int
            val cropH: Int
            if (srcAspect > aspectRatio) {
                cropH = cur.height
                cropW = (cropH * aspectRatio).roundToInt().coerceIn(1, cur.width)
            } else {
                cropW = cur.width
                cropH = (cropW / aspectRatio).roundToInt().coerceIn(1, cur.height)
            }
            val x = ((cur.width - cropW) / 2f).roundToInt().coerceAtLeast(0)
            val y = ((cur.height - cropH) / 2f).roundToInt().coerceAtLeast(0)
            cur = Bitmap.createBitmap(cur, x, y, cropW, cropH)
        }
        return if (cur === src) cur.copy(Bitmap.Config.ARGB_8888, true) else cur
    }

    /**
     * Generates an edge-preserving alpha mask strictly from [croppedBitmap] using U2NetP ONNX (~4.5 MB).
     * Runs 100% offline with ImageNet NCHW normalization and smooth anti-aliased edge feathering.
     */
    suspend fun buildForegroundMask(context: Context, croppedBitmap: Bitmap): Bitmap = withContext(Dispatchers.Default) {
        val env = OrtEnvironment.getEnvironment()
        val session = getOrCreateSession(context)
        val inputName = session.inputNames.first()
        val outputName = session.outputNames.first()

        val resized = Bitmap.createScaledBitmap(croppedBitmap, U2NET_SIZE, U2NET_SIZE, true)
        val pixels = IntArray(U2NET_SIZE * U2NET_SIZE)
        try {
            resized.getPixels(pixels, 0, U2NET_SIZE, 0, 0, U2NET_SIZE, U2NET_SIZE)
        } finally {
            if (resized !== croppedBitmap && !resized.isRecycled) resized.recycle()
        }

        val plane = U2NET_SIZE * U2NET_SIZE
        var maxChannel = 1f
        for (p in pixels) {
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val m = max(r, max(g, b)).toFloat()
            if (m > maxChannel) maxChannel = m
        }

        val inputData = FloatArray(3 * plane)
        for (i in 0 until plane) {
            val p = pixels[i]
            val r = ((p shr 16) and 0xFF) / maxChannel
            val g = ((p shr 8) and 0xFF) / maxChannel
            val b = (p and 0xFF) / maxChannel
            inputData[i] = (r - 0.485f) / 0.229f
            inputData[plane + i] = (g - 0.456f) / 0.224f
            inputData[plane * 2 + i] = (b - 0.406f) / 0.225f
        }

        val rawMap = FloatArray(plane)
        OnnxTensor.createTensor(env, FloatBuffer.wrap(inputData), longArrayOf(1L, 3L, U2NET_SIZE.toLong(), U2NET_SIZE.toLong())).use { tensor ->
            session.run(mapOf(inputName to tensor), setOf(outputName)).use { results ->
                val outVal = results[0].value
                when (outVal) {
                    is Array<*> -> {
                        val b0 = outVal[0] as Array<*>
                        val c0 = b0[0] as Array<*>
                        var k = 0
                        for (y in 0 until U2NET_SIZE) {
                            val row = c0[y] as FloatArray
                            System.arraycopy(row, 0, rawMap, k, U2NET_SIZE)
                            k += U2NET_SIZE
                        }
                    }
                    is FloatBuffer -> {
                        outVal.rewind()
                        outVal.get(rawMap, 0, min(rawMap.size, outVal.remaining()))
                    }
                    else -> throw IOException("Unexpected ONNX output tensor type: ${outVal?.javaClass?.simpleName}")
                }
            }
        }

        var minV = Float.MAX_VALUE
        var maxV = -Float.MAX_VALUE
        for (v in rawMap) {
            if (v < minV) minV = v
            if (v > maxV) maxV = v
        }
        val span = (maxV - minV).coerceAtLeast(1e-6f)
        val maskPixels = IntArray(plane)
        for (i in 0 until plane) {
            val norm = ((rawMap[i] - minV) / span).coerceIn(0f, 1f)
            // Soft portrait feather preserving hair strands, ears & shoulders
            val alpha = ((norm - 0.14f) / 0.52f).coerceIn(0f, 1f)
            val a = (alpha * 255f).roundToInt()
            maskPixels[i] = (a shl 24) or 0x00FFFFFF
        }

        val smallMask = Bitmap.createBitmap(maskPixels, U2NET_SIZE, U2NET_SIZE, Bitmap.Config.ARGB_8888)
        return@withContext try {
            if (croppedBitmap.width == U2NET_SIZE && croppedBitmap.height == U2NET_SIZE) {
                smallMask.copy(Bitmap.Config.ARGB_8888, true)
            } else {
                val scaled = Bitmap.createScaledBitmap(smallMask, croppedBitmap.width, croppedBitmap.height, true)
                try {
                    if (scaled.isMutable) scaled else scaled.copy(Bitmap.Config.ARGB_8888, true)
                } finally {
                    if (scaled.isMutable.not() && scaled !== smallMask && !scaled.isRecycled) scaled.recycle()
                }
            }
        } finally {
            if (!smallMask.isRecycled) smallMask.recycle()
        }
    }

    /** Paints Restore (alpha 255) or Erase (alpha 0) directly on a mutable copy of the cropped alpha mask. */
    fun paintMaskCircle(mask: Bitmap, normX: Float, normY: Float, radiusFraction: Float, restore: Boolean): Bitmap {
        val mutable = mask.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(mutable)
        val cx = normX.coerceIn(0f, 1f) * mutable.width
        val cy = normY.coerceIn(0f, 1f) * mutable.height
        val r = (radiusFraction.coerceIn(0.01f, 0.22f) * max(mutable.width, mutable.height)).coerceAtLeast(6f)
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

    /** Composites [croppedBitmap] + [foregroundMask] onto [bgPreset] (Stage 2 output: bgBitmap). */
    fun compositeBackground(croppedBitmap: Bitmap, foregroundMask: Bitmap?, bgPreset: PhotoBgPreset): Bitmap {
        val colorInt = bgPreset.colorInt ?: return croppedBitmap
        if (foregroundMask == null) return croppedBitmap
        val out = Bitmap.createBitmap(croppedBitmap.width, croppedBitmap.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(colorInt)

        val fgLayer = Bitmap.createBitmap(croppedBitmap.width, croppedBitmap.height, Bitmap.Config.ARGB_8888)
        val maskToUse = if (foregroundMask.width == croppedBitmap.width && foregroundMask.height == croppedBitmap.height) {
            foregroundMask
        } else {
            Bitmap.createScaledBitmap(foregroundMask, croppedBitmap.width, croppedBitmap.height, true)
        }
        try {
            val fc = Canvas(fgLayer)
            fc.drawBitmap(croppedBitmap, 0f, 0f, null)
            val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            }
            fc.drawBitmap(maskToUse, 0f, 0f, maskPaint)
            canvas.drawBitmap(fgLayer, 0f, 0f, null)
        } finally {
            if (maskToUse !== foregroundMask && !maskToUse.isRecycled) maskToUse.recycle()
            if (!fgLayer.isRecycled) fgLayer.recycle()
        }
        return out
    }

    /** Fast 100% offline Auto-Straighten estimator using a Sobel edge-orientation histogram (±15°). */
    suspend fun detectAutoStraightenAngle(bitmap: Bitmap): Float = withContext(Dispatchers.Default) {
        val targetW = 180
        val scale = targetW.toFloat() / max(bitmap.width, 1)
        val w = targetW.coerceAtMost(bitmap.width).coerceAtLeast(32)
        val h = (bitmap.height * scale).roundToInt().coerceAtLeast(32)
        val small = Bitmap.createScaledBitmap(bitmap, w, h, true)
        val pixels = IntArray(w * h)
        try {
            small.getPixels(pixels, 0, w, 0, 0, w, h)
        } finally {
            if (small !== bitmap && !small.isRecycled) small.recycle()
        }

        val luma = FloatArray(w * h) { i ->
            val p = pixels[i]
            0.299f * ((p shr 16) and 0xFF) + 0.587f * ((p shr 8) and 0xFF) + 0.114f * (p and 0xFF)
        }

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

    /**
     * Stage 3: Applies Filter Preset × [AdjustState.filterIntensity] + all 15 Light/Color/Detail controls
     * strictly on top of [bgBitmap]. Never mutates the caller bitmap.
     */
    fun applyAdjust(bgBitmap: Bitmap, state: AdjustState, maxPreviewSide: Int? = null): Bitmap {
        val working = if (maxPreviewSide != null && max(bgBitmap.width, bgBitmap.height) > maxPreviewSide) {
            val s = maxPreviewSide.toFloat() / max(bgBitmap.width, bgBitmap.height)
            Bitmap.createScaledBitmap(
                bgBitmap,
                (bgBitmap.width * s).roundToInt().coerceAtLeast(1),
                (bgBitmap.height * s).roundToInt().coerceAtLeast(1),
                true,
            )
        } else {
            bgBitmap
        }

        if (state.isDefault) return working

        val e = resolveEffectiveAdjust(state)
        val w = working.width
        val h = working.height
        val srcPixels = IntArray(w * h)
        working.getPixels(srcPixels, 0, w, 0, 0, w, h)

        val expGain = 2f.pow(e.exposure * 1.1f)
        val bri = e.brightness * 125f
        val con = (e.contrast + e.clarity * 0.26f).coerceIn(0.4f, 2.2f)
        val invGamma = 1f / e.midtones.coerceIn(0.35f, 2.0f)
        val warm = e.warmth * 30f
        val tint = e.tint * 24f
        val fadeLift = e.fade * 42f
        val fadeScale = 1f - e.fade * 0.22f

        val dstPixels = IntArray(w * h)
        for (i in srcPixels.indices) {
            val c = srcPixels[i]
            val a = c and 0xFF000000.toInt()
            var r = ((c shr 16) and 0xFF).toFloat()
            var g = ((c shr 8) and 0xFF).toFloat()
            var b = (c and 0xFF).toFloat()

            // Exposure + Brightness
            r = r * expGain + bri
            g = g * expGain + bri
            b = b * expGain + bri

            // Warmth + Tint
            r += warm + tint * 0.35f
            g -= tint * 0.50f
            b -= warm - tint * 0.35f

            // Midtones (Gamma)
            if (abs(invGamma - 1f) > 0.01f) {
                r = 255f * (r / 255f).coerceIn(0f, 1f).pow(invGamma)
                g = 255f * (g / 255f).coerceIn(0f, 1f).pow(invGamma)
                b = 255f * (b / 255f).coerceIn(0f, 1f).pow(invGamma)
            }

            // Highlights & Shadows
            if (abs(e.highlights) > 0.01f || abs(e.shadows) > 0.01f) {
                val lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                if (lum > 0.55f && abs(e.highlights) > 0.01f) {
                    val adjH = e.highlights * 58f * ((lum - 0.55f) / 0.45f)
                    r += adjH; g += adjH; b += adjH
                } else if (lum <= 0.55f && abs(e.shadows) > 0.01f) {
                    val adjS = e.shadows * 68f * ((0.55f - lum) / 0.55f)
                    r += adjS; g += adjS; b += adjS
                }
            }

            // Contrast + Clarity
            r = (r - 128f) * con + 128f
            g = (g - 128f) * con + 128f
            b = (b - 128f) * con + 128f

            // Saturation + Vibrance
            val lum2 = 0.299f * r + 0.587f * g + 0.114f * b
            val maxC = max(r, max(g, b))
            val minC = min(r, min(g, b))
            val curSat = ((maxC - minC) / 255f).coerceIn(0f, 1f)
            val vibBoost = 1f + e.vibrance * (1f - curSat)
            val satFactor = (e.saturation * vibBoost).coerceAtLeast(0f)
            r = lum2 + (r - lum2) * satFactor
            g = lum2 + (g - lum2) * satFactor
            b = lum2 + (b - lum2) * satFactor

            // Fade / Matte
            if (e.fade > 0.01f) {
                r = r * fadeScale + fadeLift
                g = g * fadeScale + fadeLift
                b = b * fadeScale + fadeLift
            }

            val ri = r.roundToInt().coerceIn(0, 255)
            val gi = g.roundToInt().coerceIn(0, 255)
            val bi = b.roundToInt().coerceIn(0, 255)
            dstPixels[i] = a or (ri shl 16) or (gi shl 8) or bi
        }

        // Optional light Skin Smooth (box-blend)
        val afterSmooth = if (e.smooth > 0.02f) {
            applySoftSmooth(dstPixels, w, h, e.smooth)
        } else {
            dstPixels
        }

        // Optional fast unsharp mask (Sharpness)
        val afterSharp = if (e.sharpness > 0.02f) {
            applyFastSharpenPixels(afterSmooth, w, h, e.sharpness)
        } else {
            afterSmooth
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(afterSharp, 0, w, 0, 0, w, h)

        if (e.vignette > 0.02f) {
            val canvas = Canvas(out)
            val cx = w / 2f
            val cy = h / 2f
            val radius = max(w, h) * 0.68f
            val alpha = (e.vignette.coerceIn(0f, 1f) * 165f).roundToInt()
            val vPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx, cy, radius,
                    intArrayOf(0x00000000, 0x00000000, (alpha shl 24)),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), vPaint)
        }
        return out
    }

    private fun resolveEffectiveAdjust(state: AdjustState): AdjustState {
        val fi = state.filterIntensity.coerceIn(0f, 1f)
        if (state.filter == PhotoFilterPreset.ORIGINAL || fi <= 0.001f) return state

        fun blend(base: Float, delta: Float): Float = base + delta * fi
        return when (state.filter) {
            PhotoFilterPreset.ORIGINAL -> state
            PhotoFilterPreset.STUDIO -> state.copy(
                brightness = blend(state.brightness, 0.05f),
                contrast = blend(state.contrast, 0.09f),
                warmth = blend(state.warmth, 0.08f),
                clarity = blend(state.clarity, 0.25f),
            )
            PhotoFilterPreset.PRINT_CRISP -> state.copy(
                contrast = blend(state.contrast, 0.15f),
                sharpness = blend(state.sharpness, 0.50f),
                clarity = blend(state.clarity, 0.35f),
            )
            PhotoFilterPreset.NATURAL -> state.copy(
                vibrance = blend(state.vibrance, 0.22f),
                highlights = blend(state.highlights, -0.15f),
                shadows = blend(state.shadows, 0.15f),
            )
            PhotoFilterPreset.FAIR_STUDIO -> state.copy(
                exposure = blend(state.exposure, 0.12f),
                midtones = blend(state.midtones, 0.14f),
                smooth = blend(state.smooth, 0.35f),
                warmth = blend(state.warmth, 0.06f),
            )
            PhotoFilterPreset.VIVID -> state.copy(
                contrast = blend(state.contrast, 0.12f),
                saturation = blend(state.saturation, 0.32f),
                vibrance = blend(state.vibrance, 0.25f),
            )
            PhotoFilterPreset.WARM -> state.copy(
                warmth = blend(state.warmth, 0.38f),
                saturation = blend(state.saturation, 0.08f),
            )
            PhotoFilterPreset.COOL -> state.copy(
                warmth = blend(state.warmth, -0.35f),
                tint = blend(state.tint, -0.10f),
            )
            PhotoFilterPreset.SOFT -> state.copy(
                fade = blend(state.fade, 0.28f),
                contrast = blend(state.contrast, -0.06f),
                smooth = blend(state.smooth, 0.30f),
            )
            PhotoFilterPreset.BW -> state.copy(
                saturation = state.saturation * (1f - fi),
                contrast = blend(state.contrast, 0.10f),
            )
            PhotoFilterPreset.HIGH_BW -> state.copy(
                saturation = state.saturation * (1f - fi),
                contrast = blend(state.contrast, 0.36f),
                clarity = blend(state.clarity, 0.35f),
            )
        }
    }

    private fun applySoftSmooth(pixels: IntArray, w: Int, h: Int, amount: Float): IntArray {
        val out = pixels.copyOf()
        val blend = amount.coerceIn(0f, 1f) * 0.55f
        val inv = 1f - blend
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val idx = row + x
                val c = pixels[idx]
                val l = pixels[idx - 1]
                val r = pixels[idx + 1]
                val u = pixels[idx - w]
                val d = pixels[idx + w]
                val avgR = (((l shr 16) and 0xFF) + ((r shr 16) and 0xFF) + ((u shr 16) and 0xFF) + ((d shr 16) and 0xFF)) * 0.25f
                val avgG = (((l shr 8) and 0xFF) + ((r shr 8) and 0xFF) + ((u shr 8) and 0xFF) + ((d shr 8) and 0xFF)) * 0.25f
                val avgB = ((l and 0xFF) + (r and 0xFF) + (u and 0xFF) + (d and 0xFF)) * 0.25f
                val cr = (c shr 16) and 0xFF
                val cg = (c shr 8) and 0xFF
                val cb = c and 0xFF
                // Edge-preserving: soften flat skin areas, keep eyes/hair edges sharp
                val diff = abs(cr - avgR) + abs(cg - avgG) + abs(cb - avgB)
                if (diff > 52f) continue
                val nr = (cr * inv + avgR * blend).roundToInt().coerceIn(0, 255)
                val ng = (cg * inv + avgG * blend).roundToInt().coerceIn(0, 255)
                val nb = (cb * inv + avgB * blend).roundToInt().coerceIn(0, 255)
                out[idx] = (c and 0xFF000000.toInt()) or (nr shl 16) or (ng shl 8) or nb
            }
        }
        return out
    }

    private fun applyFastSharpenPixels(pixels: IntArray, w: Int, h: Int, amount: Float): IntArray {
        val dst = pixels.copyOf()
        val k = amount.coerceIn(0f, 1f) * 0.65f
        val centerW = 1f + 4f * k
        for (y in 1 until h - 1) {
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
        return dst
    }

    /**
     * Stage 4: Renders optional Name & DOB strip strictly on top of [adjustedBitmap].
     * In `OVERLAY`, the photo stays 100% height (zero vertical squishing).
     */
    fun applyTextOverlay(adjustedBitmap: Bitmap, state: TextState): Bitmap {
        val labelActive = state.showLabelStrip && (state.labelName.isNotBlank() || state.labelDate.isNotBlank())
        if (!labelActive) return adjustedBitmap

        val w = adjustedBitmap.width
        val h = adjustedBitmap.height
        val stripFraction = (0.155f * state.labelHeightFactor).coerceIn(0.09f, 0.28f)
        val stripH = (h * stripFraction).coerceAtLeast(18f)
        val isBelow = state.labelMode == TextStripMode.BELOW
        val outH = if (isBelow) (h + stripH.roundToInt()) else h

        val out = Bitmap.createBitmap(w, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawBitmap(adjustedBitmap, 0f, 0f, null)

        val top = if (isBelow) h.toFloat() else (h - stripH)
        val opacity = state.labelOpacity.coerceIn(0f, 1f)
        if (opacity > 0.01f) {
            val alphaInt = (opacity * 255f).roundToInt()
            val bgColor = (alphaInt shl 24) or (state.labelBg.rgb and 0x00FFFFFF)
            val bgPaint = Paint().apply { color = bgColor; style = Paint.Style.FILL }
            canvas.drawRect(0f, top, w.toFloat(), top + stripH, bgPaint)

            if (state.labelDivider) {
                val divColor = if (state.labelBg == TextBgPreset.BLACK) 0xFF4B5563.toInt() else 0xFFD1D5DB.toInt()
                val linePaint = Paint().apply { color = divColor; strokeWidth = (stripH * 0.025f).coerceAtLeast(1f) }
                canvas.drawLine(0f, top, w.toFloat(), top, linePaint)
            }
        }

        val rawName = state.labelName.trim().let { if (state.labelUppercase) it.uppercase() else it }
        val rawDate = state.labelDate.trim().let { if (state.labelUppercase) it.uppercase() else it }
        val lines = listOfNotNull(rawName.ifEmpty { null }, rawDate.ifEmpty { null })
        if (lines.isEmpty()) return out

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = state.labelTextColor.colorInt
            textAlign = Paint.Align.CENTER
            typeface = if (state.labelBold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.DEFAULT
            val baseSize = (stripH / (if (lines.size == 2) 2.45f else 1.80f)) * state.labelTextScale.coerceIn(0.60f, 1.50f)
            textSize = baseSize.coerceAtLeast(8f)
        }

        val maxLineW = w * 0.92f
        val widest = lines.maxOf { textPaint.measureText(it) }
        if (widest > maxLineW && widest > 0f) {
            textPaint.textSize *= (maxLineW / widest)
        }

        val fm = textPaint.fontMetrics
        val lineHeight = fm.descent - fm.ascent
        val totalTextH = lineHeight * lines.size
        var y = top + (stripH - totalTextH) / 2f - fm.ascent
        lines.forEach { line ->
            canvas.drawText(line, w / 2f, y, textPaint)
            y += lineHeight
        }
        return out
    }

    fun writeBitmapTempFile(bitmap: Bitmap, outFile: File, quality: Int = 95): File {
        outFile.parentFile?.mkdirs()
        FileOutputStream(outFile).use { bitmap.compress(Bitmap.CompressFormat.JPEG, quality, it) }
        return outFile
    }

    /**
     * Stage 5: Exports exact-mm print sheet as **PDF**, **JPG**, or **PNG** (at 300 or 600 DPI).
     * Supports combo sheets (1 or 2 distinct photos), skipped slots, cut guide styles, and borders.
     */
    suspend fun exportSheet(
        photos: List<Bitmap>,
        grid: SheetGridResult,
        placements: List<SheetPlacement>,
        cutStyle: CutGuideStyle,
        borderStyle: PhotoBorderStyle,
        format: SheetExportFormat,
        dpi: Int,
        outFile: File,
    ): File = withContext(Dispatchers.IO) {
        outFile.parentFile?.mkdirs()
        val tmp = File(outFile.parentFile, outFile.name + ".tmp")

        if (format == SheetExportFormat.PDF) {
            val doc = PdfDocument()
            try {
                val pageWpt = (grid.paperWidthMm * PT_PER_MM).roundToInt().coerceAtLeast(1)
                val pageHpt = (grid.paperHeightMm * PT_PER_MM).roundToInt().coerceAtLeast(1)
                val page = doc.startPage(PdfDocument.PageInfo.Builder(pageWpt, pageHpt, 1).create())
                drawSheetOnCanvas(
                    canvas = page.canvas,
                    scaleX = PT_PER_MM.toFloat(),
                    scaleY = PT_PER_MM.toFloat(),
                    strokeScale = 1f,
                    photos = photos,
                    placements = placements,
                    cutStyle = cutStyle,
                    borderStyle = borderStyle,
                )
                doc.finishPage(page)
                FileOutputStream(tmp).use { doc.writeTo(it) }
            } finally {
                doc.close()
            }
        } else {
            val pxPerMm = (dpi.coerceIn(150, 600) / MM_PER_INCH).toFloat()
            val sheetW = (grid.paperWidthMm * pxPerMm).roundToInt().coerceIn(300, 7200)
            val sheetH = (grid.paperHeightMm * pxPerMm).roundToInt().coerceIn(300, 7200)
            val sheetBmp = Bitmap.createBitmap(sheetW, sheetH, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(sheetBmp)
                drawSheetOnCanvas(
                    canvas = canvas,
                    scaleX = pxPerMm,
                    scaleY = pxPerMm,
                    strokeScale = pxPerMm / PT_PER_MM.toFloat(),
                    photos = photos,
                    placements = placements,
                    cutStyle = cutStyle,
                    borderStyle = borderStyle,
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

    private fun drawSheetOnCanvas(
        canvas: Canvas,
        scaleX: Float,
        scaleY: Float,
        strokeScale: Float,
        photos: List<Bitmap>,
        placements: List<SheetPlacement>,
        cutStyle: CutGuideStyle,
        borderStyle: PhotoBorderStyle,
    ) {
        canvas.drawColor(Color.WHITE)
        val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val rotatedCache = HashMap<Int, Bitmap>()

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

        try {
            for (pl in placements) {
                val photo = photos.getOrNull(pl.photoIndex) ?: continue
                val s = pl.slot
                val dst = RectF(
                    (s.x * scaleX).toFloat(),
                    (s.y * scaleY).toFloat(),
                    ((s.x + s.width) * scaleX).toFloat(),
                    ((s.y + s.height) * scaleY).toFloat(),
                )
                val drawBmp = if (s.rotated) {
                    rotatedCache.getOrPut(pl.photoIndex) {
                        val m = Matrix().apply { postRotate(90f) }
                        Bitmap.createBitmap(photo, 0, 0, photo.width, photo.height, m, true)
                    }
                } else {
                    photo
                }

                // Center-crop source into dst so exact physical aspect never stretches
                val srcAspect = drawBmp.width.toFloat() / drawBmp.height.toFloat().coerceAtLeast(1f)
                val dstAspect = dst.width() / dst.height().coerceAtLeast(1f)
                val srcRect = if (srcAspect > dstAspect) {
                    val cw = (drawBmp.height * dstAspect).roundToInt().coerceIn(1, drawBmp.width)
                    val cx = ((drawBmp.width - cw) / 2f).roundToInt()
                    Rect(cx, 0, cx + cw, drawBmp.height)
                } else {
                    val ch = (drawBmp.width / dstAspect).roundToInt().coerceIn(1, drawBmp.height)
                    val cy = ((drawBmp.height - ch) / 2f).roundToInt()
                    Rect(0, cy, drawBmp.width, cy + ch)
                }
                canvas.drawBitmap(drawBmp, srcRect, dst, imgPaint)

                borderPaint?.let { canvas.drawRect(dst, it) }

                when (cutStyle) {
                    CutGuideStyle.OFF -> Unit
                    CutGuideStyle.BOX, CutGuideStyle.DASHED -> canvas.drawRect(dst, cutPaint)
                    CutGuideStyle.CORNERS -> {
                        val mark = (2.6f * scaleX).coerceAtLeast(4f)
                        // TL
                        canvas.drawLine(dst.left, dst.top, dst.left + mark, dst.top, cutPaint)
                        canvas.drawLine(dst.left, dst.top, dst.left, dst.top + mark, cutPaint)
                        // TR
                        canvas.drawLine(dst.right - mark, dst.top, dst.right, dst.top, cutPaint)
                        canvas.drawLine(dst.right, dst.top, dst.right, dst.top + mark, cutPaint)
                        // BL
                        canvas.drawLine(dst.left, dst.bottom, dst.left + mark, dst.bottom, cutPaint)
                        canvas.drawLine(dst.left, dst.bottom - mark, dst.left, dst.bottom, cutPaint)
                        // BR
                        canvas.drawLine(dst.right - mark, dst.bottom, dst.right, dst.bottom, cutPaint)
                        canvas.drawLine(dst.right, dst.bottom - mark, dst.right, dst.bottom, cutPaint)
                    }
                }
            }
        } finally {
            rotatedCache.values.forEach { if (!it.isRecycled) it.recycle() }
            rotatedCache.clear()
        }
    }
}
