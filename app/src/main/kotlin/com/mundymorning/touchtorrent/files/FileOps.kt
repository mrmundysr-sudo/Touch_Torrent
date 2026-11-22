package com.mundymorning.touchtorrent.files

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** File operations for the built-in file manager. No UI code; everything here is plain IO. */
object FileOps {
    enum class SortKey { NAME, DATE, SIZE, TYPE }

    /** Progress and cancel handle for one long operation. */
    class Job(@Volatile var total: Long) {
        @Volatile var done: Long = 0L

        @Volatile var cancelled: Boolean = false

        @Volatile var current: String = ""
    }

    class CancelledException : Exception("Cancelled")

    // ---- listing -------------------------------------------------------------------------------------------

    fun sortedChildren(dir: File, showHidden: Boolean, key: SortKey, ascending: Boolean): List<File> {
        val all = dir.listFiles()?.toList() ?: emptyList()
        val visible = if (showHidden) all else all.filterNot { it.name.startsWith(".") }
        val base: Comparator<File> = when (key) {
            SortKey.NAME -> compareBy<File> { it.name.lowercase() }
            SortKey.DATE -> compareBy<File> { it.lastModified() }
            SortKey.SIZE -> compareBy<File> { if (it.isDirectory) 0L else it.length() }
            SortKey.TYPE -> compareBy<File> { it.extension.lowercase() }.thenBy { it.name.lowercase() }
        }
        val ordered = if (ascending) base else base.reversed()
        val foldersFirst = compareByDescending<File> { it.isDirectory }
        return visible.sortedWith(foldersFirst.then(ordered))
    }

    fun search(root: File, query: String, showHidden: Boolean, recursive: Boolean, limit: Int = 500): List<File> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val out = ArrayList<File>()
        val stack = ArrayList<File>()
        stack.add(root)
        while (stack.isNotEmpty() && out.size < limit) {
            val d = stack.removeAt(stack.size - 1)
            val kids = d.listFiles() ?: continue
            for (f in kids.sortedBy { it.name.lowercase() }) {
                if (!showHidden && f.name.startsWith(".")) continue
                if (f.name.lowercase().contains(q)) out.add(f)
                if (recursive && f.isDirectory) stack.add(f)
                if (out.size >= limit) break
            }
        }
        return out
    }

    fun treeSize(f: File): Long =
        if (f.isFile) f.length() else f.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    fun treeCount(f: File): Int =
        if (f.isFile) 1 else f.walkTopDown().count { it != f }

    fun mimeOf(f: File): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "application/octet-stream"

    fun uniqueChild(dir: File, name: String): File {
        val first = File(dir, name)
        if (!first.exists()) return first
        val isDir = first.isDirectory
        val base = if (isDir) name else first.nameWithoutExtension
        val ext = if (isDir || first.extension.isEmpty()) "" else "." + first.extension
        var i = 1
        while (true) {
            val candidate = File(dir, "$base ($i)$ext")
            if (!candidate.exists()) return candidate
            i++
        }
    }

    /** True when [child] is [parent] or lies inside it. */
    fun isInside(child: File, parent: File): Boolean {
        val c = child.canonicalPath
        val p = parent.canonicalPath
        return c == p || c.startsWith(p + File.separator)
    }

    fun validName(name: String): String? = when {
        name.isBlank() -> "Name cannot be empty"
        name.contains('/') || name.contains('\u0000') -> "Name cannot contain /"
        name == "." || name == ".." -> "Invalid name"
        name.length > 200 -> "Name is too long"
        else -> null
    }

    // ---- copy / move / delete ------------------------------------------------------------------------------

    fun copyStream(input: InputStream, output: OutputStream, job: Job) {
        val buf = ByteArray(1 shl 20)
        while (true) {
            if (job.cancelled) throw CancelledException()
            val n = input.read(buf)
            if (n < 0) break
            output.write(buf, 0, n)
            job.done += n
        }
    }

    /** Copies [src] (file or folder) to exactly [target]. */
    fun copyTo(src: File, target: File, job: Job) {
        if (src.isDirectory) {
            if (!target.mkdirs() && !target.isDirectory) throw IOException("Could not create folder ${target.name}")
            src.listFiles()?.forEach { copyTo(it, File(target, it.name), job) }
        } else {
            job.current = src.name
            FileInputStream(src).use { i -> FileOutputStream(target).use { o -> copyStream(i, o, job) } }
            target.setLastModified(src.lastModified())
        }
    }

    /** Copies into [dstDir] under a free name; removes the partial result on failure. Returns the new file. */
    fun copyInto(src: File, dstDir: File, job: Job): File {
        if (src.isDirectory && isInside(dstDir, src)) throw IOException("Cannot copy a folder into itself")
        val target = uniqueChild(dstDir, src.name)
        try {
            copyTo(src, target, job)
        } catch (t: Throwable) {
            target.deleteRecursively()
            throw t
        }
        return target
    }

    /** Moves into [dstDir]. Renames when possible, otherwise copies, checks the size, then deletes the original. */
    fun moveInto(src: File, dstDir: File, job: Job): File {
        if (src.isDirectory && isInside(dstDir, src)) throw IOException("Cannot move a folder into itself")
        val target = uniqueChild(dstDir, src.name)
        val size = treeSize(src)
        if (src.renameTo(target)) {
            job.done += size
            return target
        }
        val before = job.done
        try {
            copyTo(src, target, job)
            if (job.done - before != size || treeSize(target) != size) throw IOException("Size check failed; original kept")
        } catch (t: Throwable) {
            target.deleteRecursively()
            throw t
        }
        if (!src.deleteRecursively()) throw IOException("Copied, but could not delete the original ${src.name}")
        return target
    }

    // ---- zip -----------------------------------------------------------------------------------------------

    fun zip(sources: List<File>, target: File, job: Job) {
        try {
            ZipOutputStream(FileOutputStream(target).buffered()).use { zos ->
                fun add(f: File, path: String) {
                    if (job.cancelled) throw CancelledException()
                    if (f.isDirectory) {
                        zos.putNextEntry(ZipEntry("$path/"))
                        zos.closeEntry()
                        f.listFiles()?.forEach { add(it, "$path/${it.name}") }
                    } else {
                        job.current = f.name
                        zos.putNextEntry(ZipEntry(path))
                        FileInputStream(f).use { copyStream(it, zos, job) }
                        zos.closeEntry()
                    }
                }
                sources.forEach { add(it, it.name) }
            }
        } catch (t: Throwable) {
            target.delete()
            throw t
        }
    }

    /** Extracts into [targetDir]. Refuses entries that would land outside it (zip-slip) and checks free space. */
    fun unzip(zipFile: File, targetDir: File, job: Job) {
        val canonicalTarget = targetDir.canonicalPath
        try {
            ZipFile(zipFile).use { zf ->
                val entries = zf.entries().toList()
                val declared = entries.sumOf { if (it.size > 0) it.size else 0L }
                job.total = declared
                val free = (targetDir.parentFile ?: targetDir).usableSpace
                if (declared > free) throw IOException("Not enough free space to extract")
                targetDir.mkdirs()
                for (e in entries) {
                    if (job.cancelled) throw CancelledException()
                    val out = File(targetDir, e.name)
                    val canon = out.canonicalPath
                    if (canon != canonicalTarget && !canon.startsWith(canonicalTarget + File.separator)) {
                        throw IOException("Blocked unsafe path in zip: ${e.name}")
                    }
                    if (e.isDirectory) {
                        out.mkdirs()
                    } else {
                        out.parentFile?.mkdirs()
                        job.current = out.name
                        zf.getInputStream(e).use { i -> FileOutputStream(out).use { o -> copyStream(i, o, job) } }
                    }
                }
            }
        } catch (t: Throwable) {
            targetDir.deleteRecursively()
            throw t
        }
    }

    // ---- export to Downloads / a picked folder ---------------------------------------------------------------

    val canSaveToDownloads: Boolean get() = Build.VERSION.SDK_INT >= 29

    /** Copies [src] into the public Downloads folder (Android 10+, no permission needed). Folders keep their structure. */
    fun saveToDownloads(context: Context, src: File, parentRel: String, job: Job) {
        if (!canSaveToDownloads) throw IOException("Saving to Downloads needs Android 10 or newer; use Save to folder")
        if (src.isDirectory) {
            val rel = if (parentRel.isEmpty()) src.name else "$parentRel/${src.name}"
            src.listFiles()?.forEach { saveToDownloads(context, it, rel, job) }
            return
        }
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, src.name)
            put(MediaStore.Downloads.MIME_TYPE, mimeOf(src))
            put(MediaStore.Downloads.RELATIVE_PATH, if (parentRel.isEmpty()) "Download" else "Download/$parentRel")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Could not create ${src.name} in Downloads")
        try {
            job.current = src.name
            val out = resolver.openOutputStream(uri) ?: throw IOException("Could not write ${src.name}")
            out.use { o -> FileInputStream(src).use { i -> copyStream(i, o, job) } }
            val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
        } catch (t: Throwable) {
            try {
                resolver.delete(uri, null, null)
            } catch (_: Throwable) {
            }
            throw t
        }
    }

    /** Copies [src] into the folder the user picked with the system folder picker. */
    fun copyToTree(context: Context, src: File, treeUri: Uri, job: Job) {
        val rootDoc = DocumentsContract.buildDocumentUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri))
        copyNode(context, src, rootDoc, job)
    }

    private fun copyNode(context: Context, src: File, parentDoc: Uri, job: Job) {
        val resolver = context.contentResolver
        if (src.isDirectory) {
            val dir = DocumentsContract.createDocument(resolver, parentDoc, DocumentsContract.Document.MIME_TYPE_DIR, src.name)
                ?: throw IOException("Could not create folder ${src.name}")
            src.listFiles()?.forEach { copyNode(context, it, dir, job) }
            return
        }
        val doc = DocumentsContract.createDocument(resolver, parentDoc, mimeOf(src), src.name)
            ?: throw IOException("Could not create ${src.name}")
        try {
            job.current = src.name
            val out = resolver.openOutputStream(doc) ?: throw IOException("Could not write ${src.name}")
            out.use { o -> FileInputStream(src).use { i -> copyStream(i, o, job) } }
        } catch (t: Throwable) {
            try {
                DocumentsContract.deleteDocument(resolver, doc)
            } catch (_: Throwable) {
            }
            throw t
        }
    }

    // ---- import ------------------------------------------------------------------------------------------------

    fun displayName(context: Context, uri: Uri): String? = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    } catch (_: Throwable) {
        null
    }

    fun uriSize(context: Context, uri: Uri): Long = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else 0L
        } ?: 0L
    } catch (_: Throwable) {
        0L
    }

    fun importUri(context: Context, uri: Uri, dir: File, job: Job): File {
        val raw = displayName(context, uri) ?: "imported-file"
        val name = raw.replace('/', '_').ifBlank { "imported-file" }
        val target = uniqueChild(dir, name)
        try {
            val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Could not read $name")
            input.use { i -> FileOutputStream(target).use { o -> copyStream(i, o, job) } }
        } catch (t: Throwable) {
            target.delete()
            throw t
        }
        return target
    }

    // ---- display helpers ---------------------------------------------------------------------------------------

    fun formatSize(bytes: Long): String = when {
        bytes >= 1_000_000_000L -> "%.2f GB".format(bytes / 1_000_000_000.0)
        bytes >= 1_000_000L -> "%.1f MB".format(bytes / 1_000_000.0)
        bytes >= 1_000L -> "%.0f kB".format(bytes / 1_000.0)
        else -> "$bytes B"
    }
}
