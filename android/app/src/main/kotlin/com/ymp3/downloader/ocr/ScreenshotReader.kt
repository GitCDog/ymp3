package com.ymp3.downloader.ocr

import android.content.Context
import android.net.Uri
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Reads the text of a screenshot on the device (ML Kit, no network needed). */
object ScreenshotReader {
    suspend fun readText(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val image = InputImage.fromFilePath(context, uri)
            Tasks.await(recognizer.process(image)).text
        } finally {
            recognizer.close()
        }
    }
}
