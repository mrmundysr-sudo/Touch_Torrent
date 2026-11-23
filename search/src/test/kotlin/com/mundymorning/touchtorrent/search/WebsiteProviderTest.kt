package com.mundymorning.touchtorrent.search

import org.junit.Assert.*
import org.junit.Test

class WebsiteProviderTest {
    private val raw = """{"schemaVersion":1,"name":"Example","searchUrl":"https://example.org/search?q={q}","results":".result","title":".title","magnet":"a.magnet","torrent":"a.torrent","details":".title"}"""
    private fun source(rawDefinition: String = raw) = WebsiteDefinition.parse(rawDefinition).let {
        UserSource("user:example", it.name, SourceType.Website, it.searchUrl, "", definition = it.json())
    }
    @Test fun parsesRelativeLinksAndRejectsUnsafeRows() {
        val provider = WebsiteProvider(source())
        val html = """<div class=result><a class=title href=/item/1>A &amp; B</a><a class=torrent href=/files/1.torrent>Get</a></div>
            <div class=result><a class=title>Unsafe</a><a class=torrent href='javascript:alert(1)'>Get</a></div>"""
        val result = provider.parseResults(html, "https://example.org/search?q=book")
        assertEquals(1, result.size)
        assertEquals("A & B", result.single().name)
        assertEquals("https://example.org/files/1.torrent", result.single().torrentFileUrl)
        assertEquals("https://example.org/item/1", result.single().detailsPageUrl)
    }
    @Test fun magnetAndDuplicateRows() {
        val html = """<div class=result><a class=title>Book</a><a class=magnet href="magnet:?xt=urn:btih:0123456789012345678901234567890123456789&amp;dn=Book">Get</a></div>"""
        val result = WebsiteProvider(source()).parseResults(html + html, "https://example.org/")
        assertEquals(1, result.size)
        assertTrue(result.single().magnetUri!!.contains("&dn=Book"))
    }
    @Test fun definitionRoundTripsAlongsideExistingSources() {
        val old = UserSource("user:old", "Home", SourceType.Torznab, "http://192.168.1.2/api", "secret")
        val sources = listOf(old, source())
        assertEquals(sources, SourceStore.decode(SourceStore.encode(sources)))
        assertEquals(2, ProviderRegistry.all(emptyList(), sources).size)
        assertEquals(1, ProviderRegistry.all(emptyList(), listOf(old, source().copy(definition = "broken"))).size)
    }
    @Test fun rejectsInvalidDefinitions() {
        listOf(raw.replace("https://", "http://"), raw.replace("{q}", "query"),
            raw.replace("https://example.org", "https://{q}.example.org"),
            raw.replace("https://example.org", "https://user:pass@example.org"),
            raw.replace("\".result\"", "\"[\""), raw.replace("\"schemaVersion\":1", "\"schemaVersion\":3"),
            raw.replace("\"schemaVersion\":1", "\"script\":\"code\",\"schemaVersion\":1"),
            "x".repeat(WebsiteDefinition.MAX_BYTES + 1)).forEach {
            assertTrue(runCatching { WebsiteDefinition.parse(it) }.isFailure)
        }
    }
    @Test fun clearErrorForChangedLayoutOrNoDownloadLinks() {
        val p = WebsiteProvider(source())
        assertTrue(runCatching { p.parseResults("<p>Browser challenge</p>", "https://example.org") }.exceptionOrNull()!!.message!!.contains("No result rows"))
        assertTrue(runCatching { p.parseResults("<div class=result><a class=title>No links</a></div>", "https://example.org") }.exceptionOrNull()!!.message!!.contains("no usable download links"))
    }
    @Test fun rssQueryPlaceholderIsAccepted() {
        assertNull(SourceStore.validate("Feed", "https://example.org/feed?q={q}"))
    }
}
