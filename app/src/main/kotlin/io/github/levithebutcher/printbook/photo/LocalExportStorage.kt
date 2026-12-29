package io.github.levithebutcher.printbook.photo

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

data class SavedLocalExport(
    val uri: Uri,
    val fileName: String,
    val folderLabel: String, // e.g., "Pictures/PrintBook" or "Documents/PrintBook"
    val isPdf: Boolean,
)

/**
 * Publishes exported PrintBook sheets directly into user-visible phone storage via MediaStore:
 * - JPG / PNG -> `Pictures/PrintBook/` (appears immediately in Gallery / Photos)
 * - PDF       -> `Documents/PrintBook/` (appears immediately in Files / File Manager)
 * Zero runtime storage permission needed on Android 10–16 (API 29+).
 */
object LocalExportStorage {
    private const val SUBFOLDER = "PrintBook"

    suspend fun saveToDevice(
        context: Context,
        sourceFile: File,
        displayName: String,
        format: SheetExportFormat,
    ): SavedLocalExport = withContext(Dispatchers.IO) {
        val mime = when (format) {
            SheetExportFormat.PDF -> "application/pdf"
            SheetExportFormat.JPG -> "image/jpeg"
            SheetExportFormat.PNG -> "image/png"
        }
        val isImage = format != SheetExportFormat.PDF
        val baseDir = if (isImage) Environment.DIRECTORY_PICTURES else Environment.DIRECTORY_DOCUMENTS
        val relPath = "$baseDir/$SUBFOLDER"
        val resolver = context.contentResolver

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val collection = if (isImage) {
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$relPath/")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(collection, values)
                ?: throw IOException("Could not create output file in $relPath")
            try {
                val out = resolver.openOutputStream(uri)
                    ?: throw IOException("Could not open stream for $uri")
                out.use { dst ->
                    sourceFile.inputStream().use { src -> src.copyTo(dst) }
                }
                val done = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                resolver.update(uri, done, null, null)
                SavedLocalExport(uri = uri, fileName = displayName, folderLabel = relPath, isPdf = !isImage)
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(baseDir), SUBFOLDER).apply { mkdirs() }
            val dst = File(dir, displayName)
            sourceFile.copyTo(dst, overwrite = true)
            MediaScannerConnection.scanFile(context, arrayOf(dst.absolutePath), arrayOf(mime), null)
            SavedLocalExport(uri = Uri.fromFile(dst), fileName = displayName, folderLabel = relPath, isPdf = !isImage)
        }
    }
}
