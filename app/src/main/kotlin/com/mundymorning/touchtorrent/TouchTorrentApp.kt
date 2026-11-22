package com.mundymorning.touchtorrent

import android.app.Application
import android.os.Debug
import android.os.Handler
import android.os.Looper

class TouchTorrentApp : Application() {
    private val handler = Handler(Looper.getMainLooper())
    private val heartbeat = object : Runnable {
        override fun run() {
            val nativeMb = Debug.getNativeHeapAllocatedSize() / 1_048_576
            val javaMb = (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / 1_048_576
            val engine = if (EngineHolder.created) {
                val t = EngineHolder.engine.transfers.value
                "transfers=${t.size} " + t.joinToString { "${it.state} ${(it.progress * 100).toInt()}% peers=${it.peers}" }
            } else "engine=not started"
            Breadcrumbs.add(this@TouchTorrentApp, "hb native=${nativeMb}MB java=${javaMb}MB $engine")
            handler.postDelayed(this, 3_000)
        }
    }

    override fun onCreate() {
        super.onCreate()
        CrashReporter.install(this)
        Breadcrumbs.add(this, "process start")
        EngineHolder.logger = { EventLog.add(this, it) }
        val prefs = getSharedPreferences(TEST_PREFS, MODE_PRIVATE)
        EngineHolder.posixDiskIo = prefs.getBoolean(PREF_POSIX, false)
        EngineHolder.tcpOnly = prefs.getBoolean(PREF_TCP_ONLY, false)
        EngineHolder.maxConnections = if (prefs.getBoolean(PREF_MAX8, false)) 8 else 0
        handler.postDelayed(heartbeat, 3_000)
    }

    companion object {
        const val TEST_PREFS = "test_prefs"
        const val PREF_POSIX = "posix_disk_io"
        const val PREF_TCP_ONLY = "tcp_only"
        const val PREF_MAX8 = "max_8_connections"
    }
}
