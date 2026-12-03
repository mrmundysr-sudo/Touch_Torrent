package com.mundymorning.touchtorrent.search

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Minimal HTTP GET helper (no third-party client), used by providers and for fetching .torrent files. */
object Http {
    const val USER_AGENT = "TouchTorrent/0.1 (Android)"
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 15_000

    suspend fun getText(url: String, allowPlainHttp: Boolean = false, maxBytes: Int = MAX_TEXT_BYTES, httpsOnly: Boolean = false): String =
        String(getBytes(url, maxBytes, allowPlainHttp, httpsOnly), Charsets.UTF_8)

    /** Downloads at most [maxBytes] bytes; throws [IOException] on a non-200 answer or when the body is larger. */
    suspend fun getBytes(url: String, maxBytes: Int = MAX_FILE_BYTES, allowPlainHttp: Boolean = false, httpsOnly: Boolean = false): ByteArray = withContext(Dispatchers.IO) {
        var target = url
        var redirects = 0
        while (true) {
        val parsed = URL(target)
        if (parsed.protocol !in listOf("http", "https") || parsed.userInfo != null ||
            (httpsOnly && parsed.protocol != "https")) throw IOException("Unsupported or insecure redirect address")
        if (parsed.protocol.equals("http", ignoreCase = true) && !allowPlainHttp && !UrlRules.isPrivateHost(parsed.host)) {
            throw IOException("Plain http:// is only allowed for devices on your own network; use https://")
        }
        val conn = parsed.openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = CONNECT_TIMEOUT_MS
            conn.readTimeout = READ_TIMEOUT_MS
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("User-Agent", USER_AGENT)
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                if (++redirects > 5) throw IOException("Too many redirects")
                val location = conn.getHeaderField("Location") ?: throw IOException("Redirect has no destination")
                target = URL(parsed, location).toString()
                continue
            }
            if (code != HttpURLConnection.HTTP_OK) {
                val hint = when (code) {
                    401, 403 -> " (the server refused access; the item may be private or restricted)"
                    404 -> " (not found)"
                    429 -> " (too many requests, try again later)"
                    else -> ""
                }
                throw IOException("HTTP $code from ${conn.url.host}$hint")
            }
            return@withContext conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > maxBytes) throw IOException("Response is larger than $maxBytes bytes")
                }
                out.toByteArray()
            }
        } finally {
            conn.disconnect()
        }
        }
        @Suppress("UNREACHABLE_CODE")
        throw IOException("No response")
    }

    private const val MAX_TEXT_BYTES = 4 * 1024 * 1024
    private const val MAX_FILE_BYTES = 8 * 1024 * 1024
}
