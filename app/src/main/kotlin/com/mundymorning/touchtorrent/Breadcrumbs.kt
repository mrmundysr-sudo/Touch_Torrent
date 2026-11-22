package com.mundymorning.touchtorrent

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Small persistent event log (last 60 lines) so a silent process death can be reconstructed on the next launch. */
object Breadcrumbs {
    private const val MAX_LINES = 60
    private val lock = Any()
    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    private fun file(context: Context) = File(context.filesDir, "breadcrumbs.txt")

    fun add(context: Context, message: String) {
        synchronized(lock) {
            try {
                val f = file(context)
                val lines = if (f.exists()) f.readLines() else emptyList()
                val updated = (lines + "${fmt.format(Date())} $message").takeLast(MAX_LINES)
                f.writeText(updated.joinToString("\n") + "\n")
            } catch (_: Throwable) {
            }
        }
    }

    fun tail(context: Context, count: Int): List<String> = synchronized(lock) {
        try {
            file(context).takeIf { it.exists() }?.readLines()?.takeLast(count) ?: emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun clear(context: Context) {
        synchronized(lock) { file(context).delete() }
    }
}
