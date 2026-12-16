package com.zovyra.tv

import com.zovyra.tv.data.Catalog
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The search path on the Android runtime rather than a plain JVM: the same
 * classes the phone loads, the same HTTP stack. It cannot decode video, but it
 * does prove that a search on Android returns works and that nothing in the
 * repository graph throws before the screen draws.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AndroidRuntimeSearchTest {

    @Test
    fun searchReturnsWorksOnAndroid() = runBlocking {
        val outcome = Catalog.search("الاختيار")
        println("android search works=${outcome.works.size} perSource=${outcome.perSource} errors=${outcome.errors}")
        assertTrue("no works on the Android runtime: ${outcome.errors}", outcome.works.isNotEmpty())
        val top = outcome.works.first()
        val streams = Catalog.streams(top)
        println("android streams=${streams.candidates.size} errors=${streams.errors}")
    }
}
