package io.github.levithebutcher.printbook.backend.escpr

import io.github.levithebutcher.printbook.core.engine.BackendJob
import io.github.levithebutcher.printbook.core.engine.PrintPlanner
import io.github.levithebutcher.printbook.core.engine.RasterFaces
import io.github.levithebutcher.printbook.core.model.ColorMode
import io.github.levithebutcher.printbook.core.model.DocumentFormat
import io.github.levithebutcher.printbook.core.model.JobEvent
import io.github.levithebutcher.printbook.core.model.MediaSize
import io.github.levithebutcher.printbook.core.model.PrintSettings
import io.github.levithebutcher.printbook.core.model.Quality
import io.github.levithebutcher.printbook.core.model.RasterProfile
import io.github.levithebutcher.printbook.protocol.escpr.EscprProfile
import io.github.levithebutcher.printbook.testing.support.SolidBlockRasterizer
import io.github.levithebutcher.printbook.testing.support.SyntheticDocument
import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EscprBackendTest {
    @Test
    fun `planner picks ESCPR format and backend emits valid stream`() {
        val caps = EscprProfile.capabilities(deviceIdReportedEscpr = true).copy(
            resolutionsDpi = listOf(36),
            raster = RasterProfile(colorTypes = listOf("srgb_8"), resolutionsDpi = listOf(36), sheetBack = "normal"),
            unprintableMargins = null,
        )
        val doc = SyntheticDocument.a4Pages(2, asPdf = false)
        val plan = PrintPlanner.plan(
            doc,
            PrintSettings(paper = MediaSize.A4, color = ColorMode.COLOR, quality = Quality.NORMAL),
            caps,
        )
        assertEquals(DocumentFormat.ESCPR, plan.format)

        val out = ByteArrayOutputStream()
        val events = mutableListOf<JobEvent>()
        val faces = RasterFaces.build(plan, plan.passes.first())
        EscprBackend(bandRows = 8).write(BackendJob(plan, doc, SolidBlockRasterizer(), faces), out, events::add)

        val payload = out.toByteArray()
        assertTrue(payload.isNotEmpty())
        val text = String(payload, Charsets.ISO_8859_1)
        assertTrue(text.contains("ESCPR"))
        assertTrue(text.contains("setq"))
        assertTrue(text.contains("setj"))
        assertEquals(2, Regex("sttp").findAll(text).count())
        assertEquals(2, Regex("endp").findAll(text).count())
        assertTrue(text.contains("endj"))
        assertEquals<List<JobEvent>>(listOf(JobEvent.Preparing(1, 2), JobEvent.Preparing(2, 2)), events)
    }

    @Test
    fun `glossy high uses 360 dpi Photo RPM, exact media id, and unidirectional sweep`() {
        val caps = EscprProfile.capabilities(deviceIdReportedEscpr = true).copy(
            unprintableMargins = null,
        )
        val doc = SyntheticDocument.a4Pages(1, asPdf = false)
        val plan = PrintPlanner.plan(
            doc,
            PrintSettings(
                paper = EscprProfile.MEDIA_4X6,
                paperType = EscprProfile.MEDIA_TYPE_PHOTO_GLOSSY,
                color = ColorMode.COLOR,
                quality = Quality.HIGH,
            ),
            caps,
        )
        assertEquals(360, plan.raster?.dpi)

        val out = ByteArrayOutputStream()
        val faces = RasterFaces.build(plan, plan.passes.first())
        EscprBackend(bandRows = 64).write(BackendJob(plan, doc, SolidBlockRasterizer(), faces), out) {}

        val bytes = out.toByteArray()
        val ascii = String(bytes, Charsets.ISO_8859_1)
        val setqIdx = ascii.indexOf("setq")
        assertTrue(setqIdx > 0)
        // setq payload: mediaType, quality, colorMode, bri, con, sat, plane, palette(2)
        assertEquals(52, bytes[setqIdx + 4].toInt() and 0xFF) // LCPP Photo Paper Glossy
        assertEquals(2, bytes[setqIdx + 5].toInt() and 0xFF)  // QUALITY_HIGH (Photo RPM)
        assertEquals(0, bytes[setqIdx + 6].toInt() and 0xFF)  // COLOR

        val setjIdx = ascii.indexOf("setj")
        assertTrue(setjIdx > 0)
        // setj payload (22 bytes): paperW(4) paperH(4) top(2) left(2) areaW(4) areaH(4) resCode(1) printDir(1)
        assertEquals(0x00, bytes[setjIdx + 4 + 20].toInt() and 0xFF) // 360x360 inputResolution
        assertEquals(0x01, bytes[setjIdx + 4 + 21].toInt() and 0xFF) // Unidirectional sweep
    }
}
