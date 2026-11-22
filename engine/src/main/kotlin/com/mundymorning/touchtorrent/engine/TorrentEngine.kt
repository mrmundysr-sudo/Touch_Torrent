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
import org.libtorrent4j.AlertListener
import org.libtorrent4j.Priority
import org.libtorrent4j.alerts.Alert
import org.libtorrent4j.SessionHandle
import org.libtorrent4j.SessionManager
import org.libtorrent4j.SessionParams
import org.libtorrent4j.SettingsPack
import org.libtorrent4j.Sha1Hash
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentInfo
import org.libtorrent4j.TorrentStatus
import org.libtorrent4j.swig.settings_pack
import org.libtorrent4j.swig.torrent_flags_t
import java.io.File

/**
 * Thin wrapper around libtorrent4j. No UI, search or media code belongs here.
 * Milestone 2 slice 2: metadata plus add / pause / resume / remove with polled status.
 * Persistence and background service are separate slices.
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
    )
    private val alertLogger = object : AlertListener {
        override fun types(): IntArray? = null
        override fun alert(alert: Alert<*>) {
            val name = alert.type().toString()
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

    fun start() = synchronized(lock) {
        if (!session.isRunning) {
            log?.invoke("session start begin")
            session.addListener(alertLogger)
            val params = SessionParams()
            if (usePosixDiskIo) params.setPosixDiskIO()
            session.start(params)
            log?.invoke("session start done diskIo=${if (usePosixDiskIo) "posix" else "mmap"}")
            applyLimits()
            applyNetworkPolicy()
        }
        if (pollJob == null) {
            pollJob = scope.launch {
                while (isActive) {
                    publish()
                    delay(1000)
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
    }

    fun pause(infoHash: String) {
        keepSeeding.remove(infoHash)
        withHandle(infoHash) { h ->
            h.unsetFlags(TorrentFlags.AUTO_MANAGED)
            h.pause()
        }
    }

    /** Resuming a completed transfer is the user choosing to seed it, so the stop-on-complete rule leaves it alone. */
    fun resume(infoHash: String) {
        val complete = isComplete(infoHash)
        if (complete) keepSeeding.add(infoHash)
        log?.invoke("resume ${infoHash.take(8)} complete=$complete keepSeeding=${infoHash in keepSeeding}")
        withHandle(infoHash) { h ->
            h.setFlags(TorrentFlags.AUTO_MANAGED)
            h.resume()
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
            log?.invoke("seeding policy: stopped ${hash.take(8)} after completion")
        }
    }

    /** Removes the transfer from the session; downloaded files stay unless [deleteFiles] is true. */
    fun remove(infoHash: String, deleteFiles: Boolean) {
        val handle = session.find(Sha1Hash.parseHex(infoHash)) ?: return
        if (deleteFiles) session.remove(handle, SessionHandle.DELETE_FILES) else session.remove(handle)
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
