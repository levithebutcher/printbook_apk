package io.github.levithebutcher.printbook.photo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Exact physical-mm Album Studio v2 exporter (`PDF` multi-page, `JPG` / `PNG` single active page, 300/600 DPI).
 * RAM-safe: decodes each item's full-res image & custom background one at a time, applies Photo Studio's exact
 * filter pipeline (`PhotoProcessor.applyAdjust`), renders 7 frames + 4 vector patterns + calligraphy/gradient text,
 * and recycles immediately.
 */
object AlbumExporter {
    suspend fun exportAlbum(
        context: Context,
        pages: List<AlbumPageExportData>,
        paper: PaperPreset,
        orientation: PaperOrientation,
        format: SheetExportFormat,
        dpi: Int,
        outFile: File,
        singlePageIndex: Int = 0,
    ): File = withContext(Dispatchers.IO) {
        require(pages.isNotEmpty()) { "Album has no pages to export" }
        outFile.parentFile?.mkdirs()
        val tmp = File(outFile.parentFile, outFile.name + ".tmp")

        val pwMm = if (orientation == PaperOrientation.LANDSCAPE) paper.heightMm else paper.widthMm
        val phMm = if (orientation == PaperOrientation.LANDSCAPE) paper.widthMm else paper.heightMm
        val maxDecodeSide = if (dpi >= 600) 2400 else 1600

        if (format == SheetExportFormat.PDF) {
            val doc = PdfDocument()
            try {
                val pw = (pwMm * PT_PER_MM).roundToInt().coerceAtLeast(1)
                val ph = (phMm * PT_PER_MM).roundToInt().coerceAtLeast(1)
                pages.forEachIndexed { idx, pageData ->
                    val page = doc.startPage(PdfDocument.PageInfo.Builder(pw, ph, idx + 1).create())
                    renderPageToCanvas(
                        context = context,
                        canvas = page.canvas,
                        canvasW = pw.toFloat(),
                        canvasH = ph.toFloat(),
                        page = pageData,
                        maxDecodeSide = maxDecodeSide,
                    )
                    doc.finishPage(page)
                }
                FileOutputStream(tmp).use { doc.writeTo(it) }
            } finally {
                doc.close()
            }
        } else {
            val pxPerMm = (dpi.coerceIn(150, 600) / MM_PER_INCH).toFloat()
            val sw = (pwMm * pxPerMm).roundToInt().coerceIn(300, 7200)
            val sh = (phMm * pxPerMm).roundToInt().coerceIn(300, 7200)
            val targetPage = pages[singlePageIndex.coerceIn(0, pages.lastIndex)]
            val sheetBmp = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
            try {
                renderPageToCanvas(
                    context = context,
                    canvas = Canvas(sheetBmp),
                    canvasW = sw.toFloat(),
                    canvasH = sh.toFloat(),
                    page = targetPage,
                    maxDecodeSide = maxDecodeSide,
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

    private suspend fun renderPageToCanvas(
        context: Context,
        canvas: Canvas,
        canvasW: Float,
        canvasH: Float,
        page: AlbumPageExportData,
        maxDecodeSide: Int,
    ) {
        val minSide = min(canvasW, canvasH)

        // 1. Page Background (Solid / Gradient / Imported Custom Image + Dim Overlay)
        if (page.pattern == AlbumPagePattern.GRADIENT && page.customBgUri == null) {
            val endColor = if (page.bgPreset.isDark) 0xFF312E81.toInt() else 0xFFE2E8F0.toInt()
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(0f, 0f, canvasW, canvasH, page.bgPreset.colorInt, endColor, Shader.TileMode.CLAMP)
            }
            canvas.drawRect(0f, 0f, canvasW, canvasH, bgPaint)
        } else {
            canvas.drawColor(page.bgPreset.colorInt)
        }

        if (!page.customBgUri.isNullOrBlank()) {
            val bgDecoded = runCatching {
                PhotoProcessor.decodeUpright(context, Uri.parse(page.customBgUri), maxDimension = maxDecodeSide)
            }.getOrNull()
            val bgBmp = bgDecoded ?: page.customBgThumb
            if (bgBmp != null) {
                drawFittedBitmap(canvas, bgBmp, canvasW, canvasH, page.customBgFit)
            }
            if (bgDecoded != null && bgDecoded !== page.customBgThumb && !bgDecoded.isRecycled) {
                bgDecoded.recycle()
            }
            if (page.customBgDim > 0.005f) {
                val dimAlpha = (page.customBgDim.coerceIn(0f, 0.70f) * 255f).roundToInt()
                canvas.drawColor(Color.argb(dimAlpha, 0, 0, 0))
            }
        }

        // 2. Vector Dots pattern (under photos)
        if (page.pattern == AlbumPagePattern.DOTS) {
            val step = (minSide / 16f).coerceAtLeast(8f)
            val r = (step * 0.08f).coerceAtLeast(0.8f)
            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (page.bgPreset.isDark) 0x33FFFFFF else 0x4264748B
                style = Paint.Style.FILL
            }
            var y = step * 0.5f
            while (y < canvasH) {
                var x = step * 0.5f
                while (x < canvasW) {
                    canvas.drawCircle(x, y, r, dotPaint)
                    x += step
                }
                y += step
            }
        }

        // 3. Photos with 7 frames + optional shadow + reused Photo Studio 11 filters
        val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x30000000
            style = Paint.Style.FILL
        }
        val whitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        val filmPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF111827.toInt()
            style = Paint.Style.FILL
        }
        val tapePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xCCFEF3C7.toInt()
            style = Paint.Style.FILL
        }
        val tapeBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x35D97706
            style = Paint.Style.STROKE
            strokeWidth = (minSide * 0.002f).coerceAtLeast(0.6f)
        }
        val notePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF334155.toInt()
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
        }

        val sorted = page.items.sortedBy { it.zIndex }
        for (item in sorted) {
            val decoded = runCatching {
                PhotoProcessor.decodeUpright(context, Uri.parse(item.uriString), maxDimension = maxDecodeSide)
            }.getOrNull()
            val baseBmp = decoded ?: item.displayBitmap
            val filteredBmp = if (item.filter != PhotoFilterPreset.ORIGINAL && decoded != null) {
                runCatching { PhotoProcessor.applyAdjust(decoded, AdjustState(filter = item.filter)) }.getOrNull()
            } else {
                null
            }
            val drawBmp = filteredBmp ?: baseBmp

            val drawW = (item.widthFrac.coerceIn(0.12f, 0.94f) * canvasW)
            val safeAspect = item.aspect.coerceIn(0.35f, 3.0f)
            val photoH = drawW / safeAspect
            val shadowOff = minSide * 0.009f
            val cx = item.cx.coerceIn(0.04f, 0.96f) * canvasW
            val cy = item.cy.coerceIn(0.04f, 0.96f) * canvasH

            canvas.save()
            canvas.translate(cx, cy)
            canvas.rotate(item.rotationDeg)

            when (page.frameStyle) {
                AlbumFrameStyle.NONE -> {
                    val dst = RectF(-drawW / 2f, -photoH / 2f, drawW / 2f, photoH / 2f)
                    if (page.shadowEnabled) {
                        val sr = RectF(dst).apply { offset(shadowOff, shadowOff) }
                        canvas.drawRect(sr, shadowPaint)
                    }
                    canvas.drawBitmap(drawBmp, null, dst, imgPaint)
                }
                AlbumFrameStyle.WHITE -> {
                    val pad = drawW * 0.04f
                    val outer = RectF(-drawW / 2f - pad, -photoH / 2f - pad, drawW / 2f + pad, photoH / 2f + pad)
                    if (page.shadowEnabled) {
                        canvas.drawRect(RectF(outer).apply { offset(shadowOff, shadowOff) }, shadowPaint)
                    }
                    canvas.drawRect(outer, whitePaint)
                    canvas.drawBitmap(drawBmp, null, RectF(-drawW / 2f, -photoH / 2f, drawW / 2f, photoH / 2f), imgPaint)
                }
                AlbumFrameStyle.POLAROID -> {
                    val pad = drawW * 0.05f
                    val bot = drawW * 0.18f
                    val outer = RectF(-drawW / 2f - pad, -photoH / 2f - pad, drawW / 2f + pad, photoH / 2f + bot)
                    if (page.shadowEnabled) {
                        canvas.drawRect(RectF(outer).apply { offset(shadowOff, shadowOff) }, shadowPaint)
                    }
                    canvas.drawRect(outer, whitePaint)
                    canvas.drawBitmap(drawBmp, null, RectF(-drawW / 2f, -photoH / 2f, drawW / 2f, photoH / 2f), imgPaint)
                    if (item.note.isNotBlank()) {
                        notePaint.textSize = (drawW * 0.095f).coerceAtLeast(6f)
                        val maxNoteW = drawW * 0.96f
                        val nw = notePaint.measureText(item.note)
                        if (nw > maxNoteW && nw > 0f) notePaint.textSize *= (maxNoteW / nw)
                        val fm = notePaint.fontMetrics
                        val noteCenterY = photoH / 2f + bot * 0.50f
                        canvas.drawText(item.note, 0f, noteCenterY - (fm.ascent + fm.descent) / 2f, notePaint)
                    }
                }
                AlbumFrameStyle.ROUNDED -> {
                    val dst = RectF(-drawW / 2f, -photoH / 2f, drawW / 2f, photoH / 2f)
                    val radius = min(drawW, photoH) * 0.12f
                    if (page.shadowEnabled) {
                        canvas.drawRoundRect(RectF(dst).apply { offset(shadowOff, shadowOff) }, radius, radius, shadowPaint)
                    }
                    val clip = Path().apply { addRoundRect(dst, radius, radius, Path.Direction.CW) }
                    canvas.save()
                    canvas.clipPath(clip)
                    canvas.drawBitmap(drawBmp, null, dst, imgPaint)
                    canvas.restore()
                }
                AlbumFrameStyle.CIRCLE -> {
                    val d = min(drawW, photoH)
                    val r = d / 2f
                    val ring = d * 0.035f
                    if (page.shadowEnabled) {
                        canvas.drawCircle(shadowOff, shadowOff, r, shadowPaint)
                    }
                    canvas.drawCircle(0f, 0f, r, whitePaint)
                    val innerR = (r - ring).coerceAtLeast(1f)
                    val clip = Path().apply { addCircle(0f, 0f, innerR, Path.Direction.CW) }
                    canvas.save()
                    canvas.clipPath(clip)
                    // Center-crop inside circle
                    val cropDst = RectF(-innerR, -innerR, innerR, innerR)
                    val srcRect = centerCropRect(drawBmp.width, drawBmp.height, 1f)
                    canvas.drawBitmap(drawBmp, srcRect, cropDst, imgPaint)
                    canvas.restore()
                }
                AlbumFrameStyle.FILM -> {
                    val sideStrip = drawW * 0.11f
                    val topPad = drawW * 0.04f
                    val outer = RectF(-drawW / 2f - sideStrip, -photoH / 2f - topPad, drawW / 2f + sideStrip, photoH / 2f + topPad)
                    if (page.shadowEnabled) {
                        canvas.drawRect(RectF(outer).apply { offset(shadowOff, shadowOff) }, shadowPaint)
                    }
                    canvas.drawRect(outer, filmPaint)
                    val holeW = sideStrip * 0.50f
                    val holeH = holeW * 1.1f
                    val pitch = holeH * 2.0f
                    var hy = outer.top + pitch * 0.65f
                    while (hy + holeH < outer.bottom - topPad * 0.4f) {
                        val lx = outer.left + (sideStrip - holeW) / 2f
                        val rx = outer.right - (sideStrip + holeW) / 2f
                        canvas.drawRoundRect(RectF(lx, hy, lx + holeW, hy + holeH), holeW * 0.2f, holeW * 0.2f, whitePaint)
                        canvas.drawRoundRect(RectF(rx, hy, rx + holeW, hy + holeH), holeW * 0.2f, holeW * 0.2f, whitePaint)
                        hy += pitch
                    }
                    canvas.drawBitmap(drawBmp, null, RectF(-drawW / 2f, -photoH / 2f, drawW / 2f, photoH / 2f), imgPaint)
                }
                AlbumFrameStyle.TAPE -> {
                    val pad = drawW * 0.032f
                    val outer = RectF(-drawW / 2f - pad, -photoH / 2f - pad, drawW / 2f + pad, photoH / 2f + pad)
                    if (page.shadowEnabled) {
                        canvas.drawRect(RectF(outer).apply { offset(shadowOff, shadowOff) }, shadowPaint)
                    }
                    canvas.drawRect(outer, whitePaint)
                    canvas.drawBitmap(drawBmp, null, RectF(-drawW / 2f, -photoH / 2f, drawW / 2f, photoH / 2f), imgPaint)
                    val tw = drawW * 0.28f
                    val th = tw * 0.34f
                    canvas.save()
                    canvas.translate(outer.left + tw * 0.14f, outer.top + th * 0.05f)
                    canvas.rotate(-28f)
                    val tl = RectF(-tw / 2f, -th / 2f, tw / 2f, th / 2f)
                    canvas.drawRect(tl, tapePaint)
                    canvas.drawRect(tl, tapeBorderPaint)
                    canvas.restore()
                    canvas.save()
                    canvas.translate(outer.right - tw * 0.14f, outer.top + th * 0.05f)
                    canvas.rotate(28f)
                    val tr = RectF(-tw / 2f, -th / 2f, tw / 2f, th / 2f)
                    canvas.drawRect(tr, tapePaint)
                    canvas.drawRect(tr, tapeBorderPaint)
                    canvas.restore()
                }
            }

            canvas.restore()

            if (filteredBmp != null && filteredBmp !== decoded && !filteredBmp.isRecycled) filteredBmp.recycle()
            if (decoded != null && decoded !== item.thumb && decoded !== item.filteredThumb && !decoded.isRecycled) decoded.recycle()
        }

        // 4. Vector inset Frame border pattern (above photos, below captions)
        if (page.pattern == AlbumPagePattern.BORDER) {
            val inset = minSide * 0.035f
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (page.bgPreset.isDark) 0x70FFFFFF else 0x7564748B
                style = Paint.Style.STROKE
                strokeWidth = (minSide * 0.006f).coerceAtLeast(1.2f)
            }
            canvas.drawRect(inset, inset, canvasW - inset, canvasH - inset, borderPaint)
        }

        // 5. Multiple draggable calligraphy / gradient captions
        for (cap in page.captions) {
            if (cap.text.isBlank()) continue
            val isScript = cap.font.isScript
            val effectiveBold = if (!isScript) {
                cap.bold
            } else {
                cap.bold && (cap.font == AlbumCaptionFont.DANCING_SCRIPT || cap.font == AlbumCaptionFont.CAVEAT)
            }
            val tf = AlbumFonts.typeface(context, cap.font, bold = effectiveBold, italic = cap.italic)
            val baseSize = (cap.sizeSp * cap.font.scale / 250f) * minSide
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
                typeface = tf
                textSize = baseSize.coerceAtLeast(6f)
            }
            val maxW = canvasW * 0.90f
            val measured = textPaint.measureText(cap.text)
            if (measured > maxW && measured > 0f) {
                textPaint.textSize *= (maxW / measured)
            }
            val finalW = textPaint.measureText(cap.text)
            val fm = textPaint.fontMetrics
            val textH = fm.descent - fm.ascent
            val alpha = (cap.opacity.coerceIn(0.1f, 1f) * 255f).roundToInt()

            val x = cap.cx.coerceIn(0.05f, 0.95f) * canvasW
            val y = cap.cy.coerceIn(0.05f, 0.95f) * canvasH

            canvas.save()
            canvas.translate(x, y)
            canvas.rotate(cap.angleDeg)

            if (cap.bgMode != AlbumCaptionBgMode.NONE) {
                val padX = textPaint.textSize * 0.65f
                val padY = textPaint.textSize * 0.24f
                val pillRect = RectF(-finalW / 2f - padX, -textH / 2f - padY, finalW / 2f + padX, textH / 2f + padY)
                val pillAlpha = (alpha * 0.85f).roundToInt()
                val pillColor = if (cap.bgMode == AlbumCaptionBgMode.LIGHT) {
                    Color.argb(pillAlpha, 255, 255, 255)
                } else {
                    Color.argb(pillAlpha, 15, 23, 42)
                }
                val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = pillColor
                    style = Paint.Style.FILL
                }
                canvas.drawRoundRect(pillRect, pillRect.height() / 2f, pillRect.height() / 2f, pillPaint)
            }

            if (cap.gradient != AlbumTextGradient.NONE && cap.gradient.colors.size >= 2) {
                val halfW = max(finalW / 2f, 4f)
                textPaint.shader = LinearGradient(
                    -halfW, 0f, halfW, 0f,
                    cap.gradient.colors.toIntArray(),
                    null,
                    Shader.TileMode.CLAMP,
                )
                textPaint.alpha = alpha
            } else {
                textPaint.shader = null
                textPaint.color = cap.colorInt
                textPaint.alpha = alpha
            }

            canvas.drawText(cap.text, 0f, -(fm.ascent + fm.descent) / 2f, textPaint)
            canvas.restore()
        }
    }

    private fun drawFittedBitmap(canvas: Canvas, bmp: Bitmap, canvasW: Float, canvasH: Float, fit: AlbumBgFit) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val canvasAspect = canvasW / canvasH.coerceAtLeast(1f)
        val bmpAspect = bmp.width.toFloat() / bmp.height.toFloat().coerceAtLeast(1f)
        if (fit == AlbumBgFit.COVER) {
            val src = centerCropRect(bmp.width, bmp.height, canvasAspect)
            canvas.drawBitmap(bmp, src, RectF(0f, 0f, canvasW, canvasH), paint)
        } else {
            val dst = if (bmpAspect > canvasAspect) {
                val h = canvasW / bmpAspect
                val top = (canvasH - h) / 2f
                RectF(0f, top, canvasW, top + h)
            } else {
                val w = canvasH * bmpAspect
                val left = (canvasW - w) / 2f
                RectF(left, 0f, left + w, canvasH)
            }
            canvas.drawBitmap(bmp, null, dst, paint)
        }
    }

    private fun centerCropRect(bw: Int, bh: Int, targetAspect: Float): Rect {
        val srcAspect = bw.toFloat() / bh.toFloat().coerceAtLeast(1f)
        return if (srcAspect > targetAspect) {
            val cropW = (bh * targetAspect).roundToInt().coerceIn(1, bw)
            val left = (bw - cropW) / 2
            Rect(left, 0, left + cropW, bh)
        } else {
            val cropH = (bw / targetAspect).roundToInt().coerceIn(1, bh)
            val top = (bh - cropH) / 2
            Rect(0, top, bw, top + cropH)
        }
    }
}
