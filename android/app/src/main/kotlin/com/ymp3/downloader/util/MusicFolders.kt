package com.ymp3.downloader.util

import androidx.documentfile.provider.DocumentFile

/** Subfolders of the chosen music folder. */
const val RUSSIAN_FOLDER = "russ"
const val OTHER_FOLDER = "Kiz"

fun isRussian(vararg texts: String?): Boolean =
    texts.any { text -> text != null && text.any { it in '\u0400'..'\u04FF' } }

/** Android storage ignores case, DocumentFile.findFile does not. */
fun DocumentFile.subfolder(name: String): DocumentFile? =
    listFiles().firstOrNull { it.isDirectory && it.name.equals(name, ignoreCase = true) }

/** Everything in the music folder and its two subfolders. */
fun DocumentFile.musicFiles(): List<DocumentFile> =
    listFiles().toList() +
        listOf(RUSSIAN_FOLDER, OTHER_FOLDER).flatMap { subfolder(it)?.listFiles()?.toList().orEmpty() }
