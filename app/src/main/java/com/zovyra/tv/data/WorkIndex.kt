package com.zovyra.tv.data

/**
 * Rows in, works out.
 *
 * Two rows become one work when their keys agree AND the merge is safe:
 *  - a multi-word key merges on its own;
 *  - a single-word key only merges when both rows publish the same year;
 *  - rows of different kinds never merge;
 *  - when either side is doubtful the rows stay apart, because a duplicate is
 *    a nuisance and a wrong merge is a lie.
 */
object WorkIndex {

    data class Result(
        val works: List<Work>,
        val rowsIn: Int,
        val rowsCollapsed: Int,
        val worksOnMoreThanOneSource: Int
    )

    fun build(rows: List<TitleRow>): Result {
        val buckets = LinkedHashMap<String, MutableList<TitleRow>>()
        val singles = mutableListOf<TitleRow>()

        for (row in rows) {
            val (key, strong) = Titles.key(row.title)
            if (key.isBlank()) {
                singles += row
                continue
            }
            if (!strong && row.year.isBlank()) {
                // A generic one-word title with no year is not evidence of
                // anything, so it never merges on its own.
                singles += row
                continue
            }
            buckets.getOrPut(key) { mutableListOf() } += row
        }

        val works = mutableListOf<Work>()
        var collapsed = 0
        var multiSource = 0

        for ((key, group) in buckets) {
            val byKindYear = LinkedHashMap<String, MutableList<TitleRow>>()
            for (row in group) {
                val y = row.year.ifBlank { Titles.yearOf(row.title) }
                val kind = row.kind
                // Merge only when the kind agrees and the year, when both
                // publish one, agrees too.
                val target = byKindYear.keys.firstOrNull { existing ->
                    val (ek, ey) = existing.split('|').let { it[0] to it[1] }
                    val ekind = Work.Kind.valueOf(ek)
                    (kind == Work.Kind.UNKNOWN || ekind == Work.Kind.UNKNOWN || kind == ekind) &&
                        (y.isBlank() || ey.isBlank() || y == ey)
                } ?: "${kind.name}|$y"
                byKindYear.getOrPut(target) { mutableListOf() } += row
            }
            for ((_, same) in byKindYear) {
                collapsed += same.size - 1
                val sources = same.map { it.source }.distinct()
                if (sources.size > 1) multiSource++
                val first = same.first()
                works += Work(
                    id = key,
                    title = displayTitle(same),
                    year = same.map { it.year.ifBlank { Titles.yearOf(it.title) } }.firstOrNull { it.isNotBlank() } ?: "",
                    kind = first.kind,
                    poster = same.firstOrNull { it.poster.isNotBlank() }?.poster ?: "",
                    pageUrl = first.url,
                    streams = same.map { StreamCandidate(url = it.url, source = it.source) },
                    rows = same.toList()
                )
            }
        }
        for (row in singles) {
            works += Work(
                id = row.url,
                title = Titles.display(row.title),
                year = row.year.ifBlank { Titles.yearOf(row.title) },
                kind = row.kind,
                poster = row.poster,
                pageUrl = row.url,
                streams = listOf(StreamCandidate(url = row.url, source = row.source)),
                rows = listOf(row)
            )
        }
        return Result(works, rows.size, collapsed, multiSource)
    }

    /** The shortest of the names, with the release noise already gone. */
    private fun displayTitle(rows: List<TitleRow>): String =
        Titles.display(rows.map { it.title }.minByOrNull { it.length } ?: "")
}
