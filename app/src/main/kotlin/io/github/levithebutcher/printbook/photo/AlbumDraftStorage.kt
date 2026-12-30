package io.github.levithebutcher.printbook.photo

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class AlbumDraftFile(
    val paper: String = PaperPreset.A4.name,
    val orientation: String = PaperOrientation.LANDSCAPE.name,
    val exportDpi: Int = 300,
    val nextId: Int = 1,
    val activePageIndex: Int = 0,
    val pages: List<AlbumDraftPage> = emptyList(),
)

@Serializable
data class AlbumDraftPage(
    val id: Int = 1,
    val bgPreset: String = AlbumBgPreset.CREAM.name,
    val customBgUri: String? = null,
    val customBgFit: String = AlbumBgFit.COVER.name,
    val customBgDim: Float = 0f,
    val pattern: String = AlbumPagePattern.SOLID.name,
    val frameStyle: String = AlbumFrameStyle.POLAROID.name,
    val shadowEnabled: Boolean = true,
    val activeTemplate: String = AlbumTemplate.SCATTER.name,
    val nupIndex: Int = 0,
    val items: List<AlbumDraftPhoto> = emptyList(),
    val captions: List<AlbumDraftCaption> = emptyList(),
)

@Serializable
data class AlbumDraftPhoto(
    val id: Int,
    val uriString: String,
    val aspect: Float,
    val cx: Float,
    val cy: Float,
    val widthFrac: Float,
    val rotationDeg: Float,
    val zIndex: Int,
    val filter: String = PhotoFilterPreset.ORIGINAL.name,
    val note: String = "",
)

@Serializable
data class AlbumDraftCaption(
    val id: Int,
    val text: String,
    val cx: Float,
    val cy: Float,
    val font: String = AlbumCaptionFont.GREAT_VIBES.name,
    val colorInt: Int = 0xFF18181B.toInt(),
    val gradient: String = AlbumTextGradient.NONE.name,
    val sizeSp: Float = 17f,
    val angleDeg: Float = 0f,
    val opacity: Float = 1f,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val bgMode: String = AlbumCaptionBgMode.NONE.name,
)

/** Local JSON persistence for Album Studio drafts (`filesDir/album_draft.json`). */
object AlbumDraftStorage {
    private const val FILE_NAME = "album_draft.json"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    suspend fun save(context: Context, draft: AlbumDraftFile) = withContext(Dispatchers.IO) {
        runCatching {
            val out = File(context.filesDir, FILE_NAME)
            val tmp = File(context.filesDir, "$FILE_NAME.tmp")
            tmp.writeText(json.encodeToString(draft))
            if (!tmp.renameTo(out)) {
                tmp.copyTo(out, overwrite = true)
                tmp.delete()
            }
        }
    }

    suspend fun load(context: Context): AlbumDraftFile? = withContext(Dispatchers.IO) {
        runCatching {
            val f = File(context.filesDir, FILE_NAME)
            if (!f.isFile || f.length() < 4L) return@runCatching null
            json.decodeFromString<AlbumDraftFile>(f.readText())
        }.getOrNull()
    }
}
