package com.mundymorning.touchtorrent.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class FeedParserTest {
    private val torznab = """<?xml version="1.0" encoding="UTF-8"?>
<rss version="2.0" xmlns:torznab="http://torznab.com/schemas/2015/feed">
 <channel>
  <item>
   <title>Example Linux Image 24.04</title>
   <guid>abc-1</guid>
   <link>http://192.168.1.5:9117/dl/example.torrent</link>
   <pubDate>Mon, 02 Jan 2006 15:04:05 +0000</pubDate>
   <size>1000</size>
   <torznab:attr name="seeders" value="12"/>
   <torznab:attr name="peers" value="20"/>
   <torznab:attr name="category" value="4000"/>
   <torznab:attr name="magneturl" value="magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567"/>
  </item>
  <item>
   <title>No links here</title>
   <guid>abc-2</guid>
  </item>
 </channel>
</rss>"""

    @Test
    fun torznabItemIsRead() {
        val list = FeedParser.parseTorznab(torznab, "Mine")
        assertEquals(1, list.size)
        val t = list[0]
        assertEquals("Example Linux Image 24.04", t.name)
        assertEquals(1000L, t.sizeBytes)
        assertEquals(12, t.seeders)
        assertEquals(20, t.peers)
        assertEquals(Category.Apps, t.category)
        assertEquals(1136214245L, t.uploadDateEpochSec)
        assertTrue(t.magnetUri!!.startsWith("magnet:?xt=urn:btih:0123"))
        assertEquals("http://192.168.1.5:9117/dl/example.torrent", t.torrentFileUrl)
        assertEquals("Mine", t.providerName)
    }

    @Test
    fun torznabErrorElementBecomesAnError() {
        val e = assertThrows(IOException::class.java) {
            FeedParser.parseTorznab("""<error code="100" description="Incorrect user credentials"/>""", "Mine")
        }
        assertTrue(e.message!!.contains("Incorrect user credentials"))
    }

    @Test
    fun plainFeedUsesEnclosureOfTorrentType() {
        val rss = """<rss version="2.0"><channel>
            <item><title>Dataset A</title><link>https://example.org/a</link>
              <enclosure url="https://example.org/a.torrent" length="2048" type="application/x-bittorrent"/></item>
            <item><title>Web page only</title><link>https://example.org/page</link></item>
        </channel></rss>"""
        val list = FeedParser.parseFeed(rss, "Feed")
        assertEquals(1, list.size)
        assertEquals("https://example.org/a.torrent", list[0].torrentFileUrl)
        assertEquals(2048L, list[0].sizeBytes)
        assertNull(list[0].magnetUri)
    }

    @Test
    fun atomEntryWithEnclosureLinkIsRead() {
        val atom = """<feed xmlns="http://www.w3.org/2005/Atom">
            <entry><title>Atom item</title><id>urn:1</id>
              <link href="https://example.org/x" rel="alternate"/>
              <link href="https://example.org/x.torrent" rel="enclosure" type="application/x-bittorrent" length="55"/>
              <updated>2024-05-01T10:00:00Z</updated></entry></feed>"""
        val list = FeedParser.parseFeed(atom, "Atom")
        assertEquals(1, list.size)
        assertEquals("https://example.org/x.torrent", list[0].torrentFileUrl)
        assertEquals(55L, list[0].sizeBytes)
        assertNotNull(list[0].uploadDateEpochSec)
    }

    @Test
    fun infohashElementBuildsAMagnet() {
        val rss = """<rss version="2.0"><channel><item>
            <title>Some data set</title><category>Dataset</category>
            <infohash>7a1b0e3de563f31f4f770ca99a02598783fe8868</infohash>
            <guid>g1</guid><link>https://example.org/details/1</link><description/><size>156262989824</size>
        </item></channel></rss>"""
        val list = FeedParser.parseFeed(rss, "F")
        assertEquals(1, list.size)
        assertTrue(list[0].magnetUri!!.startsWith("magnet:?xt=urn:btih:7a1b0e3de563f31f4f770ca99a02598783fe8868"))
        assertEquals(156262989824L, list[0].sizeBytes)
        assertNull(list[0].torrentFileUrl)
    }

    @Test
    fun doctypeIsRefused() {
        assertThrows(IOException::class.java) {
            FeedParser.parseFeed("""<!DOCTYPE x [<!ENTITY a "b">]><rss><channel/></rss>""", "Bad")
        }
    }

    @Test
    fun filterKeepsOnlyEntriesWithAllWords() {
        val rss = """<rss><channel>
            <item><title>Ubuntu desktop</title><enclosure url="https://e.org/1.torrent" type="application/x-bittorrent"/></item>
            <item><title>Debian server</title><enclosure url="https://e.org/2.torrent" type="application/x-bittorrent"/></item>
        </channel></rss>"""
        val all = FeedParser.parseFeed(rss, "F")
        assertEquals(2, all.size)
        assertEquals(listOf("Ubuntu desktop"), FeedParser.filterByQuery(all, "ubuntu DESKTOP").map { it.name })
    }
}
