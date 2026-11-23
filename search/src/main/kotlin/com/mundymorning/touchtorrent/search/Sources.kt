package com.mundymorning.touchtorrent.search

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.UUID

/** The kinds of source a user can add. Website sources use imported, data-only definitions. */
enum class SourceType(val label: String) {
    Website("Website source"),
    Torznab("Torznab"),
    Rss("RSS/Atom feed"),
}

/**
 * A search source the user added. [url] is the address of the feed; for [SourceType.Rss] it may contain `{q}`,
 * which is replaced by the search words. [apiKey] is only used for Torznab and may be empty.
 */
data class UserSource(
    val id: String,
    val name: String,
    val type: SourceType,
    val url: String,
    val apiKey: String,
    /** The user accepted that this http:// address is not encrypted. Only meaningful outside the local network. */
    val allowInsecure: Boolean = false,
    val definition: String = "",
)

/** Saving, loading and checking the user's source list. */
object SourceStore {
    const val MAX_SOURCES = 20
    const val USER_ID_PREFIX = "user:"

    fun newId(): String = USER_ID_PREFIX + UUID.randomUUID().toString()

    fun encode(list: List<UserSource>): String {
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject()
                    .put("id", it.id)
                    .put("name", it.name)
                    .put("type", it.type.name)
                    .put("url", it.url)
                    .put("key", it.apiKey)
                    .put("insecure", it.allowInsecure)
                    .put("definition", it.definition),
            )
        }
        return arr.toString()
    }

    /** Never throws: a damaged saved list just yields the entries that can still be read. */
    fun decode(raw: String?): List<UserSource> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                try {
                    val o = arr.getJSONObject(i)
                    val source = UserSource(
                        id = o.getString("id"),
                        name = o.getString("name"),
                        type = SourceType.valueOf(o.getString("type")),
                        url = o.getString("url"),
                        apiKey = o.optString("key", ""),
                        allowInsecure = o.optBoolean("insecure", false),
                        definition = o.optString("definition", ""),
                    )
                    if (source.type == SourceType.Website) WebsiteDefinition.parse(source.definition)
                    source
                } catch (e: Exception) {
                    null
                }
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** Returns an error message for the user, or null when the name and address are acceptable. */
    fun validate(name: String, url: String, allowInsecure: Boolean = false): String? {
        if (name.isBlank()) return "Give the source a name."
        if (name.trim().length > 60) return "The name is too long (60 characters at most)."
        val u = url.trim()
        if (u.isEmpty()) return "Enter the address of the feed."
        val checkUrl = u.replace("{q}", "test")
        val uri = try {
            URI(checkUrl)
        } catch (e: Exception) {
            return "That is not a valid web address."
        }
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return "The address must start with https:// (or http:// for a device on your own network)."
        val host = uri.host ?: return "That is not a valid web address."
        if (scheme == "http" && !UrlRules.isPrivateHost(host) && !allowInsecure) {
            return "This address is not encrypted. Tick the box to accept the risk, or use https://."
        }
        return null
    }
}

/** Address rules shared by the HTTP helper and the source checks. */
object UrlRules {
    /**
     * True for addresses that are on the user's own network: localhost, single-word and .local/.lan names,
     * private IPv4 ranges (including the 100.64.0.0/10 range used by overlay VPNs) and private IPv6 ranges.
     * No name lookup is done here.
     */
    fun isPrivateHost(host: String): Boolean {
        val h = host.trim().trim('[', ']').lowercase()
        if (h.isEmpty()) return false
        if (h == "localhost" || h.endsWith(".local") || h.endsWith(".lan") || h.endsWith(".home.arpa")) return true
        if (h.contains(':')) {
            return h == "::1" || h.startsWith("fc") || h.startsWith("fd") || h.startsWith("fe80")
        }
        val parts = h.split('.')
        if (parts.size == 4 && parts.all { p -> p.isNotEmpty() && p.length <= 3 && p.all { it.isDigit() } }) {
            val n = parts.map { it.toInt() }
            if (n.any { it > 255 }) return false
            return n[0] == 10 ||
                n[0] == 127 ||
                (n[0] == 192 && n[1] == 168) ||
                (n[0] == 172 && n[1] in 16..31) ||
                (n[0] == 169 && n[1] == 254) ||
                (n[0] == 100 && n[1] in 64..127)
        }
        return !h.contains('.')
    }

    /** True for an http:// address outside the local network: the case that needs the user's acceptance. */
    fun needsInsecureConsent(url: String): Boolean = try {
        val u = URI(url.trim())
        u.scheme.equals("http", ignoreCase = true) && u.host != null && !isPrivateHost(u.host)
    } catch (e: Exception) {
        false
    }

    fun hostOf(url: String): String = try {
        URI(url.trim()).host ?: url
    } catch (e: Exception) {
        url
    }
}
