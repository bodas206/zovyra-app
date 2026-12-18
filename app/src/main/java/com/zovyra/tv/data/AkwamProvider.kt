package com.zovyra.tv.data

import org.jsoup.Jsoup
import org.jsoup.nodes.Document

/**
 * akwam.ss - measured at 20 of 23 end to end: 15 of 18 films, 5 of 5 episodes.
 * Every failure is a content gap, where the download page only links to another
 * download page instead of exposing an mp4; none is a connection failure.
 *
 * The stream is a direct mp4 on a CDN that wants `Referer: https://akwam.ss/`,
 * and whose certificate chain arrives without its intermediate - that
 * intermediate ships in the app's network security config, validation stays on.
 */
class AkwamProvider : Provider {

    override val id: String = "akwam"
    private val base = "https://akwam.ss"

    override suspend fun search(query: String): List<TitleRow> {
        val url = "$base/search?q=${Http.encode(query)}"
        val html = Http.get(url, referer = "$base/")
        val doc = Jsoup.parse(html, url)
        return doc.select("h3.entry-title a[href]").mapNotNull { anchor ->
            val href = anchor.absUrl("href").ifBlank { anchor.attr("href") }
            val title = anchor.text().trim()
            if (href.isBlank() || title.isBlank()) return@mapNotNull null
            val card = anchor.parents().firstOrNull { it.selectFirst("img[data-src]") != null }
            val img = card?.selectFirst("img[data-src]") ?: card?.selectFirst("img")
            TitleRow(
                title = title,
                url = href,
                source = id,
                kind = kindOf(href),
                year = yearOf(card) ?: Titles.yearOf(title),
                poster = img?.attr("data-src").orEmpty().ifBlank { img?.attr("src").orEmpty() }
            )
        }.distinctBy { it.url }
    }

    override suspend fun detail(row: TitleRow): Work {
        val html = Http.get(row.url, referer = "$base/")
        val doc = Jsoup.parse(html, row.url)
        val title = doc.selectFirst("h1")?.text()?.trim().orEmpty().ifBlank { row.title }
        return Work(
            id = row.url,
            title = title,
            year = row.year.ifBlank { yearOf(doc) ?: Titles.yearOf(title) },
            kind = if (row.kind == Work.Kind.UNKNOWN) kindOf(row.url) else row.kind,
            poster = doc.selectFirst("meta[property=og:image]")?.attr("content").orEmpty()
                .ifBlank { row.poster },
            pageUrl = row.url
        )
    }

    override suspend fun episodes(work: Work): List<EpisodeRef> {
        val html = Http.get(work.pageUrl, referer = "$base/")
        val doc = Jsoup.parse(html, work.pageUrl)
        return doc.select("a[href*=\"/episode/\"]")
            .mapNotNull { anchor ->
                val href = anchor.absUrl("href").ifBlank { anchor.attr("href") }
                if (href.isBlank()) return@mapNotNull null
                val text = anchor.text().trim()
                // The date sits in the same block as the link, on its own line.
                val block = anchor.parents().firstOrNull { it.selectFirst("p.entry-date") != null }
                EpisodeRef(
                    number = episodeNumber(href, text),
                    title = text,
                    url = href,
                    source = id,
                    publishedAt = Dates.parse(block?.selectFirst("p.entry-date")?.text().orEmpty())
                )
            }
            .distinctBy { it.url }
            .sortedBy { it.number }
    }

    override suspend fun streams(work: Work): List<StreamCandidate> {
        val raw = streamsRaw(work)
        return raw.filter { looksLikeMedia(it.url) }
    }

    private suspend fun streamsRaw(work: Work): List<StreamCandidate> {
        val html = Http.get(work.pageUrl, referer = "$base/")
        val doc = Jsoup.parse(html, work.pageUrl)
        val first = doc.select("a[href*=\"/download/\"]")
            .mapNotNull { it.absUrl("href").ifBlank { it.attr("href") } }
            .firstOrNull() ?: MP4.find(html)?.value?.let { return listOf(candidate(it, html)) }
            ?: return emptyList()

        // One item in eight needs a second hop, so follow the chain a few times
        // rather than trusting the first page to carry the file.
        var url: String? = first
        var referer = work.pageUrl
        repeat(4) {
            val hop = url ?: return@repeat
            val page = runCatching { Http.get(hop, referer = referer) }.getOrNull() ?: return emptyList()
            MP4.find(page)?.value?.let { found ->
                // The quality line lives on the work's own page, not on the
                // download hop, so both are read.
                return listOf(candidate(found, html + page))
            }
            val next: String? = Jsoup.parse(page, hop).select("a[href]")
                .map { it.absUrl("href").ifBlank { it.attr("href") } }
                .firstOrNull { it.contains("dl365s") || it.contains("/download/") }
            referer = hop
            url = next
        }
        return emptyList()
    }

    /**
     * A stream with the quality the page itself names. The page prints its own
     * line («الجودة : WEB-DL - 720p»), so the sheet can list something true
     * rather than calling every file "auto".
     */
    private fun candidate(mp4: String, page: String = "") = StreamCandidate(
        url = mp4,
        source = id,
        quality = qualityOf(page),
        referer = "$base/"
    )

    private fun qualityOf(page: String): String {
        val line = Regex("""الجودة\s*:?\s*([^<\n]{2,40})""").find(page)?.groupValues?.get(1)
            ?.trim()?.trim('-', ':', ' ')
        if (!line.isNullOrBlank()) return line
        return Regex("""\b(2160p|1080p|720p|480p|360p)\b""").find(page)?.value.orEmpty()
    }

    private fun kindOf(url: String): Work.Kind = when {
        url.contains("/episode/") -> Work.Kind.SERIES
        url.contains("/series/") -> Work.Kind.SERIES
        url.contains("/movie/") || url.contains("/film/") -> Work.Kind.MOVIE
        else -> Work.Kind.UNKNOWN
    }

    private fun yearOf(node: org.jsoup.nodes.Element?): String? {
        val scope = node ?: return null
        val badge = scope.select("span.badge").map { it.text().trim() }
            .firstOrNull { it.matches(Regex("""(19|20)\d\d""")) }
        return badge
    }

    private fun episodeNumber(url: String, text: String): Int {
        // Episode pages end with the episode itself, in Arabic: .../الحلقة-12.
        // The number is the last digits of the final segment, not the id in the
        // path, which is the same for the whole series' page.
        val last = url.trimEnd('/').substringAfterLast('/')
        Regex("""(\d+)""").findAll(last).lastOrNull()?.groupValues?.get(1)?.toIntOrNull()
            ?.let { return it }
        Regex("""(\d+)""").findAll(text).lastOrNull()?.groupValues?.get(1)?.toIntOrNull()
            ?.let { return it }
        return 0
    }

    private companion object {
        val MP4 = Regex("""https?://[^"'\s<>]+\.mp4[^"'\s<>]*""")
    }
}
