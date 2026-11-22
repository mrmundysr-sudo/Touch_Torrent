package com.mundymorning.touchtorrent

import com.mundymorning.touchtorrent.engine.TorrentEngine

/** One engine per process, shared by the screen and the foreground service. */
object EngineHolder {
    /** Set by the Application so engine diagnostics reach the event log. */
    @Volatile
    var logger: ((String) -> Unit)? = null

    /** Diagnostic switches, loaded from preferences by the Application before the engine is first used. */
    @Volatile
    var posixDiskIo = false

    @Volatile
    var tcpOnly = false

    @Volatile
    var maxConnections = 0

    @Volatile
    var created = false
        private set

    val engine: TorrentEngine by lazy {
        created = true
        TorrentEngine(posixDiskIo).also {
            it.log = logger
            it.tcpOnly = tcpOnly
            it.maxConnections = maxConnections
        }
    }
}
