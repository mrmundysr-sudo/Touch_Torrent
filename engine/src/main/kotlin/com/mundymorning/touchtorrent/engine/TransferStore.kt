package com.mundymorning.touchtorrent.engine

import java.io.File
import java.util.Properties

/**
 * What the app remembers about one transfer so it can be restored after the app or process restarts.
 * Plain JVM types only; libtorrent's own resume data is stored beside it as a separate file.
 */
data class SavedTransfer(
    val infoHash: String,
    val name: String,
    /** The magnet link when the transfer was started from one; null for .torrent files. */
    val magnet: String?,
    val saveDir: String,
    /** Selected file indexes, or null for all files. */
    val selected: Set<Int>?,
    /** True when the user paused it, or the stop-on-complete rule stopped it. Restored paused. */
    val paused: Boolean,
    /** True when the user resumed a finished transfer on purpose to seed it. */
    val keepSeeding: Boolean,
)

/**
 * Small file-based store, one set of files per transfer in [dir]:
 * `<hash>.properties` (the [SavedTransfer]), `<hash>.torrent` (original torrent bytes, when known) and
 * `<hash>.resume` (libtorrent resume data, which also holds the info dictionary once a magnet's metadata arrived).
 * Writes go to a temporary file first and are renamed, so a crash mid-write never leaves a half-written file.
 */
class TransferStore(private val dir: File) {
    private val lock = Any()

    private fun props(hash: String) = File(dir, "$hash.properties")
    private fun torrent(hash: String) = File(dir, "$hash.torrent")
    private fun resume(hash: String) = File(dir, "$hash.resume")

    fun resumeFile(hash: String): File? = resume(hash).takeIf { it.isFile && it.length() > 0 }
    fun torrentBytes(hash: String): ByteArray? = torrent(hash).takeIf { it.isFile && it.length() > 0 }?.readBytes()

    fun save(t: SavedTransfer) = synchronized(lock) {
        dir.mkdirs()
        val p = Properties()
        p.setProperty("name", t.name)
        t.magnet?.let { p.setProperty("magnet", it) }
        p.setProperty("saveDir", t.saveDir)
        p.setProperty("selected", t.selected?.sorted()?.joinToString(",") ?: "all")
        p.setProperty("paused", t.paused.toString())
        p.setProperty("keepSeeding", t.keepSeeding.toString())
        val tmp = File(dir, "${t.infoHash}.properties.tmp")
        tmp.outputStream().use { p.store(it, null) }
        replace(tmp, props(t.infoHash))
    }

    fun saveTorrentBytes(hash: String, bytes: ByteArray) = synchronized(lock) {
        dir.mkdirs()
        val tmp = File(dir, "$hash.torrent.tmp")
        tmp.writeBytes(bytes)
        replace(tmp, torrent(hash))
    }

    fun saveResumeData(hash: String, bytes: ByteArray) = synchronized(lock) {
        dir.mkdirs()
        val tmp = File(dir, "$hash.resume.tmp")
        tmp.writeBytes(bytes)
        replace(tmp, resume(hash))
    }

    fun delete(hash: String) = synchronized(lock) {
        props(hash).delete()
        torrent(hash).delete()
        resume(hash).delete()
    }

    /** Every readable saved transfer. Unreadable or corrupt entries are skipped (and reported through [onSkipped]). */
    fun loadAll(onSkipped: (String) -> Unit = {}): List<SavedTransfer> = synchronized(lock) {
        val files = dir.listFiles { f -> f.name.endsWith(".properties") } ?: return emptyList()
        files.sortedBy { it.lastModified() }.mapNotNull { f ->
            val hash = f.name.removeSuffix(".properties")
            try {
                val p = Properties()
                f.inputStream().use { p.load(it) }
                val sel = p.getProperty("selected", "all")
                SavedTransfer(
                    infoHash = hash,
                    name = p.getProperty("name", hash),
                    magnet = p.getProperty("magnet"),
                    saveDir = p.getProperty("saveDir") ?: throw IllegalStateException("no saveDir"),
                    selected = if (sel == "all") null else sel.split(",").filter { it.isNotBlank() }.map { it.toInt() }.toSet(),
                    paused = p.getProperty("paused", "false").toBoolean(),
                    keepSeeding = p.getProperty("keepSeeding", "false").toBoolean(),
                )
            } catch (e: Exception) {
                onSkipped("$hash: ${e.message}")
                null
            }
        }
    }

    private fun replace(tmp: File, target: File) {
        if (!tmp.renameTo(target)) {
            target.delete()
            if (!tmp.renameTo(target)) throw java.io.IOException("Could not write ${target.name}")
        }
    }
}
