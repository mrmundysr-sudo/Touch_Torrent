package com.mundymorning.touchtorrent.search

import org.junit.Assert.*
import org.junit.Test

class WebsiteV2Test {
    private val hash = "0123456789abcdef0123456789abcdef01234567"
    private val jsonDefinition = """{"schemaVersion":2,"name":"JSON","format":"json","searchUrl":"https://example.org/search?q={q}","results":"data.items","title":"name","infoHash":"hash","sizeBytes":"size","seeders":"seeds","peers":"peers","uploadDate":"date","emptyResultTitle":"No results returned"}"""
    private val htmlDefinition = """{"schemaVersion":2,"name":"HTML","searchUrl":"https://example.org/search?q={q}","results":".row","title":".title","details":".title","detailMagnet":"a[href^=magnet:]"}"""
    private fun provider(raw: String): WebsiteProvider {
        val d = WebsiteDefinition.parse(raw)
        return WebsiteProvider(UserSource("user:v2", d.name, SourceType.Website, d.searchUrl, "", definition = d.json()))
    }
    @Test fun jsonNumericStringsAndNestedArray() {
        val t = provider(jsonDefinition).parseResults("""{"data":{"items":[{"name":"Image","hash":"$hash","size":"4096","seeds":5,"peers":"2","date":123}]}}""", "https://example.org/search").single()
        assertEquals(4096L, t.sizeBytes)
        assertEquals(5, t.seeders)
        assertEquals(2, t.peers)
        assertEquals(123L, t.uploadDateEpochSec)
        assertTrue(t.magnetUri!!.contains(hash))
    }
    @Test fun jsonRootArrayAndEmptySentinel() {
        val p = provider(jsonDefinition.replace("data.items", "$"))
        assertEquals(1, p.parseResults("""[{"name":"Image","hash":"$hash"}]""", "https://example.org/search").size)
        assertTrue(p.parseResults("[]", "https://example.org/search").isEmpty())
        assertTrue(p.parseResults("""[{"name":"No results returned","hash":"0000000000000000000000000000000000000000"}]""", "https://example.org/search").isEmpty())
    }
    @Test fun jsonRejectsMissingArrayAndInvalidHashes() {
        val p = provider(jsonDefinition)
        listOf("<html>challenge</html>", "{}", """{"data":{"items":[{"name":"Image","hash":"bad"}]}}""").forEach {
            assertTrue(runCatching { p.parseResults(it, "https://example.org/") }.isFailure)
        }
    }
    @Test fun detailOnlyRowsRemainDownloadableAndStayOnHost() {
        val p = provider(htmlDefinition)
        val t = p.parseResults("""<div class=row><a class=title href=/item/1>Image</a></div>""", "https://example.org/search").single()
        assertNull(t.magnetUri)
        assertEquals("https://example.org/item/1", t.downloadPageUrl)
        assertEquals("a[href^=magnet:]", t.downloadMagnetSelector)
        assertTrue(runCatching { p.parseResults("""<div class=row><a class=title href=https://other.org/item/1>Image</a></div>""", "https://example.org/search") }.isFailure)
        assertEquals("magnet:?xt=urn:btih:$hash", WebsiteProvider.parseDetailMagnet("""<a href="magnet:?xt=urn:btih:$hash">Get</a>""", t.downloadMagnetSelector!!))
        assertTrue(runCatching { WebsiteProvider.parseDetailMagnet("<p>Challenge</p>", t.downloadMagnetSelector!!) }.isFailure)
    }
    @Test fun versionsRoundTripAndExistingV1StillWorks() {
        listOf(jsonDefinition, htmlDefinition).forEach { val d = WebsiteDefinition.parse(it); assertEquals(d, WebsiteDefinition.parse(d.json())) }
        val v1 = """{"schemaVersion":1,"name":"Old","searchUrl":"https://example.org/?q={q}","results":".row","title":".title","magnet":".magnet"}"""
        assertEquals(1, WebsiteDefinition.parse(v1).schemaVersion)
        assertTrue(runCatching { WebsiteDefinition.parse(jsonDefinition.replace("data.items", "$.items[*]")) }.isFailure)
        assertTrue(runCatching { WebsiteDefinition.parse(jsonDefinition.replace("\"json\"", "\"script\"")) }.isFailure)
    }
}
