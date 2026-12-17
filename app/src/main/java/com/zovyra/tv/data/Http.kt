package com.zovyra.tv.data

import java.io.IOException
import java.net.HttpURLConnection
import javax.net.ssl.HttpsURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * One HTTP client for every source. Deliberately plain: a desktop Chrome
 * identity, an Arabic Accept-Language, an optional Referer, and a byte range
 * when we only want to prove that a stream serves video.
 */
object Http {

    const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/131.0.0.0 Safari/537.36"

    fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    /** Percent-encodes every path segment, leaving the separators alone. */
    fun encodePath(url: String): String {
        val schemeEnd = url.indexOf("://")
        if (schemeEnd < 0) return url
        val pathStart = url.indexOf('/', schemeEnd + 3)
        if (pathStart < 0) return url
        val head = url.substring(0, pathStart)
        val tail = url.substring(pathStart)
        val queryAt = tail.indexOf('?')
        val path = if (queryAt >= 0) tail.substring(0, queryAt) else tail
        val query = if (queryAt >= 0) tail.substring(queryAt) else ""
        val encoded = path.split('/').joinToString("/") { segment ->
            // Only encode what is not already ASCII: a URL that arrives
            // percent-encoded must not be encoded a second time, or every
            // request 404s on a doubled %25.
            if (segment.isEmpty() || segment.all { it.code < 128 }) segment
            else URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
        }
        return head + encoded + query
    }

    fun get(
        url: String,
        referer: String? = null,
        range: String? = null,
        origin: String? = null,
        timeoutMs: Int = 20_000
    ): String {
        val opened = URL(encodePath(url)).openConnection() as HttpURLConnection
        if (opened is HttpsURLConnection) LegacyTls.apply(opened)
        val connection = opened.apply {
            requestMethod = "GET"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", UA)
            setRequestProperty(
                "Accept",
                "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8"
            )
            setRequestProperty("Accept-Language", "ar,en-US;q=0.9,en;q=0.8")
            if (referer != null) setRequestProperty("Referer", referer)
            if (origin != null) setRequestProperty("Origin", origin)
            if (range != null) setRequestProperty("Range", range)
        }
        return try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("HTTP $code for $url")
            connection.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally {
            connection.disconnect()
        }
    }

    /** A whole small file - a poster, say - as bytes. */
    fun bytes(url: String, referer: String? = null, timeoutMs: Int = 20_000): ByteArray {
        val opened = URL(encodePath(url)).openConnection() as HttpURLConnection
        if (opened is HttpsURLConnection) LegacyTls.apply(opened)
        val connection = opened.apply {
            requestMethod = "GET"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", UA)
            setRequestProperty("Accept", "image/avif,image/webp,image/*,*/*;q=0.8")
            setRequestProperty("Accept-Language", "ar,en;q=0.9")
            if (referer != null) setRequestProperty("Referer", referer)
        }
        return try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("HTTP $code for $url")
            connection.inputStream.use { it.readBytes() }
        } finally {
            connection.disconnect()
        }
    }

    /** Reads the first bytes of a stream, which is all it takes to know it is video. */
    fun head(url: String, referer: String?, origin: String? = null, bytes: Int = 4096): ByteArray {
        val opened = URL(encodePath(url)).openConnection() as HttpURLConnection
        if (opened is HttpsURLConnection) LegacyTls.apply(opened)
        val connection = opened.apply {
            requestMethod = "GET"
            connectTimeout = 20_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", UA)
            setRequestProperty("Accept-Language", "ar")
            setRequestProperty("Range", "bytes=0-${bytes - 1}")
            if (referer != null) setRequestProperty("Referer", referer)
            if (origin != null) setRequestProperty("Origin", origin)
        }
        return try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("HTTP $code for $url")
            connection.inputStream.use { input ->
                val buffer = ByteArray(bytes)
                var read = 0
                while (read < bytes) {
                    val n = input.read(buffer, read, bytes - read)
                    if (n <= 0) break
                    read += n
                }
                buffer.copyOf(read)
            }
        } finally {
            connection.disconnect()
        }
    }
}
