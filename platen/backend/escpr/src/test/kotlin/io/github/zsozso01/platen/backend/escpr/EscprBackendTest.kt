package io.github.zsozso01.platen.backend.escpr

import io.github.zsozso01.platen.core.engine.BackendJob
import io.github.zsozso01.platen.core.engine.PrintPlanner
import io.github.zsozso01.platen.core.engine.RasterFaces
import io.github.zsozso01.platen.core.model.ColorMode
import io.github.zsozso01.platen.core.model.DocumentFormat
import io.github.zsozso01.platen.core.model.JobEvent
import io.github.zsozso01.platen.core.model.MediaSize
import io.github.zsozso01.platen.core.model.PrintSettings
import io.github.zsozso01.platen.core.model.Quality
import io.github.zsozso01.platen.core.model.RasterProfile
import io.github.zsozso01.platen.protocol.escpr.EscprProfile
import io.github.zsozso01.platen.testing.support.SolidBlockRasterizer
import io.github.zsozso01.platen.testing.support.SyntheticDocument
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
}
