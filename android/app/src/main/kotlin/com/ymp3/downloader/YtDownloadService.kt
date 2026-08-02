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

class YtDownloadService : Service() {

    private val scope = CoroutineScope(Dispatchers.IO)
    private val httpClient = OkHttpClient()
    private lateinit var notificationManager: NotificationManager

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val url = intent?.getStringExtra(EXTRA_URL)
        val folderUriString = intent?.getStringExtra(EXTRA_FOLDER_URI)
        val folderName = intent?.getStringExtra(EXTRA_FOLDER_NAME) ?: ""

        if (url.isNullOrBlank() || folderUriString.isNullOrBlank()) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        startForeground(NOTIFICATION_ID, buildNotification("Lade herunter ...", ongoing = true))

        scope.launch {
            try {
                runDownload(url, Uri.parse(folderUriString), folderName)
            } catch (e: Exception) {
                notify("Fehler: ${e.message ?: e.javaClass.simpleName}", ongoing = false)
            } finally {
                stopForeground(STOP_FOREGROUND_DETACH)
                stopSelf(startId)
            }
        }

        return START_NOT_STICKY
    }

    private fun runDownload(url: String, folderUri: Uri, folderName: String) {
        notify("Suche Audiospur ...", ongoing = true)
        val info = Extraction.fetch(url)
        val audioStream = Extraction.bestAudioStream(info)
        val title = cleanTitle(info.name ?: "audio")

        val tag = System.currentTimeMillis()
        val extension = audioStream.format?.suffix ?: "m4a"
        val rawFile = File(cacheDir, "ymp3_raw_$tag.$extension")
        val mp3File = File(cacheDir, "ymp3_out_$tag.mp3")

        try {
            notify("Lade Audio herunter: $title", ongoing = true)
            downloadTo(audioStream.content, rawFile)

            notify("Wandle in MP3 um: $title", ongoing = true)
            transcodeToMp3(rawFile, mp3File)

            notify("Speichere in $folderName ...", ongoing = true)
            saveToFolder(folderUri, mp3File, "$title.mp3")

            notify("Fertig: $title.mp3 in $folderName", ongoing = false)
        } finally {
            rawFile.delete()
            mp3File.delete()
        }
    }

    private fun downloadTo(url: String, target: File) {
        val request = Request.Builder().url(url).build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("HTTP ${response.code} beim Herunterladen")
            }
            val body = response.body ?: throw IllegalStateException("Leere Antwort beim Herunterladen")
            body.byteStream().use { input ->
                FileOutputStream(target).use { output ->
                    input.copyTo(output)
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
        notificationManager.notify(NOTIFICATION_ID, buildNotification(text, ongoing))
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
        const val EXTRA_URL = "extra_url"
        const val EXTRA_FOLDER_URI = "extra_folder_uri"
        const val EXTRA_FOLDER_NAME = "extra_folder_name"
        private const val CHANNEL_ID = "ymp3_downloads"
        private const val NOTIFICATION_ID = 42
    }
}
