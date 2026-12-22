package com.ymp3.downloader.util

private val NOISE = Regex(
    "\\s*[(\\[]" +
        "(?:official\\s*(?:music\\s*)?(?:video|audio|clip|lyric(?:s)?(?:\\s*video)?)|" +
        "audio|lyric(?:s)?(?:\\s*video)?|mv|hd|4k|" +
        "премьера\\s*(?:трека|клипа)|" +
        "(?:19|20)\\d{2}" +
        ")[^)\\]]*[)\\]]" +
        "|\\s*@\\S+" +
        "|\\s*\\|\\s*(?:19|20)\\d{2}",
    RegexOption.IGNORE_CASE
)

private val INVALID_FILENAME_CHARS = Regex("[\\\\/:*?\"<>|]")

fun cleanTitle(rawTitle: String): String {
    val withoutNoise = NOISE.replace(rawTitle, "").trim(' ', '-', '–', '—', ',', '.')
    val safe = INVALID_FILENAME_CHARS.replace(withoutNoise, "_").trim()
    return safe.ifBlank { "audio" }
}

/** File name (without extension) for a song read from a screenshot. */
fun fileNameFor(artist: String, title: String): String =
    INVALID_FILENAME_CHARS.replace("$artist - $title", "_").trim().take(120)
