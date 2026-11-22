package com.mundymorning.touchtorrent

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Persistent engine event log (last 300 lines): libtorrent alerts and per-torrent status changes.
 * Kept separate from [Breadcrumbs] so the periodic heartbeat lines cannot push engine events out.
 */
object EventLog {
    private const val MAX_LINES = 300
    private val lock = Any()
    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
    private val lines = ArrayDeque<String>()
    private var loaded = false

    private fun file(context: Context) = File(context.filesDir, "engine_events.txt")

    private fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        try {
            file(context).takeIf { it.exists() }?.readLines()?.takeLast(MAX_LINES)?.let { lines.addAll(it) }
        } catch (_: Throwable) {
        }
    }

    fun add(context: Context, message: String) {
        synchronized(lock) {
            try {
                ensureLoaded(context)
                lines.addLast("${fmt.format(Date())} $message")
                while (lines.size > MAX_LINES) lines.removeFirst()
                file(context).writeText(lines.joinToString("\n") + "\n")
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
            file(context).delete()
        }
    }
}
