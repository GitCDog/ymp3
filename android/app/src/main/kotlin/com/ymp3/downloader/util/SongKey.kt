package com.ymp3.downloader.util

private val NOT_ALPHANUMERIC = Regex("[^\\p{L}\\p{N}]+")
private val MORE_ARTISTS = Regex("\\s*(?:,|&|\\s[xX]\\s|\\sfeat\\.?\\s|\\sft\\.?\\s).*")

/** Spelling-independent form: case, spaces and punctuation do not matter. */
fun songKey(text: String): String = NOT_ALPHANUMERIC.replace(text.lowercase().replace('ё', 'е'), "")

private fun firstArtist(artist: String) = MORE_ARTISTS.replace(artist, "")

/** Whether two descriptions, e.g. a screenshot entry and a history entry, mean the same song. */
fun songMatches(title: String, artist: String, otherTitle: String, otherArtist: String): Boolean {
    // typed by hand or read from a file name without " - ": compare everything at once
    if (artist.isBlank() || otherArtist.isBlank()) {
        val a = songKey(artist + title)
        val b = songKey(otherArtist + otherTitle)
        return a.isNotEmpty() && (a == b || a == songKey(otherTitle + otherArtist) || b == songKey(title + artist))
    }
    return songKey(title) == songKey(otherTitle) &&
        songKey(firstArtist(artist)) == songKey(firstArtist(otherArtist))
}
