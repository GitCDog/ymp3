package com.ymp3.downloader.util

private val UI_WORDS = setOf(
    "explicit", "shuffle", "play", "songs", "song", "alben", "album", "albums",
    "playlist", "mehr", "more", "lieder", "titel", "hinzufügen", "add", "shuffle play",
    "heute", "gestern", "vorgestern", "сегодня", "вчера",
)

private const val MONTH =
    "(?:jan(?:uary?|uar)?|feb(?:ruary|ruar)?|m(?:ä|a)r(?:z|ch)?|apr(?:il)?|ma[iy]|june?|juni|july?|juli|" +
        "aug(?:ust)?|sept?(?:ember)?|o[ck]t(?:ober)?|nov(?:ember)?|de[zc](?:ember)?|" +
        "(?:янв|фев|мар|апр|ма[йя]|июн|июл|авг|сен|окт|ноя|дек)[а-я]*)[.,]*"

private const val WEEKDAY =
    "(?:montag|dienstag|mittwoch|donnerstag|freitag|samstag|sonnabend|sonntag|" +
        "monday|tuesday|wednesday|thursday|friday|saturday|sunday|" +
        "mo|di|mi|do|fr|sa|so|mon|tue|wed|thu|fri|sat|sun)\\.?"

private const val UNIT =
    "(?:sekunden?|sek|minuten?|min|stunden?|std|tag(?:en|e)?|wochen?|monat(?:en|e)?|jahr(?:en|e)?|" +
        "seconds?|minutes?|mins?|hours?|hrs?|days?|weeks?|months?|years?)\\.?"

// Not inside a longer word or number. \b is avoided because it is unreliable around umlauts.
private const val START = "(?<![\\p{L}\\p{N}])"
private const val END = "(?![\\p{L}\\p{N}])"

/** Dates and times that are cut out of a line wherever they appear. */
private val DATE_TIME = listOf(
    // 22.12.2026, 22.12.26, 22/12/2026, 2026-12-22
    "\\d{1,2}[./-]\\d{1,2}[./-](?:\\d{4}|\\d{2})",
    "\\d{4}-\\d{1,2}-\\d{1,2}",
    // 22. Dezember 2026, Di., 22. Dez.
    "(?:$WEEKDAY,?\\s+)?\\d{1,2}\\.?\\s+$MONTH(?:\\s+\\d{4})?",
    // December 22, 2026
    "(?:$WEEKDAY,?\\s+)?$MONTH\\s+\\d{1,2},?\\s+\\d{4}",
    // Dezember 2026
    "$MONTH\\s+(?:19|20)\\d{2}",
    // 20:09, 3:45, 1:02:33, 20:09 Uhr, 8:09 PM
    "\\d{1,2}:\\d{2}(?::\\d{2})?(?:\\s*(?:uhr|am|pm))?",
    "\\d{1,2}(?:\\.\\d{2})?\\s*uhr",
).map { Regex("$START(?:$it)$END", RegexOption.IGNORE_CASE) }

/**
 * Lines that consist only of a relative time or total duration, e.g. "vor 3 Minuten",
 * "2 Std. 14 Min.". Needs "vor"/"ago" or two units, so that titles like "7 Years" survive.
 */
private val RELATIVE_TIME = Regex(
    "vor\\s+(?:\\d+|einer|einem)\\s+$UNIT|\\d+\\s+$UNIT\\s+ago|\\d+\\s*$UNIT,?\\s+\\d+\\s*$UNIT",
    RegexOption.IGNORE_CASE
)

/** What is left of a line like "Heute, 20:09" or "Dienstag, 22.12.2026" once the date is gone. */
private val DATE_REMAINDER = Regex(
    "(?:(?:heute|gestern|vorgestern|today|yesterday|am|um|at|on|uhr|сегодня|вчера|в|$WEEKDAY)[\\s,.]*)*",
    RegexOption.IGNORE_CASE
)

/** Year after a separator, e.g. "Calema · 2024". */
private val TRAILING_YEAR = Regex("\\s*[·•|]\\s*(?:19|20)\\d{2}$")

private val SEPARATORS = charArrayOf(' ', '·', '•', '|', ',', '-', '–', '—')

/** Removes dates and times. Returns an empty string if the line holds nothing else. */
private fun stripDateTime(line: String): String {
    if (RELATIVE_TIME.matches(line)) return ""
    val stripped = DATE_TIME.fold(line) { text, regex -> regex.replace(text, " ") }
    if (stripped != line && DATE_REMAINDER.matches(stripped.trim(*SEPARATORS))) return ""
    return TRAILING_YEAR.replace(stripped, "").replace(Regex("\\s+"), " ").trim(*SEPARATORS)
}

/** True if the line holds nothing but a date and/or time, e.g. "20 Dez., 22:22". */
fun isDateLine(line: String): Boolean =
    line.any { it.isDigit() } && stripDateTime(line.trim()).isEmpty()

/**
 * Turns raw OCR text of a music-app screenshot into search lines that hold only
 * artist and title. Drops dates, times, durations, track numbers and typical UI
 * labels. Duplicates are removed, order is kept.
 */
fun parseSongLines(ocrText: String): List<String> =
    ocrText.lines()
        .map { stripDateTime(it.trim()) }
        .filter { line ->
            line.length >= 2 &&
                line.any { it.isLetter() } &&
                line.lowercase() !in UI_WORDS
        }
        .distinct()
