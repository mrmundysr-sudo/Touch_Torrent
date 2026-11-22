package com.mundymorning.touchtorrent.engine

enum class TransferState { CHECKING, FETCHING_METADATA, DOWNLOADING, FINISHED, SEEDING, PAUSED, ERROR }

/** Immutable view of one transfer for the UI. Contains no libtorrent types. */
data class TransferSnapshot(
    val infoHash: String,
    val name: String,
    val state: TransferState,
    val progress: Float,
    val downloadRateBytesPerSec: Int,
    val uploadRateBytesPerSec: Int,
    val bytesDone: Long,
    val bytesWanted: Long,
    val peers: Int,
    val seeds: Int,
    val errorMessage: String?,
)

class InsufficientSpaceException(val neededBytes: Long, val availableBytes: Long) :
    Exception("Not enough free space: need $neededBytes bytes, only $availableBytes available")

class StorageUnavailableException(message: String) : Exception(message)
