package com.ymp3.downloader.util

/** One line of recognised text with its position in the screenshot. */
data class OcrLine(val text: String, val left: Int, val top: Int)

data class Song(val title: String, val artist: String)

/** "music" badge under each song; OCR reads the logo in front of it as various characters. */
private val MUSIC_BADGE = Regex(".{0,6}music", RegexOption.IGNORE_CASE)

/**
 * Finds the songs in a music-app screenshot.
 *
 * Song lists that show a date under each entry (title, artist, date) are grouped by that
 * date: only text in the same column counts, so cover art, headers and the status bar are
 * ignored. Screenshots without such dates fall back to one search per line.
 */
fun parseSongs(lines: List<OcrLine>, imageWidth: Int): List<Song> {
    val sorted = lines.sortedBy { it.top }
    val dates = sorted.filter { isDateLine(it.text) }
    if (dates.size < 2) {
        return parseSongLines(sorted.joinToString("\n") { it.text }).map { Song(it, "") }
    }

    val column = dates.map { it.left }.sorted()[dates.size / 2]
    val tolerance = imageWidth / 20
    val songs = mutableListOf<Song>()
    val block = mutableListOf<String>()

    fun flush() {
        if (block.isNotEmpty()) {
            // a long artist list wraps onto a second line
            songs += Song(block.first(), block.drop(1).joinToString(" "))
        }
        block.clear()
    }

    for (line in sorted) {
        if (kotlin.math.abs(line.left - column) > tolerance) continue
        val text = line.text.trim()
        when {
            isDateLine(text) -> flush()
            // the badge closes an entry too, in case its date was not readable
            MUSIC_BADGE.matches(text) -> if (block.size >= 2) flush() else block.clear()
            text.any { it.isLetterOrDigit() } -> block += text
        }
    }
    // the last entry may be cut off above its date; a single line is not enough to trust it
    if (block.size >= 2) flush()
    return songs.distinct()
}
