package com.zovyra.tv

import com.zovyra.tv.data.Http
import com.zovyra.tv.data.MySeedProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Proves the myseed path on the JVM with the real site: search, then a stream,
 * then the first bytes of that stream. Skipped when the machine has no network,
 * so the suite stays honest on a build box without one.
 */
class MySeedLiveTest {

    private fun online(): Boolean = runCatching {
        Http.get("https://myseed.sbs/", timeoutMs = 8_000).isNotBlank()
    }.getOrDefault(false)

    @Test
    fun searchFindsTitlesAndAStreamServesVideoBytes() = runBlocking {
        assumeTrue("no network", online())
        val provider = MySeedProvider()
        val rows = provider.search("الاختيار")
        assertTrue("search returned nothing", rows.isNotEmpty())
        // A CDN can answer 503 for one file and 206 for the next, so the proof
        // is "at least one real item plays", with the count stated.
        var checked = 0
        var played = 0
        var lastProblem = "nothing tried"
        for (row in rows.take(4)) {
            checked++
            val work = runCatching { provider.detail(row) }.getOrNull() ?: continue
            val streams = runCatching { provider.streams(work) }.getOrNull().orEmpty()
            for (stream in streams.take(2)) {
                val attempt = runCatching { Http.head(stream.url, referer = stream.referer) }
                if (attempt.isFailure) {
                    lastProblem = "media: ${attempt.exceptionOrNull()?.message}"
                    continue
                }
                val head = attempt.getOrThrow()
                if (String(head, Charsets.ISO_8859_1).contains("ftyp")) {
                    played++
                    break
                } else {
                    lastProblem = "no ftyp in the first bytes"
                }
            }
            if (played > 0) break
        }
        assertTrue("checked $checked items, none played ($lastProblem)", played > 0)
    }
}
