package io.github.levithebutcher.printbook.photo

import android.content.Context
import android.graphics.Typeface
import androidx.compose.ui.text.font.FontFamily
import androidx.core.content.res.ResourcesCompat
import io.github.levithebutcher.printbook.R
import java.util.concurrent.ConcurrentHashMap

/**
 * Offline loader for the 8 bundled calligraphy fonts (Google Fonts SIL OFL 1.1 / Apache-2.0)
 * plus classic Sans/Serif/Mono typefaces. Cached in memory for both Compose previews and PDF/Canvas export.
 */
object AlbumFonts {
    private val typefaceCache = ConcurrentHashMap<AlbumCaptionFont, Typeface>()
    private val familyCache = ConcurrentHashMap<AlbumCaptionFont, FontFamily>()

    private fun resIdFor(font: AlbumCaptionFont): Int? = when (font) {
        AlbumCaptionFont.GREAT_VIBES -> R.font.font_great_vibes
        AlbumCaptionFont.ALLURA -> R.font.font_allura
        AlbumCaptionFont.ALEX_BRUSH -> R.font.font_alex_brush
        AlbumCaptionFont.DANCING_SCRIPT -> R.font.font_dancing_script
        AlbumCaptionFont.SACRAMENTO -> R.font.font_sacramento
        AlbumCaptionFont.CAVEAT -> R.font.font_caveat
        AlbumCaptionFont.SATISFY -> R.font.font_satisfy
        AlbumCaptionFont.PACIFICO -> R.font.font_pacifico
        AlbumCaptionFont.SANS,
        AlbumCaptionFont.SERIF,
        AlbumCaptionFont.MONO,
        -> null
    }

    fun typeface(context: Context, font: AlbumCaptionFont, bold: Boolean = false, italic: Boolean = false): Typeface {
        val base = typefaceCache.getOrPut(font) {
            val resId = resIdFor(font)
            if (resId != null) {
                runCatching { ResourcesCompat.getFont(context, resId) }.getOrNull() ?: Typeface.SERIF
            } else {
                when (font) {
                    AlbumCaptionFont.SERIF -> Typeface.SERIF
                    AlbumCaptionFont.MONO -> Typeface.MONOSPACE
                    else -> Typeface.SANS_SERIF
                }
            }
        }
        val style = when {
            bold && italic -> Typeface.BOLD_ITALIC
            bold -> Typeface.BOLD
            italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        return if (style == Typeface.NORMAL) base else Typeface.create(base, style)
    }

    fun fontFamily(context: Context, font: AlbumCaptionFont): FontFamily =
        familyCache.getOrPut(font) {
            when (font) {
                AlbumCaptionFont.SANS -> FontFamily.SansSerif
                AlbumCaptionFont.SERIF -> FontFamily.Serif
                AlbumCaptionFont.MONO -> FontFamily.Monospace
                else -> FontFamily(typeface(context, font))
            }
        }
}
