package com.mundymorning.touchtorrent

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mundymorning.touchtorrent.engine.EngineInfo
import com.mundymorning.touchtorrent.engine.TorrentEngine
import com.mundymorning.touchtorrent.engine.TorrentMetadata
import com.mundymorning.touchtorrent.ui.theme.TouchTorrentTheme
import kotlinx.coroutines.launch

/** Temporary developer screen for verifying metadata retrieval on a device. Replaced by real screens later. */
class MainActivity : ComponentActivity() {
    private val engine = TorrentEngine()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val version = EngineInfo.libtorrentVersion()
        setContent {
            TouchTorrentTheme {
                MetadataScreen(version)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) engine.stop()
    }

    @androidx.compose.runtime.Composable
    private fun MetadataScreen(version: String) {
        val scope = rememberCoroutineScope()
        var magnet by remember { mutableStateOf("") }
        var status by remember { mutableStateOf("Paste a magnet link or open a .torrent file.") }
        var metadata by remember { mutableStateOf<TorrentMetadata?>(null) }

        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch {
                status = "Reading file..."
                metadata = null
                try {
                    val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalArgumentException("Could not open the file")
                    metadata = engine.parseTorrentBytes(bytes)
                    status = "Read torrent metadata."
                } catch (e: Exception) {
                    status = "Error: ${e.message}"
                }
            }
        }

        Column(Modifier.fillMaxSize().padding(24.dp)) {
            Text("Touch Torrent (milestone 2, slice 1)")
            Text("libtorrent: $version")
            OutlinedTextField(
                value = magnet,
                onValueChange = { magnet = it },
                label = { Text("Magnet link") },
                modifier = Modifier.fillMaxWidth(),
            )
            Button(onClick = {
                scope.launch {
                    status = "Fetching metadata from peers (up to 60 s)..."
                    metadata = null
                    try {
                        val result = engine.fetchMagnetMetadata(magnet.trim(), 60, cacheDir.resolve("magnet"))
                        metadata = result
                        status = if (result == null) "No metadata received (no peers, offline, or timeout)." else "Fetched metadata."
                    } catch (e: Exception) {
                        status = "Error: ${e.message}"
                    }
                }
            }) { Text("Fetch metadata") }
            Button(onClick = { picker.launch(arrayOf("*/*")) }) { Text("Open .torrent file") }
            Text(status)
            metadata?.let { m ->
                Text("${m.name}\n${m.infoHash}\n${m.files.size} files, ${m.totalSizeBytes} bytes")
                LazyColumn {
                    items(m.files) { f -> Text("${f.index}: ${f.path} (${f.sizeBytes} B)") }
                }
            }
        }
    }
}
