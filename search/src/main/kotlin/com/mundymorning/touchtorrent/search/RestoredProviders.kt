package com.mundymorning.touchtorrent.search

// Adapted from prajwalch/TorrentSearch @ fb9e66c, MIT, Copyright (c) 2026 Prajwal Chapagain.
// Endpoint layouts, category mappings and CSS selectors retain the upstream search behavior.
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.util.Locale

object RestoredProviders {
    fun all(): List<SearchProvider> = listOf(LinuxTracker(), TorrentsCsv(), Nyaa(), X1337(), PirateBay())

    /** Detail pages are fetched only after a download/file-selection tap, never for every search result. */
    suspend fun resolve(t: Torrent): Torrent {
        if (t.downloadMagnetSelector != null) return WebsiteProvider.resolve(t)
        val address = t.downloadPageUrl ?: return t
        return withContext(Dispatchers.IO) {
            val host = java.net.URI(address).host
            require((t.id.startsWith("linuxtracker:") && host == "linuxtracker.org") ||
                (t.id.startsWith("1337x:") && host == "1337x.to")) { "Unexpected download details address." }
            val html = Http.getText(address, httpsOnly = true)
            val doc = Jsoup.parse(html, address)
            val magnet = doc.selectFirst("a[href^=magnet:]")?.attr("href")
                ?.takeIf { it.startsWith("magnet:?") && it.contains("xt=urn:bt") }
                ?: error("No magnet link found. The site may have changed or require a browser challenge.")
            t.copy(magnetUri = magnet, downloadPageUrl = null)
        }
    }

    internal fun size(text: String): Long? {
        val m = Regex("([0-9]+(?:\\.[0-9]+)?)\\s*([KMGT]?)(?:I?B)?", RegexOption.IGNORE_CASE)
            .find(text.replace(",", "")) ?: return null
        val power = when (m.groupValues[2].uppercase(Locale.ROOT)) { "K" -> 1; "M" -> 2; "G" -> 3; "T" -> 4; else -> 0 }
        val n = m.groupValues[1].toDoubleOrNull() ?: return null
        return (n * Math.pow(1024.0, power.toDouble())).takeIf { it.isFinite() && it >= 0 && it < Long.MAX_VALUE }?.toLong()
    }

    internal fun result(id: String, name: String, title: String, magnet: String? = null, file: String? = null,
        details: String? = null, deferred: Boolean = false, size: Long? = null, seeds: Int? = null,
        peers: Int? = null, date: Long? = null, category: Category? = null): Torrent = Torrent(
        id = id, name = title, sizeBytes = size, seeders = seeds, peers = peers, providerName = name,
        uploadDateEpochSec = date, category = category, detailsPageUrl = details, magnetUri = magnet,
        torrentFileUrl = file, note = if (deferred) "Download link is retrieved when selected." else null,
        downloadPageUrl = if (deferred) details else null,
    )
    internal fun number(row: Element, selector: String): Int? = row.selectFirst(selector)?.text()?.replace(",", "")?.toIntOrNull()
    internal fun hashMagnet(hash: String, title: String): String? = hash.trim().takeIf {
        it.matches(Regex("[a-fA-F0-9]{40}")) && it.any { c -> c != '0' }
    }?.let { "magnet:?xt=urn:btih:$it&dn=${FeedParser.encode(title)}" }
}

class LinuxTracker : SearchProvider {
    override val id = "linuxtracker"
    override val name = "LinuxTracker"
    override val url = "https://linuxtracker.org"
    override val supportedCategories = setOf(Category.All, Category.Apps)
    override val enabledByDefault = true
    override suspend fun search(query: String, category: Category): List<Torrent> =
        if (category !in supportedCategories) emptyList() else parse(Http.getText("$url/index.php?page=torrents&search=${FeedParser.encode(query)}&category=0&active=0", httpsOnly = true))
    fun parse(html: String): List<Torrent> {
        val doc = Jsoup.parse(html, url)
        require(doc.selectFirst("table.torrent-table") != null) { "LinuxTracker search layout unavailable; the site may require a browser or have changed." }
        return doc.select("table.torrent-table > tbody > tr").take(100).mapNotNull { r ->
            val a = r.selectFirst("td.torrent-name-cell > a.torrent-name") ?: return@mapNotNull null
            val details = WebsiteDefinition.webUrl(a.absUrl("href")) ?: return@mapNotNull null
            RestoredProviders.result("$id:$details", name, a.text(), details = details, deferred = true,
                size = RestoredProviders.size(r.selectFirst("td:nth-child(4)")?.ownText().orEmpty()),
                seeds = RestoredProviders.number(r, "td.seeds > strong"), peers = RestoredProviders.number(r, "td.leeches > strong"), category = Category.Apps)
        }
    }
}

class TorrentsCsv : SearchProvider {
    override val id = "torrentscsv"
    override val name = "TorrentsCSV"
    override val url = "https://torrents-csv.com"
    override val supportedCategories = setOf(Category.All)
    override val enabledByDefault = true
    override suspend fun search(query: String, category: Category): List<Torrent> =
        parse(Http.getText("$url/service/search?q=${FeedParser.encode(query)}", httpsOnly = true))
    fun parse(json: String): List<Torrent> {
        val arr = JSONObject(json).getJSONArray("torrents")
        return (0 until minOf(arr.length(), 100)).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val title = o.optString("name").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val hash = o.optString("infohash")
            val magnet = RestoredProviders.hashMagnet(hash, title) ?: return@mapNotNull null
            RestoredProviders.result("$id:$hash", name, title, magnet = magnet,
                size = o.optLong("size_bytes", -1).takeIf { it >= 0 }, seeds = o.optInt("seeders", -1).takeIf { it >= 0 },
                peers = o.optInt("leechers", -1).takeIf { it >= 0 }, date = o.optLong("created_unix", -1).takeIf { it >= 0 })
        }
    }
}

class Nyaa : SearchProvider {
    override val id = "nyaasi"
    override val name = "Nyaa"
    override val url = "https://nyaa.si"
    override val supportedCategories = setOf(Category.All, Category.Anime, Category.Apps, Category.Books, Category.Games, Category.Music, Category.Series)
    override val enabledByDefault = true
    override suspend fun search(query: String, category: Category): List<Torrent> {
        if (category !in supportedCategories) return emptyList()
        val cat = when (category) { Category.Anime -> "1_0"; Category.Apps -> "6_1"; Category.Books -> "3_0"; Category.Games -> "6_2"; Category.Music -> "2_0"; Category.Series -> "4_0"; else -> "0_0" }
        return parse(Http.getText("$url/?f=0&c=$cat&q=${FeedParser.encode(query)}", httpsOnly = true))
    }
    fun parse(html: String): List<Torrent> {
        val doc = Jsoup.parse(html, url)
        require(doc.selectFirst("table.torrent-list") != null) { "Nyaa search layout unavailable; the site may require a browser or have changed." }
        return doc.select("table.torrent-list > tbody > tr").take(100).mapNotNull { r ->
            val a = r.selectFirst("td:nth-child(2) > a:not(.comments)") ?: return@mapNotNull null
            val magnet = r.selectFirst("a[href^=magnet:]")?.attr("href") ?: return@mapNotNull null
            if (!magnet.startsWith("magnet:?") || !magnet.contains("xt=urn:bt")) return@mapNotNull null
            RestoredProviders.result("$id:$magnet", name, a.text(), magnet = magnet,
                file = r.selectFirst("td:nth-child(3) > a:nth-child(1)")?.absUrl("href")?.let { WebsiteDefinition.webUrl(it) },
                details = WebsiteDefinition.webUrl(a.absUrl("href")),
                size = RestoredProviders.size(r.selectFirst("td:nth-child(4)")?.text().orEmpty()),
                seeds = RestoredProviders.number(r, "td:nth-child(6)"), peers = RestoredProviders.number(r, "td:nth-child(7)"),
                date = r.selectFirst("td:nth-child(5)")?.attr("data-timestamp")?.toLongOrNull())
        }
    }
}

class X1337 : SearchProvider {
    override val id = "1337x"
    override val name = "1337x"
    override val url = "https://1337x.to"
    override val supportedCategories = Category.values().toSet()
    override val enabledByDefault = true
    override suspend fun search(query: String, category: Category): List<Torrent> {
        val q = FeedParser.encode(query).replace("+", "%20")
        val cat = when (category) { Category.Anime -> "Anime"; Category.Apps -> "Apps"; Category.Games -> "Games"; Category.Movies -> "Movies"; Category.Music -> "Music"; Category.Series -> "TV"; else -> "Other" }
        val path = if (category == Category.All) "/search/$q/1/" else "/category-search/$q/$cat/1/"
        return parse(Http.getText(url + path, httpsOnly = true))
    }
    fun parse(html: String): List<Torrent> {
        val doc = Jsoup.parse(html, url)
        require(doc.selectFirst("table.table-list") != null) { "1337x search unavailable; it may require a browser challenge or have changed." }
        return doc.select("table.table-list > tbody > tr").take(100).mapNotNull { r ->
            val a = r.selectFirst("td.name > a:nth-child(2)") ?: return@mapNotNull null
            val details = WebsiteDefinition.webUrl(a.absUrl("href")) ?: return@mapNotNull null
            RestoredProviders.result("$id:$details", name, a.text(), details = details, deferred = true,
                size = RestoredProviders.size(r.selectFirst("td.size")?.ownText().orEmpty()),
                seeds = RestoredProviders.number(r, "td.seeds"), peers = RestoredProviders.number(r, "td.leeches"))
        }
    }
}

class PirateBay : SearchProvider {
    override val id = "thepiratebay"
    override val name = "The Pirate Bay"
    override val url = "https://thepiratebay.org"
    override val supportedCategories = Category.values().toSet()
    override val enabledByDefault = true
    override suspend fun search(query: String, category: Category): List<Torrent> {
        val cat = when (category) { Category.Apps -> 300; Category.Books -> 601; Category.Games -> 400; Category.Movies, Category.Series -> 200; Category.Music -> 101; Category.Other -> 600; else -> 0 }
        return parse(Http.getText("https://apibay.org/q.php?q=${FeedParser.encode(query)}&cat=$cat", httpsOnly = true))
    }
    fun parse(json: String): List<Torrent> {
        val arr = JSONArray(json)
        return (0 until minOf(arr.length(), 100)).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val title = o.optString("name").takeIf { it.isNotBlank() && it != "No results returned" } ?: return@mapNotNull null
            val hash = o.optString("info_hash")
            val magnet = RestoredProviders.hashMagnet(hash, title) ?: return@mapNotNull null
            val remoteId = o.optString("id").takeIf { it.all(Char::isDigit) && it.isNotBlank() } ?: return@mapNotNull null
            RestoredProviders.result("$id:$remoteId", name, title, magnet = magnet, details = "$url/description.php?id=$remoteId",
                size = o.optLong("size", -1).takeIf { it >= 0 }, seeds = o.optInt("seeders", -1).takeIf { it >= 0 },
                peers = o.optInt("leechers", -1).takeIf { it >= 0 }, date = o.optLong("added", -1).takeIf { it >= 0 })
        }
    }
}
