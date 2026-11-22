package com.mundymorning.touchtorrent

import com.mundymorning.touchtorrent.engine.TorrentEngine

/** One engine per process, shared by the screen and the foreground service. */
object EngineHolder {
    val engine: TorrentEngine by lazy { TorrentEngine() }
}
