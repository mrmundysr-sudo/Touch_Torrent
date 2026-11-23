package com.mundymorning.touchtorrent.search

import org.junit.Assert.*
import org.junit.Test

class RestoredProvidersTest {
    private val hash = "0123456789abcdef0123456789abcdef01234567"
    @Test fun fiveBuiltInsEnabledWithStableIds() {
        assertEquals(setOf("linuxtracker", "torrentscsv", "nyaasi", "1337x", "thepiratebay"), RestoredProviders.all().map { it.id }.toSet())
        assertTrue(RestoredProviders.all().all { it.enabledByDefault })
    }
    @Test fun csvJsonNumericFieldsAndHashValidation() {
        val rows = TorrentsCsv().parse("""{"torrents":[{"name":"Linux image","infohash":"$hash","size_bytes":1234,"seeders":5,"leechers":2,"created_unix":100},{"name":"Bad","infohash":"bad"}]}""")
        assertEquals(1, rows.size)
        assertEquals(1234L, rows.single().sizeBytes)
        assertEquals(5, rows.single().seeders)
        assertTrue(rows.single().magnetUri!!.contains(hash))
        assertTrue(TorrentsCsv().parse("""{"torrents":[]}""").isEmpty())
    }
    @Test fun pirateBayStringNumbersAndEmptySentinel() {
        val p = PirateBay()
        val t = p.parse("""[{"id":"123","name":"Linux image","info_hash":"$hash","size":"2048","seeders":"7","leechers":"3","added":"200"}]""").single()
        assertEquals(2048L, t.sizeBytes)
        assertEquals(7, t.seeders)
        assertEquals("https://thepiratebay.org/description.php?id=123", t.detailsPageUrl)
        assertTrue(p.parse("""[{"name":"No results returned","info_hash":"0000000000000000000000000000000000000000"}]""").isEmpty())
    }
    @Test fun nyaaDirectLinksAndMetadata() {
        val t = Nyaa().parse("""<table class=torrent-list><tbody><tr><td></td><td><a class=comments>3</a><a href=/view/123>Linux animation</a></td><td><a href=/download/123.torrent>file</a><a href="magnet:?xt=urn:btih:$hash">magnet</a></td><td>1.5 GiB</td><td data-timestamp=100></td><td>12</td><td>3</td></tr></tbody></table>""").single()
        assertEquals("Linux animation", t.name)
        assertEquals("https://nyaa.si/download/123.torrent", t.torrentFileUrl)
        assertEquals(1610612736L, t.sizeBytes)
        assertEquals(12, t.seeders)
    }
    @Test fun detailBasedSitesDeferDownloadLookup() {
        val linux = LinuxTracker().parse("""<table class=torrent-table><tbody><tr><td class=torrent-name-cell><a class=torrent-name href=/torrents/123/>Linux image</a></td><td></td><td></td><td>2 GB</td><td class=seeds><strong>10</strong></td><td class=leeches><strong>2</strong></td></tr></tbody></table>""").single()
        assertEquals("https://linuxtracker.org/torrents/123/", linux.downloadPageUrl)
        assertNull(linux.magnetUri)
        val x = X1337().parse("""<table class=table-list><tbody><tr><td class=name><a href=/sub/1/>Category</a><a href=/torrent/123/linux/>Linux</a></td><td class=seeds>20</td><td class=leeches>2</td><td class=size>2.5 GB<span>extra</span></td></tr></tbody></table>""").single()
        assertEquals("https://1337x.to/torrent/123/linux/", x.downloadPageUrl)
        assertEquals(2684354560L, x.sizeBytes)
        assertEquals(20, x.seeders)
    }
    @Test fun challengeIsErrorRatherThanFalseEmptyResults() {
        listOf<(String) -> List<Torrent>>(LinuxTracker()::parse, Nyaa()::parse, X1337()::parse).forEach {
            assertTrue(runCatching { it("<html>Checking your browser</html>") }.isFailure)
        }
    }
}
