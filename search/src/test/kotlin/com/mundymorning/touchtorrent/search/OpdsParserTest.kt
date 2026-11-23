package com.mundymorning.touchtorrent.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** The sample below is written from the OPDS format, not copied from a live answer (none could be fetched). */
class OpdsParserTest {
    private val xml = """<?xml version="1.0" encoding="UTF-8"?>
<feed xmlns="http://www.w3.org/2005/Atom">
 <title>Catalog</title>
 <entry>
  <id>urn:uuid:1111</id><title>Wikipedia (mini)</title><updated>2024-01-30T00:00:00Z</updated>
  <summary>Introduction of every article</summary><language>eng</language>
  <link rel="alternate" type="text/html" href="https://library.kiwix.org/viewer#wikipedia_en_mini"/>
  <link rel="http://opds-spec.org/image/thumbnail" type="image/png" href="https://example.org/i.png"/>
  <link rel="http://opds-spec.org/acquisition/open-access" type="application/x-zim" href="https://download.example.org/zim/wikipedia/wikipedia_en_mini_2024-01.zim.meta4" length="1234567"/>
 </entry>
 <entry><id>urn:uuid:2222</id><title>No download link</title><link rel="alternate" type="text/html" href="https://example.org/x"/></entry>
</feed>"""

    @Test
    fun entryBecomesAResultWithTheTorrentAddress() {
        val list = OpdsParser.parse(xml, "Kiwix")
        assertEquals(1, list.size)
        val t = list[0]
        assertEquals("Wikipedia (mini)", t.name)
        assertEquals(1234567L, t.sizeBytes)
        assertEquals("https://download.example.org/zim/wikipedia/wikipedia_en_mini_2024-01.zim.torrent", t.torrentFileUrl)
        assertEquals("https://library.kiwix.org/viewer#wikipedia_en_mini", t.detailsPageUrl)
        assertTrue(t.note!!.contains("Kiwix reader"))
        assertEquals(1706572800L, t.uploadDateEpochSec)
    }

    @Test
    fun torrentAddressRules() {
        assertEquals("https://h/x.zim.torrent", OpdsParser.torrentUrl("https://h/x.zim"))
        assertEquals("https://h/x.zim.torrent", OpdsParser.torrentUrl("https://h/x.zim.meta4"))
        assertEquals("https://h/x.zim.torrent", OpdsParser.torrentUrl("https://h/x.zim.torrent"))
        assertNull(OpdsParser.torrentUrl("https://h/page.html"))
        assertNull(OpdsParser.torrentUrl("ftp://h/x.zim"))
    }

    @Test
    fun doctypeIsRefused() {
        assertThrows(IOException::class.java) { OpdsParser.parse("""<!DOCTYPE a [<!ENTITY b "c">]><feed/>""", "Kiwix") }
    }
}
