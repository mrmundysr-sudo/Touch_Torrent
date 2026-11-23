package com.mundymorning.touchtorrent.engine

import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.libtorrent4j.AddTorrentParams
import org.libtorrent4j.AlertListener
import org.libtorrent4j.Priority
import org.libtorrent4j.alerts.AddTorrentAlert
import org.libtorrent4j.alerts.Alert
import org.libtorrent4j.alerts.AlertType
import org.libtorrent4j.alerts.MetadataReceivedAlert
import org.libtorrent4j.alerts.SaveResumeDataAlert
import org.libtorrent4j.alerts.TorrentFinishedAlert
import org.libtorrent4j.SessionHandle
import org.libtorrent4j.SessionManager
import org.libtorrent4j.SessionParams
import org.libtorrent4j.SettingsPack
import org.libtorrent4j.Sha1Hash
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.TorrentInfo
import org.libtorrent4j.TorrentStatus
import org.libtorrent4j.Vectors
import org.libtorrent4j.swig.error_code
import org.libtorrent4j.swig.libtorrent
import org.libtorrent4j.swig.settings_pack
import org.libtorrent4j.swig.torrent_flags_t
import java.io.File

/**
 * Thin wrapper around libtorrent4j. No UI, search or media code belongs here.
 * Metadata, add (from a torrent or a magnet link) / pause / resume / remove with polled status, and saved
 * transfers: call [useStateDir] and [restoreSaved] on app start to continue where the last run stopped.
 */
class TorrentEngine(
    /**
     * Use the portable posix disk back-end instead of memory-mapped files; fixed per session.
     * Default is posix: on the owner's Galaxy S26 Ultra (Android 17) the memory-mapped default got the process
     * killed within seconds of the first peer activity (KI-001), while posix completed a multi-GB run.
     */
    val usePosixDiskIo: Boolean = true,
) {
    private val session = SessionManager()
    private val lock = Any()
    /** Optional diagnostic sink; the app wires this to its event log. */
    @Volatile
    var log: ((String) -> Unit)? = null

    private val noisyAlerts = setOf(
        "STATE_UPDATE", "PIECE_FINISHED", "FILE_COMPLETED", "DHT_STATS", "DHT_LOG",
        // DHT chatter floods the log once the DHT works; dhtNodes in the status line shows its health.
        "DHT_OUTGOING_GET_PEERS", "DHT_GET_PEERS", "DHT_REPLY", "DHT_ANNOUNCE",
        // Peer connect/disconnect chatter fills the 600-line log in about 10 s once a swarm is active (KI-007).
        "PEER_CONNECT", "PEER_DISCONNECTED", "PEER_SNUBBED", "PEER_UNSNUBBED", "INCOMING_CONNECTION",
    )
    /** Blocked-peer alerts come in bursts; the first few and then every 25th are logged, with a running count. */
    private val blockedCount = java.util.concurrent.atomic.AtomicInteger()
    private val alertLogger = object : AlertListener {
        override fun types(): IntArray? = null
        override fun alert(alert: Alert<*>) {
            val name = alert.type().toString()
            if (name == "PEER_BLOCKED") {
                val n = blockedCount.incrementAndGet()
                if (n <= 5 || n % 25 == 0) log?.invoke("alert PEER_BLOCKED (#$n): ${alert.message().take(160)}")
                return
            }
            if (name in noisyAlerts || name.startsWith("BLOCK") || name.startsWith("SESSION_STATS")) return
            log?.invoke("alert $name: ${alert.message().take(160)}")
        }
    }

    /** Last status line logged per torrent, so the log only records changes. */
    private val statusLock = Any()
    private val lastStatusLine = HashMap<String, String>()
    private var lastStatusLogMs = 0L

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO +
            CoroutineExceptionHandler { _, t -> _lastError.value = t.stackTraceToString().take(1500) },
    )
    private var pollJob: Job? = null
    private val tracked = LinkedHashSet<String>()

    private val _transfers = MutableStateFlow<List<TransferSnapshot>>(emptyList())
    val transfers: StateFlow<List<TransferSnapshot>> = _transfers

    // ---- Saved transfers (survive app and process restarts) ----
    private var store: TransferStore? = null

    /** Sets the folder for saved transfer records and libtorrent resume data. Call before [restoreSaved]. */
    fun useStateDir(dir: File) {
        store = TransferStore(dir)
    }

    private val savedLock = Any()
    private val saved = HashMap<String, SavedTransfer>()
    private var restored = false

    /** Torrents that must be paused as soon as libtorrent has added them (restored paused or finished ones). */
    private val pendingPause: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    private val _warning = MutableStateFlow<String?>(null)

    /** A problem the user should see that is not a crash, e.g. a magnet whose files turned out not to fit. */
    val warning: StateFlow<String?> = _warning
    fun dismissWarning() { _warning.value = null }

    private val lifecycleListener = object : AlertListener {
        override fun types(): IntArray? = intArrayOf(
            AlertType.ADD_TORRENT.swig(),
            AlertType.SAVE_RESUME_DATA.swig(),
            AlertType.METADATA_RECEIVED.swig(),
            AlertType.TORRENT_FINISHED.swig(),
        )

        override fun alert(alert: Alert<*>) {
            try {
                when (alert.type()) {
                    AlertType.ADD_TORRENT -> onAdded(alert as AddTorrentAlert)
                    AlertType.SAVE_RESUME_DATA -> onResumeData(alert as SaveResumeDataAlert)
                    AlertType.METADATA_RECEIVED -> onMetadata((alert as MetadataReceivedAlert).handle())
                    AlertType.TORRENT_FINISHED -> requestResume((alert as TorrentFinishedAlert).handle())
                    else -> {}
                }
            } catch (t: Throwable) {
                log?.invoke("lifecycle alert failed: ${t.javaClass.simpleName} ${t.message}")
            }
        }
    }

    private fun onAdded(a: AddTorrentAlert) {
        val h = a.handle()
        if (a.error().isError) {
            log?.invoke("add failed: ${a.error().message}")
            return
        }
        if (!h.isValid) return
        val hash = h.infoHash().toString()
        try {
            val trackers = h.trackers().map { it.url() }
            log?.invoke("added ${hash.take(8)}: ${trackers.size} tracker(s) ${trackers.take(3)}, ${h.urlSeeds().size} web seed(s)")
        } catch (t: Throwable) {
            log?.invoke("could not list trackers: ${t.javaClass.simpleName}")
        }
        if (pendingPause.remove(hash)) {
            h.unsetFlags(TorrentFlags.AUTO_MANAGED)
            h.pause()
            log?.invoke("restore: ${hash.take(8)} kept paused")
        }
    }

    private fun onResumeData(a: SaveResumeDataAlert) {
        val hash = a.handle().infoHash().toString()
        if (synchronized(savedLock) { !saved.containsKey(hash) }) return // removed meanwhile
        store?.saveResumeData(hash, AddTorrentParams.writeResumeDataBuf(a.params()))
    }

    /** A magnet link's metadata arrived: remember the real name, save it, and make sure the files fit. */
    private fun onMetadata(h: TorrentHandle) {
        if (!h.isValid) return
        val hash = h.infoHash().toString()
        val ti = h.torrentFile() ?: return
        log?.invoke("metadata received ${hash.take(8)} name='${ti.name()}' files=${ti.numFiles()} total=${ti.totalSize()}")
        val rec = synchronized(savedLock) { saved[hash] } ?: return
        updateSaved(hash) { it.copy(name = ti.name()) }
        requestResume(h)
        if (rec.magnet != null && rec.selected == null) {
            val free = File(rec.saveDir).usableSpace
            if (ti.totalSize() > free) {
                h.unsetFlags(TorrentFlags.AUTO_MANAGED)
                h.pause()
                updateSaved(hash) { it.copy(paused = true) }
                _warning.value = "Not enough free space for ${ti.name()}: it needs ${ti.totalSize()} bytes but only $free " +
                    "bytes are free. The transfer is paused; free some space and resume it, or remove it."
                log?.invoke("magnet ${hash.take(8)} paused: needs ${ti.totalSize()} B, free $free B")
            }
        }
    }

    private fun requestResume(h: TorrentHandle) {
        try {
            if (h.isValid) h.saveResumeData(TorrentHandle.SAVE_INFO_DICT)
        } catch (t: Throwable) {
            log?.invoke("saveResumeData failed: ${t.message}")
        }
    }

    /** Asks libtorrent for fresh resume data; the answers arrive as alerts and are written by [onResumeData]. */
    private fun requestResumeDataForAll(force: Boolean) {
        if (store == null || !session.isRunning) return
        val hashes = synchronized(lock) { tracked.toList() }
        for (hash in hashes) {
            try {
                val h = session.find(Sha1Hash.parseHex(hash)) ?: continue
                if (h.isValid && (force || h.needSaveResumeData())) requestResume(h)
            } catch (_: Throwable) {
            }
        }
    }

    /** Saves resume data for every transfer now (call when the app goes to the background). */
    fun saveState() = requestResumeDataForAll(force = true)

    private fun putSaved(t: SavedTransfer) {
        synchronized(savedLock) { saved[t.infoHash] = t }
        store?.save(t)
    }

    private fun updateSaved(hash: String, change: (SavedTransfer) -> SavedTransfer) {
        val next = synchronized(savedLock) {
            val cur = saved[hash] ?: return
            val n = change(cur)
            if (n == cur) return
            saved[hash] = n
            n
        }
        store?.save(next)
    }

    /**
     * Re-adds every saved transfer. Unfinished ones continue, paused ones (and finished ones that stop on
     * completion) stay paused. Safe to call more than once. Returns how many restored transfers are active
     * (not paused), so the caller knows whether to start the foreground service.
     */
    fun restoreSaved(): Int {
        val s = store ?: return 0
        synchronized(savedLock) {
            if (restored) return 0
            restored = true
        }
        start()
        val items = s.loadAll { log?.invoke("restore: skipped unreadable record $it") }
        var n = 0
        var active = 0
        for (t in items) {
            try {
                restoreOne(s, t)
                n++
                if (!t.paused) active++
            } catch (e: Throwable) {
                log?.invoke("restore failed for ${t.infoHash.take(8)}: ${e.javaClass.simpleName} ${e.message}")
                _warning.value = "Could not restore \"${t.name}\": ${e.message}"
            }
        }
        log?.invoke("restore: $n of ${items.size} saved transfers re-added, $active active")
        return active
    }

    private fun restoreOne(s: TransferStore, t: SavedTransfer) {
        val saveDir = File(t.saveDir)
        saveDir.mkdirs()
        val resumeFile = s.resumeFile(t.infoHash)
        val info: TorrentInfo? = s.torrentBytes(t.infoHash)?.let { TorrentInfo.bdecode(it) }
            ?: resumeFile?.let { infoFromResume(it) }
        synchronized(savedLock) { saved[t.infoHash] = t }
        synchronized(lock) { tracked.add(t.infoHash) }
        if (t.keepSeeding) keepSeeding.add(t.infoHash)
        val flags = if (t.paused) TorrentFlags.PAUSED else torrent_flags_t()
        if (t.paused) pendingPause.add(t.infoHash)
        log?.invoke(
            "restore ${t.infoHash.take(8)} name='${t.name}' paused=${t.paused} keepSeeding=${t.keepSeeding} " +
                "source=${if (info != null && info.isValid) "metadata" else "magnet"} resumeData=${resumeFile != null}",
        )
        if (info != null && info.isValid) {
            val priorities = Array(info.numFiles()) { i ->
                if (t.selected == null || i in t.selected) Priority.DEFAULT else Priority.IGNORE
            }
            session.download(info, saveDir, resumeFile, priorities, null, flags)
        } else if (t.magnet != null) {
            session.download(t.magnet, saveDir, flags)
        } else {
            throw IllegalStateException("no torrent data and no magnet link were saved")
        }
    }

    private fun infoFromResume(file: File): TorrentInfo? = try {
        val ec = error_code()
        val params = libtorrent.read_resume_data_ex(Vectors.bytes2byte_vector(file.readBytes()), ec)
        if (ec.value() != 0) null else AddTorrentParams(params).torrentInfo
    } catch (_: Throwable) {
        null
    }

    fun start() = synchronized(lock) {
        if (!session.isRunning) {
            log?.invoke("session start begin")
            session.addListener(alertLogger)
            session.addListener(lifecycleListener)
            val params = SessionParams()
            if (usePosixDiskIo) params.setPosixDiskIO()
            session.start(params)
            log?.invoke("session start done diskIo=${if (usePosixDiskIo) "posix" else "mmap"}")
            applyLimits()
            applyNetworkPolicy()
        }
        if (pollJob == null) {
            pollJob = scope.launch {
                var ticks = 0
                while (isActive) {
                    publish()
                    delay(1000)
                    if (++ticks % RESUME_SAVE_INTERVAL_S == 0) requestResumeDataForAll(force = false)
                }
            }
        }
    }

    /** Diagnostic switch: disable uTP so peers connect over TCP only. Applies immediately when running. */
    var tcpOnly: Boolean = false
        set(value) {
            field = value
            applyLimits()
        }

    /** Diagnostic switch: cap total peer connections (0 = libtorrent default of 200). */
    var maxConnections: Int = 0
        set(value) {
            field = value
            applyLimits()
        }

    /** Upload rate cap in bytes per second; 0 = unlimited. Applies immediately when running. */
    var uploadLimitBytesPerSec: Int = 0
        set(value) {
            field = value.coerceAtLeast(0)
            applyLimits()
        }

    /** Stop uploading once a transfer completes, unless the user resumed it on purpose (see [keepSeeding]). */
    @Volatile
    var stopOnComplete: Boolean = true

    private val keepSeeding: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    @Volatile
    private var networkAllowed = true
    private val _networkPaused = MutableStateFlow(false)

    /** True while all transfers are held because the current network is not allowed (e.g. wifi-only on mobile data). */
    val networkPaused: StateFlow<Boolean> = _networkPaused

    /** Called by the app when the allowed-network policy changes; pauses or resumes the whole session. */
    fun setNetworkAllowed(allowed: Boolean) {
        networkAllowed = allowed
        _networkPaused.value = !allowed
        applyNetworkPolicy()
    }

    private fun applyNetworkPolicy() {
        if (!session.isRunning) return
        try {
            if (!networkAllowed && !session.isPaused) {
                session.pause()
                log?.invoke("network policy: session paused (network not allowed)")
            } else if (networkAllowed && session.isPaused) {
                session.resume()
                log?.invoke("network policy: session resumed")
            }
        } catch (t: Throwable) {
            _lastError.value = "applyNetworkPolicy failed: " + t.stackTraceToString().take(1500)
        }
    }

    private fun applyLimits() {
        if (!session.isRunning) return
        try {
            val pack = SettingsPack()
            pack.uploadRateLimit(uploadLimitBytesPerSec)
            pack.connectionsLimit(if (maxConnections > 0) maxConnections else 200)
            pack.setBoolean(settings_pack.bool_types.enable_outgoing_utp.swigValue(), !tcpOnly)
            pack.setBoolean(settings_pack.bool_types.enable_incoming_utp.swigValue(), !tcpOnly)
            session.applySettings(pack)
            log?.invoke("limits applied tcpOnly=$tcpOnly maxConnections=${if (maxConnections > 0) maxConnections else 200} uploadLimit=$uploadLimitBytesPerSec B/s")
        } catch (t: Throwable) {
            _lastError.value = "applyLimits failed: " + t.stackTraceToString().take(1500)
        }
    }

    fun stop() = synchronized(lock) {
        pollJob?.cancel()
        pollJob = null
        if (session.isRunning) session.stop()
    }

    val isRunning: Boolean get() = session.isRunning

    /** Parses the bytes of a .torrent file. Throws [IllegalArgumentException] if they are not a valid torrent. */
    fun parseTorrentBytes(bytes: ByteArray): TorrentMetadata {
        val info = try {
            TorrentInfo.bdecode(bytes)
        } catch (e: Exception) {
            throw IllegalArgumentException("Not a valid .torrent file: ${e.message}", e)
        }
        if (!info.isValid) throw IllegalArgumentException("Not a valid .torrent file")
        return info.toMetadata(bytes)
    }

    /**
     * Fetches metadata for a magnet link from the swarm. Blocks up to [timeoutSeconds].
     * Returns null when no peer supplied metadata in time (no peers, offline, or bad link).
     * Throws [IllegalArgumentException] if the link cannot be parsed.
     */
    suspend fun fetchMagnetMetadata(
        magnetUri: String,
        timeoutSeconds: Int,
        tempDir: File,
    ): TorrentMetadata? = withContext(Dispatchers.IO) {
        requireMagnet(magnetUri)
        start()
        tempDir.mkdirs()
        val bytes = session.fetchMagnet(magnetUri, timeoutSeconds, tempDir) ?: return@withContext null
        parseTorrentBytes(bytes)
    }

    /**
     * Starts downloading the files whose indexes are in [selectedFileIndexes] (all files if null) into [saveDir].
     * Checks free space for the selected files first.
     * @throws InsufficientSpaceException, StorageUnavailableException
     */
    fun addTransfer(metadata: TorrentMetadata, saveDir: File, selectedFileIndexes: Set<Int>? = null) {
        start()
        if (!saveDir.isDirectory && !saveDir.mkdirs()) {
            throw StorageUnavailableException("Cannot create download folder: ${saveDir.path}")
        }
        if (!saveDir.canWrite()) throw StorageUnavailableException("Download folder is not writable: ${saveDir.path}")
        val wanted = metadata.files
            .filter { selectedFileIndexes == null || it.index in selectedFileIndexes }
            .sumOf { it.sizeBytes }
        val available = saveDir.usableSpace
        log?.invoke(
            "addTransfer ${metadata.infoHash.take(8)} name='${metadata.name}' files=${metadata.files.size} " +
                "selected=${selectedFileIndexes?.size ?: "all"} wanted=$wanted total=${metadata.totalSizeBytes}",
        )
        if (wanted <= 0L) {
            throw IllegalArgumentException(
                "Nothing to download: the selected files add up to 0 bytes " +
                    "(${metadata.files.size} files listed, ${selectedFileIndexes?.size ?: "all"} selected)",
            )
        }
        if (wanted > available) throw InsufficientSpaceException(wanted, available)

        val info = TorrentInfo.bdecode(metadata.torrentBytes)
        val priorities = Array(info.numFiles()) { i ->
            if (selectedFileIndexes == null || i in selectedFileIndexes) Priority.DEFAULT else Priority.IGNORE
        }
        synchronized(lock) { tracked.add(metadata.infoHash) }
        log?.invoke("download() call, wanted=$wanted available=$available")
        session.download(info, saveDir, null, priorities, null, torrent_flags_t())
        log?.invoke("download() returned")
        store?.saveTorrentBytes(metadata.infoHash, metadata.torrentBytes)
        putSaved(
            SavedTransfer(
                infoHash = metadata.infoHash,
                name = metadata.name,
                magnet = null,
                saveDir = saveDir.absolutePath,
                selected = selectedFileIndexes,
                paused = false,
                keepSeeding = false,
            ),
        )
    }

    /**
     * Adds a magnet link straight to the session: metadata is fetched in the background and then all files
     * download. Returns the info hash. Use [fetchMagnetMetadata] + [addTransfer] instead to choose files first.
     * @throws IllegalArgumentException if the link is invalid or already in the list
     */
    fun addMagnet(magnetUri: String, saveDir: File): String {
        requireMagnet(magnetUri)
        start()
        if (!saveDir.isDirectory && !saveDir.mkdirs()) {
            throw StorageUnavailableException("Cannot create download folder: ${saveDir.path}")
        }
        if (!saveDir.canWrite()) throw StorageUnavailableException("Download folder is not writable: ${saveDir.path}")
        val uri = magnetUri.trim()
        val params = AddTorrentParams.parseMagnetUri(uri)
        val hash = params.infoHashes.best.toString()
        if (synchronized(lock) { hash in tracked }) throw IllegalArgumentException("This torrent is already in the list")
        val name = params.name.ifBlank { hash }
        log?.invoke("addMagnet ${hash.take(8)} name='$name' free=${saveDir.usableSpace}")
        synchronized(lock) { tracked.add(hash) }
        putSaved(SavedTransfer(hash, name, uri, saveDir.absolutePath, null, paused = false, keepSeeding = false))
        session.download(uri, saveDir, torrent_flags_t())
        return hash
    }

    /** Gives a plain-language error when the text is not a magnet link (e.g. a web address was pasted). */
    private fun requireMagnet(text: String) {
        val t = text.trim()
        if (t.isEmpty()) throw IllegalArgumentException("Paste a magnet link first.")
        if (!t.startsWith("magnet:", ignoreCase = true)) {
            val what = if (t.startsWith("http://", true) || t.startsWith("https://", true)) "a web address" else "not a magnet link"
            throw IllegalArgumentException(
                "That is $what, not a magnet link. A magnet link starts with \"magnet:?xt=urn:btih:\". " +
                    "If you have a .torrent file instead, use \"Open .torrent file\".",
            )
        }
    }

    fun pause(infoHash: String) {
        log?.invoke("user: pause ${infoHash.take(8)}")
        keepSeeding.remove(infoHash)
        updateSaved(infoHash) { it.copy(paused = true, keepSeeding = false) }
        withHandle(infoHash) { h ->
            h.unsetFlags(TorrentFlags.AUTO_MANAGED)
            h.pause()
            requestResume(h)
        }
    }

    /** Resuming a completed transfer is the user choosing to seed it, so the stop-on-complete rule leaves it alone. */
    fun resume(infoHash: String) {
        val complete = isComplete(infoHash)
        if (complete) keepSeeding.add(infoHash)
        log?.invoke("resume ${infoHash.take(8)} complete=$complete keepSeeding=${infoHash in keepSeeding}")
        updateSaved(infoHash) { it.copy(paused = false, keepSeeding = complete) }
        withHandle(infoHash) { h ->
            h.setFlags(TorrentFlags.AUTO_MANAGED)
            h.resume()
            // Ask trackers and the DHT for peers again right away instead of waiting for the next
            // scheduled announce (a DHT-only torrent otherwise can sit with no peers for a long time).
            try {
                h.forceReannounce()
                h.forceDHTAnnounce()
                log?.invoke("resume ${infoHash.take(8)}: asked trackers and DHT for peers")
            } catch (t: Throwable) {
                log?.invoke("resume ${infoHash.take(8)}: re-announce failed: ${t.message}")
            }
        }
    }

    fun pauseAll() = synchronized(lock) { tracked.toList() }.forEach { pause(it) }

    /** Resumes unfinished transfers only; completed ones stay stopped until the user resumes them individually. */
    fun resumeAll() = synchronized(lock) { tracked.toList() }.forEach { if (!isComplete(it)) resume(it) }

    private fun isComplete(infoHash: String): Boolean = try {
        val h = session.find(Sha1Hash.parseHex(infoHash))
        h != null && h.isValid && h.status().let { it.totalWanted() > 0 && it.totalWantedDone() >= it.totalWanted() }
    } catch (_: Throwable) {
        false
    }

    private fun enforceSeedingPolicy(hash: String, handle: org.libtorrent4j.TorrentHandle, s: TorrentStatus) {
        if (!stopOnComplete || hash in keepSeeding) return
        val st = s.state()
        val done = st == TorrentStatus.State.SEEDING || st == TorrentStatus.State.FINISHED
        val paused = s.flags().and_(TorrentFlags.PAUSED).non_zero()
        if (done && !paused) {
            handle.unsetFlags(TorrentFlags.AUTO_MANAGED)
            handle.pause()
            updateSaved(hash) { it.copy(paused = true, keepSeeding = false) }
            requestResume(handle)
            log?.invoke("seeding policy: stopped ${hash.take(8)} after completion")
        }
    }

    /** Removes the transfer from the session; downloaded files stay unless [deleteFiles] is true. */
    fun remove(infoHash: String, deleteFiles: Boolean) {
        log?.invoke("user: remove ${infoHash.take(8)} deleteFiles=$deleteFiles")
        synchronized(savedLock) { saved.remove(infoHash) }
        store?.delete(infoHash)
        pendingPause.remove(infoHash)
        val handle = session.find(Sha1Hash.parseHex(infoHash))
        if (handle != null) {
            if (deleteFiles) session.remove(handle, SessionHandle.DELETE_FILES) else session.remove(handle)
        }
        synchronized(lock) { tracked.remove(infoHash) }
        keepSeeding.remove(infoHash)
        publish()
    }

    private fun withHandle(infoHash: String, block: (org.libtorrent4j.TorrentHandle) -> Unit) {
        val handle = session.find(Sha1Hash.parseHex(infoHash)) ?: return
        if (handle.isValid) block(handle)
        publish()
    }

    private val noticeLock = Any()
    private var noPeersSinceMs = 0L
    private val _networkNotice = MutableStateFlow<String?>(null)

    /**
     * Non-null when a transfer has had no peers and the DHT has found no nodes for 30 s. That usually means the
     * network drops UDP (hotel, guest or some corporate wifi), though it can also mean no connection at all.
     */
    val networkNotice: StateFlow<String?> = _networkNotice

    private fun updateNetworkNotice(snaps: List<TransferSnapshot>): Unit = synchronized(noticeLock) {
        val waiting = !_networkPaused.value && snaps.any {
            (it.state == TransferState.DOWNLOADING || it.state == TransferState.FETCHING_METADATA) && it.peers == 0
        }
        val nodes = if (waiting) {
            try { session.dhtNodes() } catch (_: Throwable) { -1L }
        } else {
            -1L
        }
        if (!(waiting && nodes == 0L)) {
            noPeersSinceMs = 0L
            _networkNotice.value = null
            return
        }
        val now = System.currentTimeMillis()
        if (noPeersSinceMs == 0L) noPeersSinceMs = now
        if (now - noPeersSinceMs >= 30_000L && _networkNotice.value == null) {
            log?.invoke("notice: no peers and no DHT nodes for 30 s (network may block UDP)")
            _networkNotice.value =
                "No peers found after 30 s and the DHT cannot reach any nodes. This network may be blocking " +
                    "UDP (common on hotel, guest and some work wifi), or you may be offline. " +
                    "Try another network, or allow mobile data in the settings."
        }
    }

    private fun publish() {
        if (!session.isRunning) return
        val hashes = synchronized(lock) { tracked.toList() }
        val snaps = hashes.mapNotNull { hash ->
            try {
                val handle = session.find(Sha1Hash.parseHex(hash))
                if (handle == null || !handle.isValid) {
                    null
                } else {
                    val status = handle.status()
                    logStatusChange(hash, status)
                    enforceSeedingPolicy(hash, handle, status)
                    status.toSnapshot(hash)
                }
            } catch (t: Exception) {
                _lastError.value = "status poll failed for $hash: " + t.stackTraceToString().take(1500)
                null
            }
        }
        updateNetworkNotice(snaps)
        _transfers.value = snaps
    }

    /**
     * Diagnostic: logs a torrent's connectivity details when they change (at most every 5 s), so a transfer
     * stuck at zero peers shows why (no DHT nodes, no tracker, paused, error...).
     */
    private fun logStatusChange(hash: String, s: TorrentStatus): Unit = synchronized(statusLock) {
        val sink = log ?: return
        val now = System.currentTimeMillis()
        if (now - lastStatusLogMs < 5_000) return
        val dhtNodes = try { session.dhtNodes() } catch (_: Throwable) { -1L }
        val err = s.errorCode()
        val line = "status ${hash.take(8)} state=${s.state()} paused=${s.flags().and_(TorrentFlags.PAUSED).non_zero()} " +
            "conn=${s.numConnections()} peers=${s.numPeers()} seeds=${s.numSeeds()} " +
            "listPeers=${s.listPeers()} listSeeds=${s.listSeeds()} candidates=${s.connectCandidates()} " +
            "trackerAnn=${s.announcingToTrackers()} dhtAnn=${s.announcingToDht()} " +
            "tracker='${s.currentTracker()}' dhtRunning=${session.isDhtRunning} dhtNodes=$dhtNodes " +
            "down=${s.totalDownload()}B up=${s.totalPayloadUpload()}B upRate=${s.uploadPayloadRate()}B/s err=${if (err.isError) err.message else "none"}"
        if (lastStatusLine[hash] == line) return
        lastStatusLine[hash] = line
        lastStatusLogMs = now
        sink(line)
    }

    private fun TorrentStatus.toSnapshot(hash: String): TransferSnapshot {
        val err = errorCode()
        val paused = flags().and_(TorrentFlags.PAUSED).non_zero()
        val state = when {
            err.isError -> TransferState.ERROR
            paused -> if (totalWanted() > 0 && totalWantedDone() >= totalWanted()) TransferState.FINISHED else TransferState.PAUSED
            else -> when (state()) {
                TorrentStatus.State.CHECKING_FILES, TorrentStatus.State.CHECKING_RESUME_DATA -> TransferState.CHECKING
                TorrentStatus.State.DOWNLOADING_METADATA -> TransferState.FETCHING_METADATA
                TorrentStatus.State.DOWNLOADING -> TransferState.DOWNLOADING
                TorrentStatus.State.FINISHED -> TransferState.FINISHED
                TorrentStatus.State.SEEDING -> TransferState.SEEDING
                else -> TransferState.CHECKING
            }
        }
        return TransferSnapshot(
            infoHash = hash,
            name = name(),
            state = state,
            progress = progress(),
            downloadRateBytesPerSec = downloadPayloadRate(),
            uploadRateBytesPerSec = uploadPayloadRate(),
            bytesDone = totalWantedDone(),
            bytesWanted = totalWanted(),
            peers = numPeers(),
            seeds = numSeeds(),
            errorMessage = if (err.isError) err.message else null,
        )
    }

    private companion object {
        /** How often resume data is refreshed while running, in seconds. */
        const val RESUME_SAVE_INTERVAL_S = 30
    }

    private fun TorrentInfo.toMetadata(bytes: ByteArray): TorrentMetadata {
        val storage = files()
        val entries = (0 until numFiles()).map { i ->
            TorrentFileEntry(index = i, path = storage.filePath(i), sizeBytes = storage.fileSize(i))
        }
        return TorrentMetadata(
            infoHash = infoHash().toString(),
            name = name(),
            totalSizeBytes = totalSize(),
            files = entries,
            torrentBytes = bytes,
        )
    }
}
