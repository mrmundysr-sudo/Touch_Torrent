package com.mundymorning.touchtorrent.search

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.File
import java.io.IOException
import java.io.StringReader
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import javax.xml.parsers.SAXParserFactory

/** One line of the Academic Torrents catalog. */
data class CatalogEntry(
    val infohash: String,
    val sizeBytes: Long?,
    val category: String,
    val link: String,
    val title: String,
)

/** Reading, saving and searching the catalog. Pure functions on text, so they can be unit tested. */
object CatalogFormat {
    fun isInfoHash(s: String): Boolean = (s.length == 40 && s.all { it in '0'..'9' || it in 'a'..'f' }) ||
        (s.length == 32 && s.all { it in 'a'..'z' || it in '2'..'7' })

    fun parseXml(xml: String): List<CatalogEntry> {
        if (xml.contains("<!DOCTYPE", ignoreCase = true) || xml.contains("<!ENTITY", ignoreCase = true)) {
            throw IOException("The catalog was rejected because it contains a DOCTYPE.")
        }
        val handler = ItemHandler()
        try {
            val factory = SAXParserFactory.newInstance()
            factory.isNamespaceAware = false
            factory.newSAXParser().parse(InputSource(StringReader(xml)), handler)
        } catch (e: Exception) {
            throw IOException("The catalog was not readable.")
        }
        return handler.out
    }

    fun encode(list: List<CatalogEntry>): String {
        fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')
        val sb = StringBuilder()
        list.forEach { e ->
            sb.append(e.infohash).append('\t').append(e.sizeBytes ?: "").append('\t').append(clean(e.category)).append('\t')
                .append(clean(e.link)).append('\t').append(clean(e.title)).append('\n')
        }
        return sb.toString()
    }

    fun decode(text: String): List<CatalogEntry> = text.lineSequence().mapNotNull { line ->
        val p = line.split('\t', limit = 5)
        if (p.size < 5 || !isInfoHash(p[0]) || p[4].isBlank()) null
        else CatalogEntry(p[0], p[1].toLongOrNull(), p[2], p[3], p[4])
    }.toList()

    /** Entries whose title or category contain every search word, in catalog order, at most [limit]. */
    fun search(list: List<CatalogEntry>, query: String, limit: Int): List<CatalogEntry> {
        val words = query.lowercase(Locale.ROOT).split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return list.take(limit)
        return list.asSequence().filter { e ->
            val hay = (e.title + " " + e.category).lowercase(Locale.ROOT)
            words.all { hay.contains(it) }
        }.take(limit).toList()
    }

    private class ItemHandler : DefaultHandler() {
        val out = ArrayList<CatalogEntry>()
        private var inItem = false
        private var field: String? = null
        private val buf = StringBuilder()
        private val values = HashMap<String, String>()

        override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
            if (qName == "item") {
                inItem = true
                values.clear()
                field = null
            } else if (inItem && qName != null) {
                field = qName
                buf.setLength(0)
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            if (inItem && field != null) buf.append(ch, start, length)
        }

        override fun endElement(uri: String?, localName: String?, qName: String?) {
            if (qName == "item") {
                inItem = false
                val hash = values["infohash"]?.trim()?.lowercase(Locale.ROOT)
                val title = values["title"]?.trim()
                if (hash != null && isInfoHash(hash) && !title.isNullOrEmpty()) {
                    out.add(
                        CatalogEntry(
                            infohash = hash,
                            sizeBytes = values["size"]?.trim()?.toLongOrNull(),
                            category = values["category"]?.trim().orEmpty(),
                            link = values["link"]?.trim().orEmpty(),
                            title = title,
                        ),
                    )
                }
            } else if (inItem) {
                val f = field
                if (f != null) values[f] = buf.toString()
                field = null
            }
        }
    }
}

/**
 * Academic Torrents (research data sets). The site documents no search address and recommends downloading its full
 * catalog (https://academictorrents.com/database.xml, about 3 MB) and searching it locally, so that is what this does:
 * the catalog is saved in the app's cache, searched there, and refreshed when it is more than a day old. If a refresh
 * fails the last saved copy is used; without any saved copy the feed of the newest entries is used instead.
 * Off by default.
 */
class AcademicTorrents(private val cacheDir: File) : SearchProvider {
    override val id = "academic-torrents"
    override val name = "Academic Torrents"
    override val url = "academictorrents.com, full catalog about 3 MB, refreshed daily"
    override val supportedCategories: Set<Category> = setOf(Category.All)
    override val enabledByDefault = false
    override val canRefresh = true

    private class Loaded(val entries: List<CatalogEntry>, val note: String?)

    private val mutex = Mutex()
    private val cacheFile get() = File(cacheDir, "academic-torrents-catalog.tsv")

    @Volatile private var memory: List<CatalogEntry>? = null
    @Volatile private var memoryStamp = 0L

    override suspend fun search(query: String, category: Category): List<Torrent> {
        val loaded = load(force = false)
        return CatalogFormat.search(loaded.entries, query, MAX_RESULTS).map { e ->
            Torrent(
                id = "academic-torrents|${e.infohash}",
                name = e.title,
                sizeBytes = e.sizeBytes,
                seeders = null,
                peers = null,
                providerName = name,
                uploadDateEpochSec = null,
                category = null,
                detailsPageUrl = e.link.ifEmpty { null },
                magnetUri = "magnet:?xt=urn:btih:${e.infohash}&dn=${FeedParser.encode(e.title)}",
                torrentFileUrl = null,
                note = listOfNotNull(e.category.ifEmpty { null }, "check the licence of the data before using it", loaded.note)
                    .joinToString(" · "),
            )
        }
    }

    override suspend fun refresh(): String {
        val loaded = load(force = true)
        return loaded.note ?: "Catalog updated: ${loaded.entries.size} entries."
    }

    private suspend fun load(force: Boolean): Loaded = mutex.withLock {
        val f = cacheFile
        val age = if (f.exists()) System.currentTimeMillis() - f.lastModified() else Long.MAX_VALUE
        if (!force && age < MAX_AGE_MS) {
            readCache(f)?.let { return@withLock Loaded(it, null) }
        }
        try {
            val list = CatalogFormat.parseXml(Http.getText(CATALOG_URL, maxBytes = MAX_CATALOG_BYTES))
            if (list.isEmpty()) throw IOException("The catalog held no entries.")
            writeCache(f, list)
            Loaded(list, null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val old = readCache(f)
            if (old != null) {
                val date = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(f.lastModified()))
                Loaded(old, "using the catalog saved on $date because the update failed: ${e.message}")
            } else {
                val recent = CatalogFormat.parseXml(Http.getText(FEED_URL))
                Loaded(recent, "only the newest entries could be searched because the full catalog download failed: ${e.message}")
            }
        }
    }

    private fun readCache(f: File): List<CatalogEntry>? {
        if (!f.exists()) return null
        val cached = memory
        if (cached != null && memoryStamp == f.lastModified()) return cached
        return try {
            CatalogFormat.decode(f.readText()).takeIf { it.isNotEmpty() }?.also {
                memory = it
                memoryStamp = f.lastModified()
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun writeCache(f: File, list: List<CatalogEntry>) {
        f.parentFile?.mkdirs()
        val tmp = File(f.path + ".tmp")
        tmp.writeText(CatalogFormat.encode(list))
        if (!tmp.renameTo(f)) {
            f.delete()
            if (!tmp.renameTo(f)) throw IOException("Could not save the catalog.")
        }
        memory = list
        memoryStamp = f.lastModified()
    }

    private companion object {
        const val CATALOG_URL = "https://academictorrents.com/database.xml"
        const val FEED_URL = "https://academictorrents.com/rss.xml"
        const val MAX_AGE_MS = 24L * 60 * 60 * 1000
        const val MAX_CATALOG_BYTES = 16 * 1024 * 1024
        const val MAX_RESULTS = 1000
    }
}
