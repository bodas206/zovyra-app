package com.zovyra.tv

import com.zovyra.tv.data.AkwamProvider
import com.zovyra.tv.data.Http
import com.zovyra.tv.data.Work
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Runs the real chain against the live site: search, detail, stream, and the
 * first bytes of the media. This is the only kind of test that says a source
 * works; a green unit test over fixtures says nothing about the site.
 */
class AkwamLiveTest {

    private val provider = AkwamProvider()

    init { LiveTls.install() }

    @Test
    fun filmPlaysEndToEnd() = runBlocking {
        val rows = provider.search("الاختيار")
        println("akwam search rows=${rows.size} first=${rows.firstOrNull()?.title} ${rows.firstOrNull()?.url}")
        assertTrue("search returned nothing", rows.isNotEmpty())

        val films = rows.filter { it.kind == Work.Kind.MOVIE }
        val tries = (films + rows).distinctBy { it.url }.take(4)
        val notes = mutableListOf<String>()
        for (row in tries) {
            val work = try { provider.detail(row) } catch (t: Throwable) {
                notes += "${row.title}: detail ${t.message}"; null
            } ?: continue
            val streams = try { provider.streams(work) } catch (t: Throwable) {
                notes += "${row.title}: streams ${t.message}"; emptyList()
            }
            if (streams.isEmpty()) { notes += "${row.title}: no stream"; continue }
            for (s in streams.take(2)) {
                val bytes = try { Http.head(s.url, s.referer, s.origin, 512) } catch (t: Throwable) {
                    notes += "${row.title}: ${t.message}"; null
                } ?: continue
                val head = bytes.toString(Charsets.ISO_8859_1)
                val ok = head.contains("ftyp")
                notes += "${row.title}: ${if (ok) "PLAY" else "no ftyp"} ${s.url}"
                if (ok) {
                    println("akwam OK ${work.title} ${s.url}")
                    return@runBlocking
                }
            }
        }
        throw AssertionError("akwam: nothing played\n" + notes.joinToString("\n"))
    }

    @Test
    fun seriesListsEpisodesInOrder() = runBlocking {
        val rows = provider.search("الاختيار")
        val series = rows.firstOrNull { it.kind == Work.Kind.SERIES }
            ?: throw AssertionError("no series in results: ${rows.map { it.kind }}")
        val work = provider.detail(series)
        val eps = provider.episodes(work)
        println("akwam series=${work.title} episodes=${eps.size} numbers=${eps.take(6).map { it.number }}")
        assertTrue("no episodes for ${work.title}", eps.isNotEmpty())
        assertTrue("episodes out of order", eps.map { it.number } == eps.map { it.number }.sorted())
    }
}
