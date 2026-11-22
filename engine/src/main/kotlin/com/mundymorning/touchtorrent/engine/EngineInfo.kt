package com.mundymorning.touchtorrent.engine

import org.libtorrent4j.LibTorrent

/** Smoke check that the libtorrent4j native library loads. Not part of the download engine. */
object EngineInfo {
    /** Returns the native libtorrent version, or a description of why it could not be loaded. */
    fun libtorrentVersion(): String = try {
        LibTorrent.version()
    } catch (t: Throwable) {
        "native library failed to load: ${t.javaClass.simpleName}: ${t.message}"
    }
}
