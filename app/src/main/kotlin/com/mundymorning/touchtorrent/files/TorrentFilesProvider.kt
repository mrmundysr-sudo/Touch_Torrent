package com.mundymorning.touchtorrent.files

import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import com.mundymorning.touchtorrent.R
import java.io.File
import java.io.FileNotFoundException

/**
 * Shows the Touch Torrent download folder as a location in Android's file picker, so other apps can open or attach
 * downloads without a copy. Nothing outside the download folder is reachable. Deleting or renaming through this
 * provider does not tell the torrent engine, so a torrent whose files are removed this way will show missing files.
 */
class TorrentFilesProvider : DocumentsProvider() {
    private val rootDocId = "root"

    private fun base(): File {
        val ctx = context ?: throw IllegalStateException("No context")
        val dir = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "Touch Torrent")
        dir.mkdirs()
        return dir
    }

    private fun docId(f: File): String {
        val rel = f.relativeTo(base()).path
        return if (rel.isEmpty()) rootDocId else "$rootDocId/$rel"
    }

    private fun fileFor(id: String): File {
        val b = base()
        val rel = id.removePrefix(rootDocId).removePrefix("/")
        val f = if (rel.isEmpty()) b else File(b, rel)
        if (!FileOps.isInside(f, b)) throw SecurityException("Outside the download folder")
        if (!f.exists()) throw FileNotFoundException(id)
        return f
    }

    override fun onCreate(): Boolean = true

    override fun queryRoots(projection: Array<out String>?): Cursor {
        val c = MatrixCursor(projection ?: DEFAULT_ROOT_PROJECTION)
        val b = base()
        c.newRow()
            .add(Root.COLUMN_ROOT_ID, "downloads")
            .add(Root.COLUMN_DOCUMENT_ID, rootDocId)
            .add(Root.COLUMN_TITLE, "Touch Torrent")
            .add(Root.COLUMN_SUMMARY, "Downloads")
            .add(Root.COLUMN_ICON, R.drawable.ic_provider)
            .add(Root.COLUMN_AVAILABLE_BYTES, b.usableSpace)
            .add(Root.COLUMN_FLAGS, Root.FLAG_SUPPORTS_CREATE or Root.FLAG_SUPPORTS_IS_CHILD)
        return c
    }

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
        val c = MatrixCursor(projection ?: DEFAULT_DOCUMENT_PROJECTION)
        include(c, fileFor(documentId))
        return c
    }

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val c = MatrixCursor(projection ?: DEFAULT_DOCUMENT_PROJECTION)
        val parent = fileFor(parentDocumentId)
        parent.listFiles()?.sortedBy { it.name.lowercase() }?.forEach { include(c, it) }
        return c
    }

    override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor =
        ParcelFileDescriptor.open(fileFor(documentId), ParcelFileDescriptor.parseMode(mode))

    override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean = try {
        FileOps.isInside(fileFor(documentId), fileFor(parentDocumentId))
    } catch (_: Exception) {
        false
    }

    override fun getDocumentType(documentId: String): String {
        val f = fileFor(documentId)
        return if (f.isDirectory) Document.MIME_TYPE_DIR else FileOps.mimeOf(f)
    }

    override fun createDocument(parentDocumentId: String, mimeType: String, displayName: String): String {
        val parent = fileFor(parentDocumentId)
        if (!parent.isDirectory) throw FileNotFoundException("Parent is not a folder")
        val safe = displayName.replace('/', '_').ifBlank { "new-file" }
        val target = FileOps.uniqueChild(parent, safe)
        if (mimeType == Document.MIME_TYPE_DIR) {
            if (!target.mkdir()) throw FileNotFoundException("Could not create folder")
        } else {
            if (!target.createNewFile()) throw FileNotFoundException("Could not create file")
        }
        return docId(target)
    }

    override fun deleteDocument(documentId: String) {
        val f = fileFor(documentId)
        if (f == base()) throw SecurityException("Cannot delete the root")
        if (!f.deleteRecursively()) throw FileNotFoundException("Could not delete")
    }

    override fun renameDocument(documentId: String, displayName: String): String? {
        val f = fileFor(documentId)
        if (f == base()) throw SecurityException("Cannot rename the root")
        val err = FileOps.validName(displayName)
        if (err != null) throw FileNotFoundException(err)
        val target = File(f.parentFile, displayName)
        if (target.exists()) throw FileNotFoundException("A file with that name exists")
        if (!f.renameTo(target)) throw FileNotFoundException("Could not rename")
        return docId(target)
    }

    private fun include(c: MatrixCursor, f: File) {
        val isRoot = f == base()
        var flags = 0
        if (f.isDirectory) {
            if (f.canWrite()) flags = flags or Document.FLAG_DIR_SUPPORTS_CREATE
        } else if (f.canWrite()) {
            flags = flags or Document.FLAG_SUPPORTS_WRITE
        }
        if (!isRoot) flags = flags or Document.FLAG_SUPPORTS_DELETE or Document.FLAG_SUPPORTS_RENAME
        c.newRow()
            .add(Document.COLUMN_DOCUMENT_ID, docId(f))
            .add(Document.COLUMN_DISPLAY_NAME, if (isRoot) "Touch Torrent" else f.name)
            .add(Document.COLUMN_SIZE, if (f.isDirectory) null else f.length())
            .add(Document.COLUMN_MIME_TYPE, if (f.isDirectory) Document.MIME_TYPE_DIR else FileOps.mimeOf(f))
            .add(Document.COLUMN_LAST_MODIFIED, f.lastModified())
            .add(Document.COLUMN_FLAGS, flags)
    }

    private companion object {
        val DEFAULT_ROOT_PROJECTION = arrayOf(
            Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID, Root.COLUMN_TITLE, Root.COLUMN_SUMMARY,
            Root.COLUMN_ICON, Root.COLUMN_AVAILABLE_BYTES, Root.COLUMN_FLAGS,
        )
        val DEFAULT_DOCUMENT_PROJECTION = arrayOf(
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_SIZE,
            Document.COLUMN_MIME_TYPE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS,
        )
    }
}
