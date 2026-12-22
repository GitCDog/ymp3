package com.ymp3.downloader.extractor

import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.AudioStream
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

    /** Searches YouTube for [query] and returns the URL of the first video, or null if nothing was found. */
    fun searchFirstStreamUrl(query: String): String? {
        ensureInit()
        val extractor = ServiceList.YouTube.getSearchExtractor(query)
        extractor.fetchPage()
        return extractor.initialPage.items
            .filterIsInstance<StreamInfoItem>()
            .firstOrNull()
            ?.url
    }

    fun bestAudioStream(info: StreamInfo): AudioStream {
        val streams = info.audioStreams
        require(streams.isNotEmpty()) { "Kein Audio-Stream für dieses Video gefunden" }
        return streams.maxByOrNull { it.averageBitrate } ?: streams.first()
    }
}
