package io.github.levithebutcher.printbook.idcard

import org.junit.jupiter.api.Test
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.Polygon
import java.awt.RenderingHints
import java.awt.geom.AffineTransform
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.system.measureTimeMillis
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class IdCardAutoDetectorTest {

    private val artifactDir = File(
        "C:\\Users\\Lenovo\\.gemini\\antigravity\\brain\\9c646742-24a5-462c-967c-d0f44dfd2174\\scratch",
    )

    @Test
    fun `test real uploaded user samples and save visual overlays`() {
        val uploadDir = File(
            "C:\\Users\\Lenovo\\.gemini\\antigravity\\brain\\9c646742-24a5-462c-967c-d0f44dfd2174\\.user_uploaded",
        )
        if (!uploadDir.exists()) return
        artifactDir.mkdirs()

        val samples = listOf(
            "real1_eaadhaar_full" to "media_1798562096409_0c57a1d6.jpg",
            "real2_single_white_caption" to "media_1798562096411_bb475cd7.jpg",
            "real3_eaadhaar_cropped" to "media_1798562096488_f060468c.jpg",
        )

        for ((label, filename) in samples) {
            val f = File(uploadDir, filename)
            if (!f.exists()) continue
            val img = ImageIO.read(f)
            val argb = img.getRGB(0, 0, img.width, img.height, null, 0, img.width)
            lateinit var res: IdDetectResult
            val ms = measureTimeMillis {
                res = IdCardAutoDetector.detect(argb, img.width, img.height)
            }
            println(
                "[$label ${img.width}x${img.height}] ${ms}ms -> kind=${res.kind} conf=${"%.2f".format(res.confidence)} " +
                    "reason='${res.reason}' primary=${fmt(res.primaryQuad)} secondary=${res.secondaryQuad?.let(::fmt)}",
            )
            val out = drawOverlay(img, res, label)
            ImageIO.write(out, "png", File(artifactDir, "detect_$label.png"))
        }
    }

    @Test
    fun `test diverse synthetic ID card and e-Aadhaar dataset`() {
        artifactDir.mkdirs()

        val cases = listOf(
            makeEAadhaarFullCase(),
            makeEAadhaarCroppedDashedCase(),
            makeSingleWhiteWithCaptionCase(),
            makeWhiteTopTitleAndFooterCase(),
            makeTiltedCardOnDeskCase(
                name = "tilted_dark_wood",
                bg = Color(58, 42, 31),
                cardBg = Color(248, 248, 246),
                angleDeg = 14.0,
                withWoodGrain = true,
            ),
            makeTiltedCardOnDeskCase(
                name = "tilted_light_grey",
                bg = Color(196, 200, 206),
                cardBg = Color(252, 252, 252),
                angleDeg = -9.0,
                withWoodGrain = false,
            ),
            makeTiltedCardOnDeskCase(
                name = "pan_blue_beige_desk",
                bg = Color(216, 200, 184),
                cardBg = Color(173, 219, 238),
                angleDeg = 8.0,
                withWoodGrain = false,
            ),
            makePerspectiveKeystoneCardCase(),
            makeTiltedCardOnDeskCase(
                name = "pvc_card_black_mat",
                bg = Color(22, 24, 28),
                cardBg = Color(230, 240, 252),
                angleDeg = -18.0,
                withWoodGrain = false,
            ),
            makeAlreadyCroppedCase(),
            makeBlankPaperCase(),
        )

        val cellW = 420
        val cellH = 330
        val cols = 4
        val rows = (cases.size + cols - 1) / cols
        val grid = BufferedImage(cellW * cols, cellH * rows, BufferedImage.TYPE_INT_ARGB)
        val gg = grid.createGraphics()
        gg.color = Color(20, 20, 24)
        gg.fillRect(0, 0, grid.width, grid.height)

        val failures = ArrayList<String>()
        cases.forEachIndexed { idx, tc ->
            val argb = tc.image.getRGB(0, 0, tc.image.width, tc.image.height, null, 0, tc.image.width)
            lateinit var res: IdDetectResult
            val ms = measureTimeMillis {
                res = IdCardAutoDetector.detect(argb, tc.image.width, tc.image.height)
            }
            val iou = tc.expectedPrimary?.let { approxRectIoU(it, res.primaryQuad) }
            val secIou = if (tc.expectedSecondary != null && res.secondaryQuad != null) {
                approxRectIoU(tc.expectedSecondary, res.secondaryQuad)
            } else {
                null
            }
            println(
                "[synth:${tc.name} ${tc.image.width}x${tc.image.height}] ${ms}ms -> kind=${res.kind} " +
                    "conf=${"%.2f".format(res.confidence)} iou=${iou?.let { "%.2f".format(it) } ?: "n/a"} " +
                    "secIou=${secIou?.let { "%.2f".format(it) } ?: "n/a"} primary=${fmt(res.primaryQuad)}",
            )

            val annotated = drawOverlay(tc.image, res, "${tc.name} (${res.kind.name})")
            val col = idx % cols
            val row = idx / cols
            val scale = minOf((cellW - 12).toDouble() / annotated.width, (cellH - 12).toDouble() / annotated.height)
            val dw = (annotated.width * scale).roundToInt()
            val dh = (annotated.height * scale).roundToInt()
            val dx = col * cellW + (cellW - dw) / 2
            val dy = row * cellH + (cellH - dh) / 2
            gg.drawImage(annotated, dx, dy, dw, dh, null)

            if (tc.expectedKind != res.kind) {
                failures += "${tc.name}: expected kind=${tc.expectedKind} got=${res.kind} (${res.reason})"
            } else if (tc.expectedKind == IdDetectKind.AADHAAR_SHEET) {
                if (res.secondaryQuad == null) failures += "${tc.name}: missing secondary quad"
                if ((iou ?: 0f) < 0.72f) failures += "${tc.name}: low front IoU=$iou"
                if ((secIou ?: 0f) < 0.72f) failures += "${tc.name}: low back IoU=$secIou"
            } else if (tc.expectedPrimary != null && (iou ?: 0f) < 0.70f) {
                failures += "${tc.name}: low primary IoU=$iou"
            }
        }
        gg.dispose()
        ImageIO.write(grid, "png", File(artifactDir, "detect_synth_grid.png"))
        assertTrue(failures.isEmpty(), "Failures:\n" + failures.joinToString("\n"))
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Synthetic data builders
    // ──────────────────────────────────────────────────────────────────────────

    private data class TestCase(
        val name: String,
        val image: BufferedImage,
        val expectedKind: IdDetectKind,
        val expectedPrimary: NormalizedQuad?,
        val expectedSecondary: NormalizedQuad? = null,
    )

    private fun makeEAadhaarFullCase(): TestCase {
        val w = 700
        val h = 990
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.color = Color.WHITE
        g.fillRect(0, 0, w, h)

        val xL = 36; val xR = 664; val xMid = 350
        val yTop = 32; val yCut = 594; val yBot = 792

        // Outer box + double vertical fold line
        g.color = Color(60, 60, 60)
        g.stroke = BasicStroke(2f)
        g.drawRect(xL, yTop, xR - xL, yBot - yTop)
        g.drawLine(xMid - 4, yTop, xMid - 4, yBot)
        g.drawLine(xMid + 4, yTop, xMid + 4, yBot)

        // Orange/green header banner on top-left letter body
        g.color = Color(235, 115, 45); g.fillRect(xL + 4, 120, xMid - xL - 8, 28)
        g.color = Color(34, 139, 76); g.fillRect(xL + 4, 178, xMid - xL - 8, 28)
        // Dummy body text + QR
        g.color = Color(55, 55, 55)
        for (i in 0 until 8) g.fillRect(xL + 24, 240 + i * 24, 150, 6)
        for (i in 0 until 10) g.fillRect(xMid + 26, 130 + i * 22, 230, 6)
        drawFakeQr(g, xMid - 95, 420, 72)

        // Horizontal dashed scissor line across both halves
        g.color = Color(70, 70, 70)
        g.stroke = BasicStroke(1.6f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_BEVEL, 0f, floatArrayOf(8f, 6f), 0f)
        g.drawLine(xL, yCut, xR, yCut)

        // Front card (bottom-left)
        drawFakeCardContent(g, xL + 8, yCut + 8, xMid - xL - 20, yBot - yCut - 16, back = false)
        // Back card (bottom-right)
        drawFakeCardContent(g, xMid + 12, yCut + 8, xR - xMid - 20, yBot - yCut - 16, back = true)
        g.dispose()

        return TestCase(
            name = "eaadhaar_full_a4",
            image = img,
            expectedKind = IdDetectKind.AADHAAR_SHEET,
            expectedPrimary = rect(xL, yCut, xMid - 4, yBot, w, h),
            expectedSecondary = rect(xMid + 4, yCut, xR, yBot, w, h),
        )
    }

    private fun makeEAadhaarCroppedDashedCase(): TestCase {
        val w = 960
        val h = 760
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.color = Color.WHITE
        g.fillRect(0, 0, w, h)

        val xMid = 468
        val xR = 924
        val yCut = 452
        val yBot = 746

        // Upper body content
        g.color = Color(45, 45, 45)
        for (i in 0 until 7) g.fillRect(36, 40 + i * 28, 220, 8)
        drawFakeQr(g, 260, 140, 140)
        for (i in 0 until 9) g.fillRect(xMid + 40, 40 + i * 32, 360, 8)

        // Dashed vertical & horizontal scissor lines (outer left cropped out)
        g.color = Color(50, 50, 50)
        g.stroke = BasicStroke(2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_BEVEL, 0f, floatArrayOf(10f, 8f), 0f)
        g.drawLine(xMid, 0, xMid, h)
        g.drawLine(0, yCut, xR, yCut)
        g.stroke = BasicStroke(2.2f)
        g.drawLine(xR, 0, xR, yBot)
        g.drawLine(0, yBot, xR, yBot)

        drawFakeCardContent(g, 14, yCut + 10, xMid - 28, yBot - yCut - 20, back = false)
        drawFakeCardContent(g, xMid + 14, yCut + 10, xR - xMid - 28, yBot - yCut - 20, back = true)
        g.dispose()

        return TestCase(
            name = "eaadhaar_cropped_dashed",
            image = img,
            expectedKind = IdDetectKind.AADHAAR_SHEET,
            expectedPrimary = rect(0, yCut, xMid, yBot, w, h),
            expectedSecondary = rect(xMid, yCut, xR, yBot, w, h),
        )
    }

    private fun makeSingleWhiteWithCaptionCase(): TestCase {
        val w = 640
        val h = 520
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.color = Color.WHITE
        g.fillRect(0, 0, w, h)

        val x0 = 26; val y0 = 18; val cw = 590; val ch = 372
        g.color = Color(195, 195, 200)
        g.stroke = BasicStroke(2f)
        g.drawRect(x0, y0, cw, ch)
        drawFakeCardContent(g, x0 + 6, y0 + 6, cw - 12, ch - 18, back = false)
        g.color = Color(190, 45, 45)
        g.fillRect(x0, y0 + ch - 6, cw, 6)

        // Caption text below white gap
        g.color = Color(110, 118, 128)
        g.font = Font("SansSerif", Font.PLAIN, 22)
        g.drawString("Sample masked Aadhaar image caption line", 86, 444)
        g.drawString("Extra footer note outside card boundary", 104, 480)
        g.dispose()

        return TestCase(
            name = "white_card_with_caption",
            image = img,
            expectedKind = IdDetectKind.SINGLE_CARD,
            expectedPrimary = rect(x0, y0, x0 + cw, y0 + ch, w, h),
        )
    }

    private fun makeTiltedCardOnDeskCase(
        name: String,
        bg: Color,
        cardBg: Color,
        angleDeg: Double,
        withWoodGrain: Boolean,
    ): TestCase {
        val w = 800
        val h = 600
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.color = bg
        g.fillRect(0, 0, w, h)
        if (withWoodGrain) {
            for (y in 0 until h step 14) {
                g.color = Color((bg.red + (y % 28) / 3).coerceAtMost(255), bg.green, bg.blue)
                g.fillRect(0, y, w, 6)
            }
        }

        val cw = 480
        val ch = 303
        val rad = Math.toRadians(angleDeg)
        val cx = w / 2.0
        val cy = h / 2.0

        val old = g.transform
        val tx = AffineTransform()
        tx.translate(cx, cy)
        tx.rotate(rad)
        tx.translate(-cw / 2.0, -ch / 2.0)
        g.transform = tx

        // Soft drop shadow
        g.color = Color(0, 0, 0, 60)
        g.fillRoundRect(8, 10, cw, ch, 22, 22)
        // Card body
        g.color = cardBg
        g.fillRoundRect(0, 0, cw, ch, 22, 22)
        drawFakeCardContent(g, 14, 14, cw - 28, ch - 28, back = false)
        g.transform = old
        g.dispose()

        // Ground-truth corners
        val corners = listOf(
            -cw / 2.0 to -ch / 2.0,
            cw / 2.0 to -ch / 2.0,
            cw / 2.0 to ch / 2.0,
            -cw / 2.0 to ch / 2.0,
        ).map { (px, py) ->
            val rx = px * cos(rad) - py * sin(rad) + cx
            val ry = px * sin(rad) + py * cos(rad) + cy
            NormPoint((rx / w).toFloat(), (ry / h).toFloat())
        }

        return TestCase(
            name = name,
            image = img,
            expectedKind = IdDetectKind.SINGLE_CARD,
            expectedPrimary = NormalizedQuad(corners[0], corners[1], corners[2], corners[3]),
        )
    }

    private fun makeAlreadyCroppedCase(): TestCase {
        val w = 640
        val h = 404
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.color = Color(245, 245, 247)
        g.fillRect(0, 0, w, h)
        drawFakeCardContent(g, 8, 8, w - 16, h - 16, back = false)
        g.dispose()
        return TestCase(
            name = "already_cropped_full",
            image = img,
            expectedKind = IdDetectKind.SINGLE_CARD,
            expectedPrimary = NormalizedQuad.FULL,
        )
    }

    private fun makeWhiteTopTitleAndFooterCase(): TestCase {
        val w = 720
        val h = 640
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.color = Color.WHITE
        g.fillRect(0, 0, w, h)

        g.color = Color(60, 64, 72)
        g.font = Font("SansSerif", Font.BOLD, 24)
        g.drawString("Example Voter ID / PAN Preview", 160, 56)

        val x0 = 64; val y0 = 120; val cw = 592; val ch = 374
        g.color = Color(185, 190, 200)
        g.stroke = BasicStroke(2f)
        g.drawRect(x0, y0, cw, ch)
        g.color = Color(246, 249, 252)
        g.fillRect(x0 + 1, y0 + 1, cw - 2, ch - 2)
        drawFakeCardContent(g, x0 + 8, y0 + 8, cw - 16, ch - 16, back = true)

        g.color = Color(120, 126, 134)
        g.font = Font("SansSerif", Font.PLAIN, 18)
        g.drawString("Downloaded sample screenshot - not official document", 125, 568)
        g.dispose()

        return TestCase(
            name = "white_title_and_footer",
            image = img,
            expectedKind = IdDetectKind.SINGLE_CARD,
            expectedPrimary = rect(x0, y0, x0 + cw, y0 + ch, w, h),
        )
    }

    private fun makePerspectiveKeystoneCardCase(): TestCase {
        val w = 800
        val h = 620
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.color = Color(72, 82, 96)
        g.fillRect(0, 0, w, h)

        // Trapezoid (camera angled from bottom edge — keystone perspective!)
        val tl = 175 to 125
        val tr = 635 to 140
        val br = 695 to 470
        val bl = 115 to 460
        val xs = intArrayOf(tl.first, tr.first, br.first, bl.first)
        val ys = intArrayOf(tl.second, tr.second, br.second, bl.second)

        g.color = Color(0, 0, 0, 65)
        g.fillPolygon(xs.map { it + 8 }.toIntArray(), ys.map { it + 10 }.toIntArray(), 4)
        g.color = Color(244, 248, 250)
        g.fillPolygon(xs, ys, 4)
        drawFakeCardContent(g, 185, 165, 430, 270, back = false)
        g.dispose()

        return TestCase(
            name = "voter_perspective_keystone",
            image = img,
            expectedKind = IdDetectKind.SINGLE_CARD,
            expectedPrimary = NormalizedQuad(
                NormPoint(tl.first.toFloat() / w, tl.second.toFloat() / h),
                NormPoint(tr.first.toFloat() / w, tr.second.toFloat() / h),
                NormPoint(br.first.toFloat() / w, br.second.toFloat() / h),
                NormPoint(bl.first.toFloat() / w, bl.second.toFloat() / h),
            ),
        )
    }

    private fun makeBlankPaperCase(): TestCase {
        val w = 500
        val h = 500
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.color = Color(248, 248, 248)
        g.fillRect(0, 0, w, h)
        g.dispose()
        return TestCase(
            name = "blank_paper",
            image = img,
            expectedKind = IdDetectKind.NONE,
            expectedPrimary = null,
        )
    }

    private fun drawFakeCardContent(g: Graphics2D, x: Int, y: Int, w: Int, h: Int, back: Boolean) {
        g.color = Color(240, 120, 48)
        g.fillRect(x + (w * 0.22).toInt(), y + (h * 0.06).toInt(), (w * 0.56).toInt(), (h * 0.07).toInt())
        g.color = Color(56, 152, 82)
        g.fillRect(x + (w * 0.22).toInt(), y + (h * 0.14).toInt(), (w * 0.56).toInt(), (h * 0.07).toInt())
        if (!back) {
            // Photo box
            g.color = Color(70, 75, 90)
            g.fillRect(x + (w * 0.04).toInt(), y + (h * 0.28).toInt(), (w * 0.24).toInt(), (h * 0.44).toInt())
            // Text lines
            g.color = Color(40, 40, 45)
            for (i in 0 until 4) {
                g.fillRect(x + (w * 0.34).toInt(), y + (h * (0.32 + i * 0.10)).toInt(), (w * 0.32).toInt(), 6)
            }
            // QR
            drawFakeQr(g, x + (w * 0.72).toInt(), y + (h * 0.34).toInt(), (h * 0.42).toInt())
        } else {
            g.color = Color(40, 40, 45)
            for (i in 0 until 5) {
                g.fillRect(x + (w * 0.05).toInt(), y + (h * (0.32 + i * 0.09)).toInt(), (w * 0.48).toInt(), 6)
            }
            drawFakeQr(g, x + (w * 0.62).toInt(), y + (h * 0.28).toInt(), (h * 0.52).toInt())
        }
        // Bottom Aadhaar number bar
        g.color = Color(25, 25, 30)
        g.fillRect(x + (w * 0.30).toInt(), y + (h * 0.84).toInt(), (w * 0.40).toInt(), (h * 0.07).toInt())
    }

    private fun drawFakeQr(g: Graphics2D, x: Int, y: Int, size: Int) {
        val cells = 11
        val step = (size / cells).coerceAtLeast(2)
        g.color = Color(20, 20, 25)
        for (r in 0 until cells) {
            for (c in 0 until cells) {
                if ((r * 7 + c * 13 + r * c) % 3 == 0 || (r in 0..2 && c in 0..2) || (r in 0..2 && c >= cells - 3)) {
                    g.fillRect(x + c * step, y + r * step, step, step)
                }
            }
        }
    }

    private fun drawOverlay(src: BufferedImage, res: IdDetectResult, label: String): BufferedImage {
        val copy = BufferedImage(src.width, src.height, BufferedImage.TYPE_INT_ARGB)
        val g = copy.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.drawImage(src, 0, 0, null)

        fun drawQuad(q: NormalizedQuad, color: Color, tag: String) {
            val pts = listOf(q.tl, q.tr, q.br, q.bl)
            val poly = Polygon(
                pts.map { (it.x * src.width).roundToInt() }.toIntArray(),
                pts.map { (it.y * src.height).roundToInt() }.toIntArray(),
                4,
            )
            g.color = Color(color.red, color.green, color.blue, 36)
            g.fillPolygon(poly)
            g.color = color
            g.stroke = BasicStroke(maxOf(2.5f, src.width / 220f))
            g.drawPolygon(poly)
            pts.forEach {
                val r = maxOf(5, src.width / 100)
                g.fillOval((it.x * src.width).roundToInt() - r, (it.y * src.height).roundToInt() - r, r * 2, r * 2)
            }
            val tx = (q.tl.x * src.width).roundToInt() + 8
            val ty = (q.tl.y * src.height).roundToInt() + maxOf(20, src.height / 28)
            g.color = Color(0, 0, 0, 180)
            g.fillRect(tx - 4, ty - 16, tag.length * 9 + 10, 22)
            g.color = color
            g.font = Font("SansSerif", Font.BOLD, 14)
            g.drawString(tag, tx, ty)
        }

        if (res.kind != IdDetectKind.NONE) {
            drawQuad(res.primaryQuad, Color(16, 185, 129), if (res.secondaryQuad != null) "FRONT" else "CARD")
            res.secondaryQuad?.let { drawQuad(it, Color(56, 189, 248), "BACK") }
        }
        g.color = Color(0, 0, 0, 185)
        g.fillRect(0, 0, src.width, 28)
        g.color = Color.WHITE
        g.font = Font("SansSerif", Font.BOLD, 13)
        g.drawString("$label | conf=${"%.2f".format(res.confidence)} | ${res.reason}", 8, 19)
        g.dispose()
        return copy
    }

    private fun rect(x0: Int, y0: Int, x1: Int, y1: Int, w: Int, h: Int) = NormalizedQuad(
        tl = NormPoint(x0.toFloat() / w, y0.toFloat() / h),
        tr = NormPoint(x1.toFloat() / w, y0.toFloat() / h),
        br = NormPoint(x1.toFloat() / w, y1.toFloat() / h),
        bl = NormPoint(x0.toFloat() / w, y1.toFloat() / h),
    )

    private fun approxRectIoU(a: NormalizedQuad, b: NormalizedQuad): Float {
        val ax0 = minOf(a.tl.x, a.bl.x); val ax1 = maxOf(a.tr.x, a.br.x)
        val ay0 = minOf(a.tl.y, a.tr.y); val ay1 = maxOf(a.bl.y, a.br.y)
        val bx0 = minOf(b.tl.x, b.bl.x); val bx1 = maxOf(b.tr.x, b.br.x)
        val by0 = minOf(b.tl.y, b.tr.y); val by1 = maxOf(b.bl.y, b.br.y)
        val ix = (minOf(ax1, bx1) - maxOf(ax0, bx0)).coerceAtLeast(0f)
        val iy = (minOf(ay1, by1) - maxOf(ay0, by0)).coerceAtLeast(0f)
        val inter = ix * iy
        val ua = (ax1 - ax0) * (ay1 - ay0) + (bx1 - bx0) * (by1 - by0) - inter
        return if (ua <= 0f) 0f else inter / ua
    }

    private fun fmt(q: NormalizedQuad) =
        "(${"%.2f".format(q.tl.x)},${"%.2f".format(q.tl.y)})-(${"%.2f".format(q.br.x)},${"%.2f".format(q.br.y)})"
}
