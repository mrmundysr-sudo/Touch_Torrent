package com.mundymorning.touchtorrent

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.saveable.rememberSaveable
import com.mundymorning.touchtorrent.files.FilesScreen
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.material3.Checkbox
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mundymorning.touchtorrent.engine.EngineInfo
import com.mundymorning.touchtorrent.engine.InsufficientSpaceException
import com.mundymorning.touchtorrent.engine.TorrentMetadata
import com.mundymorning.touchtorrent.engine.TransferState
import com.mundymorning.touchtorrent.search.AcademicTorrents
import com.mundymorning.touchtorrent.search.Http
import com.mundymorning.touchtorrent.search.UrlRules
import com.mundymorning.touchtorrent.search.RestoredProviders
import com.mundymorning.touchtorrent.search.InternetArchive
import com.mundymorning.touchtorrent.search.Kiwix
import com.mundymorning.touchtorrent.search.SearchManager
import com.mundymorning.touchtorrent.search.SearchModel
import com.mundymorning.touchtorrent.search.SearchScreen
import com.mundymorning.touchtorrent.search.Torrent
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.withContext
import java.io.File
import com.mundymorning.touchtorrent.ui.theme.TouchTorrentTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Temporary developer screen for verifying metadata retrieval on a device. Replaced by real screens later. */
class MainActivity : ComponentActivity() {
    private val engine = EngineHolder.engine

    private var tab by mutableIntStateOf(0)

    /** Handed to the Transfers screen by search results and by open/share intents. */
    private var incomingMagnet by mutableStateOf<String?>(null)
    private var incomingMetadata by mutableStateOf<TorrentMetadata?>(null)
    private var incomingStatus by mutableStateOf<String?>(null)

    /** An http:// torrent link from another app that is waiting for the user's decision (see the warning on Transfers). */
    private var pendingInsecureUri by mutableStateOf<Uri?>(null)

    private val searchModel by lazy {
        SearchModel(
            SearchManager(listOf(InternetArchive(), AcademicTorrents(File(cacheDir, "catalogs")), Kiwix()) + RestoredProviders.all()),
            getSharedPreferences(TouchTorrentApp.SETTINGS_PREFS, Context.MODE_PRIVATE),
        )
    }
    private val notificationLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private val downloadDir get() = File(getExternalFilesDir(null) ?: filesDir, "Touch Torrent")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Breadcrumbs.add(this, "activity create")
        restoreSavedTransfers() // idempotent: only the first call after process start does anything
        val version = EngineInfo.libtorrentVersion()
        setContent {
            TouchTorrentTheme {
                Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                    Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { tab = 0 }) { Text(if (tab == 0) "● Transfers" else "Transfers") }
                        Button(onClick = { tab = 1 }) { Text(if (tab == 1) "● Files" else "Files") }
                        Button(onClick = { tab = 2 }) { Text(if (tab == 2) "● Search" else "Search") }
                    }
                    Box(Modifier.weight(1f)) {
                        // Both screens stay composed so a fetched magnet or typed link survives switching tabs.
                        Box(if (tab == 0) Modifier.fillMaxSize() else Modifier.size(0.dp)) { MetadataScreen(version) }
                        if (tab == 1) FilesScreen(File(getExternalFilesDir(null) ?: filesDir, "Touch Torrent"), engine)
                        if (tab == 2) {
                            val prefs = remember { getSharedPreferences(TouchTorrentApp.SETTINGS_PREFS, Context.MODE_PRIVATE) }
                            SearchScreen(
                                searchModel,
                                prefs,
                                ::startDownloadFromResult,
                                ::chooseFilesForResult,
                                freeBytes = { (getExternalFilesDir(null) ?: filesDir).usableSpace },
                            )
                        }
                    }
                }
            }
        }
        handleIncoming(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncoming(intent)
    }

    private fun requestNotificationsIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun startService() =
        ContextCompat.startForegroundService(this, Intent(this, TorrentService::class.java))

    /** Search result button: downloads all files (magnet link, or the provider's .torrent file). */
    private suspend fun startDownloadFromResult(t: Torrent): String {
        requestNotificationsIfNeeded()
        return try {
            val resolved = RestoredProviders.resolve(t)
            val magnet = resolved.magnetUri
            val fileUrl = resolved.torrentFileUrl
            when {
                magnet != null -> {
                    withContext(Dispatchers.IO) { engine.addMagnet(magnet, downloadDir) }
                }
                fileUrl != null -> {
                    val bytes = Http.getBytes(fileUrl, allowPlainHttp = t.allowPlainHttp)
                    val md = engine.parseTorrentBytes(bytes)
                    withContext(Dispatchers.IO) { engine.addTransfer(md, downloadDir, null) }
                }
                else -> return "This result has no magnet link or torrent file."
            }
            Breadcrumbs.add(this, "search download ${t.id.take(24)}")
            startService()
            "Started: ${t.name}. See the Transfers tab."
        } catch (e: InsufficientSpaceException) {
            "Not enough free space (need ${e.neededBytes} B, have ${e.availableBytes} B)."
        } catch (e: Exception) {
            "Error: ${e.message}"
        }
    }

    /** Search result button: opens the result's file list on the Transfers tab so files can be ticked. */
    private suspend fun chooseFilesForResult(t: Torrent): String {
        return try {
            val resolved = RestoredProviders.resolve(t)
            val fileUrl = resolved.torrentFileUrl
            val magnet = resolved.magnetUri
            when {
                fileUrl != null -> {
                    val md = engine.parseTorrentBytes(Http.getBytes(fileUrl, allowPlainHttp = t.allowPlainHttp))
                    incomingMetadata = md
                    tab = 0
                    "Opened the file list for ${t.name} on the Transfers tab."
                }
                magnet != null -> {
                    incomingMagnet = magnet
                    tab = 0
                    "Magnet link placed on the Transfers tab. Tap Fetch metadata there to see the files."
                }
                else -> "This result has no magnet link or torrent file."
            }
        } catch (e: Exception) {
            "Error: ${e.message}"
        }
    }

    /** Android open/share: magnet links, .torrent files and shared text are handed to the Transfers screen, never auto-started. */
    private fun handleIncoming(intent: Intent?) {
        intent ?: return
        when (intent.action) {
            Intent.ACTION_VIEW -> {
                val data = intent.data ?: return
                Breadcrumbs.add(this, "open intent ${data.scheme}")
                if (data.scheme.equals("magnet", ignoreCase = true)) {
                    incomingMagnet = data.toString()
                    tab = 0
                } else {
                    loadTorrentFromUri(data)
                }
            }
            Intent.ACTION_SEND -> {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
                @Suppress("DEPRECATION")
                val stream = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                Breadcrumbs.add(this, "share intent text=${text != null} stream=${stream != null}")
                when {
                    text != null && text.startsWith("magnet:", ignoreCase = true) -> {
                        incomingMagnet = text
                        tab = 0
                    }
                    stream != null -> loadTorrentFromUri(stream)
                    else -> {
                        incomingStatus = "The shared text is not a magnet link. A magnet link starts with \"magnet:?xt=urn:btih:\"."
                        tab = 0
                    }
                }
            }
        }
    }

    private fun loadTorrentFromUri(uri: Uri, acceptedHttp: Boolean = false) {
        if (uri.scheme == "http" && !acceptedHttp && !UrlRules.isPrivateHost(uri.host ?: "")) {
            pendingInsecureUri = uri
            tab = 0
            return
        }
        lifecycleScope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) {
                    if (uri.scheme == "http" || uri.scheme == "https") {
                        Http.getBytes(uri.toString(), allowPlainHttp = acceptedHttp)
                    } else {
                        val data = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: throw IllegalArgumentException("Could not open the file")
                        if (data.size > 8_000_000) throw IllegalArgumentException("The file is too large to be a torrent file")
                        data
                    }
                }
                incomingMetadata = engine.parseTorrentBytes(bytes)
            } catch (e: Exception) {
                incomingStatus = "Could not read the torrent file: ${e.message}"
            }
            tab = 0
        }
    }

    /** Re-adds the transfers saved by the last run (off the main thread) and starts the service if any are active. */
    private fun restoreSavedTransfers() {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val active = engine.restoreSaved()
                Breadcrumbs.add(this@MainActivity, "restored active=$active")
                if (active > 0) {
                    ContextCompat.startForegroundService(this@MainActivity, Intent(this@MainActivity, TorrentService::class.java))
                }
            } catch (t: Throwable) {
                EventLog.add(this@MainActivity, "restore crashed: ${t.javaClass.simpleName} ${t.message}")
            }
        }
    }

    override fun onStop() {
        Breadcrumbs.add(this, "activity stop")
        engine.saveState()
        super.onStop()
    }

    override fun onStart() {
        super.onStart()
        Breadcrumbs.add(this, "activity start")
    }

    @androidx.compose.runtime.Composable
    private fun MetadataScreen(version: String) {
        val scope = rememberCoroutineScope()
        var magnet by remember { mutableStateOf("") }
        var status by remember { mutableStateOf("Paste a magnet link or open a .torrent file.") }
        var metadata by remember { mutableStateOf<TorrentMetadata?>(null) }
        val selected = remember { mutableStateMapOf<Int, Boolean>() }
        var selectedFor by remember { mutableStateOf("") }
        val transfers by engine.transfers.collectAsState()
        val engineError by engine.lastError.collectAsState()
        val networkNotice by engine.networkNotice.collectAsState()
        val saveDir = File(getExternalFilesDir(null) ?: filesDir, "Touch Torrent")

        val inMagnet = incomingMagnet
        LaunchedEffect(inMagnet) {
            if (inMagnet != null) {
                magnet = inMagnet
                status = "Magnet link received. Tap Start download (all files) or Fetch metadata (then choose files)."
                incomingMagnet = null
            }
        }
        val inMetadata = incomingMetadata
        LaunchedEffect(inMetadata) {
            if (inMetadata != null) {
                metadata = inMetadata
                status = "Loaded the torrent. Tick the files you want and tap Download selected files."
                incomingMetadata = null
            }
        }
        val inStatus = incomingStatus
        LaunchedEffect(inStatus) {
            if (inStatus != null) {
                status = inStatus
                incomingStatus = null
            }
        }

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

        val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
        val engineWarning by engine.warning.collectAsState()

        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
            Text("Touch Torrent (milestone 2, slice 25: resume asks for peers)")
            Text("libtorrent: $version")
            var crash by remember { mutableStateOf(CrashReporter.read(this@MainActivity)) }
            crash?.let { c ->
                Text("Previous run ended abnormally:\n$c")
                Button(onClick = { CrashReporter.clear(this@MainActivity); crash = null }) { Text("Dismiss") }
            }
            engineError?.let { Text("Engine error: $it") }
            engineWarning?.let {
                Text("Warning: $it")
                Button(onClick = { engine.dismissWarning() }) { Text("Dismiss warning") }
            }
            pendingInsecureUri?.let { u ->
                Text(
                    "Warning: this torrent file would be fetched over an unencrypted connection (http://${u.host}). " +
                        "Anyone on the same network, such as public wifi or your mobile carrier, could see what you are " +
                        "fetching and could change the file. Only continue if you trust this source.",
                )
                Row {
                    Button(onClick = {
                        pendingInsecureUri = null
                        loadTorrentFromUri(u, acceptedHttp = true)
                    }) { Text("Fetch the file anyway") }
                    Button(onClick = {
                        pendingInsecureUri = null
                        status = "Cancelled. Nothing was downloaded."
                    }) { Text("Cancel") }
                }
            }

            // ---- Settings: network, seeding, upload limit ----
            val allowMobile by NetworkPolicy.allowMobile.collectAsState()
            val networkDescription by NetworkPolicy.description.collectAsState()
            val networkPaused by engine.networkPaused.collectAsState()
            val settingsPrefs = remember { getSharedPreferences(TouchTorrentApp.SETTINGS_PREFS, Context.MODE_PRIVATE) }
            var stopOnComplete by remember { mutableStateOf(settingsPrefs.getBoolean(TouchTorrentApp.PREF_STOP_ON_COMPLETE, true)) }
            var uploadLimitText by remember {
                mutableStateOf(settingsPrefs.getInt(TouchTorrentApp.PREF_UPLOAD_LIMIT_KBPS, 0).toString())
            }
            var showMobileWarning by remember { mutableStateOf(false) }
            Text("Settings")
            Text("Connection now: $networkDescription")
            if (networkPaused) Text("Transfers are waiting for wifi. Turn on mobile data below to download on this connection.")
            Row {
                Checkbox(checked = allowMobile, onCheckedChange = {
                    if (it) showMobileWarning = true else NetworkPolicy.setAllowMobile(this@MainActivity, false)
                })
                Text("Allow downloads on mobile data (off = wifi only)")
            }
            if (showMobileWarning) {
                AlertDialog(
                    onDismissRequest = { showMobileWarning = false },
                    title = { Text("Use mobile data?") },
                    text = {
                        Text(
                            "Torrents are often several gigabytes (the Ubuntu ISO alone is about 6.5 GB), and uploading to " +
                                "other people uses data too. This can use up your mobile data plan, slow it down, or cost extra. " +
                                "Allow downloads on mobile data?",
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            NetworkPolicy.setAllowMobile(this@MainActivity, true)
                            showMobileWarning = false
                        }) { Text("Allow mobile data") }
                    },
                    dismissButton = { TextButton(onClick = { showMobileWarning = false }) { Text("Keep wifi only") } },
                )
            }
            Row {
                Checkbox(checked = stopOnComplete, onCheckedChange = {
                    stopOnComplete = it
                    settingsPrefs.edit().putBoolean(TouchTorrentApp.PREF_STOP_ON_COMPLETE, it).apply()
                    EngineHolder.stopOnComplete = it
                    engine.stopOnComplete = it
                })
                Text("Stop uploading when a download completes (tap Resume on a finished transfer to seed it)")
            }
            OutlinedTextField(
                value = uploadLimitText,
                onValueChange = { v ->
                    if (v.length <= 6 && v.all { c -> c.isDigit() }) {
                        uploadLimitText = v
                        val kbps = v.toIntOrNull() ?: 0
                        settingsPrefs.edit().putInt(TouchTorrentApp.PREF_UPLOAD_LIMIT_KBPS, kbps).apply()
                        EngineHolder.uploadLimitBytesPerSec = kbps * 1000
                        engine.uploadLimitBytesPerSec = kbps * 1000
                    }
                },
                label = { Text("Upload limit in kB/s (0 = unlimited)") },
                modifier = Modifier.fillMaxWidth(),
            )

            val testPrefs = remember { getSharedPreferences(TouchTorrentApp.TEST_PREFS, Context.MODE_PRIVATE) }
            var posix by remember { mutableStateOf(testPrefs.getBoolean(TouchTorrentApp.PREF_POSIX, true)) }
            var tcpOnly by remember { mutableStateOf(testPrefs.getBoolean(TouchTorrentApp.PREF_TCP_ONLY, false)) }
            var max8 by remember { mutableStateOf(testPrefs.getBoolean(TouchTorrentApp.PREF_MAX8, false)) }
            Text("Test switches (for isolating the crash). Disk I/O active this run: ${if (engine.usePosixDiskIo) "posix" else "memory-mapped"}")
            Row {
                Checkbox(checked = posix, onCheckedChange = {
                    posix = it
                    testPrefs.edit().putBoolean(TouchTorrentApp.PREF_POSIX, it).apply()
                })
                Text("Posix disk I/O (default; untick = memory-mapped, which crashed on this phone; swipe the app away and reopen to apply)")
            }
            Row {
                Checkbox(checked = tcpOnly, onCheckedChange = {
                    tcpOnly = it
                    testPrefs.edit().putBoolean(TouchTorrentApp.PREF_TCP_ONLY, it).apply()
                    EngineHolder.tcpOnly = it
                    engine.tcpOnly = it
                })
                Text("TCP only (no uTP), applies now")
            }
            Row {
                Checkbox(checked = max8, onCheckedChange = {
                    max8 = it
                    testPrefs.edit().putBoolean(TouchTorrentApp.PREF_MAX8, it).apply()
                    EngineHolder.maxConnections = if (it) 8 else 0
                    engine.maxConnections = if (it) 8 else 0
                })
                Text("Max 8 connections, applies now")
            }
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
            }) { Text("Fetch metadata (then choose files)") }
            Button(onClick = {
                try {
                    if (Build.VERSION.SDK_INT >= 33 &&
                        ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) !=
                        PackageManager.PERMISSION_GRANTED
                    ) {
                        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    val hash = engine.addMagnet(magnet.trim(), saveDir)
                    Breadcrumbs.add(this@MainActivity, "magnet added ${hash.take(8)}")
                    ContextCompat.startForegroundService(this@MainActivity, Intent(this@MainActivity, TorrentService::class.java))
                    magnet = ""
                    status = "Magnet added. It looks for peers, fetches the file list and then downloads ALL files. " +
                        "To pick files first, use \"Fetch metadata\" instead."
                } catch (e: Exception) {
                    status = "Error: ${e.message}"
                }
            }) { Text("Start download (all files)") }
            Button(onClick = { picker.launch(arrayOf("*/*")) }) { Text("Open .torrent file") }
            Text(status)
            metadata?.let { m ->
                // Reset the file checklist whenever a different torrent is loaded (it used to carry over from the last one).
                if (selectedFor != m.infoHash) {
                    selected.clear()
                    m.files.forEach { selected[it.index] = true }
                    selectedFor = m.infoHash
                }
                Text("${m.name}\n${m.infoHash}\n${m.files.size} files, ${m.totalSizeBytes} bytes")
                Button(onClick = {
                    try {
                        if (Build.VERSION.SDK_INT >= 33 &&
                            ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) !=
                            PackageManager.PERMISSION_GRANTED
                        ) {
                            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        val chosen = m.files.map { it.index }.filter { selected[it] ?: true }.toSet()
                        if (chosen.isEmpty()) {
                            status = "No files are ticked. Tick at least one file to download."
                            return@Button
                        }
                        engine.addTransfer(m, saveDir, chosen)
                        Breadcrumbs.add(this@MainActivity, "transfer added ${m.infoHash.take(8)}")
                        ContextCompat.startForegroundService(this@MainActivity, Intent(this@MainActivity, TorrentService::class.java))
                        status = "Started: ${m.name}"
                    } catch (e: InsufficientSpaceException) {
                        status = "Not enough free space (need ${e.neededBytes} B, have ${e.availableBytes} B)."
                    } catch (e: Exception) {
                        status = "Error: ${e.message}"
                    }
                }) { Text("Download selected files") }
                m.files.forEach { f ->
                    Row {
                        Checkbox(
                            checked = selected[f.index] ?: true,
                            onCheckedChange = { selected[f.index] = it },
                        )
                        Text("${f.path} (${f.sizeBytes} B)")
                    }
                }
            }
            networkNotice?.let { Text("Network notice: $it") }
            Text("Transfers (saving to ${saveDir.path})")
            Column {
                transfers.forEach { t ->
                    Column(Modifier.padding(vertical = 8.dp)) {
                        val stateText = if (networkPaused && t.state != TransferState.FINISHED) "WAITING FOR WIFI (mobile data is off in settings)" else t.state.toString()
                        Text("${t.name}\n$stateText ${(t.progress * 100).toInt()}%  down ${t.downloadRateBytesPerSec} B/s  up ${t.uploadRateBytesPerSec} B/s  peers ${t.peers} seeds ${t.seeds}")
                        t.errorMessage?.let { Text("Error: $it") }
                        Row {
                            Button(onClick = { engine.pause(t.infoHash) }) { Text("Pause") }
                            Button(onClick = { engine.resume(t.infoHash) }) { Text("Resume") }
                        }
                        Row {
                            Button(onClick = { engine.remove(t.infoHash, deleteFiles = false) }) { Text("Remove") }
                            Button(onClick = { engine.remove(t.infoHash, deleteFiles = true) }) { Text("Delete files") }
                        }
                    }
                }
            }
            var eventText by remember { mutableStateOf("") }
            LaunchedEffect(Unit) {
                while (true) {
                    eventText = EventLog.tail(this@MainActivity, 60).joinToString("\n")
                    delay(2_000)
                }
            }
            var probeText by remember { mutableStateOf("") }
            var probing by remember { mutableStateOf(false) }
            Button(enabled = !probing, onClick = {
                scope.launch {
                    probing = true
                    probeText = "Running network self-test (about 10 s)..."
                    val lines = try {
                        NetworkProbe.run()
                    } catch (t: Throwable) {
                        listOf("self-test crashed: ${t.javaClass.simpleName} ${t.message}")
                    }
                    lines.forEach { EventLog.add(this@MainActivity, "probe $it") }
                    probeText = lines.joinToString("\n")
                    probing = false
                }
            }) { Text("Network self-test") }
            if (probeText.isNotEmpty()) Text(probeText)
            Text("Engine log (last 60 lines, refreshes every 2 s)")
            Row {
                Button(onClick = {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("Touch Torrent engine log", EventLog.tail(this@MainActivity, 600).joinToString("\n")))
                }) { Text("Copy log") }
                Button(onClick = { EventLog.clear(this@MainActivity); eventText = "" }) { Text("Clear log") }
            }
            Text(eventText.ifEmpty { "(no engine events yet)" })
        }
    }
}
