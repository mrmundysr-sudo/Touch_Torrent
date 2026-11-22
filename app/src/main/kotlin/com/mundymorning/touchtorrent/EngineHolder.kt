package com.mundymorning.touchtorrent

import com.mundymorning.touchtorrent.engine.TorrentEngine

/** One engine per process, shared by the screen and the foreground service. */
object EngineHolder {
    /** Set by the Application so engine diagnostics reach the event log. */
    @Volatile
    var logger: ((String) -> Unit)? = null

    @Volatile
    var created = false
        private set

    val engine: TorrentEngine by lazy { created = true; TorrentEngine().also { it.log = logger } }
}
