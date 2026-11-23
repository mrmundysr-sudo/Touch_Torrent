package com.mundymorning.touchtorrent.search

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.time.Instant

/**
 * Searches the Internet Archive (archive.org) through its public advanced-search API. Only items that publish
 * a torrent are returned. The Archive publishes a .torrent file per item rather than a magnet link, so each
 * result carries [Torrent.torrentFileUrl]. No seeder counts are available from this API.
 */
class InternetArchive : SearchProvider {
    override val id = "internet_archive"
    override val name = "Internet Archive"
    override val url = "https://archive.org"
    override val supportedCategories = Category.values().toSet()
    override val enabledByDefault = true

    override suspend fun search(query: String, category: Category): List<Torrent> {
        val terms = clean(query)
        if (terms.isBlank()) return emptyList()
        val q = buildString {
            append("(title:($terms) OR creator:($terms) OR subject:($terms)) AND format:\"Archive BitTorrent\"")
            // Items flagged access-restricted answer 401/403 for their files, so they are left out of the results.
            append(" AND NOT access-restricted-item:true")
            mediaType(category)?.let { append(" AND mediatype:").append(it) }
        }
        val requestUrl = buildString {
            append("https://archive.org/advancedsearch.php?q=").append(enc(q))
            for (f in FIELDS) append("&fl%5B%5D=").append(f)
            append("&sort%5B%5D=").append(enc("downloads desc"))
            append("&rows=50&output=json")
        }
        val body = Http.getText(requestUrl)
        val docs = JSONObject(body).optJSONObject("response")?.optJSONArray("docs") ?: JSONArray()
        val out = ArrayList<Torrent>()
        for (i in 0 until docs.length()) {
            val d = docs.optJSONObject(i) ?: continue
            val identifier = text(d, "identifier") ?: continue
            val size = d.optLong("item_size", -1L).takeIf { it >= 0 }
            val downloads = d.optLong("downloads", -1L).takeIf { it >= 0 }
            out.add(
                Torrent(
                    id = "$id:$identifier",
                    name = text(d, "title") ?: identifier,
                    sizeBytes = size,
                    seeders = null,
                    peers = null,
                    providerName = name,
                    uploadDateEpochSec = text(d, "publicdate")?.let { parseDate(it) },
                    category = categoryOf(text(d, "mediatype")),
                    detailsPageUrl = "https://archive.org/details/$identifier",
                    magnetUri = null,
                    torrentFileUrl = "https://archive.org/download/$identifier/${identifier}_archive.torrent",
                    note = downloads?.let { "$it downloads on archive.org" },
                ),
            )
        }
        return out
    }

    private fun clean(q: String): String =
        q.map { if (it.isLetterOrDigit() || it == '.' || it == '_' || it == '\'') it else ' ' }
            .joinToString("").trim().replace(Regex("\\s+"), " ")

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun mediaType(c: Category): String? = when (c) {
        Category.Movies, Category.Series, Category.Anime -> "movies"
        Category.Music -> "audio"
        Category.Books -> "texts"
        Category.Apps, Category.Games -> "software"
        else -> null
    }

    private fun categoryOf(mediatype: String?): Category = when (mediatype) {
        "movies" -> Category.Movies
        "audio", "etree" -> Category.Music
        "texts" -> Category.Books
        "software" -> Category.Apps
        else -> Category.Other
    }

    /** Archive fields can be a string or an array of strings. */
    private fun text(o: JSONObject, key: String): String? {
        val v = o.opt(key) ?: return null
        val s = if (v is JSONArray) v.optString(0, "") else v.toString()
        return s.takeIf { it.isNotBlank() && it != "null" }
    }

    private fun parseDate(s: String): Long? = try {
        Instant.parse(s).epochSecond
    } catch (_: Exception) {
        null
    }

    private companion object {
        val FIELDS = listOf("identifier", "title", "item_size", "downloads", "mediatype", "publicdate")
    }
}
