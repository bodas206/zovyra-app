package com.zovyra.tv.data

import org.jsoup.Jsoup
import org.jsoup.nodes.Document

/**
 * myseed.sbs - measured at 9 of 10 films playing end to end.
 *
 * Its listing paginates as /page/N/ and its search answers ?s=. The detail page
 * carries a direct mp4, and the CDN answers 403 without a Referer, so the
 * Referer is not optional here: it travels with the stream.
 */
class MySeedProvider : Provider {

    override val id: String = "myseed"
    private val base = "https://myseed.sbs"

    override suspend fun search(query: String): List<TitleRow> {
        val url = "$base/?s=${Http.encode(query)}"
        val html = Http.get(url, referer = "$base/")
        return parse(Jsoup.parse(html, url))
    }

    override suspend fun detail(row: TitleRow): Work {
        val html = Http.get(row.url, referer = "$base/")
        val doc = Jsoup.parse(html, row.url)
        val poster = doc.selectFirst("meta[property=og:image]")?.attr("content").orEmpty()
        val raw = doc.selectFirst("h1")?.text()?.ifBlank { null } ?: row.title
        return Work(
            id = row.url,
            // The name the card and the page show is the work's own name: the
            // source's «مسلسل الموسم الأول الحلقة 7 … مترجمة» is not a name.
            title = Titles.display(raw),
            year = Titles.yearOf(raw),
            kind = Titles.kindOf(raw, row.url),
            poster = poster,
            pageUrl = row.url
        )
    }

    override suspend fun streams(work: Work): List<StreamCandidate> {
        val raw = streamsRaw(work)
        return raw.filter { looksLikeMedia(it.url) }
    }

    private suspend fun streamsRaw(work: Work): List<StreamCandidate> {
        val html = Http.get(work.pageUrl, referer = "$base/")
        val mp4 = MP4.find(html)?.value ?: return emptyList()
        return listOf(
            StreamCandidate(url = mp4, source = id, referer = "$base/")
        )
    }

    private fun parse(doc: Document): List<TitleRow> = doc.select("a.movie__block[href]")
        .mapNotNull { anchor ->
            val title = anchor.attr("title").ifBlank {
                anchor.selectFirst("img")?.attr("alt").orEmpty()
            }
            if (title.isBlank()) return@mapNotNull null
            TitleRow(
                title = title,
                url = anchor.absUrl("href").ifBlank { anchor.attr("href") },
                source = id,
                kind = Work.Kind.MOVIE,
                year = Titles.yearOf(title),
                poster = anchor.selectFirst("img")?.attr("src").orEmpty()
            )
        }
        .distinctBy { it.url }

    private companion object {
        val MP4 = Regex("""https?://[^"'\s<>]+\.mp4[^"'\s<>]*""")
    }
}
