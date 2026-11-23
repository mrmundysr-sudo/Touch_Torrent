package com.mundymorning.touchtorrent.search

// The provider/result design follows prajwalch/TorrentSearch (MIT, Copyright (c) 2026 Prajwal Chapagain);
// see THIRD_PARTY_NOTICES.md. This is an adapted, reduced version, not a copy of its source files.

/** What kind of thing the user wants. */
enum class Category { All, Anime, Apps, Books, Games, Movies, Music, Series, Other }

/** One search result. Either [magnetUri] or [torrentFileUrl] (or both) lets the app start the download. */
data class Torrent(
    val id: String,
    val name: String,
    val sizeBytes: Long?,
    val seeders: Int?,
    val peers: Int?,
    val providerName: String,
    /** Upload date as seconds since 1970, if the provider knows it. */
    val uploadDateEpochSec: Long?,
    val category: Category?,
    val detailsPageUrl: String?,
    val magnetUri: String?,
    /** Direct link to a .torrent file, for providers that publish files instead of magnet links. */
    val torrentFileUrl: String?,
    /** Free text shown under the result, e.g. "1,234 downloads". */
    val note: String?,
    /** True when the user accepted the risk of unencrypted http:// for the source this result came from. */
    val allowPlainHttp: Boolean = false,
    /** Built-in providers may resolve their magnet from this details page on selection. */
    val downloadPageUrl: String? = null,
    /** CSS selector supplied by an imported definition for deferred magnet retrieval. */
    val downloadMagnetSelector: String? = null,
)

/** A source of search results. Any exception thrown from [search] is caught and shown as that provider's error. */
interface SearchProvider {
    /** Stable ID; saved in settings, so never change it between versions. */
    val id: String
    val name: String
    val url: String
    val supportedCategories: Set<Category>
    val enabledByDefault: Boolean

    /** True for a provider that keeps a saved copy of a catalog and can update it on request. */
    val canRefresh: Boolean get() = false

    /** Updates the saved copy now and returns a message for the user. Only called when [canRefresh] is true. */
    suspend fun refresh(): String = ""

    suspend fun search(query: String, category: Category): List<Torrent>
}

/** Results from all enabled providers plus a per-provider error message for the ones that failed. */
data class SearchOutcome(
    val results: List<Torrent>,
    /** Provider name to short error text. */
    val errors: Map<String, String>,
    /** Names of the providers that were asked. */
    val searched: List<String>,
)

fun formatSize(bytes: Long?): String {
    if (bytes == null || bytes < 0) return "size unknown"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var v = bytes.toDouble()
    var i = 0
    while (v >= 1024.0 && i < units.size - 1) {
        v /= 1024.0
        i++
    }
    return if (i == 0) "$bytes B" else String.format(java.util.Locale.US, "%.1f %s", v, units[i])
}
