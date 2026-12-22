package com.ymp3.downloader.ui

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import com.ymp3.downloader.YtDownloadService
import com.ymp3.downloader.ocr.ScreenshotReader
import com.ymp3.downloader.util.FolderStore
import com.ymp3.downloader.util.SavedFolder
import com.ymp3.downloader.util.parseSongLines
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadScreen(sharedTextState: State<String?>, sharedImageState: State<Uri?>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val folderStore = remember { FolderStore(context) }

    var songsText by remember { mutableStateOf("") }
    var folders by remember { mutableStateOf(folderStore.list()) }
    var selectedFolder by remember { mutableStateOf(folders.firstOrNull()) }
    var expanded by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var reading by remember { mutableStateOf(false) }

    fun readScreenshot(uri: Uri) {
        scope.launch {
            reading = true
            statusText = "Lese Screenshot ..."
            try {
                val lines = parseSongLines(ScreenshotReader.readText(context, uri))
                if (lines.isEmpty()) {
                    statusText = "Keine Songnamen im Screenshot erkannt"
                } else {
                    songsText = (listOf(songsText.trimEnd()) + lines)
                        .filter { it.isNotBlank() }
                        .joinToString("\n")
                    statusText = "${lines.size} Zeilen erkannt – prüfen und dann „Alle laden“ tippen"
                }
            } catch (e: Exception) {
                statusText = "Screenshot konnte nicht gelesen werden: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                reading = false
            }
        }
    }

    LaunchedEffect(sharedTextState.value) {
        sharedTextState.value?.let { songsText = it }
    }

    LaunchedEffect(sharedImageState.value) {
        sharedImageState.value?.let { readScreenshot(it) }
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val permissionLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { /* no-op: notification is a nice-to-have, download works either way */ }
        LaunchedEffect(Unit) {
            val granted = ContextCompat.checkSelfPermission(
                context, android.Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                permissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) readScreenshot(uri)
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
            folders = folderStore.list()
            selectedFolder = saved
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("YouTube zu MP3", style = MaterialTheme.typography.headlineSmall)

        OutlinedButton(
            onClick = { imagePicker.launch("image/*") },
            enabled = !reading,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Screenshot einlesen")
        }

        OutlinedTextField(
            value = songsText,
            onValueChange = { songsText = it },
            label = { Text("YouTube-Links oder Songnamen (eine Zeile pro Song)") },
            minLines = 4,
            modifier = Modifier.fillMaxWidth()
        )

        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = it }
        ) {
            OutlinedTextField(
                value = selectedFolder?.name ?: "Ordner wählen",
                onValueChange = {},
                readOnly = true,
                label = { Text("Zielordner") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                modifier = Modifier
                    .menuAnchor()
                    .fillMaxWidth()
            )
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                folders.forEach { folder ->
                    DropdownMenuItem(
                        text = { Text(folder.name) },
                        onClick = {
                            selectedFolder = folder
                            expanded = false
                        }
                    )
                }
                DropdownMenuItem(
                    text = { Text("+ Ordner hinzufügen ...") },
                    onClick = {
                        expanded = false
                        folderPicker.launch(null)
                    }
                )
            }
        }

        Button(
            onClick = {
                val folder = selectedFolder
                val items = songsText.lines().map { it.trim() }.filter { it.isNotEmpty() }
                when {
                    items.isEmpty() -> statusText = "Bitte Links oder Songnamen eingeben"
                    folder == null -> statusText = "Bitte einen Zielordner wählen"
                    else -> {
                        statusText = "${items.size} Einträge werden geladen – Fortschritt siehe Benachrichtigung"
                        val serviceIntent = Intent(context, YtDownloadService::class.java).apply {
                            putStringArrayListExtra(YtDownloadService.EXTRA_ITEMS, ArrayList(items))
                            putExtra(YtDownloadService.EXTRA_FOLDER_URI, folder.uri)
                            putExtra(YtDownloadService.EXTRA_FOLDER_NAME, folder.name)
                        }
                        ContextCompat.startForegroundService(context, serviceIntent)
                    }
                }
            },
            enabled = !reading,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Alle laden")
        }

        statusText?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
