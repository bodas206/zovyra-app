package com.zovyra.tv

import com.zovyra.tv.data.Catalog
import com.zovyra.tv.data.Work
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The series path on the Android runtime: tap a series, get episode 1, get its
 * streams from every source that has that episode. This is the code that runs
 * on his phone the moment he taps a series, so it has to execute here first.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SeriesFlowTest {

    @Test
    fun seriesResolvesEpisodeOneAcrossSources() = runBlocking {
        val outcome = Catalog.search("الاختيار")
        val series = outcome.works.firstOrNull { it.kind == Work.Kind.SERIES }
            ?: throw AssertionError("no series in ${outcome.works.size} works")
        val episodes = Catalog.episodes(series)
        println("series=${series.title} refs=${episodes.size} numbers=${episodes.map { it.number }.distinct().take(8)}")
        assertTrue("no episodes for ${series.title}", episodes.isNotEmpty())

        val firstNumber = episodes.minOf { it.number }
        val refs = episodes.filter { it.number == firstNumber }
        println("episode $firstNumber refs from sources=${refs.map { it.source }}")
        val streams = Catalog.streamsFor(series, refs)
        println("episode $firstNumber streams=${streams.candidates.size} errors=${streams.errors}")
        assertTrue("no streams for episode $firstNumber: ${streams.errors}", streams.candidates.isNotEmpty())
    }
}
