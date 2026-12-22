package com.ymp3.downloader

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.ymp3.downloader.util.musicFiles
import com.ymp3.downloader.util.songKey
import com.ymp3.downloader.util.songMatches
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class HistoryEntry(val title: String, val artist: String, val date: Long, val url: String? = null)

/** Every song that was ever downloaded, newest first. Kept even if the file is deleted. */
object DownloadHistory {
    private var file: File? = null
    private val state = MutableStateFlow<List<HistoryEntry>>(emptyList())
    val entries: StateFlow<List<HistoryEntry>> = state.asStateFlow()

    @Synchronized
    fun load(context: Context) {
        if (file != null) return
        val store = File(context.filesDir, "history.json")
        file = store
        state.value = runCatching {
            val array = JSONArray(store.readText())
            (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                HistoryEntry(
                    o.getString("title"), o.getString("artist"), o.getLong("date"),
                    o.optString("url").ifEmpty { null }
                )
            }
        }.getOrDefault(emptyList())
    }

    fun find(title: String, artist: String): HistoryEntry? =
        state.value.firstOrNull { songMatches(title, artist, it.title, it.artist) }

    fun findUrl(url: String): HistoryEntry? = state.value.firstOrNull { it.url == url }

    @Synchronized
    fun record(entry: HistoryEntry) {
        if (find(entry.title, entry.artist) == null) save(listOf(entry) + state.value)
    }

    /**
     * Adds the MP3 files of the target folder, so songs are still known after a reinstall or
     * if an older version of the app downloaded them.
     */
    @Synchronized
    fun importFolder(context: Context, folder: Uri) {
        load(context)
        val known = state.value.map { songKey(it.artist + it.title) }.toSet()
        val found = runCatching {
            DocumentFile.fromTreeUri(context, folder)?.musicFiles().orEmpty().mapNotNull { document ->
                val name = document.name ?: return@mapNotNull null
                if (!name.endsWith(".mp3", ignoreCase = true)) return@mapNotNull null
                val base = name.dropLast(4)
                val artist = base.substringBefore(" - ", "")
                val title = base.substringAfter(" - ", base)
                if (songKey(artist + title) in known) null
                else HistoryEntry(title, artist, document.lastModified())
            }
        }.getOrDefault(emptyList())
        if (found.isNotEmpty()) save((state.value + found).sortedByDescending { it.date })
    }

    private fun save(entries: List<HistoryEntry>) {
        state.value = entries
        val array = JSONArray()
        entries.forEach {
            array.put(
                JSONObject().put("title", it.title).put("artist", it.artist)
                    .put("date", it.date).put("url", it.url ?: "")
            )
        }
        val target = file ?: return
        val temp = File(target.path + ".tmp")
        temp.writeText(array.toString())
        temp.renameTo(target)
    }
}
