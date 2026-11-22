package com.mundymorning.touchtorrent.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.libtorrent4j.SessionManager
import org.libtorrent4j.TorrentInfo
import java.io.File

/**
 * Thin wrapper around libtorrent4j. No UI, search or media code belongs here.
 * Milestone 2 slice 1: session lifecycle and metadata only. Downloading is added in the next slice.
 */
class TorrentEngine {
    private val session = SessionManager()
    private val lock = Any()

    fun start() = synchronized(lock) {
        if (!session.isRunning) session.start()
    }

    fun stop() = synchronized(lock) {
        if (session.isRunning) session.stop()
    }

    val isRunning: Boolean get() = session.isRunning

    /** Parses the bytes of a .torrent file. Throws [IllegalArgumentException] if they are not a valid torrent. */
    fun parseTorrentBytes(bytes: ByteArray): TorrentMetadata {
        val info = try {
            TorrentInfo.bdecode(bytes)
        } catch (e: Exception) {
            throw IllegalArgumentException("Not a valid .torrent file: ${e.message}", e)
        }
        if (!info.isValid) throw IllegalArgumentException("Not a valid .torrent file")
        return info.toMetadata(bytes)
    }

    /**
     * Fetches metadata for a magnet link from the swarm. Blocks up to [timeoutSeconds].
     * Returns null when no peer supplied metadata in time (no peers, offline, or bad link).
     * Throws [IllegalArgumentException] if the link cannot be parsed.
     */
    suspend fun fetchMagnetMetadata(
        magnetUri: String,
        timeoutSeconds: Int,
        tempDir: File,
    ): TorrentMetadata? = withContext(Dispatchers.IO) {
        start()
        tempDir.mkdirs()
        val bytes = session.fetchMagnet(magnetUri, timeoutSeconds, tempDir) ?: return@withContext null
        parseTorrentBytes(bytes)
    }

    private fun TorrentInfo.toMetadata(bytes: ByteArray): TorrentMetadata {
        val storage = files()
        val entries = (0 until numFiles()).map { i ->
            TorrentFileEntry(index = i, path = storage.filePath(i), sizeBytes = storage.fileSize(i))
        }
        return TorrentMetadata(
            infoHash = infoHash().toString(),
            name = name(),
            totalSizeBytes = totalSize(),
            files = entries,
            torrentBytes = bytes,
        )
    }
}
