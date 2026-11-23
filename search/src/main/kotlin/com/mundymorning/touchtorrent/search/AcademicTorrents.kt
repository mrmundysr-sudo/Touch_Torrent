package com.mundymorning.touchtorrent.search

/**
 * Academic Torrents (research data sets). Its documentation lists no search address; it publishes an RSS feed of the
 * newest 30 entries (https://academictorrents.com/rss.xml) with the info hash in each item. This provider reads that
 * feed and keeps the entries that contain the search words, so it only ever finds recent entries. Off by default.
 */
class AcademicTorrents : SearchProvider {
    override val id = "academic-torrents"
    override val name = "Academic Torrents (newest 30)"
    override val url = "academictorrents.com"
    override val supportedCategories: Set<Category> = setOf(Category.All)
    override val enabledByDefault = false

    override suspend fun search(query: String, category: Category): List<Torrent> =
        FeedParser.filterByQuery(FeedParser.parseFeed(Http.getText(FEED_URL), name), query)

    private companion object {
        const val FEED_URL = "https://academictorrents.com/rss.xml"
    }
}
