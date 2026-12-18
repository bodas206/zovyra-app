package com.zovyra.tv.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/**
 * Every source behind one door.
 *
 * Search asks all of them at once and hands back works, never rows: two sources
 * carrying the same film produce one result. The streams and episodes behind
 * that result are collected from every source's row for it, so a gap on one
 * source is filled by another.
 */
object Catalog {

    // Order is the fallback order: the primary first, and akwam behind it, so a
    // source that answers nothing is simply not there.
    private val providers: List<Provider> =
        listOf(YamProvider(), MySeedProvider(), AkwamProvider(), DramaCafeProvider())

    private fun providerOf(id: String): Provider? = providers.firstOrNull { it.id == id }

    /**
     * CI only: one source's own search, so a run can prove each source on its
     * own instead of proving whichever one the merge happened to surface.
     */
    suspend fun searchOne(source: String, query: String): List<TitleRow> = withContext(Dispatchers.IO) {
        val provider = providerOf(source) ?: return@withContext emptyList()
        runCatching { provider.search(query) }.getOrNull().orEmpty()
    }

    /**
     * CI only: the work behind one page, so an emulator run can open a series
     * without searching for it and tapping through results.
     */
    suspend fun open(source: String, url: String): Work? = withContext(Dispatchers.IO) {
        val provider = providerOf(source) ?: return@withContext null
        val row = TitleRow(title = "", url = url, source = source, kind = Work.Kind.SERIES)
        // The rows are what tells the rest of the app which source to ask for
        // episodes: a work with no rows is a work with no episodes.
        runCatching { provider.detail(row).copy(rows = listOf(row)) }.getOrNull()
    }

    /** One source's episodes for a series, for the check that runs in the background. */
    suspend fun episodesOf(source: String, work: Work): List<EpisodeRef> =
        withContext(Dispatchers.IO) {
            val provider = providerOf(source) ?: return@withContext emptyList()
            runCatching { provider.episodes(work) }.getOrNull().orEmpty()
        }

    /**
     * CI only: ask every source for one title and for its streams, and say what
     * each one answered. A source that is listed but cannot play anything is
     * exactly what "only working sources" forbids, so it has to be measured
     * rather than assumed.
     */
    suspend fun probe(): List<String> = withContext(Dispatchers.IO) {
        providers.map { provider ->
            try {
                val rows = provider.search("love").take(2)
                val first = rows.firstOrNull()
                val streams = if (first == null) emptyList() else {
                    provider.streams(provider.detail(first))
                }
                provider.id + " rows=" + rows.size + " streams=" + streams.size +
                    streams.take(3).joinToString("") { s ->
                        " [" + s.quality.ifBlank { "-" } + " " + s.url.take(70) + "]"
                    }
            } catch (t: Throwable) {
                provider.id + " failed " + t::class.java.simpleName + ": " +
                    (t.message ?: "").take(90)
            }
        }
    }


    /**
     * A source can hand back a playlist address that does not end in .m3u8, so
     * the shape of the address decides how it is played rather than its tail.
     */
    private fun normalised(candidate: StreamCandidate): StreamCandidate {
        val url = candidate.url
        val looksHls = url.contains("/hls") || url.endsWith("master") || url.contains("master.m3u8")
        return if (looksHls && !candidate.hls) candidate.copy(hls = true) else candidate
    }

    /** What a search produced, and what each source said when it did not. */
    data class Outcome(
        val works: List<Work>,
        val perSource: List<String> = emptyList(),
        val errors: List<String> = emptyList()
    )

    suspend fun search(query: String): Outcome = withContext(Dispatchers.IO) {
        val results = coroutineScope {
            providers.mapIndexed { index, provider ->
                async {
                    val label = ('A' + index)
                    try {
                        // No single source may hold the screen: one that is
                        // slow or answering a challenge is dropped from this
                        // search and the others still arrive at once.
                        val rows = kotlinx.coroutines.withTimeoutOrNull(6_000L) {
                            provider.search(query)
                        } ?: emptyList()
                        Triple(label, rows, null as String?)
                    } catch (t: Throwable) {
                        Triple(label, emptyList<TitleRow>(), "$label ${t::class.java.simpleName}: ${t.message}")
                    }
                }
            }.awaitAll()
        }
        val allRows = results.flatMap { it.second }
        // An episode row is not a search result. It is folded back into the
        // series it belongs to, which is what the person is looking for.
        val rows = allRows.filter { Episodes.split(it.title) == null }
        val folded = allRows.size - rows.size
        val perSource = results.map { "${it.first}:${it.second.size}" } +
            (if (folded > 0) listOf("ep:$folded") else emptyList())
        val errors = results.mapNotNull { it.third }
        Outcome(
            works = WorkIndex.build(rows).works
                .sortedByDescending { work -> work.rows.map { it.source }.distinct().size },
            perSource = perSource,
            errors = errors
        )
    }

    /** Every playable rendition for one work, best quality first. */
    data class Streams(
        val candidates: List<StreamCandidate> = emptyList(),
        val errors: List<String> = emptyList()
    )

    suspend fun streams(work: Work): Streams = withContext(Dispatchers.IO) {
        val results = work.rows.map { row ->
            async {
                val provider = providerOf(row.source) ?: return@async (emptyList<StreamCandidate>() to null as String?)
                val page = Work(
                    id = row.url,
                    title = work.title,
                    year = work.year,
                    kind = work.kind,
                    poster = work.poster,
                    pageUrl = row.url
                )
                try {
                    provider.streams(page) to null
                } catch (t: Throwable) {
                    emptyList<StreamCandidate>() to "${t::class.java.simpleName}: ${t.message}"
                }
            }
        }.awaitAll()
        val candidates = results.flatMap { it.first }.map { normalised(it) }
        Streams(candidates
            .distinctBy { it.url }
            .sortedWith(
                compareByDescending<StreamCandidate> { heightOf(it.quality) }
                    .thenBy { if (it.hls) 1 else 0 }
            ), results.mapNotNull { it.second })
    }

    /**
     * The artwork for a work, from whichever source has one. A listing row
     * often carries no image; the work's own page nearly always does, so this
     * asks the detail page before anyone is shown a generated cover.
     */
    suspend fun posterOf(work: Work): String? = withContext(Dispatchers.IO) {
        work.rows.map { row ->
            async {
                val provider = providerOf(row.source) ?: return@async null
                runCatching { provider.detail(row).poster }.getOrNull()?.takeIf { it.isNotBlank() }
            }
        }.awaitAll().firstOrNull { !it.isNullOrBlank() }
    }

    /** Every episode of a series, oldest first, one entry per episode number. */
    suspend fun episodes(work: Work): List<EpisodeRef> = withContext(Dispatchers.IO) {
        val rows = work.rows.filter { it.kind == Work.Kind.SERIES }.ifEmpty { work.rows }
        rows.map { row ->
            async {
                val provider = providerOf(row.source) ?: return@async emptyList()
                val page = Work(id = row.url, title = work.title, kind = work.kind, pageUrl = row.url)
                runCatching { provider.episodes(page) }.getOrDefault(emptyList())
            }
        }.awaitAll().flatten()
            .filter { it.number > 0 }
            .sortedWith(compareBy({ it.number }, { it.source }))
    }

    /**
     * Every rendition of one episode across every source, best first. This is
     * what makes a failed source invisible: the next entry is the same episode
     * from somewhere else.
     */
    suspend fun streamsFor(work: Work, refs: List<EpisodeRef>): Streams = withContext(Dispatchers.IO) {
        val results = refs.map { ref ->
            async {
                val provider = providerOf(ref.source) ?: return@async (emptyList<StreamCandidate>() to null as String?)
                val page = Work(
                    id = ref.url,
                    title = work.title,
                    year = work.year,
                    kind = Work.Kind.SERIES,
                    poster = work.poster,
                    pageUrl = ref.url
                )
                try {
                    provider.streams(page) to null
                } catch (t: Throwable) {
                    emptyList<StreamCandidate>() to "${t::class.java.simpleName}: ${t.message}"
                }
            }
        }.awaitAll()
        Streams(
            candidates = results.flatMap { it.first }.map { normalised(it) }.distinctBy { it.url }
                .sortedWith(
                    compareByDescending<StreamCandidate> { heightOf(it.quality) }
                        .thenBy { if (it.hls) 1 else 0 }
                ),
            errors = results.mapNotNull { it.second }
        )
    }

    /** The quality a label states, in lines. A cam or telesync label counts low. */
    fun heightOf(label: String): Int {
        val lowered = label.lowercase()
        if (lowered.contains("cam") || lowered.contains("ts") || lowered.contains("telesync")) return 1
        return Regex("""(\d{3,4})""").find(label)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    }
}
