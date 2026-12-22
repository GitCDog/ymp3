package com.ymp3.downloader

import com.ymp3.downloader.util.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong

enum class Status { READY, QUEUED, SEARCHING, FOUND, DOWNLOADING, CONVERTING, DONE, EXISTS, ALREADY, FAILED }

data class SongItem(
    val id: Long,
    val title: String,
    val artist: String,
    val selected: Boolean = true,
    val status: Status = Status.READY,
    /** 0..1, only meaningful while downloading. */
    val progress: Float = 0f,
    val url: String? = null,
    val error: String? = null,
    /** When the song was downloaded before, only set for [Status.ALREADY]. */
    val loadedOn: Long? = null,
    /** The user asked to load it although it is in the history. */
    val force: Boolean = false,
    /** Subfolder the file was saved in. */
    val savedIn: String? = null,
) {
    val isBusy get() = status in setOf(Status.QUEUED, Status.SEARCHING, Status.FOUND, Status.DOWNLOADING, Status.CONVERTING)
    val isFinished get() = status == Status.DONE || status == Status.EXISTS || status == Status.ALREADY
}

/** The song list, shared between the screen and the download service. */
object SongRepository {
    private val nextId = AtomicLong(1)
    private val state = MutableStateFlow<List<SongItem>>(emptyList())
    val items: StateFlow<List<SongItem>> = state.asStateFlow()

    /** Adds songs that are not in the list yet and returns how many were new. */
    fun add(songs: List<Song>): Int {
        var added = 0
        state.update { current ->
            val known = current.map { it.title.lowercase() to it.artist.lowercase() }.toSet()
            val new = songs
                .distinct()
                .filterNot { (it.title.lowercase() to it.artist.lowercase()) in known }
                .map { marked(SongItem(nextId.getAndIncrement(), it.title, it.artist)) }
            added = new.size
            current + new
        }
        return added
    }

    private fun marked(item: SongItem): SongItem {
        val old = DownloadHistory.find(item.title, item.artist) ?: return item
        return item.copy(status = Status.ALREADY, loadedOn = old.date)
    }

    /** Checks waiting songs again, e.g. after the history learned about a new folder. */
    fun markKnown() {
        state.update { list -> list.map { if (it.status == Status.READY) marked(it) else it } }
    }

    fun change(id: Long, transform: (SongItem) -> SongItem) {
        state.update { list -> list.map { if (it.id == id) transform(it) else it } }
    }

    fun get(id: Long): SongItem? = state.value.firstOrNull { it.id == id }

    fun selectAll(selected: Boolean) {
        state.update { list -> list.map { if (it.isBusy) it else it.copy(selected = selected) } }
    }

    fun clear() {
        state.update { list -> list.filter { it.isBusy } }
    }
}
