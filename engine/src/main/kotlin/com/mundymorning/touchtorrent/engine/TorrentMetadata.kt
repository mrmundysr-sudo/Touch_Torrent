package com.mundymorning.touchtorrent.engine

/** One file inside a torrent, as listed by the torrent's own metadata. */
data class TorrentFileEntry(
    val index: Int,
    val path: String,
    val sizeBytes: Long,
)

/**
 * Metadata read from a .torrent file or fetched for a magnet link.
 * File lists always come from torrent metadata, never from any external service.
 */
data class TorrentMetadata(
    val infoHash: String,
    val name: String,
    val totalSizeBytes: Long,
    val files: List<TorrentFileEntry>,
    /** Full .torrent file bytes, kept so the transfer can be started and restored offline. */
    val torrentBytes: ByteArray,
)
