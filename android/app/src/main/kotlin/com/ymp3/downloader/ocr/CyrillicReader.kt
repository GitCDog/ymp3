package com.ymp3.downloader.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File

/**
 * ML Kit cannot read Cyrillic, it returns Latin look-alikes. This re-reads single text lines
 * with Tesseract and only answers if the line really is Cyrillic.
 */
class CyrillicReader(context: Context) : AutoCloseable {
    private val russian: TessBaseAPI
    private val english: TessBaseAPI

    init {
        val base = File(context.filesDir, "ocr")
        val data = File(base, "tessdata").apply { mkdirs() }
        for (name in listOf("rus.traineddata", "eng.traineddata")) {
            val target = File(data, name)
            val size = context.assets.openFd("tessdata/$name").use { it.length }
            if (target.length() != size) {
                context.assets.open("tessdata/$name").use { input ->
                    target.outputStream().use { input.copyTo(it) }
                }
            }
        }
        russian = engine(base, "rus+eng")
        english = engine(base, "eng")
    }

    private fun engine(base: File, languages: String) = TessBaseAPI().apply {
        check(init(base.absolutePath, languages)) { "Texterkennung startet nicht" }
        pageSegMode = TessBaseAPI.PageSegMode.PSM_SINGLE_LINE
    }

    fun read(screenshot: Bitmap, box: Rect): String? {
        val line = prepare(screenshot, box) ?: return null
        try {
            russian.setImage(line)
            val text = russian.utF8Text?.trim().orEmpty()
            val confidence = russian.meanConfidence()
            val letters = text.count { it.isLetter() }
            val cyrillic = text.count { it in '\u0400'..'\u04FF' }
            if (cyrillic < 2) return null

            // Latin words are easily mistaken for Cyrillic ones ("Ruwa" -> "Вима"). Trust the
            // result only if it has letters that Latin lacks, or if English reads it clearly worse.
            val distinct = cyrillic >= 3 && confidence >= 80 && text.any { it.lowercaseChar() in ONLY_CYRILLIC }
            if (distinct) return text
            if (cyrillic * 2 < letters || confidence < 60) return null
            english.setImage(line)
            english.utF8Text
            return text.takeIf { confidence - english.meanConfidence() >= 8 }
        } finally {
            line.recycle()
        }
    }

    /** Tesseract wants dark text on a light background with some margin around it. */
    private fun prepare(screenshot: Bitmap, box: Rect): Bitmap? {
        val pad = box.height() / 4
        val area = Rect(box.left - pad, box.top - pad, box.right + pad, box.bottom + pad)
        if (!area.intersect(0, 0, screenshot.width, screenshot.height)) return null
        val scale = (80f / area.height()).coerceIn(1f, 3f)
        val result = Bitmap.createBitmap(
            (area.width() * scale).toInt(), (area.height() * scale).toInt(), Bitmap.Config.ARGB_8888
        )
        val corner = screenshot.getPixel(area.left, area.top)
        val dark = Color.red(corner) + Color.green(corner) + Color.blue(corner) < 384
        val matrix = ColorMatrix().apply { setSaturation(0f) }
        if (dark) {
            matrix.postConcat(
                ColorMatrix(
                    floatArrayOf(
                        -1f, 0f, 0f, 0f, 255f,
                        0f, -1f, 0f, 0f, 255f,
                        0f, 0f, -1f, 0f, 255f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(matrix) }
        Canvas(result).drawBitmap(screenshot, area, Rect(0, 0, result.width, result.height), paint)
        return result
    }

    override fun close() {
        russian.recycle()
        english.recycle()
    }

    private companion object {
        /** Cyrillic letters that do not look like any Latin letter. */
        const val ONLY_CYRILLIC = "бджзлфцчщъыэюяйё"
    }
}
