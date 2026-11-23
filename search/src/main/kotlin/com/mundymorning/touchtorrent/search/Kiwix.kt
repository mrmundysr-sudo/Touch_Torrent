package com.mundymorning.touchtorrent.search

import org.xml.sax.InputSource
import java.io.IOException
import java.io.StringReader
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Kiwix offline knowledge collections (Wikipedia and others, as .zim files). Uses Kiwix's public OPDS catalog and the
 * torrent that Kiwix publishes for each file. Follows Kiwix's published rules for developers: ask only for what is
 * needed (one page of at most [PAGE_SIZE] entries, filtered by language), accept compressed answers (the platform
 * HTTP client does this itself) and keep recent answers instead of asking again. Off by default.
 */
class Kiwix : SearchProvider {
    override val id = "kiwix"
    override val name = "Kiwix — offline knowledge"
    override val url = "library.kiwix.org, .zim files that need a Kiwix reader"
    override val supportedCategories: Set<Category> = setOf(Category.All)
    override val enabledByDefault = false

    private val cache = LinkedHashMap<String, Pair<Long, List<Torrent>>>()

    override suspend fun search(query: String, category: Category): List<Torrent> {
        val key = query.trim().lowercase(Locale.ROOT)
        val now = System.currentTimeMillis()
        synchronized(cache) {
            val hit = cache[key]
            if (hit != null && now - hit.first < CACHE_MS) return hit.second
        }
        val address = ENTRIES + "?q=" + FeedParser.encode(query.trim()) + "&count=" + PAGE_SIZE + languageParam()
        val list = OpdsParser.parse(Http.getText(address, maxBytes = MAX_BYTES), name)
        synchronized(cache) {
            cache[key] = now to list
            while (cache.size > MAX_CACHED) cache.remove(cache.keys.first())
        }
        return list
    }

    /** English plus the phone's language, as three-letter codes, so that other languages are not asked for. */
    private fun languageParam(): String {
        val codes = LinkedHashSet<String>()
        codes.add("eng")
        try {
            val phone = Locale.getDefault().isO3Language
            if (!phone.isNullOrEmpty()) codes.add(phone)
        } catch (e: Exception) {
            // keep English only
        }
        return "&lang=" + codes.joinToString(",")
    }

    private companion object {
        const val ENTRIES = "https://opds.library.kiwix.org/catalog/v2/entries"
        const val PAGE_SIZE = 100
        const val MAX_BYTES = 4 * 1024 * 1024
        const val CACHE_MS = 10L * 60 * 1000
        const val MAX_CACHED = 20
    }
}

/** Reads an OPDS (Atom) catalog page from Kiwix into results. Pure functions, so they can be unit tested. */
object OpdsParser {
    fun parse(xml: String, providerName: String): List<Torrent> {
        if (xml.contains("<!DOCTYPE", ignoreCase = true) || xml.contains("<!ENTITY", ignoreCase = true)) {
            throw IOException("The catalog was rejected because it contains a DOCTYPE.")
        }
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = false
        val doc = try {
            factory.newDocumentBuilder().parse(InputSource(StringReader(xml)))
        } catch (e: Exception) {
            throw IOException("The answer was not a readable catalog.")
        }
        val out = ArrayList<Torrent>()
        val entries = doc.getElementsByTagName("entry")
        for (i in 0 until entries.length) {
            val entry = entries.item(i) as? org.w3c.dom.Element ?: continue
            val kids = ArrayList<org.w3c.dom.Element>()
            for (j in 0 until entry.childNodes.length) {
                (entry.childNodes.item(j) as? org.w3c.dom.Element)?.let { kids.add(it) }
            }
            fun text(n: String): String? = kids.firstOrNull { it.nodeName == n }?.textContent?.trim()?.takeIf { it.isNotEmpty() }
            val title = text("title") ?: continue
            val links = kids.filter { it.nodeName == "link" }
            val acquisition = links.firstOrNull {
                it.getAttribute("type").contains("zim", ignoreCase = true) || it.getAttribute("rel").contains("acquisition", ignoreCase = true)
            } ?: continue
            val torrent = torrentUrl(acquisition.getAttribute("href")) ?: continue
            val details = links.firstOrNull {
                it.getAttribute("rel") == "alternate" && it.getAttribute("type").contains("html", ignoreCase = true)
            }?.getAttribute("href")?.takeIf { it.startsWith("http") }
            val note = listOfNotNull(
                "open the downloaded .zim file with a Kiwix reader",
                text("language"),
                text("summary")?.take(120),
                (text("rights") ?: text("license"))?.let { "licence: ${it.take(80)}" },
            ).joinToString(" · ")
            out.add(
                Torrent(
                    id = "kiwix|" + (text("id") ?: torrent),
                    name = title,
                    sizeBytes = acquisition.getAttribute("length").toLongOrNull()?.takeIf { it > 0 },
                    seeders = null,
                    peers = null,
                    providerName = providerName,
                    uploadDateEpochSec = text("updated")?.let { u -> try { java.time.Instant.parse(u).epochSecond } catch (e: Exception) { null } },
                    category = null,
                    detailsPageUrl = details,
                    magnetUri = null,
                    torrentFileUrl = torrent,
                    note = note,
                ),
            )
        }
        return out
    }

    /** Kiwix publishes a .torrent next to every file; the catalog links the file or its .meta4 description. */
    fun torrentUrl(href: String): String? {
        val h = href.trim()
        if (!h.startsWith("http://") && !h.startsWith("https://")) return null
        return when {
            h.endsWith(".torrent") -> h
            h.endsWith(".meta4") -> h.removeSuffix(".meta4") + ".torrent"
            h.endsWith(".metalink") -> h.removeSuffix(".metalink") + ".torrent"
            h.endsWith(".zim") -> "$h.torrent"
            else -> null
        }
    }
}
