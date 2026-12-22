package com.ymp3.downloader.ui

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import com.ymp3.downloader.DownloadHistory
import com.ymp3.downloader.HistoryEntry
import com.ymp3.downloader.SongItem
import com.ymp3.downloader.SongRepository
import com.ymp3.downloader.Status
import com.ymp3.downloader.YtDownloadService
import com.ymp3.downloader.ocr.ScreenshotReader
import com.ymp3.downloader.util.FolderStore
import com.ymp3.downloader.util.SavedFolder
import com.ymp3.downloader.util.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val GREEN = Color(0xFF2E7D32)

/** Where the folder picker opens. */
private val MUSIC_FOLDER: Uri =
    Uri.parse("content://com.android.externalstorage.documents/document/primary%3AMusic")

@Composable
fun DownloadScreen(sharedText: MutableState<String?>, sharedImage: MutableState<Uri?>) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val folderStore = remember { FolderStore(context) }
    val items by SongRepository.items.collectAsState()

    var folder by remember { mutableStateOf(folderStore.list().firstOrNull()) }
    val history by DownloadHistory.entries.collectAsState()
    var tab by remember { mutableStateOf(0) }
    var manual by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var reading by remember { mutableStateOf(false) }
    // ids that wait for the user to pick a folder before they can start
    var waiting by remember { mutableStateOf<List<Long>>(emptyList()) }

    fun start(ids: List<Long>, target: SavedFolder) {
        if (ids.isEmpty()) return
        ids.forEach { id ->
            SongRepository.change(id) { it.copy(status = Status.QUEUED, progress = 0f, error = null, force = it.force || it.status == Status.ALREADY) }
        }
        val intent = Intent(context, YtDownloadService::class.java)
            .putExtra(YtDownloadService.EXTRA_IDS, ids.toLongArray())
            .putExtra(YtDownloadService.EXTRA_FOLDER_URI, target.uri)
        ContextCompat.startForegroundService(context, intent)
        message = null
    }

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        if (treeUri != null) {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            val name = DocumentFile.fromTreeUri(context, treeUri)?.name
                ?: treeUri.lastPathSegment
                ?: "Ordner"
            val saved = SavedFolder(treeUri.toString(), name)
            folderStore.add(saved)
            folder = saved
            start(waiting, saved)
        }
        waiting = emptyList()
    }

    fun load(ids: List<Long>) {
        val target = folder
        if (target == null) {
            waiting = ids
            folderPicker.launch(MUSIC_FOLDER)
        } else {
            start(ids, target)
        }
    }

    // reads the folder into the history, so its songs are marked as already loaded
    suspend fun importFolder() {
        val target = folder ?: return
        withContext(Dispatchers.IO) { DownloadHistory.importFolder(context, Uri.parse(target.uri)) }
        SongRepository.markKnown()
    }

    LaunchedEffect(folder) { importFolder() }

    fun readScreenshot(uri: Uri) {
        tab = 0
        scope.launch {
            reading = true
            message = "Lese Screenshot ..."
            message = try {
                val songs = ScreenshotReader.readSongs(context, uri)
                importFolder()
                val added = SongRepository.add(songs)
                when {
                    songs.isEmpty() -> "Keine Songs im Screenshot erkannt"
                    added == 0 -> "Diese Songs stehen schon in der Liste"
                    else -> {
                        val old = songs.count { DownloadHistory.find(it.title, it.artist) != null }
                        "$added Songs erkannt" + if (old > 0) ", $old davon schon geladen" else ""
                    }
                }
            } catch (e: Exception) {
                "Screenshot konnte nicht gelesen werden: ${e.message ?: e.javaClass.simpleName}"
            }
            reading = false
        }
    }

    // shared content is consumed once, so a rotation does not add it again
    LaunchedEffect(sharedText.value) {
        sharedText.value?.let {
            SongRepository.add(listOf(Song(it.trim(), "")))
            sharedText.value = null
        }
    }
    LaunchedEffect(sharedImage.value) {
        sharedImage.value?.let {
            sharedImage.value = null
            readScreenshot(it)
        }
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val permissionLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { /* the notification is nice to have, downloads work without it */ }
        LaunchedEffect(Unit) {
            val granted = ContextCompat.checkSelfPermission(
                context, android.Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) permissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? -> if (uri != null) readScreenshot(uri) }

    val pending = items.filter { it.selected && !it.isBusy && !it.isFinished }
    val busy = items.count { it.isBusy }
    val done = items.count { it.status == Status.DONE || it.status == Status.EXISTS }
    val already = items.count { it.status == Status.ALREADY }
    val failed = items.count { it.status == Status.FAILED }

    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp)) {
        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Laden") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Verlauf (${history.size})") })
        }
        if (tab == 1) {
            HistoryList(history)
        } else {
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = { imagePicker.launch("image/*") },
            enabled = !reading,
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) { Text("Screenshot wählen", fontSize = 17.sp) }

        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = manual,
                onValueChange = { manual = it },
                placeholder = { Text("oder Song / YouTube-Link") },
                singleLine = true,
                modifier = Modifier.weight(1f).padding(vertical = 8.dp)
            )
            Spacer(Modifier.width(8.dp))
            OutlinedButton(
                enabled = manual.isNotBlank(),
                onClick = {
                    SongRepository.add(listOf(Song(manual.trim(), "")))
                    manual = ""
                    focus.clearFocus() // closes the keyboard, it would cover the load button
                }
            ) { Text("+") }
        }

        message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }

        if (items.isEmpty()) {
            Text(
                "Wähle einen Screenshot deiner Songliste.\nDie Songs erscheinen hier zum Abhaken.",
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(top = 48.dp)
            )
            Spacer(Modifier.weight(1f))
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    buildString {
                        if (already == items.size) {
                            append("Alle schon geladen")
                        } else {
                            append("$done von ${items.size - already} geladen")
                            if (already > 0) append(", $already übersprungen")
                        }
                        if (failed > 0) append(", $failed Fehler")
                    },
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { SongRepository.selectAll(items.any { !it.selected }) }) {
                    Text(if (items.any { !it.selected }) "Alle" else "Keine")
                }
                TextButton(onClick = { SongRepository.clear(); message = null }, enabled = busy == 0) {
                    Text("Leeren")
                }
            }
            LazyColumn(Modifier.weight(1f)) {
                items(items, key = { it.id }) { item ->
                    SongRow(item, onRetry = { load(listOf(item.id)) })
                    HorizontalDivider()
                }
            }
        }

        TextButton(onClick = { folderPicker.launch(MUSIC_FOLDER) }, modifier = Modifier.fillMaxWidth()) {
            Text(
                folder?.let { "Speicherort: ${it.name}/Kiz und /russ  (ändern)" } ?: "Music-Ordner wählen",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Button(
            onClick = { load(pending.map { it.id }) },
            enabled = pending.isNotEmpty() && !reading,
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp).height(56.dp)
        ) {
            Text(
                when {
                    pending.size == 1 -> "1 Song laden"
                    pending.isNotEmpty() -> "${pending.size} Songs laden"
                    busy > 0 -> "Lädt ... ($busy)"
                    done > 0 -> "Alles geladen ✓"
                    else -> "Songs laden"
                },
                fontSize = 18.sp
            )
        }
        }
    }
}

@Composable
private fun SongRow(item: SongItem, onRetry: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (item.isFinished) {
            Mark("✔", if (item.status == Status.ALREADY) Color.Gray else GREEN)
        } else {
            Checkbox(
                checked = item.selected,
                enabled = !item.isBusy,
                onCheckedChange = { checked -> SongRepository.change(item.id) { it.copy(selected = checked) } }
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (item.artist.isNotBlank()) {
                Text(item.artist, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val (label, color) = describe(item)
            if (label.isNotEmpty()) Text(label, color = color, style = MaterialTheme.typography.bodySmall)
            if (item.status == Status.DOWNLOADING) {
                LinearProgressIndicator(progress = { item.progress }, modifier = Modifier.fillMaxWidth())
            } else if (item.status == Status.SEARCHING || item.status == Status.CONVERTING) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
        if (item.status == Status.FAILED || item.status == Status.ALREADY) {
            TextButton(onClick = onRetry) { Text(if (item.status == Status.FAILED) "Nochmal" else "Trotzdem laden") }
        }
    }
}

@Composable
private fun Mark(symbol: String, color: Color) {
    Column(Modifier.size(48.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Text(symbol, color = color, fontSize = 24.sp)
    }
}

@Composable
private fun describe(item: SongItem): Pair<String, Color> {
    val normal = MaterialTheme.colorScheme.onSurfaceVariant
    return when (item.status) {
        Status.READY -> "" to normal
        Status.QUEUED -> "Wartet ..." to normal
        Status.SEARCHING -> "Suche Link ..." to normal
        Status.FOUND -> "Link gefunden" to normal
        Status.DOWNLOADING -> "Lädt ${(item.progress * 100).toInt()} %" to normal
        Status.CONVERTING -> "Wandle in MP3 um ..." to normal
        Status.DONE -> "Geladen → ${item.savedIn}" to GREEN
        Status.EXISTS -> "War schon vorhanden" to GREEN
        Status.ALREADY -> "Schon geladen am ${day(item.loadedOn ?: 0)}" to normal
        Status.FAILED -> "✖ ${item.error}" to MaterialTheme.colorScheme.error
    }
}

private fun day(time: Long): String = SimpleDateFormat("dd.MM.yyyy", Locale.GERMANY).format(Date(time))

@Composable
private fun HistoryList(history: List<HistoryEntry>) {
    if (history.isEmpty()) {
        Text(
            "Noch nichts geladen.",
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 48.dp)
        )
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        items(history) { entry ->
            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Text(entry.title, fontWeight = FontWeight.Bold)
                if (entry.artist.isNotBlank()) Text(entry.artist)
                Text(day(entry.date), style = MaterialTheme.typography.bodySmall)
            }
            HorizontalDivider()
        }
    }
}
