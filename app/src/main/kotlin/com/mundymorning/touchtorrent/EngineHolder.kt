package com.mundymorning.touchtorrent

import com.mundymorning.touchtorrent.engine.TorrentEngine

/** One engine per process, shared by the screen and the foreground service. */
object EngineHolder {
    /** Set by the Application so engine diagnostics reach the event log. */
    @Volatile
    var logger: ((String) -> Unit)? = null

    /** Diagnostic switches, loaded from preferences by the Application before the engine is first used. */
    @Volatile
    var posixDiskIo = true

    @Volatile
    var tcpOnly = false

    @Volatile
    var maxConnections = 0

    /** Seeding and speed settings, loaded from preferences by the Application. */
    @Volatile
    var stopOnComplete = true

    @Volatile
    var uploadLimitBytesPerSec = 0

    /** Conservative until the first connectivity callback says the network is allowed. */
    @Volatile
    var networkAllowed = false

    /** Folder for saved transfers and resume data, set by the Application. */
    @Volatile
    var stateDir: java.io.File? = null

    @Volatile
    var created = false
        private set

    val engine: TorrentEngine by lazy {
        created = true
        TorrentEngine(posixDiskIo).also {
            it.log = logger
            stateDir?.let { dir -> it.useStateDir(dir) }
            it.tcpOnly = tcpOnly
            it.maxConnections = maxConnections
            it.stopOnComplete = stopOnComplete
            it.uploadLimitBytesPerSec = uploadLimitBytesPerSec
            it.setNetworkAllowed(networkAllowed)
        }
    }
}
