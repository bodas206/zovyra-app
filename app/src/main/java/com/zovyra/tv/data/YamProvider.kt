package com.zovyra.tv.data

import org.jsoup.Jsoup
import org.jsoup.nodes.Document

/**
 * yam (yam.ahwaktv.net) - the primary source.
 *
 * A PHP Melody site: search.php?keywords=... and watch.php?vid=... Its pages
 * cannot be read with a plain request any more, because it answers one with a
 * browser challenge; [YamWeb] runs the page the way a browser would and hands
 * back the finished HTML, so the same selectors the old app proved still work.
 *
 * When the page never settles, every call here returns nothing. That is not a
 * failure of the app: the merge simply has no rows from this source, and the
 * next source fills the screen.
 */
class YamProvider : Provider {

    override val id: String = "yam"
    private val base = "https://yam.ahwaktv.net"

    private fun context(): android.content.Context? = AppCtx.context

    private suspend fun page(url: String): Document? {
        val app = context() ?: return null
        val html = YamWeb.fetch(app, url, referer = "$base/") ?: return null
        if (html.isBlank()) return null
        return Jsoup.parse(html, url)
    }

    override suspend fun search(query: String): List<TitleRow> {
        val url = "$base/search.php?keywords=${Http.encode(query)}"
        val doc = page(url) ?: return emptyList()
        return cards(doc)
    }

    override suspend fun detail(row: TitleRow): Work {
        val doc = page(row.url)
        val title = doc?.selectFirst("h1")?.text()?.trim().orEmpty().ifBlank { row.title }
        val poster = doc?.selectFirst("meta[property=og:image]")?.attr("content").orEmpty()
            .ifBlank { row.poster }
        return Work(
            id = row.url,
            title = title,
            year = row.year.ifBlank { Titles.yearOf(title) },
            kind = if (row.kind == Work.Kind.UNKNOWN) kindOf(row.url, title) else row.kind,
            poster = poster,
            pageUrl = row.url
        )
    }

    /** A series page lists its own episodes; a film lists none. */
    override suspend fun episodes(work: Work): List<EpisodeRef> {
        if (work.kind != Work.Kind.SERIES) return emptyList()
        val doc = page(work.pageUrl) ?: return emptyList()
        return doc.select("a[href*=watch.php], a[href*=video.php]")
            .mapNotNull { anchor ->
                val href = anchor.absUrl("href").ifBlank { anchor.attr("href") }
                if (href.isBlank() || href == work.pageUrl) return@mapNotNull null
                val text = anchor.text().trim()
                val number = Regex("""(?:الحلقة|حلقة|episode)\s*(\d{1,4})""", RegexOption.IGNORE_CASE)
                    .find(text)?.groupValues?.get(1)?.toIntOrNull()
                    ?: Regex("""-(\d{1,4})/?$""").find(href)?.groupValues?.get(1)?.toIntOrNull()
                    ?: return@mapNotNull null
                EpisodeRef(number = number, title = text, url = href, source = id)
            }
            .distinctBy { it.number }
            .sortedBy { it.number }
    }

    override suspend fun streams(work: Work): List<StreamCandidate> {
        val doc = page(work.pageUrl) ?: return emptyList()
        val html = doc.outerHtml()
        val out = mutableListOf<StreamCandidate>()
        // A player setup names its sources; the page also sometimes carries a
        // plain <source> or an og:video. Every one of them is a real address,
        // and the labelled ones are the qualities the sheet lists.
        val labelled = Regex(
            """\{\s*["']?(?:label|quality|height)["']?\s*:\s*["']?(\d{3,4}p?)["']?[^}]*?"""
                + """(?:file|src|url)["']?\s*:\s*["']([^"']+)["']""",
            RegexOption.IGNORE_CASE
        ).findAll(html).map { it.groupValues[1] to it.groupValues[2] }
        for ((label, url) in labelled) {
            if (!looksLikeMedia(url)) continue
            out += StreamCandidate(url = url, source = id, quality = label, referer = work.pageUrl)
        }
        val plain = Regex("""https?://[^"'\s<>\\]+\.(?:mp4|m3u8)[^"'\s<>\\]*""")
            .findAll(html).map { it.value }.distinct()
        for (url in plain) {
            if (!looksLikeMedia(url)) continue
            if (out.any { it.url == url }) continue
            out += StreamCandidate(
                url = url,
                source = id,
                quality = qualityOf(url),
                referer = work.pageUrl,
                hls = url.contains(".m3u8")
            )
        }
        return out
    }

    private fun qualityOf(url: String): String =
        Regex("""(\d{3,4})p""").find(url)?.groupValues?.get(1)?.let { it + "p" }.orEmpty()

    private fun cards(doc: Document): List<TitleRow> {
        val out = LinkedHashMap<String, TitleRow>()
        val blocks = doc.select(
            "ul.pm-ul-browse-videos li, div.pm-video-thumb, li.pm-video-thumb, .pm-grid-item"
        )
        for (block in blocks) {
            val anchor = block.selectFirst("a[href*=watch.php]")
                ?: block.selectFirst("a[href*=video.php]")
                ?: block.selectFirst("a[href]")
                ?: continue
            val href = anchor.absUrl("href").ifBlank { anchor.attr("href") }
            if (!href.startsWith("http")) continue
            val title = block.selectFirst(".caption h3 a")?.text()?.trim()
                ?: block.selectFirst("h3 a")?.text()?.trim()
                ?: block.selectFirst("h3")?.text()?.trim()
                ?: anchor.attr("title").trim()
                ?: continue
            if (title.isBlank()) continue
            val img = block.selectFirst("img")
            val poster = img?.attr("data-src").orEmpty().ifBlank { img?.attr("src").orEmpty() }
            out.putIfAbsent(
                href,
                TitleRow(
                    title = title,
                    url = href,
                    source = id,
                    kind = kindOf(href, title),
                    year = Titles.yearOf(title),
                    poster = poster
                )
            )
        }
        return out.values.toList()
    }

    private fun kindOf(url: String, title: String): Work.Kind {
        val folded = Titles.fold(title)
        return when {
            folded.contains("مسلسل") || folded.contains("series") -> Work.Kind.SERIES
            folded.contains("فيلم") || folded.contains("film") || folded.contains("movie") ->
                Work.Kind.MOVIE
            url.contains("series") -> Work.Kind.SERIES
            else -> Work.Kind.MOVIE
        }
    }
}
