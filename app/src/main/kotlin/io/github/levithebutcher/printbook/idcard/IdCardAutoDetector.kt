package io.github.levithebutcher.printbook.idcard

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class IdDetectKind {
    /** Detected an e-Aadhaar letter / double-card page with Front (left) and Back (right). */
    AADHAAR_SHEET,

    /** Detected a single ID card (flat or perspective-tilted 4-corner quad). */
    SINGLE_CARD,

    /** No confident card boundary found; caller keeps FULL frame for manual crop. */
    NONE,
}

data class IdDetectResult(
    val kind: IdDetectKind,
    val primaryQuad: NormalizedQuad,
    val secondaryQuad: NormalizedQuad? = null,
    val confidence: Float,
    val reason: String,
)

/**
 * Pure-Kotlin offline ID card & e-Aadhaar auto-detector (zero OpenCV / zero ML Kit bloat).
 *
 * Works identically on JVM unit tests and Android Bitmaps via ARGB pixel arrays:
 * 1. [detectAadhaarSheet] — Full or cropped UIDAI e-Aadhaar letters with center fold/dashed cut
 *    line + horizontal scissor cut line (returns both Front & Back card quads).
 * 2. [detectContrastQuad] — Single flat or tilted card on contrasting table/desk/fabric using
 *    border-seeded flood fill + convex hull + 4-edge least-squares line intersection.
 * 3. [detectWhiteBgCard] — Single card on white canvas (including screenshots with caption text
 *    outside the card frame) using gap-separated band analysis + border line snapping.
 */
object IdCardAutoDetector {

    private const val WORK_MAX_SIDE = 480
    private const val CR80_RATIO = 85.6f / 54.0f // ~1.585

    fun detect(argb: IntArray, width: Int, height: Int): IdDetectResult {
        if (width < 40 || height < 40 || argb.size < width * height) {
            return IdDetectResult(IdDetectKind.NONE, NormalizedQuad.FULL, null, 0f, "Image too small")
        }
        val work = downscale(argb, width, height, WORK_MAX_SIDE)

        // 1. Check for e-Aadhaar two-card letter (full A4 OR cropped bottom section)
        val aadhaar = detectAadhaarSheet(work)
        if (aadhaar != null && aadhaar.confidence >= 0.58f) {
            return aadhaar
        }

        // 2. Check for single card on contrasting background (flat or perspective-tilted)
        val contrast = detectContrastQuad(work)
        if (contrast != null && contrast.confidence >= 0.60f) {
            return contrast
        }

        // 3. Check for single card on white canvas (with optional border & caption text outside)
        val whiteCard = detectWhiteBgCard(work)
        if (whiteCard != null && whiteCard.confidence >= 0.52f) {
            return whiteCard
        }

        // Return best lower-confidence candidate if reasonable, else FULL
        val best = listOfNotNull(aadhaar, contrast, whiteCard).maxByOrNull { it.confidence }
        return if (best != null && best.confidence >= 0.42f) {
            best
        } else {
            IdDetectResult(IdDetectKind.NONE, NormalizedQuad.FULL, null, 0f, "No clear card boundary")
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Working image representation
    // ──────────────────────────────────────────────────────────────────────────

    private class WorkImg(
        val w: Int,
        val h: Int,
        val r: IntArray,
        val g: IntArray,
        val b: IntArray,
        val lum: FloatArray,
        val strokeLum: FloatArray,
        val sat: FloatArray,
        val grad: FloatArray,
    )

    private fun downscale(argb: IntArray, srcW: Int, srcH: Int, maxSide: Int): WorkImg {
        val scale = if (max(srcW, srcH) > maxSide) maxSide.toFloat() / max(srcW, srcH) else 1f
        val w = (srcW * scale).roundToInt().coerceAtLeast(32)
        val h = (srcH * scale).roundToInt().coerceAtLeast(32)
        val n = w * h
        val r = IntArray(n)
        val g = IntArray(n)
        val b = IntArray(n)
        val lum = FloatArray(n)
        val strokeLum = FloatArray(n)
        val sat = FloatArray(n)

        // Keep center-sampled `lum` clean for white-paper/gutter/text thickness checks,
        // and block-min `strokeLum` so 1-2px dashed scissor lines never vanish on high-res pages.
        for (y in 0 until h) {
            val sy0 = (y * srcH) / h
            val sy1 = (((y + 1) * srcH) / h).coerceAtLeast(sy0 + 1).coerceAtMost(srcH)
            val cy = ((y + 0.5f) * srcH / h).toInt().coerceIn(0, srcH - 1)
            val dstRow = y * w
            for (x in 0 until w) {
                val sx0 = (x * srcW) / w
                val sx1 = (((x + 1) * srcW) / w).coerceAtLeast(sx0 + 1).coerceAtMost(srcW)
                val cx = ((x + 0.5f) * srcW / w).toInt().coerceIn(0, srcW - 1)
                val c = argb[cy * srcW + cx]
                val rv = (c shr 16) and 0xFF
                val gv = (c shr 8) and 0xFF
                val bv = c and 0xFF
                val i = dstRow + x
                r[i] = rv
                g[i] = gv
                b[i] = bv
                val centerLum = 0.299f * rv + 0.587f * gv + 0.114f * bv
                lum[i] = centerLum
                var minLum = centerLum
                val stepY = max(1, (sy1 - sy0) / 3)
                val stepX = max(1, (sx1 - sx0) / 3)
                var yy = sy0
                while (yy < sy1) {
                    var xx = sx0
                    val rowOff = yy * srcW
                    while (xx < sx1) {
                        val p = argb[rowOff + xx]
                        val pl = 0.299f * ((p shr 16) and 0xFF) + 0.587f * ((p shr 8) and 0xFF) + 0.114f * (p and 0xFF)
                        if (pl < minLum) minLum = pl
                        xx += stepX
                    }
                    yy += stepY
                }
                strokeLum[i] = minLum
                val mx = max(rv, max(gv, bv))
                val mn = min(rv, min(gv, bv))
                sat[i] = if (mx == 0) 0f else (mx - mn).toFloat() / mx.toFloat()
            }
        }

        // Sobel gradient magnitude on clean luminance
        val grad = FloatArray(n)
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val i = row + x
                val gx = -lum[i - w - 1] + lum[i - w + 1] -
                    2f * lum[i - 1] + 2f * lum[i + 1] -
                    lum[i + w - 1] + lum[i + w + 1]
                val gy = -lum[i - w - 1] - 2f * lum[i - w] - lum[i - w + 1] +
                    lum[i + w - 1] + 2f * lum[i + w] + lum[i + w + 1]
                grad[i] = min(255f, hypot(gx, gy) * 0.25f)
            }
        }
        return WorkImg(w, h, r, g, b, lum, strokeLum, sat, grad)
    }

    // ──────────────────────────────────────────────────────────────────────────
    // 1. e-Aadhaar sheet detector (full A4 letter OR cropped bottom half)
    // ──────────────────────────────────────────────────────────────────────────

    private fun detectAadhaarSheet(img: WorkImg): IdDetectResult? {
        val w = img.w
        val h = img.h

        // Must be predominantly white paper
        var whiteCount = 0
        val total = w * h
        for (i in 0 until total) {
            if (img.lum[i] >= 225f && img.sat[i] <= 0.15f) whiteCount++
        }
        val whiteFrac = whiteCount.toFloat() / total
        if (whiteFrac < 0.50f) return null

        // Find strong vertical center fold / dashed cut line in x in [0.42..0.58]
        val vxStart = (w * 0.42f).toInt()
        val vxEnd = (w * 0.58f).toInt()
        val ySampleStart = (h * 0.08f).toInt()
        val ySampleEnd = (h * 0.96f).toInt()
        val sampleRows = (ySampleEnd - ySampleStart).coerceAtLeast(1)

        var bestVx = -1
        var bestVScore = 0f
        var bestVDarkFrac = 0f

        for (x in vxStart..vxEnd) {
            var darkOnLine = 0
            var gutterWhite = 0
            for (y in ySampleStart until ySampleEnd) {
                val row = y * w
                // Check narrow 3px strip around x using strokeLum so thin dashed lines never drop
                var minL = img.strokeLum[row + x]
                if (x > 0) minL = min(minL, img.strokeLum[row + x - 1])
                if (x + 1 < w) minL = min(minL, img.strokeLum[row + x + 1])
                if (minL < 185f) darkOnLine++

                val lx = (x - 6).coerceAtLeast(0)
                val rx = (x + 6).coerceAtMost(w - 1)
                val lw = img.lum[row + lx] >= 220f && img.sat[row + lx] < 0.15f
                val rw = img.lum[row + rx] >= 220f && img.sat[row + rx] < 0.15f
                if (lw && rw) gutterWhite++
            }
            val darkFrac = darkOnLine.toFloat() / sampleRows
            val gutterFrac = gutterWhite.toFloat() / sampleRows
            // Solid line gives darkFrac ~0.75-0.95; dashed cut line gives ~0.28-0.65.
            val score = darkFrac.coerceAtMost(0.95f) * (0.4f + 0.6f * gutterFrac)
            if (darkFrac >= 0.25f && gutterFrac >= 0.55f && score > bestVScore) {
                bestVScore = score
                bestVx = x
                bestVDarkFrac = darkFrac
            }
        }
        if (bestVx < 0) return null

        // Determine outer vertical boundaries (left & right frame edges) within lower half
        val yLowStart = (h * 0.40f).toInt()
        val yLowEnd = (h * 0.99f).toInt()
        val xLeftBorder = findOuterVerticalLine(img, 0, (w * 0.16f).toInt(), yLowStart, yLowEnd, fromLeft = true) ?: 0
        val xRightBorder = findOuterVerticalLine(img, (w * 0.84f).toInt(), w - 1, yLowStart, yLowEnd, fromLeft = false) ?: (w - 1)

        val spanW = xRightBorder - xLeftBorder
        if (spanW < w * 0.68f) return null

        // Refine center split if it's a double vertical line (like full e-Aadhaar letter)
        val vLeftGap = findInnerGutterEdge(img, bestVx, -1, yLowStart, yLowEnd)
        val vRightGap = findInnerGutterEdge(img, bestVx, +1, yLowStart, yLowEnd)

        // Find bottom border line of the letter box (scanning from bottom upward).
        // Ignore thin white page margins below the letter box (common in Image 1).
        val yBottomBorder = findBottomLetterEdge(img, xLeftBorder, xRightBorder, bestVx)
        val yBot = yBottomBorder ?: findLowestContentRow(img, xLeftBorder, xRightBorder)
        if (yBot < h * 0.55f) return null

        // Estimate card height from half-width using CR80 ratio (with tolerance for Aadhaar footer strip)
        val halfW = (vLeftGap - xLeftBorder).toFloat()
        if (halfW < w * 0.28f) return null

        val expectedCardH = halfW / CR80_RATIO
        // Horizontal scissor/cut line should sit in a plausible band above yBot
        val cutMinY = max((h * 0.35f).toInt(), (yBot - expectedCardH * 1.48f).toInt())
        val cutMaxY = min(yBot - (expectedCardH * 0.62f).toInt(), (h * 0.86f).toInt())
        if (cutMaxY <= cutMinY + 6) return null

        val cutLineY = findHorizontalCutLine(img, xLeftBorder, vLeftGap, vRightGap, xRightBorder, cutMinY, cutMaxY)
            ?: return null

        val frontW = (vLeftGap - xLeftBorder).toFloat()
        val backW = (xRightBorder - vRightGap).toFloat()
        val cardH = (yBot - cutLineY).toFloat()
        if (cardH < h * 0.14f) return null

        val frontRatio = frontW / cardH
        val backRatio = backW / cardH
        if (frontRatio !in 1.15f..2.05f || backRatio !in 1.15f..2.05f) return null

        // Verify both Front and Back regions actually contain card ink (photo/QR/text)
        val frontInk = inkDensity(img, xLeftBorder + 4, cutLineY + 4, vLeftGap - 4, yBot - 4)
        val backInk = inkDensity(img, vRightGap + 4, cutLineY + 4, xRightBorder - 4, yBot - 4)
        if (frontInk < 0.03f || backInk < 0.03f) return null

        // Slight inward padding on center fold / scissor line so dashed marks aren't heavy
        val fx0 = xLeftBorder.toFloat() / w
        val fx1 = vLeftGap.toFloat() / w
        val bx0 = vRightGap.toFloat() / w
        val bx1 = xRightBorder.toFloat() / w
        val cy0 = cutLineY.toFloat() / h
        val cy1 = yBot.toFloat() / h

        val ratioScore = 1f - min(1f, (abs(frontRatio - CR80_RATIO) + abs(backRatio - CR80_RATIO)) * 0.5f)
        val conf = (0.48f + 0.25f * min(1f, bestVDarkFrac / 0.5f) + 0.27f * ratioScore).coerceIn(0f, 0.98f)

        return IdDetectResult(
            kind = IdDetectKind.AADHAAR_SHEET,
            primaryQuad = rectQuad(fx0, cy0, fx1, cy1),
            secondaryQuad = rectQuad(bx0, cy0, bx1, cy1),
            confidence = conf,
            reason = "e-Aadhaar front & back detected",
        )
    }

    private fun findOuterVerticalLine(
        img: WorkImg,
        xStart: Int,
        xEnd: Int,
        yStart: Int,
        yEnd: Int,
        fromLeft: Boolean,
    ): Int? {
        val w = img.w
        val rows = (yEnd - yStart).coerceAtLeast(1)
        val range = if (fromLeft) xStart..xEnd else xEnd downTo xStart
        var bestX = -1
        var bestFrac = 0f
        for (x in range) {
            var dark = 0
            for (y in yStart until yEnd) {
                if (img.lum[y * w + x] < 190f) dark++
            }
            val frac = dark.toFloat() / rows
            if (frac >= 0.48f) {
                // Take the outermost solid/dashed frame edge
                if (frac > bestFrac || (fromLeft && x < bestX + 3) || (!fromLeft && x > bestX - 3)) {
                    bestFrac = frac
                    bestX = x
                    if (frac >= 0.65f) return x
                }
            }
        }
        return if (bestX >= 0) bestX else null
    }

    private fun findInnerGutterEdge(img: WorkImg, centerX: Int, dir: Int, yStart: Int, yEnd: Int): Int {
        val w = img.w
        val rows = (yEnd - yStart).coerceAtLeast(1)
        var lastDark = centerX
        for (step in 0..8) {
            val x = centerX + step * dir
            if (x <= 0 || x >= w - 1) break
            var dark = 0
            for (y in yStart until yEnd) {
                if (img.lum[y * w + x] < 185f) dark++
            }
            val frac = dark.toFloat() / rows
            if (frac >= 0.20f) {
                lastDark = x
            } else if (step > 0) {
                break
            }
        }
        return lastDark
    }

    private fun findBottomLetterEdge(img: WorkImg, xL: Int, xR: Int, centerX: Int): Int? {
        val w = img.w
        val h = img.h
        val leftSpan = (centerX - xL - 8).coerceAtLeast(10)
        val rightSpan = (xR - centerX - 8).coerceAtLeast(10)
        for (y in (h - 2) downTo (h * 0.55f).toInt()) {
            var ld = 0
            var rd = 0
            var satSum = 0f
            val row = y * w
            for (x in (xL + 4) until (centerX - 4)) {
                if (img.lum[row + x] < 195f) ld++
                satSum += img.sat[row + x]
            }
            for (x in (centerX + 4) until (xR - 4)) {
                if (img.lum[row + x] < 195f) rd++
                satSum += img.sat[row + x]
            }
            val lFrac = ld.toFloat() / leftSpan
            val rFrac = rd.toFloat() / rightSpan
            val meanSat = satSum / (leftSpan + rightSpan)
            if (lFrac >= 0.65f && rFrac >= 0.65f && meanSat < 0.14f) {
                return y
            }
        }
        return null
    }

    private fun findLowestContentRow(img: WorkImg, xL: Int, xR: Int): Int {
        val w = img.w
        val h = img.h
        for (y in (h - 1) downTo (h * 0.50f).toInt()) {
            val row = y * w
            var dark = 0
            for (x in xL..xR) {
                if (img.lum[row + x] < 200f) dark++
            }
            if (dark > (xR - xL) * 0.08f) return y
        }
        return h - 1
    }

    private fun findHorizontalCutLine(
        img: WorkImg,
        xL: Int,
        vL: Int,
        vR: Int,
        xR: Int,
        yMin: Int,
        yMax: Int,
    ): Int? {
        val w = img.w
        val h = img.h
        val leftW = (vL - xL - 12).coerceAtLeast(10)
        val rightW = (xR - vR - 12).coerceAtLeast(10)

        data class CutCand(val y: Int, val score: Float, val transitions: Int, val uniform: Boolean, val aWhite: Float, val bWhite: Float)
        val cands = ArrayList<CutCand>()

        fun chunkCoverage(xStart: Int, xEnd: Int, y: Int): Float {
            var d = 0
            var total = 0
            for (x in xStart until xEnd) {
                total++
                var minL = img.strokeLum[y * w + x]
                if (y > 0) minL = min(minL, img.strokeLum[(y - 1) * w + x])
                if (y + 1 < h) minL = min(minL, img.strokeLum[(y + 1) * w + x])
                if (minL < 195f) d++
            }
            return if (total == 0) 0f else d.toFloat() / total
        }

        for (y in yMin..yMax) {
            var lDark = 0
            var rDark = 0
            var lLowSat = 0
            var rLowSat = 0
            var aboveWhite = 0
            var belowWhite = 0
            var aboveCnt = 0
            var belowCnt = 0
            var transitions = 0
            var prevDark = false

            val ya = (y - 3).coerceAtLeast(0)
            val yb = (y + 3).coerceAtMost(h - 1)

            for (x in (xL + 6) until (vL - 6)) {
                var minL = img.strokeLum[y * w + x]
                var s = img.sat[y * w + x]
                if (y > 0) {
                    val u = img.strokeLum[(y - 1) * w + x]
                    if (u < minL) { minL = u; s = img.sat[(y - 1) * w + x] }
                }
                if (y + 1 < h) {
                    val d = img.strokeLum[(y + 1) * w + x]
                    if (d < minL) { minL = d; s = img.sat[(y + 1) * w + x] }
                }
                val isDark = minL < 195f
                if (x > xL + 6 && isDark != prevDark) transitions++
                prevDark = isDark
                if (isDark) {
                    lDark++
                    if (s < 0.22f) lLowSat++
                }
                if (img.lum[ya * w + x] >= 220f) aboveWhite++
                if (img.lum[yb * w + x] >= 220f) belowWhite++
                aboveCnt++
                belowCnt++
            }
            prevDark = false
            for (x in (vR + 6) until (xR - 6)) {
                var minL = img.strokeLum[y * w + x]
                var s = img.sat[y * w + x]
                if (y > 0) {
                    val u = img.strokeLum[(y - 1) * w + x]
                    if (u < minL) { minL = u; s = img.sat[(y - 1) * w + x] }
                }
                if (y + 1 < h) {
                    val d = img.strokeLum[(y + 1) * w + x]
                    if (d < minL) { minL = d; s = img.sat[(y + 1) * w + x] }
                }
                val isDark = minL < 195f
                if (x > vR + 6 && isDark != prevDark) transitions++
                prevDark = isDark
                if (isDark) {
                    rDark++
                    if (s < 0.22f) rLowSat++
                }
                if (img.lum[ya * w + x] >= 220f) aboveWhite++
                if (img.lum[yb * w + x] >= 220f) belowWhite++
                aboveCnt++
                belowCnt++
            }

            val lFrac = lDark.toFloat() / leftW
            val rFrac = rDark.toFloat() / rightW
            val lowSatFrac = (lLowSat + rLowSat).toFloat() / (lDark + rDark).coerceAtLeast(1)
            val aWhite = aboveWhite.toFloat() / aboveCnt.coerceAtLeast(1)
            val bWhite = belowWhite.toFloat() / belowCnt.coerceAtLeast(1)

            // Real e-Aadhaar scissor line spans all 6 horizontal thirds (left 3 + right 3), unlike centered text!
            val lSpan = (vL - 6) - (xL + 6)
            val rSpan = (xR - 6) - (vR + 6)
            val lChunksOk = lSpan > 18 && (0 until 3).all {
                chunkCoverage(xL + 6 + lSpan * it / 3, xL + 6 + lSpan * (it + 1) / 3, y) >= 0.14f
            }
            val rChunksOk = rSpan > 18 && (0 until 3).all {
                chunkCoverage(vR + 6 + rSpan * it / 3, vR + 6 + rSpan * (it + 1) / 3, y) >= 0.14f
            }
            val uniform = lChunksOk && rChunksOk

            if (lFrac >= 0.20f && rFrac >= 0.20f && lowSatFrac >= 0.62f && aWhite >= 0.62f && bWhite >= 0.55f) {
                val balance = 1f - abs(lFrac - rFrac)
                val dashBonus = if (uniform) min(1f, transitions / 18f) * 0.55f else 0f
                val uniformBonus = if (uniform) 0.45f else 0f
                val score = (lFrac + rFrac) * 0.35f + aWhite * 0.22f + bWhite * 0.18f + balance * 0.20f + lowSatFrac * 0.15f + dashBonus + uniformBonus
                cands += CutCand(y, score, transitions, uniform, aWhite, bWhite)
            }
        }
        if (cands.isEmpty()) return null
        val picked = (cands.filter { it.uniform }.maxByOrNull { it.score } ?: cands.maxBy { it.score }).y

        // On low-res compressed e-Aadhaar images, the dashed scissor line just above the Ashoka emblem
        // can be faint grey (~lum 200-225), causing `picked` to land on the card's colored header rule.
        // If the card ratio looks too short/wide (> 1.68), look slightly upward for a faint full-width rule.
        val cardW = (vL - xL).toFloat()
        val yBotEst = findBottomLetterEdge(img, xL, xR, (vL + vR) / 2) ?: (h - 1)
        val curRatio = cardW / max(1f, (yBotEst - picked).toFloat())
        if (curRatio > 1.68f) {
            val targetTop = (yBotEst - cardW / 1.48f).toInt().coerceAtLeast(yMin)
            val searchStart = (picked - max(5, (h * 0.015f).toInt())).coerceAtLeast(targetTop)
            val searchEnd = targetTop
            var bestFaintY = -1
            var bestFaintScore = 0f
            for (y in searchStart downTo searchEnd) {
                var hits = 0
                var total = 0
                var whiteAbove = 0
                var lowSat = 0
                val ya = (y - 3).coerceAtLeast(0)
                for (x in (xL + 8) until (xR - 8)) {
                    if (x in (vL - 4)..(vR + 4)) continue
                    total++
                    var minL = img.strokeLum[y * w + x]
                    if (y > 0) minL = min(minL, img.strokeLum[(y - 1) * w + x])
                    if (minL < 228f) {
                        hits++
                        if (img.sat[y * w + x] < 0.22f) lowSat++
                    }
                    if (img.lum[ya * w + x] >= 225f) whiteAbove++
                }
                if (total > 0) {
                    val frac = hits.toFloat() / total
                    val wAbove = whiteAbove.toFloat() / total
                    val lsFrac = lowSat.toFloat() / hits.coerceAtLeast(1)
                    if (frac in 0.16f..0.75f && wAbove >= 0.80f && lsFrac >= 0.65f) {
                        val s = wAbove * 0.5f + frac * 0.5f
                        if (s > bestFaintScore) {
                            bestFaintScore = s
                            bestFaintY = y
                        }
                    }
                }
            }
            if (bestFaintY >= 0) return bestFaintY
        }
        return picked
    }

    private fun inkDensity(img: WorkImg, x0: Int, y0: Int, x1: Int, y1: Int): Float {
        val sx0 = x0.coerceIn(0, img.w - 1)
        val sx1 = x1.coerceIn(sx0 + 1, img.w)
        val sy0 = y0.coerceIn(0, img.h - 1)
        val sy1 = y1.coerceIn(sy0 + 1, img.h)
        var dark = 0
        var total = 0
        for (y in sy0 until sy1) {
            val row = y * img.w
            for (x in sx0 until sx1) {
                total++
                if (img.lum[row + x] < 210f || img.sat[row + x] > 0.20f) dark++
            }
        }
        return if (total == 0) 0f else dark.toFloat() / total
    }

    // ──────────────────────────────────────────────────────────────────────────
    // 2. Single card on contrasting background (flat OR perspective-tilted)
    // ──────────────────────────────────────────────────────────────────────────

    private fun detectContrastQuad(img: WorkImg): IdDetectResult? {
        val w = img.w
        val h = img.h

        // Sample outer 3% border pixels to estimate background color & spread
        val borderR = ArrayList<Int>()
        val borderG = ArrayList<Int>()
        val borderB = ArrayList<Int>()
        val padX = max(2, (w * 0.03f).toInt())
        val padY = max(2, (h * 0.03f).toInt())
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                if (x < padX || x >= w - padX || y < padY || y >= h - padY) {
                    if ((x + y) % 2 == 0) {
                        borderR += img.r[row + x]
                        borderG += img.g[row + x]
                        borderB += img.b[row + x]
                    }
                }
            }
        }
        if (borderR.isEmpty()) return null
        val medR = median(borderR)
        val medG = median(borderG)
        val medB = median(borderB)
        val medLum = 0.299f * medR + 0.587f * medG + 0.114f * medB

        val dists = ArrayList<Float>(borderR.size)
        for (i in borderR.indices) {
            dists += colorDist(borderR[i], borderG[i], borderB[i], medR, medG, medB)
        }
        dists.sort()
        val p75 = dists[(dists.size * 0.75f).toInt().coerceAtMost(dists.lastIndex)]
        // Reject chaotic textured borders (still allow moderate wood grain / soft vignette)
        if (p75 > 95f) return null

        val tolSeed = (p75 * 2.4f + 22f).coerceIn(24f, 88f)
        val n = w * h
        val isBg = BooleanArray(n)

        // Flood-fill connected outer background from all 4 image edges.
        // Because we flood-fill from outside, white interiors inside the card stay FG!
        val queue = IntArray(n)
        var qHead = 0
        var qTail = 0

        fun tryPush(idx: Int) {
            if (!isBg[idx]) {
                val d = colorDist(img.r[idx], img.g[idx], img.b[idx], medR, medG, medB)
                val lumDiff = abs(img.lum[idx] - medLum)
                val edgeStrong = img.grad[idx] > 28f
                if (d <= tolSeed && !(edgeStrong && lumDiff > 16f)) {
                    isBg[idx] = true
                    queue[qTail++] = idx
                }
            }
        }

        for (x in 0 until w) {
            tryPush(x)
            tryPush((h - 1) * w + x)
        }
        for (y in 0 until h) {
            tryPush(y * w)
            tryPush(y * w + (w - 1))
        }

        while (qHead < qTail) {
            val cur = queue[qHead++]
            val cx = cur % w
            val cy = cur / w
            val cr = img.r[cur]
            val cg = img.g[cur]
            val cb = img.b[cur]

            if (cx > 0) {
                val ni = cur - 1
                if (!isBg[ni] && canSpreadBg(img, ni, cr, cg, cb, medR, medG, medB, tolSeed)) {
                    isBg[ni] = true; queue[qTail++] = ni
                }
            }
            if (cx + 1 < w) {
                val ni = cur + 1
                if (!isBg[ni] && canSpreadBg(img, ni, cr, cg, cb, medR, medG, medB, tolSeed)) {
                    isBg[ni] = true; queue[qTail++] = ni
                }
            }
            if (cy > 0) {
                val ni = cur - w
                if (!isBg[ni] && canSpreadBg(img, ni, cr, cg, cb, medR, medG, medB, tolSeed)) {
                    isBg[ni] = true; queue[qTail++] = ni
                }
            }
            if (cy + 1 < h) {
                val ni = cur + w
                if (!isBg[ni] && canSpreadBg(img, ni, cr, cg, cb, medR, medG, medB, tolSeed)) {
                    isBg[ni] = true; queue[qTail++] = ni
                }
            }
        }

        // Find largest foreground connected component
        val visited = BooleanArray(n)
        val compQ = IntArray(n)
        var bestArea = 0
        var bestPixels: IntArray? = null

        for (start in 0 until n) {
            if (isBg[start] || visited[start]) continue
            var ch = 0
            var ct = 0
            visited[start] = true
            compQ[ct++] = start
            while (ch < ct) {
                val u = compQ[ch++]
                val ux = u % w
                val uy = u / w
                if (ux > 0 && !isBg[u - 1] && !visited[u - 1]) { visited[u - 1] = true; compQ[ct++] = u - 1 }
                if (ux + 1 < w && !isBg[u + 1] && !visited[u + 1]) { visited[u + 1] = true; compQ[ct++] = u + 1 }
                if (uy > 0 && !isBg[u - w] && !visited[u - w]) { visited[u - w] = true; compQ[ct++] = u - w }
                if (uy + 1 < h && !isBg[u + w] && !visited[u + w]) { visited[u + w] = true; compQ[ct++] = u + w }
            }
            if (ct > bestArea) {
                bestArea = ct
                bestPixels = compQ.copyOf(ct)
            }
        }

        val areaFrac = bestArea.toFloat() / n
        if (bestPixels == null || areaFrac < 0.08f) return null
        if (areaFrac > 0.94f) {
            return IdDetectResult(IdDetectKind.SINGLE_CARD, NormalizedQuad.FULL, null, 0.72f, "Already framed")
        }

        // Collect boundary points of largest FG component
        val boundary = ArrayList<Pt>(bestArea / 8 + 16)
        val inBest = BooleanArray(n)
        for (idx in bestPixels) inBest[idx] = true
        for (idx in bestPixels) {
            val x = idx % w
            val y = idx / w
            val onEdge = x == 0 || y == 0 || x == w - 1 || y == h - 1 ||
                !inBest[idx - 1] || !inBest[idx + 1] || !inBest[idx - w] || !inBest[idx + w]
            if (onEdge) boundary += Pt(x.toFloat(), y.toFloat())
        }
        if (boundary.size < 16) return null

        val hull = convexHull(boundary)
        if (hull.size < 4) return null

        val quadPts = fitQuadToHull(hull, w.toFloat(), h.toFloat()) ?: return null
        val ordered = orderQuadClockwise(quadPts)
        val quadArea = polygonArea(ordered)
        if (quadArea <= 1f) return null

        // Verify card geometry: convexity, reasonable corner angles, CR80-like aspect ratio, solidity
        val solidity = bestArea.toFloat() / quadArea
        if (solidity < 0.72f || solidity > 1.08f) return null

        val topLen = dist(ordered[0], ordered[1])
        val rightLen = dist(ordered[1], ordered[2])
        val botLen = dist(ordered[2], ordered[3])
        val leftLen = dist(ordered[3], ordered[0])
        val avgW = (topLen + botLen) * 0.5f
        val avgH = (leftLen + rightLen) * 0.5f
        val aspect = max(avgW, avgH) / max(1f, min(avgW, avgH))
        if (aspect !in 1.22f..1.98f) return null

        for (i in 0 until 4) {
            val prev = ordered[(i + 3) % 4]
            val cur = ordered[i]
            val next = ordered[(i + 1) % 4]
            val deg = angleDeg(prev, cur, next)
            if (deg !in 52f..128f) return null
        }

        // Check normalized quad isn't mostly touching image border (i.e. white-card-on-white leak!)
        var bgFraction = 0
        for (i in 0 until n) if (isBg[i]) bgFraction++
        if (bgFraction < n * 0.04f) return null

        val normQuad = NormalizedQuad(
            tl = NormPoint((ordered[0].x / w).coerceIn(0f, 1f), (ordered[0].y / h).coerceIn(0f, 1f)),
            tr = NormPoint((ordered[1].x / w).coerceIn(0f, 1f), (ordered[1].y / h).coerceIn(0f, 1f)),
            br = NormPoint((ordered[2].x / w).coerceIn(0f, 1f), (ordered[2].y / h).coerceIn(0f, 1f)),
            bl = NormPoint((ordered[3].x / w).coerceIn(0f, 1f), (ordered[3].y / h).coerceIn(0f, 1f)),
        )

        val aspectScore = 1f - min(1f, abs(aspect - CR80_RATIO) / 0.55f)
        val solidityScore = min(1f, solidity / 0.94f)
        val conf = (0.45f + 0.30f * solidityScore + 0.25f * aspectScore).coerceIn(0f, 0.97f)
        return IdDetectResult(
            kind = IdDetectKind.SINGLE_CARD,
            primaryQuad = normQuad,
            secondaryQuad = null,
            confidence = conf,
            reason = "Card edges detected",
        )
    }

    private fun canSpreadBg(
        img: WorkImg,
        ni: Int,
        cr: Int,
        cg: Int,
        cb: Int,
        medR: Int,
        medG: Int,
        medB: Int,
        tolSeed: Float,
    ): Boolean {
        val dGlobal = colorDist(img.r[ni], img.g[ni], img.b[ni], medR, medG, medB)
        if (dGlobal > tolSeed * 1.35f) return false
        val dLocal = colorDist(img.r[ni], img.g[ni], img.b[ni], cr, cg, cb)
        // Stop flood fill across sharp card boundaries even under soft desk illumination gradients
        return (dGlobal <= tolSeed && !(img.grad[ni] > 28f && dLocal > 14f)) ||
            (dLocal <= 10f && img.grad[ni] < 16f && dGlobal <= tolSeed * 1.25f)
    }

    // ──────────────────────────────────────────────────────────────────────────
    // 3. Single card on white canvas (with border/shadow or caption text below)
    // ──────────────────────────────────────────────────────────────────────────

    private fun detectWhiteBgCard(img: WorkImg): IdDetectResult? {
        val w = img.w
        val h = img.h

        // Check outer border is bright/white
        var whiteEdge = 0
        var edgeCnt = 0
        for (x in 0 until w) {
            edgeCnt += 2
            if (img.lum[x] >= 225f && img.sat[x] < 0.14f) whiteEdge++
            val bi = (h - 1) * w + x
            if (img.lum[bi] >= 225f && img.sat[bi] < 0.14f) whiteEdge++
        }
        for (y in 0 until h) {
            edgeCnt += 2
            if (img.lum[y * w] >= 225f && img.sat[y * w] < 0.14f) whiteEdge++
            val ri = y * w + (w - 1)
            if (img.lum[ri] >= 225f && img.sat[ri] < 0.14f) whiteEdge++
        }
        if (whiteEdge.toFloat() / edgeCnt < 0.65f) return null

        // Build row activity profile (non-white pixel count or gradient)
        val rowActive = IntArray(h)
        for (y in 0 until h) {
            val row = y * w
            var cnt = 0
            for (x in 0 until w) {
                if (img.lum[row + x] < 238f || img.sat[row + x] > 0.10f || img.grad[row + x] > 18f) cnt++
            }
            rowActive[y] = cnt
        }

        // Split vertically into content bands separated by near-blank white gaps >= 2.2% height
        val minGap = max(4, (h * 0.022f).toInt())
        val minRowActive = max(4, (w * 0.015f).toInt())

        data class Band(val y0: Int, val y1: Int)
        val bands = ArrayList<Band>()
        var y = 0
        while (y < h) {
            while (y < h && rowActive[y] < minRowActive) y++
            if (y >= h) break
            val start = y
            var blankRun = 0
            while (y < h) {
                if (rowActive[y] < minRowActive) {
                    blankRun++
                    if (blankRun >= minGap) {
                        val end = (y - blankRun).coerceAtLeast(start)
                        bands += Band(start, end)
                        break
                    }
                } else {
                    blankRun = 0
                }
                y++
            }
            if (y >= h && blankRun < minGap) {
                bands += Band(start, h - 1)
            }
        }
        if (bands.isEmpty()) return null

        // Evaluate the tallest/densest band (and also merge adjacent bands if they form a CR80 card!)
        var bestQuad: NormalizedQuad? = null
        var bestScore = 0f

        for (i in bands.indices) {
            val b0 = bands[i]
            val spanLimit = min(bands.lastIndex, i + 2)
            for (j in i..spanLimit) {
                val y0 = b0.y0
                val y1 = bands[j].y1
                val bh = (y1 - y0 + 1).toFloat()
                if (bh < h * 0.25f) continue

                // Horizontal extent of non-white pixels within [y0..y1]
                var minX = w
                var maxX = -1
                var activePixels = 0
                var satPixels = 0
                for (yy in y0..y1) {
                    val row = yy * w
                    for (xx in 0 until w) {
                        val isContent = img.lum[row + xx] < 238f || img.sat[row + xx] > 0.10f || img.grad[row + xx] > 18f
                        if (isContent) {
                            activePixels++
                            if (xx < minX) minX = xx
                            if (xx > maxX) maxX = xx
                            if (img.sat[row + xx] > 0.18f) satPixels++
                        }
                    }
                }
                if (maxX <= minX + 20) continue
                val bw = (maxX - minX + 1).toFloat()
                if (bw < w * 0.35f) continue

                val aspect = max(bw, bh) / max(1f, min(bw, bh))
                if (aspect !in 1.25f..1.98f) continue

                val fill = activePixels.toFloat() / (bw * bh)
                val satFrac = satPixels.toFloat() / (bw * bh)
                val areaFrac = (bw * bh) / (w * h)
                val aspectScore = 1f - min(1f, abs(aspect - CR80_RATIO) / 0.50f)
                val borderBonus = straightBorderScore(img, minX, y0, maxX, y1)

                // Penalize including extra sparse caption text lines (j > i when adding thin band lowers fill)
                val singleBandBonus = if (i == j) 0.12f else 0f
                val score = aspectScore * 0.36f +
                    min(1f, areaFrac / 0.65f) * 0.24f +
                    min(1f, fill / 0.22f) * 0.16f +
                    min(1f, satFrac / 0.08f) * 0.08f +
                    borderBonus * 0.22f +
                    singleBandBonus

                if (score > bestScore) {
                    bestScore = score
                    bestQuad = rectQuad(
                        x0 = (minX.toFloat() / w).coerceIn(0f, 1f),
                        y0 = (y0.toFloat() / h).coerceIn(0f, 1f),
                        x1 = ((maxX + 1).toFloat() / w).coerceIn(0f, 1f),
                        y1 = ((y1 + 1).toFloat() / h).coerceIn(0f, 1f),
                    )
                }
            }
        }

        val quad = bestQuad ?: return null
        val conf = (bestScore * 0.85f).coerceIn(0f, 0.90f)
        return IdDetectResult(
            kind = IdDetectKind.SINGLE_CARD,
            primaryQuad = quad,
            secondaryQuad = null,
            confidence = conf,
            reason = "Card region on white background",
        )
    }

    private fun straightBorderScore(img: WorkImg, x0: Int, y0: Int, x1: Int, y1: Int): Float {
        val w = img.w
        val h = img.h
        fun hEdge(y: Int): Float {
            if (y !in 0 until h) return 0f
            var hit = 0
            val span = (x1 - x0 + 1).coerceAtLeast(1)
            for (x in x0..x1) {
                val i = y * w + x
                if (img.lum[i] < 228f || img.sat[i] > 0.12f || img.grad[i] > 12f) hit++
            }
            return hit.toFloat() / span
        }
        fun vEdge(x: Int): Float {
            if (x !in 0 until w) return 0f
            var hit = 0
            val span = (y1 - y0 + 1).coerceAtLeast(1)
            for (y in y0..y1) {
                val i = y * w + x
                if (img.lum[i] < 228f || img.sat[i] > 0.12f || img.grad[i] > 12f) hit++
            }
            return hit.toFloat() / span
        }
        val top = max(hEdge(y0), max(hEdge(y0 + 1), hEdge(y0 + 2)))
        val bot = max(hEdge(y1), max(hEdge(y1 - 1), hEdge(y1 - 2)))
        val left = max(vEdge(x0), max(vEdge(x0 + 1), vEdge(x0 + 2)))
        val right = max(vEdge(x1), max(vEdge(x1 - 1), vEdge(x1 - 2)))
        return (top + bot + left + right) * 0.25f
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Geometry helpers (convex hull + 4-side least-squares line intersection)
    // ──────────────────────────────────────────────────────────────────────────

    private data class Pt(val x: Float, val y: Float)

    private fun rectQuad(x0: Float, y0: Float, x1: Float, y1: Float) = NormalizedQuad(
        tl = NormPoint(x0, y0),
        tr = NormPoint(x1, y0),
        br = NormPoint(x1, y1),
        bl = NormPoint(x0, y1),
    )

    private fun median(list: List<Int>): Int {
        val s = list.sorted()
        return s[s.size / 2]
    }

    private fun colorDist(r1: Int, g1: Int, b1: Int, r2: Int, g2: Int, b2: Int): Float {
        val dr = (r1 - r2).toFloat()
        val dg = (g1 - g2).toFloat()
        val db = (b1 - b2).toFloat()
        return sqrt(dr * dr + dg * dg + db * db)
    }

    private fun convexHull(points: List<Pt>): List<Pt> {
        val sorted = points.sortedWith(compareBy({ it.x }, { it.y }))
        if (sorted.size <= 3) return sorted
        val lower = ArrayList<Pt>()
        for (p in sorted) {
            while (lower.size >= 2 && cross(lower[lower.size - 2], lower[lower.size - 1], p) <= 0f) {
                lower.removeAt(lower.lastIndex)
            }
            lower += p
        }
        val upper = ArrayList<Pt>()
        for (i in sorted.lastIndex downTo 0) {
            val p = sorted[i]
            while (upper.size >= 2 && cross(upper[upper.size - 2], upper[upper.size - 1], p) <= 0f) {
                upper.removeAt(upper.lastIndex)
            }
            upper += p
        }
        lower.removeAt(lower.lastIndex)
        upper.removeAt(upper.lastIndex)
        return lower + upper
    }

    private fun cross(o: Pt, a: Pt, b: Pt): Float = (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x)

    private fun fitQuadToHull(hull: List<Pt>, w: Float, h: Float): List<Pt>? {
        if (hull.size < 4) return null
        // 1. Simplify hull with adaptive Douglas-Peucker until <= 16 vertices
        val peri = perimeter(hull)
        var eps = peri * 0.008f
        var simplified = hull
        while (simplified.size > 4 && eps < peri * 0.09f) {
            simplified = simplifyClosedPolygon(hull, eps)
            if (simplified.size == 4) break
            eps *= 1.35f
        }
        if (simplified.size == 4) return simplified

        // 2. Fallback: pick the 4 vertices forming the largest-area inscribed quadrilateral
        // (O(m^2) hill-climb on hull vertices <= 40 after light simplification)
        val reduced = if (hull.size > 32) simplifyClosedPolygon(hull, peri * 0.004f) else hull
        val m = reduced.size
        if (m < 4) return null
        if (m == 4) return reduced

        // Start from extreme diagonal corners, refine each vertex to maximize quad area
        val idxs = intArrayOf(
            reduced.indices.minBy { reduced[it].x + reduced[it].y },
            reduced.indices.maxBy { reduced[it].x - reduced[it].y },
            reduced.indices.maxBy { reduced[it].x + reduced[it].y },
            reduced.indices.minBy { reduced[it].x - reduced[it].y },
        )
        repeat(4) {
            for (k in 0 until 4) {
                val others = (0 until 4).filter { it != k }.map { reduced[idxs[it]] }
                var bestI = idxs[k]
                var bestA = polygonArea(orderQuadClockwise(others + reduced[bestI]))
                for (cand in 0 until m) {
                    if (cand == idxs[0] || cand == idxs[1] || cand == idxs[2] || cand == idxs[3]) continue
                    val a = polygonArea(orderQuadClockwise(others + reduced[cand]))
                    if (a > bestA) {
                        bestA = a
                        bestI = cand
                    }
                }
                idxs[k] = bestI
            }
        }
        val pts = idxs.map { reduced[it] }
        return if (pts.distinct().size == 4) {
            pts.map { Pt(it.x.coerceIn(0f, w), it.y.coerceIn(0f, h)) }
        } else {
            null
        }
    }

    private fun perimeter(pts: List<Pt>): Float {
        var s = 0f
        for (i in pts.indices) s += dist(pts[i], pts[(i + 1) % pts.size])
        return s
    }

    private fun simplifyClosedPolygon(poly: List<Pt>, eps: Float): List<Pt> {
        if (poly.size <= 4) return poly
        // Split closed ring at farthest pair
        var iA = 0
        var iB = 0
        var bestD = -1f
        for (i in poly.indices) {
            for (j in i + 1 until poly.size) {
                val d = dist(poly[i], poly[j])
                if (d > bestD) { bestD = d; iA = i; iB = j }
            }
        }
        val ring = poly.subList(iA, poly.size) + poly.subList(0, iA)
        val split = iB - iA
        val p1 = rdp(ring.subList(0, split + 1), eps)
        val p2 = rdp(ring.subList(split, ring.size) + ring[0], eps)
        return p1.dropLast(1) + p2.dropLast(1)
    }

    private fun rdp(pts: List<Pt>, eps: Float): List<Pt> {
        if (pts.size <= 2) return pts
        val a = pts.first()
        val b = pts.last()
        var maxD = -1f
        var idx = -1
        for (i in 1 until pts.lastIndex) {
            val d = pointToLineDist(pts[i], a, b)
            if (d > maxD) { maxD = d; idx = i }
        }
        return if (maxD > eps && idx > 0) {
            val left = rdp(pts.subList(0, idx + 1), eps)
            val right = rdp(pts.subList(idx, pts.size), eps)
            left.dropLast(1) + right
        } else {
            listOf(a, b)
        }
    }

    private fun pointToLineDist(p: Pt, a: Pt, b: Pt): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len = hypot(dx, dy)
        if (len < 1e-4f) return dist(p, a)
        return abs(dy * p.x - dx * p.y + b.x * a.y - b.y * a.x) / len
    }

    private fun orderQuadClockwise(pts: List<Pt>): List<Pt> {
        val cx = pts.map { it.x }.average().toFloat()
        val cy = pts.map { it.y }.average().toFloat()
        val sorted = pts.sortedBy { kotlin.math.atan2((it.y - cy).toDouble(), (it.x - cx).toDouble()) }
        // Rotate so index 0 is top-left (min x + y)
        val tlIdx = sorted.indices.minBy { sorted[it].x + sorted[it].y }
        return List(sorted.size) { sorted[(tlIdx + it) % sorted.size] }
    }

    private fun polygonArea(pts: List<Pt>): Float {
        var sum = 0f
        for (i in pts.indices) {
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            sum += a.x * b.y - b.x * a.y
        }
        return abs(sum) * 0.5f
    }

    private fun dist(a: Pt, b: Pt): Float = hypot(a.x - b.x, a.y - b.y)

    private fun angleDeg(a: Pt, b: Pt, c: Pt): Float {
        val v1x = a.x - b.x; val v1y = a.y - b.y
        val v2x = c.x - b.x; val v2y = c.y - b.y
        val d1 = hypot(v1x, v1y); val d2 = hypot(v2x, v2y)
        if (d1 < 1e-3f || d2 < 1e-3f) return 0f
        val cos = ((v1x * v2x + v1y * v2y) / (d1 * d2)).coerceIn(-1f, 1f)
        return Math.toDegrees(acos(cos.toDouble())).toFloat()
    }
}
