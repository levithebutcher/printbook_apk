package io.github.levithebutcher.printbook.protocol.escpr

import io.github.levithebutcher.printbook.core.model.CapabilityKey
import io.github.levithebutcher.printbook.core.model.ColorMode
import io.github.levithebutcher.printbook.core.model.DocumentFormat
import io.github.levithebutcher.printbook.core.model.Margins
import io.github.levithebutcher.printbook.core.model.MediaSize
import io.github.levithebutcher.printbook.core.model.MediaType
import io.github.levithebutcher.printbook.core.model.Orientation
import io.github.levithebutcher.printbook.core.model.PrinterCapabilities
import io.github.levithebutcher.printbook.core.model.Provenance
import io.github.levithebutcher.printbook.core.model.Quality
import io.github.levithebutcher.printbook.core.model.RasterProfile
import io.github.levithebutcher.printbook.core.model.Sides

/**
 * Static capability profile and media-type mappings for Epson EcoTank ESC/P-R printers (e.g. L3310).
 * These USB-only printers do not speak IPP, so capabilities are seeded conservatively and marked
 * with [Provenance.ASSUMED] / [Provenance.DEVICE_ID_HINT].
 */
public object EscprProfile {
    /** Seiko Epson Corp. USB Vendor ID (`0x04B8`, decimal `1208`). */
    public const val EPSON_VENDOR_ID: Int = 0x04B8

    public val MEDIA_4X6: MediaSize = MediaSize(10160, 15240, "na_index-4x6_4x6in")
    public val MEDIA_5X7: MediaSize = MediaSize(12700, 17780, "na_5x7_5x7in")
    public val MEDIA_A6: MediaSize = MediaSize(10500, 14800, "iso_a6_105x148mm")

    public val MEDIA_TYPE_PLAIN: MediaType = MediaType("stationery")
    public val MEDIA_TYPE_MATTE: MediaType = MediaType("photographic-matte")
    public val MEDIA_TYPE_GLOSSY: MediaType = MediaType("photographic-glossy")
    public val MEDIA_TYPE_PHOTO_GLOSSY: MediaType = MediaType("epson-photo-glossy")
    public val MEDIA_TYPE_SEMIGLOSS: MediaType = MediaType("epson-semigloss")
    public val MEDIA_TYPE_ULTRA_GLOSSY: MediaType = MediaType("epson-ultra-glossy")
    public val MEDIA_TYPE_PHOTO: MediaType = MediaType("photographic")

    public fun mediaTypeId(type: MediaType?): Int = when (type?.id?.lowercase()) {
        "photographic-matte", "matte" -> EscprJobHeader.MEDIA_TYPE_MATTE
        "photographic-glossy", "glossy" -> EscprJobHeader.MEDIA_TYPE_PREMIUM_GLOSSY
        "epson-photo-glossy", "lcpp" -> EscprJobHeader.MEDIA_TYPE_LCPP
        "epson-semigloss", "semigloss" -> EscprJobHeader.MEDIA_TYPE_SEMIGLOSS
        "epson-ultra-glossy", "platina" -> EscprJobHeader.MEDIA_TYPE_ULTRA_GLOSSY
        "photographic", "photo" -> EscprJobHeader.MEDIA_TYPE_GLOSSY_PHOTO
        "envelope" -> EscprJobHeader.MEDIA_TYPE_ENVELOPE
        else -> EscprJobHeader.MEDIA_TYPE_PLAIN
    }

    public fun qualityId(quality: Quality?): Int = when (quality) {
        Quality.DRAFT -> EscprJobHeader.QUALITY_DRAFT
        Quality.HIGH -> EscprJobHeader.QUALITY_HIGH
        Quality.NORMAL, null -> EscprJobHeader.QUALITY_NORMAL
    }

    public fun capabilities(deviceIdReportedEscpr: Boolean = false): PrinterCapabilities {
        val formatProv = if (deviceIdReportedEscpr) Provenance.DEVICE_ID_HINT else Provenance.ASSUMED
        return PrinterCapabilities(
            formats = listOf(DocumentFormat.ESCPR),
            sides = setOf(Sides.ONE_SIDED),
            colorModes = setOf(ColorMode.AUTO, ColorMode.COLOR, ColorMode.MONOCHROME),
            qualities = setOf(Quality.DRAFT, Quality.NORMAL, Quality.HIGH),
            // Official Epson EcoTank L3110/L3250/L3310 ESC/P-R PPDs use 360x360 input raster for ALL
            // quality tiers (including Photo RPM / High), switching screening via `setq` quality byte.
            resolutionsDpi = listOf(360),
            mediaSizes = listOf(MediaSize.A4, MediaSize.LETTER, MediaSize.LEGAL, MediaSize.A5, MEDIA_A6, MEDIA_4X6, MEDIA_5X7),
            defaultMedia = MediaSize.A4,
            mediaTypes = listOf(
                MEDIA_TYPE_PLAIN,
                MEDIA_TYPE_MATTE,
                MEDIA_TYPE_GLOSSY,
                MEDIA_TYPE_PHOTO_GLOSSY,
                MEDIA_TYPE_SEMIGLOSS,
                MEDIA_TYPE_ULTRA_GLOSSY,
            ),
            maxCopies = 99,
            supportsPageRanges = false,
            numberUp = setOf(1),
            orientations = setOf(Orientation.PORTRAIT, Orientation.LANDSCAPE),
            // 3 mm standard Epson border margin (EPS_BORDERS_MARGIN_360 = 42 px @ 360 dpi ≈ 2.96 mm)
            unprintableMargins = Margins.uniform(300),
            raster = RasterProfile(
                colorTypes = listOf("srgb_8"),
                resolutionsDpi = listOf(360),
                sheetBack = "normal",
            ),
            provenance = mapOf(
                CapabilityKey.FORMATS to formatProv,
                CapabilityKey.SIDES to Provenance.ASSUMED,
                CapabilityKey.COLOR to Provenance.ASSUMED,
                CapabilityKey.QUALITY to Provenance.ASSUMED,
                CapabilityKey.RESOLUTION to Provenance.ASSUMED,
                CapabilityKey.MEDIA to Provenance.ASSUMED,
                CapabilityKey.MARGINS to Provenance.ASSUMED,
                CapabilityKey.RASTER to Provenance.ASSUMED,
            ),
        )
    }
}
