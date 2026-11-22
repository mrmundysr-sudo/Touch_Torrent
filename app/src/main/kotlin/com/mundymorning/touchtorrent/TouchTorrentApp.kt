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
        EngineHolder.stateDir = java.io.File(filesDir, "transfers")
        val prefs = getSharedPreferences(TEST_PREFS, MODE_PRIVATE)
        EngineHolder.posixDiskIo = prefs.getBoolean(PREF_POSIX, true)
        EngineHolder.tcpOnly = prefs.getBoolean(PREF_TCP_ONLY, false)
        EngineHolder.maxConnections = if (prefs.getBoolean(PREF_MAX8, false)) 8 else 0
        val settings = getSharedPreferences(SETTINGS_PREFS, MODE_PRIVATE)
        EngineHolder.stopOnComplete = settings.getBoolean(PREF_STOP_ON_COMPLETE, true)
        EngineHolder.uploadLimitBytesPerSec = settings.getInt(PREF_UPLOAD_LIMIT_KBPS, 0) * 1000
        NetworkPolicy.start(this)
        handler.postDelayed(heartbeat, 3_000)
    }

    companion object {
        const val SETTINGS_PREFS = "settings"
        const val PREF_STOP_ON_COMPLETE = "stop_on_complete"
        const val PREF_UPLOAD_LIMIT_KBPS = "upload_limit_kbps"
        const val TEST_PREFS = "test_prefs"
        const val PREF_POSIX = "posix_disk_io"
        const val PREF_TCP_ONLY = "tcp_only"
        const val PREF_MAX8 = "max_8_connections"
    }
}
