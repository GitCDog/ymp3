package com.ymp3.downloader.util

private val UI_WORDS = setOf(
    "explicit", "shuffle", "play", "songs", "song", "alben", "album", "albums",
    "playlist", "mehr", "more", "lieder", "titel", "hinzufügen", "add", "shuffle play",
)

/**
 * Turns raw OCR text of a music-app screenshot into search lines.
 * Drops empty lines, lines without any letter (durations, track numbers) and
 * typical UI labels. Duplicates are removed, order is kept.
 */
fun parseSongLines(ocrText: String): List<String> =
    ocrText.lines()
        .map { it.trim() }
        .filter { line ->
            line.length >= 3 &&
                line.any { it.isLetter() } &&
                line.lowercase() !in UI_WORDS
        }
        .distinct()
