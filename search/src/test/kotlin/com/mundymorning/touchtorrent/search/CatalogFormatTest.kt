package com.mundymorning.touchtorrent.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class CatalogFormatTest {
    private val xml = """<?xml version="1.0"?>
<rss version="2.0" xmlns:academictorrents="http://academictorrents.com/"><channel><title>Academic Torrents</title>
<item><title>Big Image Set</title><category>Dataset</category>
 <infohash>7A1B0E3DE563F31F4F770CA99A02598783FE8868</infohash><guid>g1</guid><link>https://example.org/d/1</link><description/><size>156262989824</size></item>
<item><title>Bad hash item</title><category>Dataset</category><infohash>nothex</infohash><size>5</size></item>
<item><title>Speech corpus</title><category>Paper</category>
 <infohash>0123456789abcdef0123456789abcdef01234567</infohash><link>https://example.org/d/2</link><size>2048</size></item>
</channel></rss>"""

    @Test
    fun parsesItemsAndSkipsBadOnes() {
        val list = CatalogFormat.parseXml(xml)
        assertEquals(2, list.size)
        assertEquals("7a1b0e3de563f31f4f770ca99a02598783fe8868", list[0].infohash)
        assertEquals(156262989824L, list[0].sizeBytes)
        assertEquals("Dataset", list[0].category)
        assertEquals("Speech corpus", list[1].title)
    }

    @Test
    fun saveAndLoadRoundTrip() {
        val list = CatalogFormat.parseXml(xml)
        assertEquals(list, CatalogFormat.decode(CatalogFormat.encode(list)))
    }

    @Test
    fun searchNeedsEveryWordAndHonoursTheLimit() {
        val list = CatalogFormat.parseXml(xml)
        assertEquals(listOf("Big Image Set"), CatalogFormat.search(list, "image SET", 10).map { it.title })
        assertEquals(listOf("Speech corpus"), CatalogFormat.search(list, "paper", 10).map { it.title })
        assertEquals(1, CatalogFormat.search(list, "", 1).size)
        assertTrue(CatalogFormat.search(list, "nothing like this", 10).isEmpty())
    }

    @Test
    fun doctypeIsRefused() {
        assertThrows(IOException::class.java) { CatalogFormat.parseXml("""<!DOCTYPE a [<!ENTITY b "c">]><rss/>""") }
    }
}
