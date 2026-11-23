package com.mundymorning.touchtorrent.search

/** A search source speaking the Torznab protocol (for example a feed the user runs themselves). */
class TorznabProvider(private val source: UserSource) : SearchProvider {
    override val id = source.id
    override val name = source.name
    override val url = UrlRules.hostOf(source.url) + if (UrlRules.needsInsecureConsent(source.url)) ", not encrypted" else ""
    override val supportedCategories: Set<Category> = Category.values().toSet()
    override val enabledByDefault = true

    override suspend fun search(query: String, category: Category): List<Torrent> {
        val base = source.url.trim()
        val sb = StringBuilder(base)
        sb.append(if (base.contains('?')) '&' else '?')
        sb.append("t=search&q=").append(FeedParser.encode(query))
        if (source.apiKey.isNotBlank()) sb.append("&apikey=").append(FeedParser.encode(source.apiKey.trim()))
        FeedParser.torznabCategories(category)?.let { sb.append("&cat=").append(it) }
        return FeedParser.parseTorznab(Http.getText(sb.toString(), source.allowInsecure), name, source.allowInsecure)
    }
}

/**
 * A plain RSS or Atom feed. If the address contains `{q}` it is replaced by the search words; otherwise the feed is
 * fetched as it is and the entries are filtered by the search words here.
 */
class FeedProvider(private val source: UserSource) : SearchProvider {
    override val id = source.id
    override val name = source.name
    override val url = UrlRules.hostOf(source.url) + if (UrlRules.needsInsecureConsent(source.url)) ", not encrypted" else ""
    override val supportedCategories: Set<Category> = setOf(Category.All)
    override val enabledByDefault = true

    override suspend fun search(query: String, category: Category): List<Torrent> {
        val templated = source.url.contains("{q}")
        val address = if (templated) source.url.trim().replace("{q}", FeedParser.encode(query)) else source.url.trim()
        val items = FeedParser.parseFeed(Http.getText(address, source.allowInsecure), name, source.allowInsecure)
        return if (templated) items else FeedParser.filterByQuery(items, query)
    }
}

/** Joins the providers that ship with the app and the sources the user added. */
object ProviderRegistry {
    fun providerFor(source: UserSource): SearchProvider = when (source.type) {
        SourceType.Website -> WebsiteProvider(source)
        SourceType.Torznab -> TorznabProvider(source)
        SourceType.Rss -> FeedProvider(source)
    }

    fun all(builtIns: List<SearchProvider>, sources: List<UserSource>): List<SearchProvider> =
        builtIns + sources.mapNotNull { runCatching { providerFor(it) }.getOrNull() }
}
