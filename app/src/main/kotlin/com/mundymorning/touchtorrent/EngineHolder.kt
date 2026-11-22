package com.mundymorning.touchtorrent

import com.mundymorning.touchtorrent.engine.TorrentEngine

/** One engine per process, shared by the screen and the foreground service. */
object EngineHolder {
    @Volatile
    var created = false
        private set

    val engine: TorrentEngine by lazy { created = true; TorrentEngine() }
}
