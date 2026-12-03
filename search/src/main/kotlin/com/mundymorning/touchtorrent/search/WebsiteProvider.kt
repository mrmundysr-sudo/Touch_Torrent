package com.mundymorning.touchtorrent.search

import org.json.JSONObject
import org.json.JSONArray
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.net.URI

/** Data-only HTML adapter. No downloaded scripts, JavaScript, cookies or executable plugins. */
data class WebsiteDefinition(
    val name: String,
    val searchUrl: String,
    val results: String,
    val title: String,
    val magnet: String,
    val torrent: String,
    val details: String,
    val schemaVersion: Int = 1,
    val format: String = "html",
    val infoHash: String = "",
    val detailMagnet: String = "",
    val sizeBytes: String = "",
    val seeders: String = "",
    val peers: String = "",
    val uploadDate: String = "",
    val emptyResultTitle: String = "",
) {
    fun json(): String = JSONObject().put("schemaVersion", schemaVersion).put("name", name)
        .put("searchUrl", searchUrl).put("results", results).put("title", title)
        .put("magnet", magnet).put("torrent", torrent).put("details", details).also {
            if (schemaVersion == 2) it.put("format", format).put("infoHash", infoHash)
                .put("detailMagnet", detailMagnet).put("sizeBytes", sizeBytes).put("seeders", seeders)
                .put("peers", peers).put("uploadDate", uploadDate).put("emptyResultTitle", emptyResultTitle)
        }.toString()

    companion object {
        const val MAX_BYTES = 64 * 1024
        fun parse(raw: String): WebsiteDefinition {
            require(raw.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) { "Source file is too large (maximum 64 KB)." }
            val o = try { JSONObject(raw) } catch (_: Exception) {
                throw IllegalArgumentException("This is not a Touch Torrent source definition. A website address alone is not enough.")
            }
            val version = o.getInt("schemaVersion")
            require(version in 1..2) { "Unsupported source version; use schemaVersion 1 or 2." }
            val known = setOf("schemaVersion", "name", "searchUrl", "results", "title", "magnet", "torrent", "details") +
                if (version == 2) setOf("format", "infoHash", "detailMagnet", "sizeBytes", "seeders", "peers", "uploadDate", "emptyResultTitle") else emptySet()
            require(o.keys().asSequence().all { it in known }) { "Unknown source fields. Import a compatible Touch Torrent definition." }
            fun field(key: String, required: Boolean = false): String {
                val value = o.opt(key)
                require(value == null || value is String) { "$key must be text." }
                val s = (value as? String).orEmpty().trim()
                require(!required || s.isNotEmpty()) { "Source definition needs $key." }
                require(s.length <= 2048) { "$key is too long." }
                return s
            }
            val d = WebsiteDefinition(field("name", true), field("searchUrl", true), field("results", true),
                field("title", true), field("magnet"), field("torrent"), field("details"),
                version, field("format").ifBlank { "html" }, field("infoHash"), field("detailMagnet"),
                field("sizeBytes"), field("seeders"), field("peers"), field("uploadDate"), field("emptyResultTitle"))
            require(d.format in setOf("html", "json")) { "format must be html or json." }
            require(d.name.length <= 60) { "Source name must be 60 characters or less." }
            require(d.searchUrl.contains("{q}")) { "searchUrl must contain {q} for the search words." }
            require(d.searchUrl.replace("{q}", "").none { it == '{' || it == '}' }) { "Only the {q} placeholder is supported." }
            require(webUrl(d.searchUrl.replace("{q}", "test")) != null) { "searchUrl must be HTTPS without a username or password." }
            // Keep the placeholder outside the authority (including ports and userinfo).
            require(!d.searchUrl.substringAfter("://").substringBefore('/').substringBefore('?').contains("{q}")) {
                "Search words cannot change the host."
            }
            require(d.magnet.isNotEmpty() || d.torrent.isNotEmpty() || d.infoHash.isNotEmpty() ||
                (d.details.isNotEmpty() && d.detailMagnet.isNotEmpty())) { "Source needs a download link, infoHash, or details plus detailMagnet." }
            if (d.format == "html") {
                require(d.infoHash.isEmpty() && listOf(d.sizeBytes, d.seeders, d.peers, d.uploadDate).all { it.isEmpty() }) {
                    "infoHash and numeric field mappings require JSON format."
                }
                listOf(d.results, d.title, d.magnet, d.torrent, d.details, d.detailMagnet).filter { it.isNotEmpty() }.forEach(::validateSelector)
            } else {
                listOf(d.results, d.title, d.magnet, d.torrent, d.details, d.infoHash, d.sizeBytes, d.seeders, d.peers, d.uploadDate)
                    .filter { it.isNotEmpty() }.forEach {
                        require(it == "$" || it.matches(Regex("[A-Za-z0-9_-]+(?:\\.[A-Za-z0-9_-]+)*"))) {
                            "JSON fields use simple dotted paths, or $ for the root array."
                        }
                    }
                if (d.detailMagnet.isNotEmpty()) validateSelector(d.detailMagnet)
            }
            return d
        }

        private fun validateSelector(selector: String) {
            try { Jsoup.parse("").select(selector) } catch (_: Exception) { throw IllegalArgumentException("Invalid CSS selector: $selector") }
        }

        fun webUrl(value: String): String? = try {
            val u = URI(value)
            if (u.scheme.equals("https", true) && !u.host.isNullOrBlank() && u.userInfo == null) value else null
        } catch (_: Exception) { null }
    }
}

class WebsiteProvider(private val source: UserSource) : SearchProvider {
    private val definition = WebsiteDefinition.parse(source.definition)
    override val id = source.id
    override val name = source.name
    override val url = UrlRules.hostOf(definition.searchUrl.replace("{q}", "test"))
    override val supportedCategories = setOf(Category.All)
    override val enabledByDefault = true

    override suspend fun search(query: String, category: Category): List<Torrent> {
        val address = definition.searchUrl.replace("{q}", FeedParser.encode(query).replace("+", "%20"))
        val body = Http.getText(address, httpsOnly = true)
        return withContext(Dispatchers.Default) { parseResults(body, address) }
    }

    fun parseResults(html: String, address: String): List<Torrent> {
        if (definition.format == "json") return parseJson(html, address)
        val doc = Jsoup.parse(html, address)
        val rows = doc.select(definition.results)
        require(rows.isNotEmpty()) { "No result rows found. The site may have no matches, changed layout, or require a browser/login." }
        val items = rows.take(200).mapNotNull { row ->
            fun selected(selector: String): Element? = if (selector.isBlank()) null else row.selectFirst(selector)
            fun href(selector: String): String = selected(selector)?.absUrl("href").orEmpty()
            val title = selected(definition.title)?.text()?.trim().orEmpty()
            val magnet = href(definition.magnet).takeIf { it.startsWith("magnet:?", true) &&
                Regex("(?:[?&])xt=urn:bt(?:ih|mh):", RegexOption.IGNORE_CASE).containsMatchIn(it) }
            val torrent = WebsiteDefinition.webUrl(href(definition.torrent))
            val details = WebsiteDefinition.webUrl(href(definition.details))
            val deferred = details?.takeIf { definition.detailMagnet.isNotBlank() && sameHost(it, address) }
            if (title.isBlank() || (magnet == null && torrent == null && deferred == null)) null else Torrent(
                id = source.id + ":" + (magnet ?: torrent ?: deferred), name = title.take(500), sizeBytes = null,
                seeders = null, peers = null, providerName = name, uploadDateEpochSec = null,
                category = null, detailsPageUrl = details, magnetUri = magnet, torrentFileUrl = torrent,
                note = "User-added website source",
                downloadPageUrl = if (magnet == null && torrent == null) deferred else null,
                downloadMagnetSelector = if (magnet == null && torrent == null) definition.detailMagnet else null,
            )
        }.distinctBy { it.id }
        require(items.isNotEmpty()) { "Rows found, but no usable download links. Check the source definition; check the download/detail selectors." }
        return items
    }
    private fun sameHost(a: String, b: String): Boolean = URI(a).host.equals(URI(b).host, true)

    private fun parseJson(body: String, address: String): List<Torrent> {
        fun path(value: Any?, key: String): Any? {
            if (key == "$") return value
            if (key.isBlank()) return null
            var current: Any? = value
            for (part in key.split('.')) current = (current as? JSONObject)?.opt(part)
            return current?.takeUnless { it == JSONObject.NULL }
        }
        val root: Any = try {
            if (body.trimStart().startsWith("[")) JSONArray(body) else JSONObject(body)
        } catch (_: Exception) { throw IllegalArgumentException("Expected JSON search results; the site may require a browser or have changed.") }
        val rows = path(root, definition.results) as? JSONArray ?: error("JSON result array not found. Check the results path.")
        val items = (0 until minOf(rows.length(), 200)).mapNotNull { i ->
            val row = rows.optJSONObject(i) ?: return@mapNotNull null
            fun text(key: String): String = path(row, key)?.takeIf { it is String || it is Number }?.toString().orEmpty()
            fun number(key: String): Long? = text(key).toLongOrNull()?.takeIf { it >= 0 }
            fun count(key: String): Int? = number(key)?.takeIf { it <= Int.MAX_VALUE }?.toInt()
            fun link(key: String): String? = text(key).takeIf { it.isNotBlank() }?.let {
                runCatching { URI(address).resolve(it).toString() }.getOrNull()?.let(WebsiteDefinition::webUrl)
            }
            val title = text(definition.title).trim()
            val rawMagnet = text(definition.magnet)
            val magnet = rawMagnet.takeIf { it.startsWith("magnet:?") && it.contains("xt=urn:bt") }
                ?: RestoredProviders.hashMagnet(text(definition.infoHash), title)
            val torrent = link(definition.torrent)
            val details = link(definition.details)
            val deferred = details?.takeIf { definition.detailMagnet.isNotBlank() && sameHost(it, address) }
            if (title.isBlank() || (magnet == null && torrent == null && deferred == null)) return@mapNotNull null
            Torrent(id = source.id + ":" + (magnet ?: torrent ?: deferred), name = title.take(500),
                sizeBytes = number(definition.sizeBytes), seeders = count(definition.seeders), peers = count(definition.peers),
                providerName = name, uploadDateEpochSec = number(definition.uploadDate), category = null,
                detailsPageUrl = details, magnetUri = magnet, torrentFileUrl = torrent, note = "User-added JSON source",
                downloadPageUrl = if (magnet == null && torrent == null) deferred else null,
                downloadMagnetSelector = if (magnet == null && torrent == null) definition.detailMagnet else null)
        }.distinctBy { it.id }
        val emptySentinel = definition.emptyResultTitle.isNotBlank() && (0 until rows.length()).all {
            path(rows.optJSONObject(it), definition.title)?.toString() == definition.emptyResultTitle
        }
        require(rows.length() == 0 || items.isNotEmpty() || emptySentinel) { "JSON rows found but no valid download links or hashes. Check the field mappings." }
        return items
    }

    companion object {
        /** Imported definitions resolve only a same-host details URL emitted by their search parser. */
        suspend fun resolve(t: Torrent): Torrent = withContext(Dispatchers.IO) {
            val address = t.downloadPageUrl ?: return@withContext t
            val selector = t.downloadMagnetSelector ?: return@withContext t
            require(WebsiteDefinition.webUrl(address) != null) { "Details address must use HTTPS." }
            val magnet = parseDetailMagnet(Http.getText(address, httpsOnly = true), selector)
            t.copy(magnetUri = magnet, downloadPageUrl = null, downloadMagnetSelector = null)
        }

        fun parseDetailMagnet(html: String, selector: String): String {
            return Jsoup.parse(html).selectFirst(selector)?.attr("href")?.takeIf {
                it.startsWith("magnet:?") && it.contains("xt=urn:bt")
            } ?: error("No magnet link found on the details page. The layout may have changed or require a browser challenge.")
        }
    }

}
