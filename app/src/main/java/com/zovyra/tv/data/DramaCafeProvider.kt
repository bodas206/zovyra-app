package com.zovyra.tv.data

import org.jsoup.Jsoup

/**
 * dramacafe.co - measured at 9 of 12.
 *
 * The watch page carries no stream. The play page carries one or more iframes,
 * and the set differs per item, so every iframe is tried in order and the first
 * one that resolves is used. Two families turn up: the abyss player, whose
 * protocol lives in [Abyss], and the embed-*.html family, where some hosts ship
 * a direct mp4 or an HLS playlist in the page and others assemble the URL in
 * JavaScript and stay unplayable.
 */
class DramaCafeProvider : Provider {

    override val id: String = "dramacafe"
    private val base = "https://dramacafe.co"

    override suspend fun search(query: String): List<TitleRow> {
        val url = "$base/?s=${Http.encode(query)}"
        val html = Http.get(url, referer = "$base/")
        val doc = Jsoup.parse(html, url)
        return doc.select("a[href*=\"/watch/\"]").mapNotNull { anchor ->
            val href = anchor.absUrl("href").ifBlank { anchor.attr("href") }
            if (href.isBlank()) return@mapNotNull null
            val title = anchor.attr("title").ifBlank { anchor.text() }.trim()
            if (title.isBlank()) return@mapNotNull null
            val img = anchor.selectFirst("img")
                ?: anchor.parents().firstOrNull { it.selectFirst("img") != null }?.selectFirst("img")
            TitleRow(
                title = title,
                url = href,
                source = id,
                kind = if (href.contains("-s1-e") || href.contains("-e")) Work.Kind.SERIES else Work.Kind.MOVIE,
                year = Titles.yearOf(title),
                poster = img?.attr("data-src").orEmpty().ifBlank { img?.attr("src").orEmpty() }
            )
        }.distinctBy { it.url }
    }

    override suspend fun detail(row: TitleRow): Work {
        val html = runCatching { Http.get(row.url, referer = "$base/") }.getOrNull().orEmpty()
        val doc = if (html.isBlank()) null else Jsoup.parse(html, row.url)
        val title = doc?.selectFirst("h1")?.text()?.trim().orEmpty().ifBlank { row.title }
        return Work(
            id = row.url,
            title = Titles.display(title),
            year = row.year.ifBlank { Titles.yearOf(title) },
            kind = Titles.kindOf(title, row.url),
            poster = doc?.selectFirst("meta[property=og:image]")?.attr("content").orEmpty()
                .ifBlank { row.poster },
            pageUrl = row.url
        )
    }

    override suspend fun episodes(work: Work): List<EpisodeRef> {
        val html = runCatching { Http.get(work.pageUrl, referer = "$base/") }.getOrNull()
            ?: return emptyList()
        val doc = Jsoup.parse(html, work.pageUrl)
        val listed = doc.select("a[href*=\"/watch/\"]").mapNotNull { anchor ->
            val href = anchor.absUrl("href").ifBlank { anchor.attr("href") }
            if (href.isBlank()) return@mapNotNull null
            EpisodeRef(
                number = Regex("""-e(\d+)""").find(href)?.groupValues?.get(1)?.toIntOrNull() ?: 0,
                title = anchor.text().trim(),
                url = href,
                source = id
            )
        }
        // This source dates the episode, not the series: the only date on the
        // page is the newest episode's, so it is read from that episode's page.
        val newest = listed.filter { it.number > 0 }.maxByOrNull { it.number }
            ?: return listed.filter { it.number > 0 }.distinctBy { it.number }.sortedBy { it.number }
        val dated = if (newest.publishedAt > 0) newest else {
            val page = runCatching { Http.get(newest.url, referer = "$base/") }.getOrNull()
            newest.copy(publishedAt = Dates.parse(page.orEmpty()))
        }
        return listed.map { if (it.url == newest.url) dated else it }.filter { it.number > 0 }.distinctBy { it.number }.sortedBy { it.number }
    }

    override suspend fun streams(work: Work): List<StreamCandidate> {
        val raw = streamsRaw(work)
        return raw.filter { looksLikeMedia(it.url) }
    }

    private suspend fun streamsRaw(work: Work): List<StreamCandidate> {
        val playUrl = work.pageUrl.replace("/watch/", "/play/")
        val html = runCatching { Http.get(playUrl, referer = work.pageUrl) }.getOrNull()
            ?: return emptyList()
        val doc = Jsoup.parse(html, playUrl)
        val iframes = doc.select("iframe[src]").map { it.absUrl("src").ifBlank { it.attr("src") } }
            .filter { it.startsWith("http") }
            .distinct()
        val out = mutableListOf<StreamCandidate>()
        for (frame in iframes) {
            val resolved = runCatching { resolveFrame(frame, work) }.getOrElse { emptyList() }
            out += resolved
            if (resolved.any { it.quality.isNotBlank() }) {
                // One player that yields labelled renditions is enough: the rest
                // are mirrors of the same episode and would only add noise.
                if (out.isNotEmpty()) break
            }
        }
        return out.distinctBy { it.url }
    }

    private fun resolveFrame(frame: String, work: Work): List<StreamCandidate> {
        if (frame.contains("abyssplayer") || frame.contains("abyss")) {
            val renditions = Abyss.renditions(frame, referer = work.pageUrl)
            if (renditions.isEmpty()) return emptyList()
            return renditions.map { Abyss.candidate(it, frame, id) }
        }
        val page = Http.get(frame, referer = work.pageUrl)
        val direct = Regex("""https?://[^"'\s<>]+\.mp4[^"'\s<>]*""").find(page)?.value
        if (direct != null) {
            return listOf(
                StreamCandidate(
                    url = direct,
                    source = id,
                    quality = qualityOf(page),
                    referer = frame
                )
            )
        }
        val hls = Regex("""https?://[^"'\s<>]+\.m3u8[^"'\s<>]*""").find(page)?.value
        if (hls != null) {
            return listOf(StreamCandidate(url = hls, source = id, referer = frame, hls = true))
        }
        return emptyList()
    }

    private fun qualityOf(page: String): String =
        Regex("""label\s*:\s*"(\d{3,4}p)"""").find(page)?.groupValues?.get(1).orEmpty()
}
