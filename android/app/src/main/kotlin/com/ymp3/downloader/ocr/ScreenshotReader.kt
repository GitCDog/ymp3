package com.ymp3.downloader.ocr

import android.content.Context
import android.graphics.BitmapFactory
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

/** Reads the songs of a screenshot on the device (no network needed). */
object ScreenshotReader {
    suspend fun readSongs(context: Context, uri: Uri): List<Song> = withContext(Dispatchers.IO) {
        val bitmap = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            ?: throw IllegalStateException("Bild konnte nicht geöffnet werden")
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val result = Tasks.await(recognizer.process(InputImage.fromBitmap(bitmap, 0)))
            val lines = CyrillicReader(context).use { cyrillic ->
                result.textBlocks.flatMap { it.lines }.mapNotNull { line ->
                    val box = line.boundingBox ?: return@mapNotNull null
                    OcrLine(cyrillic.read(bitmap, box) ?: line.text, box.left, box.top)
                }
            }
            parseSongs(lines, bitmap.width)
        } finally {
            recognizer.close()
            bitmap.recycle()
        }
    }
}
