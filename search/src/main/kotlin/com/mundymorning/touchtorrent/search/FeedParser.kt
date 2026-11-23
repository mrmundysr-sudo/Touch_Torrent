package com.mundymorning.touchtorrent.search

import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.IOException
import java.io.StringReader
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Reads Torznab results and plain RSS 2.0 / Atom feeds into [Torrent]s. Pure functions on text, so they need no
 * network and can be unit tested. Entries with neither a magnet link nor a .torrent address are skipped.
 */
object FeedParser {
    private const val MAX_RESULTS = 100

    fun parseTorznab(xml: String, providerName: String, allowPlainHttp: Boolean = false): List<Torrent> =
        parse(xml, providerName, torznab = true, allowPlainHttp = allowPlainHttp)

    fun parseFeed(xml: String, providerName: String, allowPlainHttp: Boolean = false): List<Torrent> =
        parse(xml, providerName, torznab = false, allowPlainHttp = allowPlainHttp)

    /** Keeps entries whose name contains every search word (used for feeds that cannot search by themselves). */
    fun filterByQuery(list: List<Torrent>, query: String): List<Torrent> {
        val words = query.lowercase(Locale.ROOT).split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return list
        return list.filter { t -> val n = t.name.lowercase(Locale.ROOT); words.all { n.contains(it) } }
    }

    fun encode(text: String): String = URLEncoder.encode(text, "UTF-8")

    private fun parse(xml: String, providerName: String, torznab: Boolean, allowPlainHttp: Boolean): List<Torrent> {
        // Feeds never need a DOCTYPE; refusing it also rules out entity tricks.
        if (xml.contains("<!DOCTYPE", ignoreCase = true) || xml.contains("<!ENTITY", ignoreCase = true)) {
            throw IOException("The feed was rejected because it contains a DOCTYPE.")
        }
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = false
        try {
            factory.isExpandEntityReferences = false
        } catch (e: Exception) {
            // Not supported on every parser; the DOCTYPE check above already covers this.
        }
        val doc = try {
            factory.newDocumentBuilder().parse(InputSource(StringReader(xml)))
        } catch (e: Exception) {
            throw IOException("The answer was not a readable feed.")
        }
        val root = doc.documentElement
        if (root != null && root.nodeName == "error") {
            val code = root.getAttribute("code")
            val desc = root.getAttribute("description")
            throw IOException("The source answered with an error" + (if (code.isNotEmpty()) " $code" else "") + (if (desc.isNotEmpty()) ": $desc" else "."))
        }
        val out = ArrayList<Torrent>()
        for (tag in listOf("item", "entry")) {
            val nodes = doc.getElementsByTagName(tag)
            for (i in 0 until nodes.length) {
                if (out.size >= MAX_RESULTS) break
                val el = nodes.item(i) as? Element ?: continue
                itemToTorrent(el, providerName, torznab, allowPlainHttp)?.let { out.add(it) }
            }
        }
        return out
    }

    private fun children(el: Element): List<Element> {
        val list = ArrayList<Element>()
        val kids = el.childNodes
        for (i in 0 until kids.length) {
            val n = kids.item(i)
            if (n.nodeType == Node.ELEMENT_NODE) list.add(n as Element)
        }
        return list
    }

    private fun itemToTorrent(el: Element, providerName: String, torznab: Boolean, allowPlainHttp: Boolean): Torrent? {
        val kids = children(el)
        fun text(name: String): String? = kids.firstOrNull { it.nodeName == name }?.textContent?.trim()?.takeIf { it.isNotEmpty() }

        val title = text("title") ?: return null
        val attrs = HashMap<String, String>()
        kids.filter { it.nodeName.endsWith(":attr") }.forEach { a ->
            val n = a.getAttribute("name")
            if (n.isNotEmpty() && !attrs.containsKey(n)) attrs[n] = a.getAttribute("value")
        }

        var link: String? = text("link")
        var enclosureUrl: String? = null
        var enclosureType: String? = null
        var enclosureLength: Long? = null
        kids.forEach { k ->
            if (k.nodeName == "enclosure") {
                enclosureUrl = k.getAttribute("url").ifEmpty { null }
                enclosureType = k.getAttribute("type").ifEmpty { null }
                enclosureLength = k.getAttribute("length").toLongOrNull()
            } else if (k.nodeName == "link" && k.hasAttribute("href")) {
                val href = k.getAttribute("href")
                if (k.getAttribute("rel") == "enclosure") {
                    enclosureUrl = href
                    enclosureType = k.getAttribute("type").ifEmpty { null }
                    enclosureLength = k.getAttribute("length").toLongOrNull()
                } else if (link == null) {
                    link = href
                }
            }
        }

        val candidates = listOfNotNull(attrs["magneturl"], link, enclosureUrl)
        var magnet = candidates.firstOrNull { it.startsWith("magnet:", ignoreCase = true) }
        if (magnet == null) {
            val hash = (attrs["infohash"] ?: text("infohash"))?.trim()
            if (!hash.isNullOrEmpty() && hash.length in 32..40 && hash.all { it.isLetterOrDigit() }) {
                magnet = "magnet:?xt=urn:btih:$hash&dn=${encode(title)}"
            }
        }
        val fileUrl = listOfNotNull(enclosureUrl, link).firstOrNull { isWebUrl(it) && looksLikeTorrentFile(it, enclosureType, torznab) }
        if (magnet == null && fileUrl == null) return null

        val size = attrs["size"]?.toLongOrNull() ?: text("size")?.toLongOrNull() ?: enclosureLength?.takeIf { it > 0 }
        val seeders = attrs["seeders"]?.toIntOrNull()
        val peers = attrs["peers"]?.toIntOrNull()
        val date = parseDate(text("pubDate") ?: text("updated") ?: text("published"))
        val cat = attrs["category"]?.toIntOrNull()?.let { mapCategory(it) }
            ?: kids.firstOrNull { it.nodeName == "category" && it.textContent.trim().toIntOrNull() != null }
                ?.textContent?.trim()?.toIntOrNull()?.let { mapCategory(it) }
        val key = text("guid") ?: text("id") ?: link ?: fileUrl ?: title
        return Torrent(
            id = "$providerName|$key",
            name = title,
            sizeBytes = size,
            seeders = seeders,
            peers = peers,
            providerName = providerName,
            uploadDateEpochSec = date,
            category = cat,
            detailsPageUrl = text("comments") ?: link?.takeIf { isWebUrl(it) && it != fileUrl },
            magnetUri = magnet,
            torrentFileUrl = fileUrl,
            note = text("jackettindexer"),
            allowPlainHttp = allowPlainHttp,
        )
    }

    private fun isWebUrl(u: String) = u.startsWith("http://", ignoreCase = true) || u.startsWith("https://", ignoreCase = true)

    /** Torznab links are download addresses by definition; in plain feeds the type or file name has to say so. */
    private fun looksLikeTorrentFile(url: String, type: String?, torznab: Boolean): Boolean {
        if (torznab) return true
        if (type != null && type.contains("bittorrent", ignoreCase = true)) return true
        return url.substringBefore('?').endsWith(".torrent", ignoreCase = true)
    }

    private fun mapCategory(id: Int): Category = when {
        id == 5070 -> Category.Anime
        id in 5000..5999 -> Category.Series
        id in 2000..2999 -> Category.Movies
        id in 3000..3999 -> Category.Music
        id == 4050 || id in 1000..1999 -> Category.Games
        id in 4000..4999 -> Category.Apps
        id in 7000..7999 -> Category.Books
        else -> Category.Other
    }

    private fun parseDate(text: String?): Long? {
        if (text == null) return null
        try {
            return SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z", Locale.US).parse(text)?.time?.div(1000)
        } catch (e: Exception) {
            // try the next format
        }
        return try {
            java.time.Instant.parse(text).epochSecond
        } catch (e: Exception) {
            null
        }
    }

    /** Torznab category ids for the search request, or null for "all". */
    fun torznabCategories(category: Category): String? = when (category) {
        Category.All -> null
        Category.Anime -> "5070"
        Category.Apps -> "4000"
        Category.Books -> "7000"
        Category.Games -> "1000,4050"
        Category.Movies -> "2000"
        Category.Music -> "3000"
        Category.Series -> "5000"
        Category.Other -> "8000"
    }
}
