package com.mundymorning.touchtorrent.search

import org.json.JSONObject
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
) {
    fun json(): String = JSONObject().put("schemaVersion", 1).put("name", name)
        .put("searchUrl", searchUrl).put("results", results).put("title", title)
        .put("magnet", magnet).put("torrent", torrent).put("details", details).toString()

    companion object {
        const val MAX_BYTES = 64 * 1024
        fun parse(raw: String): WebsiteDefinition {
            require(raw.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) { "Source file is too large (maximum 64 KB)." }
            val o = try { JSONObject(raw) } catch (_: Exception) {
                throw IllegalArgumentException("This is not a Touch Torrent source definition. A website address alone is not enough.")
            }
            require(o.getInt("schemaVersion") == 1) { "Unsupported source version; use schemaVersion 1." }
            val known = setOf("schemaVersion", "name", "searchUrl", "results", "title", "magnet", "torrent", "details")
            require(o.keys().asSequence().all { it in known }) { "Unknown source fields. Import a version 1 Touch Torrent definition." }
            fun field(key: String, required: Boolean = false): String {
                val value = o.opt(key)
                require(value == null || value is String) { "$key must be text." }
                val s = (value as? String).orEmpty().trim()
                require(!required || s.isNotEmpty()) { "Source definition needs $key." }
                require(s.length <= 2048) { "$key is too long." }
                return s
            }
            val d = WebsiteDefinition(field("name", true), field("searchUrl", true), field("results", true),
                field("title", true), field("magnet"), field("torrent"), field("details"))
            require(d.name.length <= 60) { "Source name must be 60 characters or less." }
            require(d.searchUrl.contains("{q}")) { "searchUrl must contain {q} for the search words." }
            require(d.searchUrl.replace("{q}", "").none { it == '{' || it == '}' }) { "Only the {q} placeholder is supported." }
            require(webUrl(d.searchUrl.replace("{q}", "test")) != null) { "searchUrl must be HTTPS without a username or password." }
            // Keep the placeholder outside the authority (including ports and userinfo).
            require(!d.searchUrl.substringAfter("://").substringBefore('/').substringBefore('?').contains("{q}")) {
                "Search words cannot change the host."
            }
            require(d.magnet.isNotEmpty() || d.torrent.isNotEmpty()) { "Source needs a magnet or torrent link selector." }
            listOf(d.results, d.title, d.magnet, d.torrent, d.details).filter { it.isNotEmpty() }.forEach {
                try { Jsoup.parse("").select(it) } catch (_: Exception) { throw IllegalArgumentException("Invalid CSS selector: $it") }
            }
            return d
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
        val address = definition.searchUrl.replace("{q}", FeedParser.encode(query))
        return parseResults(Http.getText(address, httpsOnly = true), address)
    }

    fun parseResults(html: String, address: String): List<Torrent> {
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
            if (title.isBlank() || (magnet == null && torrent == null)) null else Torrent(
                id = source.id + ":" + (magnet ?: torrent), name = title.take(500), sizeBytes = null,
                seeders = null, peers = null, providerName = name, uploadDateEpochSec = null,
                category = null, detailsPageUrl = details, magnetUri = magnet, torrentFileUrl = torrent,
                note = "User-added website source",
            )
        }.distinctBy { it.id }
        require(items.isNotEmpty()) { "Rows found, but no usable download links. Check the source definition; detail-page-only sites need another adapter." }
        return items
    }
}
