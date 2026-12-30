package io.github.levithebutcher.printbook.photo

import android.graphics.Bitmap
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

const val MAX_ALBUM_PHOTOS = 16
const val MAX_ALBUM_PAGES = 12
const val MAX_ALBUM_CAPTIONS = 10

val ALBUM_NUP_COUNTS = listOf(2, 3, 4, 6, 8)

enum class AlbumFrameStyle(val label: String) {
    NONE("None"),
    WHITE("Border"),
    POLAROID("Polaroid"),
    ROUNDED("Rounded"),
    CIRCLE("Circle"),
    FILM("Film Strip"),
    TAPE("Tape"),
}

enum class AlbumBgPreset(val label: String, val colorInt: Int, val isDark: Boolean) {
    WHITE("White", 0xFFFFFFFF.toInt(), false),
    CREAM("Cream", 0xFFFAF4E8.toInt(), false),
    BLUSH("Blush", 0xFFFDF2F8.toInt(), false),
    SKY("Sky", 0xFFEFF6FF.toInt(), false),
    SAGE("Sage", 0xFFECFDF5.toInt(), false),
    CHARCOAL("Charcoal", 0xFF111827.toInt(), true),
}

enum class AlbumPagePattern(val label: String) {
    SOLID("Solid"),
    DOTS("Dots"),
    BORDER("Frame"),
    GRADIENT("Gradient"),
}

enum class AlbumBgFit(val label: String) {
    COVER("Cover"),
    FIT("Fit"),
}

enum class AlbumTemplate(val label: String) {
    SCATTER("Scatter"),
    MULTI_UP("2-Up"),
    MAG("Mag"),
    HEART("Heart"),
    GRID("Grid"),
}

enum class AlbumCaptionFont(
    val label: String,
    val isScript: Boolean,
    val scale: Float,
) {
    GREAT_VIBES("Great Vibes", true, 1.25f),
    ALLURA("Allura", true, 1.22f),
    ALEX_BRUSH("Alex Brush", true, 1.20f),
    DANCING_SCRIPT("Dancing Script", true, 1.15f),
    SACRAMENTO("Sacramento", true, 1.20f),
    CAVEAT("Caveat", true, 1.18f),
    SATISFY("Satisfy", true, 1.10f),
    PACIFICO("Pacifico", true, 1.02f),
    SANS("Sans", false, 1.0f),
    SERIF("Serif", false, 1.0f),
    MONO("Mono", false, 0.96f),
}

enum class AlbumCaptionBgMode(val label: String) {
    NONE("Off"),
    LIGHT("Light"),
    DARK("Dark"),
}

enum class AlbumTextGradient(val label: String, val colors: List<Int>) {
    NONE("Solid", emptyList()),
    SUNSET("Sunset", listOf(0xFFF59E0B.toInt(), 0xFFEC4899.toInt(), 0xFF7C3AED.toInt())),
    ROSE_GOLD("Rose Gold", listOf(0xFFF43F5E.toInt(), 0xFFFDA4AF.toInt(), 0xFFD97706.toInt())),
    GOLD("Gold", listOf(0xFFFDE047.toInt(), 0xFFD97706.toInt(), 0xFF92400E.toInt())),
    OCEAN("Ocean", listOf(0xFF06B6D4.toInt(), 0xFF3B82F6.toInt(), 0xFF1E3A8A.toInt())),
    AURORA("Aurora", listOf(0xFF10B981.toInt(), 0xFF06B6D4.toInt(), 0xFF6366F1.toInt())),
    BERRY("Berry", listOf(0xFFBE185D.toInt(), 0xFF7E22CE.toInt(), 0xFF312E81.toInt())),
    NEON("Neon", listOf(0xFFF472B6.toInt(), 0xFFC084FC.toInt(), 0xFF38BDF8.toInt())),
    SILVER("Silver", listOf(0xFF18181B.toInt(), 0xFF71717A.toInt(), 0xFFE4E4E7.toInt())),
}

val ALBUM_CAPTION_COLORS = listOf(
    0xFF18181B.toInt(),
    0xFFFFFFFF.toInt(),
    0xFFB91C1C.toInt(),
    0xFF1D4ED8.toInt(),
    0xFF047857.toInt(),
    0xFFD97706.toInt(),
)

/**
 * One placed photo on the freeform Album canvas.
 * Coordinates are normalized (0..1) relative to the physical sheet so preview & PDF/JPG/PNG export match 100%.
 */
data class AlbumPhotoItem(
    val id: Int,
    val uriString: String,
    val thumb: Bitmap,
    val filteredThumb: Bitmap? = null,
    val cachedFilter: PhotoFilterPreset = PhotoFilterPreset.ORIGINAL,
    val aspect: Float,
    val cx: Float,
    val cy: Float,
    val widthFrac: Float,
    val rotationDeg: Float,
    val zIndex: Int,
    val filter: PhotoFilterPreset = PhotoFilterPreset.ORIGINAL,
    val note: String = "",
) {
    val displayBitmap: Bitmap
        get() = if (filter == PhotoFilterPreset.ORIGINAL || cachedFilter != filter || filteredThumb == null) {
            thumb
        } else {
            filteredThumb
        }
}

/** One draggable text note/caption placed on an Album page. */
data class AlbumCaptionItem(
    val id: Int,
    val text: String,
    val cx: Float = 0.50f,
    val cy: Float = 0.86f,
    val font: AlbumCaptionFont = AlbumCaptionFont.GREAT_VIBES,
    val colorInt: Int = 0xFF18181B.toInt(),
    val gradient: AlbumTextGradient = AlbumTextGradient.NONE,
    val sizeSp: Float = 17f,
    val angleDeg: Float = 0f,
    val opacity: Float = 1f,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val bgMode: AlbumCaptionBgMode = AlbumCaptionBgMode.NONE,
)

/** Immutable page snapshot used for multi-page PDF export and RAM-safe Undo/Redo. */
data class AlbumPageExportData(
    val id: Int,
    val bgPreset: AlbumBgPreset,
    val customBgUri: String?,
    val customBgThumb: Bitmap?,
    val customBgFit: AlbumBgFit,
    val customBgDim: Float,
    val pattern: AlbumPagePattern,
    val frameStyle: AlbumFrameStyle,
    val shadowEnabled: Boolean,
    val items: List<AlbumPhotoItem>,
    val captions: List<AlbumCaptionItem>,
)

/** Pure-Kotlin starter layouts so users can snap photos neatly before dragging/tilting freely. */
object AlbumLayoutTemplates {
    fun applyTemplate(
        items: List<AlbumPhotoItem>,
        template: AlbumTemplate,
        nupCount: Int = 2,
    ): List<AlbumPhotoItem> {
        val n = items.size
        if (n == 0) return items
        return when (template) {
            AlbumTemplate.SCATTER -> {
                val cols = min(n, 3)
                val rows = ceil(n.toFloat() / cols).toInt().coerceAtLeast(1)
                items.mapIndexed { i, it ->
                    val col = i % cols
                    val row = i / cols
                    val cx = ((col + 0.5f) / cols) * 0.80f + 0.10f
                    val cy = ((row + 0.5f) / rows) * 0.64f + 0.14f
                    val w = (0.82f / cols).coerceIn(0.18f, 0.30f)
                    val angle = (if (i % 2 == 0) -1f else 1f) * (4f + ((i * 3) % 7))
                    it.copy(cx = cx, cy = cy, widthFrac = w, rotationDeg = angle, zIndex = i + 1)
                }
            }
            AlbumTemplate.MULTI_UP -> {
                val slots: List<Triple<Float, Float, Float>> = when (nupCount) {
                    2 -> listOf(
                        Triple(0.28f, 0.48f, 0.38f),
                        Triple(0.72f, 0.48f, 0.38f),
                    )
                    3 -> listOf(
                        Triple(0.28f, 0.48f, 0.38f),
                        Triple(0.72f, 0.29f, 0.31f),
                        Triple(0.72f, 0.69f, 0.31f),
                    )
                    4 -> listOf(
                        Triple(0.28f, 0.29f, 0.34f),
                        Triple(0.72f, 0.29f, 0.34f),
                        Triple(0.28f, 0.69f, 0.34f),
                        Triple(0.72f, 0.69f, 0.34f),
                    )
                    6 -> listOf(
                        Triple(0.20f, 0.29f, 0.25f),
                        Triple(0.50f, 0.29f, 0.25f),
                        Triple(0.80f, 0.29f, 0.25f),
                        Triple(0.20f, 0.69f, 0.25f),
                        Triple(0.50f, 0.69f, 0.25f),
                        Triple(0.80f, 0.69f, 0.25f),
                    )
                    else -> listOf(
                        Triple(0.16f, 0.29f, 0.20f),
                        Triple(0.39f, 0.29f, 0.20f),
                        Triple(0.61f, 0.29f, 0.20f),
                        Triple(0.84f, 0.29f, 0.20f),
                        Triple(0.16f, 0.69f, 0.20f),
                        Triple(0.39f, 0.69f, 0.20f),
                        Triple(0.61f, 0.69f, 0.20f),
                        Triple(0.84f, 0.69f, 0.20f),
                    )
                }
                items.mapIndexed { i, it ->
                    val slot = slots[i % slots.size]
                    val stackBump = (i / slots.size) * 0.03f
                    it.copy(
                        cx = (slot.first + stackBump).coerceAtMost(0.92f),
                        cy = (slot.second + stackBump).coerceAtMost(0.88f),
                        widthFrac = slot.third,
                        rotationDeg = 0f,
                        zIndex = i + 1,
                    )
                }
            }
            AlbumTemplate.MAG -> {
                items.mapIndexed { i, it ->
                    if (i == 0) {
                        it.copy(cx = 0.32f, cy = 0.48f, widthFrac = 0.44f, rotationDeg = 0f, zIndex = 1)
                    } else {
                        val sub = i - 1
                        val countRight = (n - 1).coerceAtLeast(1)
                        val cy = if (countRight <= 3) {
                            ((sub + 0.5f) / countRight) * 0.72f + 0.14f
                        } else {
                            (0.20f + ((sub * 0.24f) % 0.60f)).coerceIn(0.16f, 0.84f)
                        }
                        it.copy(cx = 0.75f, cy = cy, widthFrac = 0.28f, rotationDeg = 0f, zIndex = i + 1)
                    }
                }
            }
            AlbumTemplate.HEART -> {
                val pts = listOf(
                    0.50f to 0.26f,
                    0.34f to 0.18f,
                    0.66f to 0.18f,
                    0.22f to 0.34f,
                    0.78f to 0.34f,
                    0.32f to 0.54f,
                    0.68f to 0.54f,
                    0.50f to 0.74f,
                )
                items.mapIndexed { i, it ->
                    val pt = pts[i % pts.size]
                    it.copy(
                        cx = pt.first,
                        cy = pt.second,
                        widthFrac = 0.19f,
                        rotationDeg = if (i % 2 == 0) -4f else 4f,
                        zIndex = i + 1,
                    )
                }
            }
            AlbumTemplate.GRID -> {
                val cols = max(1, ceil(sqrt(n.toDouble())).toInt())
                val rows = max(1, ceil(n.toDouble() / cols).toInt())
                val w = ((0.86f / cols) - 0.03f).coerceIn(0.16f, 0.40f)
                items.mapIndexed { i, it ->
                    val c = i % cols
                    val r = i / cols
                    val cx = ((c + 0.5f) / cols) * 0.86f + 0.07f
                    val cy = ((r + 0.5f) / rows) * 0.74f + 0.10f
                    it.copy(cx = cx, cy = cy, widthFrac = w, rotationDeg = 0f, zIndex = i + 1)
                }
            }
        }
    }
}
