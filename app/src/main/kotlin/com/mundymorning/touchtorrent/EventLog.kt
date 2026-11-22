package com.mundymorning.touchtorrent

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Persistent engine event log (last 600 lines): libtorrent alerts and per-torrent status changes.
 * Kept separate from [Breadcrumbs] so the periodic heartbeat lines cannot push engine events out.
 */
object EventLog {
    private const val MAX_LINES = 600
    private val lock = Any()
    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
    private val lines = ArrayDeque<String>()
    private var loaded = false
    private var fileLineCount = 0

    private fun file(context: Context) = File(context.filesDir, "engine_events.txt")

    private fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        try {
            file(context).takeIf { it.exists() }?.readLines()?.let { all ->
                fileLineCount = all.size
                lines.addAll(all.takeLast(MAX_LINES))
            }
        } catch (_: Throwable) {
        }
    }

    fun add(context: Context, message: String) {
        synchronized(lock) {
            try {
                ensureLoaded(context)
                val line = "${fmt.format(Date())} $message"
                lines.addLast(line)
                while (lines.size > MAX_LINES) lines.removeFirst()
                // Append one line per event; rewrite the file only now and then to drop old lines.
                file(context).appendText(line + "\n")
                fileLineCount++
                if (fileLineCount > MAX_LINES + 200) {
                    file(context).writeText(lines.joinToString("\n") + "\n")
                    fileLineCount = lines.size
                }
            } catch (_: Throwable) {
            }
        }
    }

    fun tail(context: Context, count: Int): List<String> = synchronized(lock) {
        ensureLoaded(context)
        lines.toList().takeLast(count)
    }

    fun clear(context: Context) {
        synchronized(lock) {
            lines.clear()
            loaded = true
            fileLineCount = 0
            file(context).delete()
        }
    }
}
