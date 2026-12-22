package com.ymp3.downloader

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.documentfile.provider.DocumentFile
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import com.ymp3.downloader.extractor.Extraction
import com.ymp3.downloader.util.cleanTitle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

class YtDownloadService : Service() {

    private data class Fetched(val title: String, val rawFile: File)

    private val scope = CoroutineScope(Dispatchers.IO)
    private val httpClient = OkHttpClient()
    private lateinit var notificationManager: NotificationManager
    /** Shown before each notification text, e.g. "(3/12) " while working through a list. */
    @Volatile private var progressPrefix = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val items = intent?.getStringArrayListExtra(EXTRA_ITEMS)
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
        val folderUriString = intent?.getStringExtra(EXTRA_FOLDER_URI)
        val folderName = intent?.getStringExtra(EXTRA_FOLDER_NAME) ?: ""

        if (items.isEmpty() || folderUriString.isNullOrBlank()) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        startForeground(NOTIFICATION_ID, buildNotification("Starte ${items.size} Download(s) ...", ongoing = true))

        scope.launch {
            val folderUri = Uri.parse(folderUriString)
            val failures = mutableListOf<String>()
            var processed = 0
            try {
                items.forEachIndexed { index, item ->
                    progressPrefix = "(${index + 1}/${items.size}) "
                    try {
                        val url = resolveUrl(item)
                        if (url == null) {
                            failures += "$item (nicht gefunden)"
                            return@forEachIndexed
                        }
                        runDownload(url, folderUri, folderName)
                        processed++
                    } catch (e: Exception) {
                        failures += "$item (${e.message ?: e.javaClass.simpleName})"
                    }
                }
                val summary = "Fertig: $processed von ${items.size} verarbeitet" +
                    if (failures.isEmpty()) "" else ". Nicht geladen: " + failures.joinToString("; ")
                progressPrefix = ""
                notify(summary, ongoing = false)
            } catch (e: Exception) {
                notify("Fehler: ${e.message ?: e.javaClass.simpleName}", ongoing = false)
            } finally {
                stopForeground(STOP_FOREGROUND_DETACH)
                stopSelf(startId)
            }
        }

        return START_NOT_STICKY
    }

    /** A YouTube link is used as is; anything else is treated as a song name and searched on YouTube. */
    private fun resolveUrl(item: String): String? {
        if (item.contains("youtube.com", ignoreCase = true) || item.contains("youtu.be", ignoreCase = true)) {
            return if (item.startsWith("http", ignoreCase = true)) item else "https://$item"
        }
        notify("Suche: $item", ongoing = true)
        return Extraction.searchFirstStreamUrl(item)
    }

    private fun runDownload(url: String, folderUri: Uri, folderName: String) {
        val tag = System.currentTimeMillis()
        // null = file already exists in the target folder, nothing to do
        val fetched = withRetry { fetchAndDownload(url, folderUri, tag) } ?: return
        val mp3File = File(cacheDir, "ymp3_out_$tag.mp3")

        try {
            notify("Wandle in MP3 um: ${fetched.title}", ongoing = true)
            transcodeToMp3(fetched.rawFile, mp3File)

            notify("Speichere in $folderName ...", ongoing = true)
            saveToFolder(folderUri, mp3File, "${fetched.title}.mp3")

            notify("Fertig: ${fetched.title}.mp3 in $folderName", ongoing = false)
        } finally {
            fetched.rawFile.delete()
            mp3File.delete()
        }
    }

    /** Resolves the stream (URLs can expire, so each attempt re-fetches) and downloads it. */
    private fun fetchAndDownload(url: String, folderUri: Uri, tag: Long): Fetched? {
        notify("Suche Audiospur ...", ongoing = true)
        val info = Extraction.fetch(url)
        val audioStream = Extraction.bestAudioStream(info)
        val title = cleanTitle(info.name ?: "audio")

        if (fileExists(folderUri, "$title.mp3")) {
            notify("Schon vorhanden: $title.mp3", ongoing = false)
            return null
        }

        val extension = audioStream.format?.suffix ?: "m4a"
        val rawFile = File(cacheDir, "ymp3_raw_$tag.$extension")
        notify("Lade Audio herunter: $title", ongoing = true)
        downloadTo(audioStream.content, rawFile, title)
        return Fetched(title, rawFile)
    }

    private fun <T> withRetry(block: () -> T): T {
        var attempt = 1
        while (true) {
            try {
                return block()
            } catch (e: IOException) {
                if (attempt >= MAX_ATTEMPTS) throw e
                notify("Verbindungsproblem, neuer Versuch ${attempt + 1} von $MAX_ATTEMPTS ...", ongoing = true)
                Thread.sleep(attempt * 3000L)
                attempt++
            }
        }
    }

    private fun fileExists(folderUri: Uri, fileName: String): Boolean =
        DocumentFile.fromTreeUri(this, folderUri)?.findFile(fileName) != null

    private fun downloadTo(url: String, target: File, title: String) {
        val request = Request.Builder().url(url).build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code} beim Herunterladen")
            }
            val body = response.body ?: throw IOException("Leere Antwort beim Herunterladen")
            val total = body.contentLength()
            body.byteStream().use { input ->
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var copied = 0L
                    var lastPercent = -1
                    var lastNotifyMs = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        copied += read
                        if (total > 0) {
                            val percent = (copied * 100 / total).toInt()
                            val now = System.currentTimeMillis()
                            if (percent != lastPercent && now - lastNotifyMs >= 1000) {
                                lastPercent = percent
                                lastNotifyMs = now
                                notify("Lade Audio herunter: $title ($percent %)", ongoing = true)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun transcodeToMp3(input: File, output: File) {
        val command = "-y -i \"${input.absolutePath}\" -vn -codec:a libmp3lame -b:a 320k \"${output.absolutePath}\""
        val session = FFmpegKit.execute(command)
        if (!ReturnCode.isSuccess(session.returnCode)) {
            throw IllegalStateException("FFmpeg-Fehler (Code ${session.returnCode})")
        }
    }

    private fun saveToFolder(folderUri: Uri, sourceFile: File, fileName: String) {
        val dir = DocumentFile.fromTreeUri(this, folderUri)
            ?: throw IllegalStateException("Zielordner nicht gefunden")
        val target = dir.createFile("audio/mpeg", fileName)
            ?: throw IllegalStateException("Datei konnte im Zielordner nicht angelegt werden")
        val output = contentResolver.openOutputStream(target.uri)
            ?: throw IllegalStateException("Zieldatei konnte nicht geschrieben werden")
        output.use { out ->
            sourceFile.inputStream().use { input -> input.copyTo(out) }
        }
    }

    private fun notify(text: String, ongoing: Boolean) {
        notificationManager.notify(NOTIFICATION_ID, buildNotification(progressPrefix + text, ongoing))
    }

    private fun buildNotification(text: String, ongoing: Boolean): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "Downloads", NotificationManager.IMPORTANCE_LOW
            )
            notificationManager.createNotificationChannel(channel)
        }
    }

    companion object {
        const val EXTRA_ITEMS = "extra_items"
        const val EXTRA_FOLDER_URI = "extra_folder_uri"
        const val EXTRA_FOLDER_NAME = "extra_folder_name"
        private const val CHANNEL_ID = "ymp3_downloads"
        private const val NOTIFICATION_ID = 42
        private const val MAX_ATTEMPTS = 3
    }
}
