package io.github.levithebutcher.printbook.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class RecentFile(
    val uriString: String,
    val name: String,
    val kind: String, // "PDF", "IMG", "ID"
    val subtitle: String,
    val timestampMs: Long,
)

@Serializable
private data class RecentFilesDoc(val version: Int = 1, val items: List<RecentFile> = emptyList())

/** Tracks locally opened/saved files shown on the PrintBook Home tab (offline only). */
class RecentFilesStore(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }
    private val _items = MutableStateFlow(load())
    val items: StateFlow<List<RecentFile>> = _items.asStateFlow()

    @Synchronized
    fun record(item: RecentFile) {
        val next = (listOf(item) + _items.value.filterNot { it.uriString == item.uriString }).take(MAX_ITEMS)
        save(next)
        _items.value = next
    }

    @Synchronized
    fun remove(uriString: String) {
        val next = _items.value.filterNot { it.uriString == uriString }
        save(next)
        _items.value = next
    }

    @Synchronized
    fun clear() {
        save(emptyList())
        _items.value = emptyList()
    }

    private fun load(): List<RecentFile> {
        if (!file.exists()) return emptyList()
        return runCatching { json.decodeFromString<RecentFilesDoc>(file.readText()).items }.getOrDefault(emptyList())
    }

    private fun save(list: List<RecentFile>) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(json.encodeToString(RecentFilesDoc.serializer(), RecentFilesDoc(items = list)))
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }

    private companion object {
        const val MAX_ITEMS = 25
    }
}
