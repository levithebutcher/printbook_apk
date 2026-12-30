package io.github.levithebutcher.printbook.data

import io.github.levithebutcher.printbook.ui.theme.PrintBookThemeId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class PrintBookPrefs(
    val themeKey: String = PrintBookThemeId.MONO.name,
    val glassmorphicNav: Boolean = true,
    val autoSaveRecent: Boolean = true,
    // Last-used Print Sheet preferences (restored across app restarts)
    val sheetPaper: String = "PHOTO_4X6",
    val sheetOrientation: String = "PORTRAIT",
    val sheetSize: String = "PASSPORT_IN_EU",
    val sheetCustomW: String = "35",
    val sheetCustomH: String = "45",
    val sheetGapMm: Double = 2.0,
    val sheetMarginMm: Double = 3.0,
    val sheetCutStyle: String = "BOX",
    val sheetBorderStyle: String = "NONE",
    val sheetExportDpi: Int = 300,
    // Last-used ID Card Studio preferences (restored across app restarts)
    val idLastSource: String = "GALLERY",
    val idFilter: String = "MAGIC",
    val idArrange: String = "STACKED",
    val idPaper: String = "A4",
    val idOrientation: String = "PORTRAIT",
    val idCardSize: String = "STANDARD",
    val idCustomW: String = "85.6",
    val idCustomH: String = "54.0",
    val idPairs: Int = 1,
    val idGapMm: Double = 4.0,
    val idMarginMm: Double = 8.0,
    val idCutStyle: String = "BOX",
    val idExportDpi: Int = 300,
    val idWatermarkEnabled: Boolean = false,
    val idWatermarkText: String = "",
) {
    val themeId: PrintBookThemeId get() = PrintBookThemeId.fromKey(themeKey)
}

/** Persists PrintBook theme & UI preferences atomically in one local JSON file. */
class PrintBookPreferencesStore(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }
    private val _prefs = MutableStateFlow(load())
    val prefs: StateFlow<PrintBookPrefs> = _prefs.asStateFlow()

    @Synchronized
    fun update(transform: (PrintBookPrefs) -> PrintBookPrefs) {
        val next = transform(_prefs.value)
        save(next)
        _prefs.value = next
    }

    private fun load(): PrintBookPrefs {
        if (!file.exists()) return PrintBookPrefs()
        return runCatching { json.decodeFromString<PrintBookPrefs>(file.readText()) }.getOrDefault(PrintBookPrefs())
    }

    private fun save(value: PrintBookPrefs) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(json.encodeToString(PrintBookPrefs.serializer(), value))
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }
}
