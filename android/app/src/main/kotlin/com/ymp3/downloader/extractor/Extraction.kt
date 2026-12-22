package com.ymp3.downloader.extractor

import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.search.SearchExtractor.NothingFoundException
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem

object Extraction {
    private var initialized = false

    @Synchronized
    private fun ensureInit() {
        if (!initialized) {
            NewPipe.init(AppDownloader.instance)
            initialized = true
        }
    }

    fun fetch(url: String): StreamInfo {
        ensureInit()
        return StreamInfo.getInfo(ServiceList.YouTube, url)
    }

    /**
     * Searches YouTube Music first (returns the official track, not a music video), then normal
     * YouTube. Each search may fail on its own, e.g. with "results may be inappropriate".
     */
    fun searchFirstStreamUrl(query: String): String? {
        ensureInit()
        var lastError: Exception? = null
        for (filter in listOf("music_songs", "videos")) {
            try {
                val extractor = ServiceList.YouTube.getSearchExtractor(query, listOf(filter), "")
                extractor.fetchPage()
                extractor.initialPage.items
                    .filterIsInstance<StreamInfoItem>()
                    .firstOrNull()
                    ?.let { return it.url }
            } catch (e: NothingFoundException) {
                // try the next search
            } catch (e: Exception) {
                lastError = e
            }
        }
        lastError?.let { throw it }
        return null
    }

    fun bestAudioStream(info: StreamInfo): AudioStream {
        // only plain HTTP files can be downloaded in pieces
        val streams = info.audioStreams.filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
        require(streams.isNotEmpty()) { "Kein Audio-Stream für dieses Video gefunden" }
        return streams.maxByOrNull { it.averageBitrate } ?: streams.first()
    }
}
