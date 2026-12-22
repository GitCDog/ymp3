package com.ymp3.downloader.ocr

import android.content.Context
import android.net.Uri
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.ymp3.downloader.util.OcrLine
import com.ymp3.downloader.util.Song
import com.ymp3.downloader.util.parseSongs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Reads the songs of a screenshot on the device (ML Kit, no network needed). */
object ScreenshotReader {
    suspend fun readSongs(context: Context, uri: Uri): List<Song> = withContext(Dispatchers.IO) {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val image = InputImage.fromFilePath(context, uri)
            val result = Tasks.await(recognizer.process(image))
            val lines = result.textBlocks.flatMap { it.lines }.map {
                OcrLine(it.text, it.boundingBox?.left ?: 0, it.boundingBox?.top ?: 0)
            }
            parseSongs(lines, image.width)
        } finally {
            recognizer.close()
        }
    }
}
