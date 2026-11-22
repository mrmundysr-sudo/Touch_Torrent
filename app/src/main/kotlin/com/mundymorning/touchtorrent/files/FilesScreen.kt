package com.mundymorning.touchtorrent.files

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.mundymorning.touchtorrent.engine.TorrentEngine
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class OpState(val title: String, val job: FileOps.Job)

private class Guard(val names: List<String>, val hashes: List<String>, val proceed: () -> Unit)

private class Entry(val file: File, val info: String)

/**
 * Built-in file manager for the Touch Torrent download folder ([root]). Browse, search, sort, select, open, share,
 * rename, delete, new folder, copy/cut/paste, zip/unzip, import, move or copy out to Downloads or a picked folder,
 * with progress, cancel, and warnings when a change would break a torrent that is still in the app.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FilesScreen(root: File, engine: TorrentEngine) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    LaunchedEffect(root) { root.mkdirs() }

    var currentPath by rememberSaveable { mutableStateOf(root.path) }
    val current: File = remember(currentPath) {
        File(currentPath).takeIf { it.isDirectory && FileOps.isInside(it, root) } ?: root
    }
    var sortKey by remember {
        mutableStateOf(
            runCatching { FileOps.SortKey.valueOf(prefs.getString("files_sort", "NAME") ?: "NAME") }
                .getOrDefault(FileOps.SortKey.NAME),
        )
    }
    var ascending by remember { mutableStateOf(prefs.getBoolean("files_asc", true)) }
    var showHidden by remember { mutableStateOf(prefs.getBoolean("files_hidden", false)) }
    var query by remember { mutableStateOf("") }
    var searchSub by remember { mutableStateOf(true) }
    var refresh by remember { mutableStateOf(0) }
    val selected = remember { mutableStateListOf<String>() }
    var clip by remember { mutableStateOf<List<File>>(emptyList()) }
    var clipCut by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var op by remember { mutableStateOf<OpState?>(null) }
    var tick by remember { mutableStateOf(0) }
    var guard by remember { mutableStateOf<Guard?>(null) }
    var renameTarget by remember { mutableStateOf<File?>(null) }
    var showNewFolder by remember { mutableStateOf(false) }
    var deleteTargets by remember { mutableStateOf<List<File>>(emptyList()) }
    var detailsTarget by remember { mutableStateOf<File?>(null) }
    var pendingTree by remember { mutableStateOf<Pair<List<File>, Boolean>?>(null) }
    val transfers by engine.transfers.collectAsState()

    val entries by produceState(
        emptyList<Entry>(), current.path, refresh, sortKey, ascending, showHidden, query, searchSub,
    ) {
        value = withContext(Dispatchers.IO) {
            val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
            val files = if (query.isBlank()) {
                FileOps.sortedChildren(current, showHidden, sortKey, ascending)
            } else {
                FileOps.search(current, query, showHidden, searchSub)
            }
            files.map { f ->
                val base = if (f.isDirectory) "${f.list()?.size ?: 0} items" else FileOps.formatSize(f.length())
                val where = if (query.isNotBlank() && f.parentFile != current) " · in ${f.parentFile?.name ?: ""}" else ""
                Entry(f, "$base · ${fmt.format(Date(f.lastModified()))}$where")
            }
        }
    }
    val usedBytes by produceState(-1L, refresh) { value = withContext(Dispatchers.IO) { FileOps.treeSize(root) } }

    LaunchedEffect(entries) { selected.retainAll { File(it).exists() } }
    LaunchedEffect(op) {
        while (op != null) {
            tick++
            delay(250)
        }
    }

    // ---- helpers (declared before use) ---------------------------------------------------------------------
    fun go(dir: File) {
        currentPath = dir.path
        query = ""
        selected.clear()
    }

    fun toggle(f: File) {
        if (f.path in selected) selected.remove(f.path) else selected.add(f.path)
    }

    fun savePrefs() {
        prefs.edit().putString("files_sort", sortKey.name).putBoolean("files_asc", ascending)
            .putBoolean("files_hidden", showHidden).apply()
    }

    fun topNameOf(f: File): String? {
        val prefix = root.path + File.separator
        if (!f.path.startsWith(prefix)) return null
        return f.path.substring(prefix.length).substringBefore(File.separatorChar)
    }

    fun transferFor(f: File) = topNameOf(f)?.let { top -> transfers.firstOrNull { it.name == top } }

    fun runOp(title: String, total: Long, onDone: () -> Unit = {}, block: (FileOps.Job) -> String) {
        if (op != null) {
            message = "Another operation is still running"
            return
        }
        val job = FileOps.Job(total)
        op = OpState(title, job)
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    block(job)
                } catch (_: FileOps.CancelledException) {
                    "Cancelled"
                } catch (t: Throwable) {
                    "Failed: ${t.message ?: t.javaClass.simpleName}"
                }
            }
            message = result
            op = null
            onDone()
            selected.clear()
            refresh++
        }
    }

    /** Runs [proceed] now, or after the user agrees to remove the torrents that own [files]. */
    fun guarded(files: List<File>, proceed: () -> Unit) {
        val owners = files.mapNotNull { transferFor(it) }.distinctBy { it.infoHash }
        if (owners.isEmpty()) {
            proceed()
        } else {
            guard = Guard(owners.map { it.name }, owners.map { it.infoHash }, proceed)
        }
    }

    fun uriOf(f: File) = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)

    fun openFile(f: File) {
        try {
            val i = Intent(Intent.ACTION_VIEW).setDataAndType(uriOf(f), FileOps.mimeOf(f))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(i)
        } catch (_: ActivityNotFoundException) {
            message = "No app on this phone can open ${f.name}"
        } catch (t: Throwable) {
            message = "Cannot open: ${t.message}"
        }
    }

    fun shareFiles(files: List<File>) {
        val only = files.filter { it.isFile }
        if (only.isEmpty()) {
            message = "Folders cannot be shared directly. Compress to zip first."
            return
        }
        try {
            val uris = ArrayList(only.map { uriOf(it) })
            val i = if (uris.size == 1) {
                Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0]).setType(FileOps.mimeOf(only[0]))
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris).setType("*/*")
            }
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(Intent.createChooser(i, "Share"))
            if (only.size < files.size) message = "Folders were skipped; only files can be shared."
        } catch (t: Throwable) {
            message = "Cannot share: ${t.message}"
        }
    }

    fun doDelete(files: List<File>) {
        guarded(files) {
            runOp("Deleting", files.size.toLong()) { job ->
                var failed = 0
                for (f in files) {
                    job.current = f.name
                    if (!f.deleteRecursively()) failed++
                    job.done++
                }
                if (failed == 0) "Deleted ${files.size} item(s)" else "Deleted ${files.size - failed}, could not delete $failed"
            }
        }
    }

    fun doPaste() {
        val files = clip
        val cut = clipCut
        val dest = current
        val action = {
            runOp(if (cut) "Moving" else "Copying", 0L, onDone = { if (cut) clip = emptyList() }) { job ->
                job.total = files.sumOf { FileOps.treeSize(it) }
                var n = 0
                for (f in files) {
                    if (!f.exists()) continue
                    if (cut && f.parentFile?.canonicalPath == dest.canonicalPath) continue
                    if (cut) FileOps.moveInto(f, dest, job) else FileOps.copyInto(f, dest, job)
                    n++
                }
                "${if (cut) "Moved" else "Copied"} $n item(s)"
            }
        }
        if (cut) guarded(files, action) else action()
    }

    fun doZip(files: List<File>) {
        val name = if (files.size == 1) files[0].name else "Archive"
        val target = FileOps.uniqueChild(current, "$name.zip")
        runOp("Compressing", 0L) { job ->
            job.total = files.sumOf { FileOps.treeSize(it) }
            FileOps.zip(files, target, job)
            "Created ${target.name}"
        }
    }

    fun doUnzip(f: File) {
        val target = FileOps.uniqueChild(current, f.nameWithoutExtension)
        runOp("Extracting", 0L) { job ->
            FileOps.unzip(f, target, job)
            "Extracted to ${target.name}"
        }
    }

    fun doToDownloads(files: List<File>, move: Boolean) {
        if (!FileOps.canSaveToDownloads) {
            message = "Saving to Downloads needs Android 10 or newer. Use Save to folder instead."
            return
        }
        val action = {
            runOp("Saving to Downloads", 0L) { job ->
                job.total = files.sumOf { FileOps.treeSize(it) }
                files.forEach { FileOps.saveToDownloads(context, it, "", job) }
                if (job.done != job.total) throw IOException("Size mismatch; originals kept")
                if (move) files.forEach { it.deleteRecursively() }
                "${if (move) "Moved" else "Copied"} ${files.size} item(s) to Downloads"
            }
        }
        if (move) guarded(files, action) else action()
    }

    val treeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val p = pendingTree
        pendingTree = null
        if (uri != null && p != null) {
            val files = p.first
            val move = p.second
            val action = {
                runOp("Saving to folder", 0L) { job ->
                    job.total = files.sumOf { FileOps.treeSize(it) }
                    files.forEach { FileOps.copyToTree(context, it, uri, job) }
                    if (job.done != job.total) throw IOException("Size mismatch; originals kept")
                    if (move) files.forEach { it.deleteRecursively() }
                    "${if (move) "Moved" else "Copied"} ${files.size} item(s) to the chosen folder"
                }
            }
            if (move) guarded(files, action) else action()
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            val dest = current
            runOp("Importing", 0L) { job ->
                job.total = uris.sumOf { FileOps.uriSize(context, it) }
                uris.forEach { FileOps.importUri(context, it, dest, job) }
                "Imported ${uris.size} file(s)"
            }
        }
    }

    BackHandler(enabled = selected.isNotEmpty() || query.isNotBlank() || current.canonicalPath != root.canonicalPath) {
        when {
            selected.isNotEmpty() -> selected.clear()
            query.isNotBlank() -> query = ""
            else -> current.parentFile?.let { go(it) }
        }
    }

    // ---- dialogs -----------------------------------------------------------------------------------------------
    guard?.let { g ->
        AlertDialog(
            onDismissRequest = { guard = null },
            title = { Text("Active torrent") },
            text = {
                Text(
                    "These items belong to a torrent in the app: ${g.names.joinToString()}. Continuing removes the torrent " +
                        "from the transfer list (downloaded files stay unless you are deleting them). Continue?",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    g.hashes.forEach { engine.remove(it, deleteFiles = false) }
                    val p = g.proceed
                    guard = null
                    p()
                }) { Text("Remove torrent and continue") }
            },
            dismissButton = { TextButton(onClick = { guard = null }) { Text("Cancel") } },
        )
    }

    renameTarget?.let { f ->
        var name by remember(f) { mutableStateOf(f.name) }
        val error = FileOps.validName(name)
            ?: if (name != f.name && File(f.parentFile, name).exists()) "That name is already used" else null
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename") },
            text = {
                Column {
                    OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Name") })
                    if (error != null) Text(error)
                }
            },
            confirmButton = {
                TextButton(enabled = error == null && name != f.name, onClick = {
                    val parent = f.parentFile
                    val newName = name
                    renameTarget = null
                    guarded(listOf(f)) {
                        val ok = parent != null && f.renameTo(File(parent, newName))
                        message = if (ok) "Renamed to $newName" else "Could not rename ${f.name}"
                        selected.clear()
                        refresh++
                    }
                }) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancel") } },
        )
    }

    if (showNewFolder) {
        var name by remember { mutableStateOf("New folder") }
        val error = FileOps.validName(name) ?: if (File(current, name).exists()) "That name is already used" else null
        AlertDialog(
            onDismissRequest = { showNewFolder = false },
            title = { Text("New folder") },
            text = {
                Column {
                    OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Name") })
                    if (error != null) Text(error)
                }
            },
            confirmButton = {
                TextButton(enabled = error == null, onClick = {
                    val ok = File(current, name).mkdir()
                    message = if (ok) "Created folder $name" else "Could not create the folder"
                    showNewFolder = false
                    refresh++
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showNewFolder = false }) { Text("Cancel") } },
        )
    }

    if (deleteTargets.isNotEmpty()) {
        val targets = deleteTargets
        AlertDialog(
            onDismissRequest = { deleteTargets = emptyList() },
            title = { Text("Delete ${targets.size} item(s)?") },
            text = { Text("This cannot be undone. Folders are deleted with everything inside them.") },
            confirmButton = {
                TextButton(onClick = {
                    deleteTargets = emptyList()
                    doDelete(targets)
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleteTargets = emptyList() }) { Text("Cancel") } },
        )
    }

    detailsTarget?.let { f ->
        val stats by produceState("Calculating...", f) {
            value = withContext(Dispatchers.IO) {
                if (f.isDirectory) {
                    "${FileOps.treeCount(f)} items, ${FileOps.formatSize(FileOps.treeSize(f))}"
                } else {
                    FileOps.formatSize(f.length())
                }
            }
        }
        val owner = transferFor(f)
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        AlertDialog(
            onDismissRequest = { detailsTarget = null },
            title = { Text("Details") },
            text = {
                Column {
                    Text("Name: ${f.name}")
                    Text("Where: ${f.parent?.removePrefix(root.path)?.ifEmpty { "/" } ?: "/"}")
                    Text("Type: ${if (f.isDirectory) "Folder" else FileOps.mimeOf(f)}")
                    Text("Size: $stats")
                    Text("Modified: ${fmt.format(Date(f.lastModified()))}")
                    if (owner != null) Text("Torrent: ${owner.name} (${owner.state}, ${(owner.progress * 100).toInt()}%)")
                }
            },
            confirmButton = { TextButton(onClick = { detailsTarget = null }) { Text("Close") } },
        )
    }

    // ---- screen ----------------------------------------------------------------------------------------------------
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        val crumbs = remember(current.path) {
            val list = ArrayList<File>()
            var f: File? = current
            while (f != null && FileOps.isInside(f, root)) {
                list.add(0, f)
                if (f.canonicalPath == root.canonicalPath) break
                f = f.parentFile
            }
            list
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            crumbs.forEachIndexed { i, f ->
                TextButton(onClick = { go(f) }) { Text(if (i == 0) "Downloads" else f.name) }
                if (i < crumbs.size - 1) Text(">")
            }
        }
        val used = if (usedBytes < 0) "..." else FileOps.formatSize(usedBytes)
        Text(
            "Downloads use $used, ${FileOps.formatSize(root.usableSpace)} free on this phone",
            style = MaterialTheme.typography.bodySmall,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                label = { Text("Search by name") },
                modifier = Modifier.weight(1f),
            )
            Checkbox(checked = searchSub, onCheckedChange = { searchSub = it })
            Text("Subfolders")
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (k in FileOps.SortKey.values()) {
                val label = when (k) {
                    FileOps.SortKey.NAME -> "Name"
                    FileOps.SortKey.DATE -> "Date"
                    FileOps.SortKey.SIZE -> "Size"
                    FileOps.SortKey.TYPE -> "Type"
                }
                TextButton(onClick = {
                    if (sortKey == k) {
                        ascending = !ascending
                    } else {
                        sortKey = k
                        ascending = true
                    }
                    savePrefs()
                }) { Text(label + if (sortKey == k) (if (ascending) " ▲" else " ▼") else "") }
            }
            TextButton(onClick = {
                showHidden = !showHidden
                savePrefs()
            }) { Text(if (showHidden) "Hidden: shown" else "Hidden: off") }
        }

        if (selected.isNotEmpty()) {
            val files = selected.map { File(it) }.filter { it.exists() }
            Text("${files.size} selected")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (files.size == 1 && files[0].isFile) Button(onClick = { openFile(files[0]) }) { Text("Open") }
                Button(onClick = { shareFiles(files) }) { Text("Share") }
                Button(onClick = {
                    clip = files
                    clipCut = false
                    selected.clear()
                    message = "Copied ${files.size} item(s). Open a folder and tap Paste here."
                }) { Text("Copy") }
                Button(onClick = {
                    clip = files
                    clipCut = true
                    selected.clear()
                    message = "Cut ${files.size} item(s). Open a folder and tap Paste here."
                }) { Text("Cut") }
                Button(onClick = { deleteTargets = files }) { Text("Delete") }
                if (files.size == 1) Button(onClick = { renameTarget = files[0] }) { Text("Rename") }
                if (files.size == 1) Button(onClick = { detailsTarget = files[0] }) { Text("Details") }
                Button(onClick = { doZip(files) }) { Text("Compress") }
                if (files.size == 1 && files[0].isFile && files[0].extension.equals("zip", true)) {
                    Button(onClick = { doUnzip(files[0]) }) { Text("Extract") }
                }
                Button(onClick = { doToDownloads(files, false) }) { Text("Copy to Downloads") }
                Button(onClick = { doToDownloads(files, true) }) { Text("Move to Downloads") }
                Button(onClick = {
                    pendingTree = Pair(files, false)
                    treeLauncher.launch(null)
                }) { Text("Copy to folder...") }
                Button(onClick = {
                    pendingTree = Pair(files, true)
                    treeLauncher.launch(null)
                }) { Text("Move to folder...") }
                Button(onClick = { entries.forEach { if (it.file.path !in selected) selected.add(it.file.path) } }) {
                    Text("Select all")
                }
                TextButton(onClick = { selected.clear() }) { Text("Clear selection") }
            }
        } else {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = { showNewFolder = true }) { Text("New folder") }
                Button(onClick = { importLauncher.launch(arrayOf("*/*")) }) { Text("Import files") }
                Button(onClick = { refresh++ }) { Text("Refresh") }
                if (clip.isNotEmpty()) {
                    Button(onClick = { doPaste() }) { Text("Paste here (${clip.size} ${if (clipCut) "cut" else "copied"})") }
                    TextButton(onClick = { clip = emptyList() }) { Text("Clear clipboard") }
                }
            }
        }

        op?.let { o ->
            val shownTick = tick
            val total = o.job.total
            val done = o.job.done
            val fraction = if (total > 0) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Text("${o.title}: ${o.job.current}${if (shownTick < 0) "" else ""}")
                Text("${FileOps.formatSize(done)} of ${FileOps.formatSize(total)}")
                Box(Modifier.fillMaxWidth().height(8.dp).background(Color.LightGray)) {
                    Box(Modifier.fillMaxWidth(fraction).height(8.dp).background(MaterialTheme.colorScheme.primary))
                }
                TextButton(onClick = { o.job.cancelled = true }) { Text("Cancel") }
            }
        }
        if (message.isNotBlank()) Text(message, style = MaterialTheme.typography.bodySmall)

        if (entries.isEmpty()) {
            Text(if (query.isBlank()) "This folder is empty." else "No files match \"$query\".", Modifier.padding(16.dp))
        }
        LazyColumn(Modifier.weight(1f)) {
            items(entries, key = { it.file.path }) { e ->
                val f = e.file
                val owner = transferFor(f)
                val badge = if (owner != null && topNameOf(f) == f.name) " · torrent: ${owner.state.name.lowercase()}" else ""
                FileRow(
                    file = f,
                    subtitle = e.info + badge,
                    selecting = selected.isNotEmpty(),
                    isSelected = f.path in selected,
                    onClick = {
                        when {
                            selected.isNotEmpty() -> toggle(f)
                            f.isDirectory -> go(f)
                            else -> openFile(f)
                        }
                    },
                    onLongClick = { toggle(f) },
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRow(
    file: File,
    subtitle: String,
    selecting: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val bg = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
    Row(
        Modifier.fillMaxWidth().background(bg).combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selecting) Checkbox(checked = isSelected, onCheckedChange = { onClick() })
        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { Thumb(file) }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(file.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Thumb(file: File) {
    val bmp by produceState<ImageBitmap?>(null, file.path, file.lastModified()) {
        value = withContext(Dispatchers.IO) { decodeThumb(file, 96) }
    }
    val shown = bmp
    if (shown != null) {
        Image(bitmap = shown, contentDescription = null, modifier = Modifier.size(40.dp))
    } else {
        Text(iconFor(file))
    }
}

private val imageExts = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")

private fun decodeThumb(f: File, target: Int): ImageBitmap? {
    if (!f.isFile || f.extension.lowercase() !in imageExts || f.length() > 30_000_000L) return null
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= target && bounds.outHeight / (sample * 2) >= target) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeFile(f.path, opts)?.asImageBitmap()
    } catch (_: Throwable) {
        null
    }
}

private fun iconFor(f: File): String {
    if (f.isDirectory) return "📁"
    return when (f.extension.lowercase()) {
        "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic" -> "🖼"
        "mp4", "mkv", "avi", "mov", "webm", "m4v" -> "🎞"
        "mp3", "flac", "wav", "ogg", "m4a", "aac" -> "🎵"
        "zip", "rar", "7z", "tar", "gz" -> "📦"
        "torrent" -> "🧲"
        "iso", "img" -> "💿"
        "apk" -> "🤖"
        else -> "📄"
    }
}
