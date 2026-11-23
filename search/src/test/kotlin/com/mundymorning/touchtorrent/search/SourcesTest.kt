package com.mundymorning.touchtorrent.search

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SourcesTest {
    @Test
    fun privateHosts() {
        listOf("localhost", "192.168.1.20", "10.0.0.7", "172.16.5.5", "172.31.255.1", "127.0.0.1", "100.101.102.103", "jackett", "box.local", "[::1]", "fd12::1")
            .forEach { assertTrue(it, UrlRules.isPrivateHost(it)) }
        listOf("example.org", "172.32.0.1", "8.8.8.8", "100.200.1.1", "300.1.1.1", "archive.org")
            .forEach { assertFalse(it, UrlRules.isPrivateHost(it)) }
    }

    @Test
    fun validationRules() {
        assertNull(SourceStore.validate("Mine", "https://example.org/feed"))
        assertNull(SourceStore.validate("Home", "http://192.168.1.5:9117/api"))
        assertNotNull(SourceStore.validate("", "https://example.org/feed"))
        assertNotNull(SourceStore.validate("X", ""))
        assertNotNull(SourceStore.validate("X", "ftp://example.org/feed"))
        assertNotNull(SourceStore.validate("X", "http://example.org/feed"))
        assertNull(SourceStore.validate("X", "http://example.org/feed", allowInsecure = true))
        assertTrue(UrlRules.needsInsecureConsent("http://example.org/feed"))
        assertFalse(UrlRules.needsInsecureConsent("http://192.168.1.5/feed"))
        assertFalse(UrlRules.needsInsecureConsent("https://example.org/feed"))
        assertNotNull(SourceStore.validate("X".repeat(61), "https://example.org/feed"))
    }
}
