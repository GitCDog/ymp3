package com.ymp3.downloader

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.documentfile.provider.DocumentFile
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import com.ymp3.downloader.extractor.Extraction
import com.ymp3.downloader.util.OTHER_FOLDER
import com.ymp3.downloader.util.RUSSIAN_FOLDER
import com.ymp3.downloader.util.isRussian
import com.ymp3.downloader.util.musicFiles
import com.ymp3.downloader.util.subfolder
import com.ymp3.downloader.util.cleanTitle
import com.ymp3.downloader.util.fileNameFor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

/**
 * Works through songs of [SongRepository] in two phases: first find the YouTube link of every
 * song, then download all of them at the same time.
 */
class YtDownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val httpClient = OkHttpClient()
    private val runningBatches = AtomicInteger(0)
    private val searchSlots = Semaphore(4)
    // encoding is CPU bound, running all of them at once would only make the phone crawl
    private val encodeSlots = Semaphore(3)
    private lateinit var notificationManager: NotificationManager

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        DownloadHistory.load(this)
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Downloads", NotificationManager.IMPORTANCE_LOW)
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, buildNotification("Starte ...", ongoing = true))
        val ids = intent?.getLongArrayExtra(EXTRA_IDS)?.toList().orEmpty()
        val folder = intent?.getStringExtra(EXTRA_FOLDER_URI)?.let(Uri::parse)

        runningBatches.incrementAndGet()
        scope.launch {
            try {
                if (folder != null) runBatch(ids, folder)
            } finally {
                if (runningBatches.decrementAndGet() == 0) {
                    notificationManager.notify(NOTIFICATION_ID, buildNotification(summary(), ongoing = false))
                    stopForeground(STOP_FOREGROUND_DETACH)
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun runBatch(ids: List<Long>, folder: Uri) = coroutineScope {
        val existing = DocumentFile.fromTreeUri(this@YtDownloadService, folder)
            ?.musicFiles()?.mapNotNull { it.name?.lowercase() }?.toSet().orEmpty()

        // phase 1: all links
        val found = ids.map { id ->
            async { searchSlots.withPermit { findLink(id, existing) } }
        }.awaitAll().filterNotNull()

        // phase 2: all downloads at once
        found.map { id -> async { download(id, folder) } }.awaitAll()
    }

    /** Returns the id if the song still has to be downloaded. */
    private suspend fun findLink(id: Long, existing: Set<String>): Long? {
        val item = SongRepository.get(id) ?: return null
        // songs from a screenshot have a known file name, no need to search if it is there
        if (item.artist.isNotBlank() && "${fileNameFor(item.artist, item.title)}.mp3".lowercase() in existing) {
            DownloadHistory.record(HistoryEntry(item.title, item.artist, System.currentTimeMillis()))
            update(id, Status.EXISTS)
            return null
        }
        update(id, Status.SEARCHING)
        return try {
            val url = retrying { linkFor(item) }
            if (url == null) {
                fail(id, "Auf YouTube nicht gefunden")
                null
            } else if (item.artist.isBlank() && !item.force && DownloadHistory.findUrl(url) != null) {
                // a pasted link to a song that was downloaded before
                val old = DownloadHistory.findUrl(url)!!
                SongRepository.change(id) {
                    it.copy(status = Status.ALREADY, title = old.title, artist = old.artist, loadedOn = old.date)
                }
                refreshNotification()
                null
            } else {
                SongRepository.change(id) { it.copy(status = Status.FOUND, url = url) }
                refreshNotification()
                id
            }
        } catch (e: Exception) {
            fail(id, readable(e))
            null
        }
    }

    private fun linkFor(item: SongItem): String? {
        val text = item.title
        if (item.artist.isBlank() && (text.contains("youtube.com", true) || text.contains("youtu.be", true))) {
            val link = text.substring(text.indexOf("http").coerceAtLeast(0))
            return if (link.startsWith("http", true)) link else "https://$link"
        }
        return Extraction.searchFirstStreamUrl("${item.artist} ${item.title}".trim())
    }

    private suspend fun download(id: Long, folder: Uri) {
        val url = SongRepository.get(id)?.url ?: return
        val raw = File(cacheDir, "ymp3_raw_$id")
        val mp3 = File(cacheDir, "ymp3_out_$id.mp3")
        try {
            update(id, Status.DOWNLOADING)
            // YouTube rejects some stream links at random (HTTP 403), a fresh link usually works
            val (videoTitle, uploader) = retrying {
                val info = Extraction.fetch(url)
                downloadInPieces(Extraction.bestAudioStream(info).content, raw, id)
                (info.name ?: "audio") to info.uploaderName
            }
            val item = SongRepository.get(id) ?: return
            val isLink = item.artist.isBlank() && item.title.contains("youtu", ignoreCase = true)
            val name = when {
                item.artist.isNotBlank() -> fileNameFor(item.artist, item.title)
                else -> cleanTitle(videoTitle)
            }
            // show the real title instead of the pasted link
            if (isLink) SongRepository.change(id) { it.copy(title = name) }

            val subfolder =
                if (isRussian(item.title, item.artist, videoTitle, uploader)) RUSSIAN_FOLDER else OTHER_FOLDER
            update(id, Status.CONVERTING)
            val saved = encodeSlots.withPermit {
                transcodeToMp3(raw, mp3)
                saveToFolder(folder, subfolder, mp3, "$name.mp3")
            }
            val title = if (item.artist.isBlank()) name else item.title
            DownloadHistory.record(HistoryEntry(title, item.artist, System.currentTimeMillis(), url))
            SongRepository.change(id) { it.copy(savedIn = subfolder) }
            update(id, if (saved) Status.DONE else Status.EXISTS)
        } catch (e: Exception) {
            fail(id, readable(e))
        } finally {
            raw.delete()
            mp3.delete()
        }
    }

    private suspend fun <T> retrying(block: () -> T): T {
        var attempt = 1
        while (true) {
            try {
                return block()
            } catch (e: IOException) {
                if (attempt >= MAX_ATTEMPTS) throw e
                delay(attempt * 1000L)
                attempt++
            }
        }
    }

    /** YouTube slows a single large request down to a crawl, small ranges run at full speed. */
    private fun downloadInPieces(url: String, target: File, id: Long) {
        FileOutputStream(target).use { output ->
            var position = 0L
            var total = Long.MAX_VALUE
            while (position < total) {
                val request = Request.Builder().url(url)
                    .header("Range", "bytes=$position-${position + PIECE_SIZE - 1}")
                    .build()
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                    val bytes = response.body?.bytes() ?: throw IOException("Leere Antwort")
                    if (bytes.isEmpty()) throw IOException("Leere Antwort")
                    output.write(bytes)
                    position += bytes.size
                    total = response.header("Content-Range")?.substringAfter('/')?.toLongOrNull()
                        ?: position // server sent the whole file
                }
                val progress = (position.toFloat() / total).coerceIn(0f, 1f)
                SongRepository.change(id) { it.copy(progress = progress) }
            }
        }
    }

    private fun transcodeToMp3(input: File, output: File) {
        val command = "-y -i \"${input.absolutePath}\" -vn -codec:a libmp3lame -b:a 320k \"${output.absolutePath}\""
        val session = FFmpegKit.execute(command)
        if (!ReturnCode.isSuccess(session.returnCode)) {
            throw IllegalStateException("Umwandlung fehlgeschlagen (Code ${session.returnCode})")
        }
    }

    /** Returns false if the file was already there. */
    @Synchronized
    private fun saveToFolder(folder: Uri, subfolder: String, source: File, fileName: String): Boolean {
        val music = DocumentFile.fromTreeUri(this, folder)
            ?: throw IllegalStateException("Zielordner nicht gefunden")
        val dir = music.subfolder(subfolder) ?: music.createDirectory(subfolder)
            ?: throw IllegalStateException("Ordner $subfolder konnte nicht angelegt werden")
        if (dir.findFile(fileName) != null) return false
        val target = dir.createFile("audio/mpeg", fileName)
            ?: throw IllegalStateException("Datei konnte nicht angelegt werden")
        try {
            val output = contentResolver.openOutputStream(target.uri)
                ?: throw IllegalStateException("Datei konnte nicht geschrieben werden")
            output.use { out -> source.inputStream().use { it.copyTo(out) } }
        } catch (e: Exception) {
            target.delete()
            throw e
        }
        return true
    }

    private fun update(id: Long, status: Status) {
        SongRepository.change(id) { it.copy(status = status, progress = 0f, error = null) }
        refreshNotification()
    }

    private fun fail(id: Long, reason: String) {
        SongRepository.change(id) { it.copy(status = Status.FAILED, error = reason) }
        refreshNotification()
    }

    private fun readable(e: Exception): String = when {
        e.message?.contains("403") == true -> "YouTube hat den Download blockiert"
        e is java.net.UnknownHostException -> "Keine Internetverbindung"
        e is IOException -> "Netzwerkfehler: ${e.message}"
        else -> e.message ?: e.javaClass.simpleName
    }

    private fun summary(): String {
        val items = SongRepository.items.value
        val failed = items.count { it.status == Status.FAILED }
        val done = items.count { it.isFinished }
        return if (failed == 0) "Fertig: $done Songs" else "Fertig: $done Songs, $failed fehlgeschlagen"
    }

    private fun refreshNotification() {
        val items = SongRepository.items.value
        val active = items.count { it.isBusy }
        val done = items.count { it.isFinished }
        notificationManager.notify(
            NOTIFICATION_ID, buildNotification("$done fertig, $active laufen", ongoing = true)
        )
    }

    private fun buildNotification(text: String, ongoing: Boolean): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(open)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setOngoing(ongoing)
            .setOnlyAlertOnce(true)
            .setAutoCancel(!ongoing)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    companion object {
        const val EXTRA_IDS = "extra_ids"
        const val EXTRA_FOLDER_URI = "extra_folder_uri"
        private const val CHANNEL_ID = "ymp3_downloads"
        private const val NOTIFICATION_ID = 42
        private const val MAX_ATTEMPTS = 6
        private const val PIECE_SIZE = 512 * 1024L
    }
}
