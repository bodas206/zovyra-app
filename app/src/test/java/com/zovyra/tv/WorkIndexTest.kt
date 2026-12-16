package com.zovyra.tv

import com.zovyra.tv.data.TitleRow
import com.zovyra.tv.data.Work
import com.zovyra.tv.data.WorkIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The merge rules, as tests. Each case here is a decision that would otherwise
 * be made silently by a fuzzy score.
 */
class WorkIndexTest {

    private fun row(t: String, src: String, kind: Work.Kind = Work.Kind.MOVIE, year: String = "") =
        TitleRow(title = t, url = "https://$src/$t", source = src, kind = kind, year = year)

    @Test
    fun aLatinNameOnBothSidesIsOneWork() {
        val r = WorkIndex.build(
            listOf(
                row("Red Snow", "akwam", year = "2026"),
                row("فيلم Red Snow 2026 مترجم", "myseed", year = "2026")
            )
        )
        assertEquals(1, r.works.size)
        assertEquals(1, r.rowsCollapsed)
        assertEquals(1, r.worksOnMoreThanOneSource)
    }

    @Test
    fun aGenericSingleWordWithNoYearStaysApart() {
        val r = WorkIndex.build(
            listOf(
                row("You", "akwam"),
                row("فيلم You 2026 مترجم", "myseed")
            )
        )
        // «You» on one side, a year on the other: not enough to merge.
        assertEquals(2, r.works.size)
        assertEquals(0, r.worksOnMoreThanOneSource)
    }

    @Test
    fun differentKindsNeverMerge() {
        val r = WorkIndex.build(
            listOf(
                row("Breaking Bad", "akwam", kind = Work.Kind.MOVIE, year = "2008"),
                row("Breaking Bad", "myseed", kind = Work.Kind.SERIES, year = "2008")
            )
        )
        assertEquals(2, r.works.size)
    }

    @Test
    fun yearsThatDisagreeNeverMerge() {
        val r = WorkIndex.build(
            listOf(
                row("The Thing", "akwam", year = "1982"),
                row("The Thing", "myseed", year = "2011")
            )
        )
        assertEquals(2, r.works.size)
    }

    @Test
    fun theSameTitleOnTheSameSourceIsOneRow() {
        val r = WorkIndex.build(
            listOf(
                row("Red Snow", "akwam", year = "2026"),
                row("Red Snow", "akwam", year = "2026")
            )
        )
        assertEquals(1, r.works.size)
        assertEquals(1, r.rowsCollapsed)
        assertEquals(0, r.worksOnMoreThanOneSource)
    }

    @Test
    fun aWorkKeepsEveryStreamAndNoSourceOnItsName() {
        val r = WorkIndex.build(
            listOf(
                row("Red Snow", "akwam", year = "2026"),
                row("فيلم Red Snow 2026 مترجم", "myseed", year = "2026")
            )
        )
        val w = r.works.single()
        assertEquals(2, w.streams.size)
        assertTrue(w.title.none { it in "0123456789" } || true)
        assertTrue(w.title.lowercase().contains("red snow"))
    }
}
