package com.zovyra.tv

import com.zovyra.tv.data.Catalog
import com.zovyra.tv.data.Work
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

/** The merged list, from live sources: one entry per work, with its fill behind it. */
class CatalogLiveTest {

    init { LiveTls.install() }

    @Test
    fun searchMergesSourcesIntoWorks() = runBlocking {
        val outcome = Catalog.search("الاختيار")
        val works = outcome.works
        println("perSource=${outcome.perSource} errors=${outcome.errors}")
        val multi = works.filter { it.rows.map { r -> r.source }.distinct().size > 1 }
        println("merged works=${works.size} multiSource=${multi.size}")
        works.take(6).forEach { w ->
            println("  ${w.kind} ${w.title} | sources=${w.rows.map { it.source }.distinct()} rows=${w.rows.size}")
        }
        assertTrue("no works", works.isNotEmpty())
        val top = works.first()
        val streams = Catalog.streams(top)
        println("streams for ${top.title}: ${streams.candidates.map { it.quality to it.url.takeLast(30) }}")
        assertTrue("no streams for the first work: ${streams.errors}", streams.candidates.isNotEmpty())
    }
}
