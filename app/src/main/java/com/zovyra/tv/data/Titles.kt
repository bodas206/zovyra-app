package com.zovyra.tv.data

import java.util.Locale

/**
 * How two rows are decided to be the same work.
 *
 * The rules, in the order they matter:
 *  - Arabic is folded first: diacritics and tatweel dropped, hamza and alef
 *    forms unified, ta-marbuta to ha, alef-maqsura to ya. «اسود» and «أسود» are
 *    the same word.
 *  - Release noise is removed: فيلم, مسلسل, الموسم, الحلقة, year, quality tags,
 *    مدبلج, مترجم. They describe the row, not the work.
 *  - A Latin name inside an Arabic title is the strongest signal there is, so
 *    the Latin words are pulled out and kept as their own key.
 *  - A key of one short generic word, with no year to confirm it, is not enough
 *    to merge on. A wrong merge is worse than a duplicate.
 */
object Titles {

    private val DIACRITICS = Regex("[\\u0610-\\u061a\\u064b-\\u065f\\u0670\\u06d6-\\u06dc\\u06df-\\u06e8\\u06ea-\\u06ed\\u0640]")

    private val NOISE = listOf(
        "فيلم", "مسلسل", "مسلسلات", "برنامج", "حلقة", "الحلقة", "الموسم", "موسم",
        "مدبلج", "مترجم", "مترجمة", "كامل", "كاملة", "جديد", "حصريا",
        "film", "movie", "series", "show", "season", "episode", "watch", "online",
        "hd", "fhd", "uhd", "4k", "1080p", "720p", "2160p", "web", "webdl", "web-dl",
        "bluray", "amzn", "the", "a", "of", "and", "part"
    )

    private val SEASON_WORDS = listOf("الاول", "الثاني", "الثالث", "الرابع", "الخامس", "السادس", "الاخير")

    fun fold(text: String): String {
        var t = DIACRITICS.replace(text, "")
        t = t.replace('إ', 'ا').replace('أ', 'ا').replace('آ', 'ا').replace('ٱ', 'ا')
        t = t.replace('ى', 'ي').replace('ئ', 'ي').replace('ؤ', 'و').replace('ة', 'ه')
        return t.lowercase(Locale.ROOT)
    }

    /** The normalised Arabic/Latin words of a title, with everything else gone. */
    fun words(title: String): List<String> {
        var t = fold(title)
        t = Regex("\\b(19\\d{2}|20\\d{2})\\b").replace(t, " ")
        for (word in SEASON_WORDS) t = t.replace(word, " ")
        t = Regex("\\b(s\\d{1,2}(e\\d{1,3})?)\\b").replace(t, " ")
        t = Regex("[^0-9a-z\\u0600-\\u06ff]+").replace(t, " ")
        return t.split(' ').filter { it.isNotBlank() && it !in NOISE }
    }

    private val TYPE_WORDS = Regex(
        "(?<![\\p{L}])(فيلم|مسلسل|مسلسلات|برنامج|انمي|أنمي|مشاهدة|تحميل)(?![\\p{L}])"
    )

    /**
     * What a listing adds after the name: «مترجم», «مدبلج», a quality tag. They
     * describe the row, and left in place they push the name into a second line
     * and the year off the card entirely.
     */
    private val TRAILING_NOISE = Regex(
        "(?i)\\s+(مترجم|مترجمة|مدبلج|مدبلجة|كامل|كاملة|حصريا|حصرياً|اون لاين|" +
            "online|hd|fhd|uhd|1080p|720p|2160p|web-dl|webdl|bluray|amzn)\\s*$"
    )

    private val TRAILING_YEAR = Regex("\\s*[(\\[]?(19\\d{2}|20\\d{2})[)\\]]?\\s*$")

    /**
     * The name on the card, and nothing else.
     *
     * A source writes its rows the way its own page reads: «فيلم Jack & Lou»,
     * «مسلسل كذا». That type word is not part of the name, and inside a card it
     * is worse than noise: an Arabic word in the middle of a Latin title gets
     * reordered by the bidi rules and the name comes apart across two lines.
     * The type is shown once, on its own line, by the card itself.
     *
     * The release year goes the same way: the card prints it on that line, so
     * leaving it in the name only pushes the name into an ellipsis.
     */
    fun display(title: String): String {
        var t = TYPE_WORDS.replace(title.trim(), " ")
        while (true) {
            val trimmed = TRAILING_NOISE.replace(t, "")
            if (trimmed == t) break
            t = trimmed
        }
        // A year only leaves when it reads as a release year and a name is
        // left behind: «Blade Runner 2049» keeps its own number.
        val thisYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
        TRAILING_YEAR.find(t)?.let { m ->
            val year = m.groupValues[1].toIntOrNull() ?: 0
            val withoutYear = t.removeRange(m.range.first, m.range.last + 1)
            val words = withoutYear.trim().split(' ').filter { it.isNotBlank() }
            if (year in 1900..(thisYear + 1) && words.size >= 2) t = withoutYear
        }
        t = Regex("\\s+").replace(t, " ").trim()
        t = t.trim(' ', '-', ':', '·', '|', ',', '.')
        return t.ifBlank { title.trim() }
    }

    /**
     * Whether the source's own words say film or series. Nothing is guessed from
     * a URL when the title itself says it, and a title that says neither stays
     * unknown rather than being forced into the wrong one: a film labelled a
     * series is a lie the viewer sees.
     */
    fun kindOf(title: String, url: String = ""): Work.Kind {
        val folded = fold(title)
        return when {
            folded.contains("مسلسل") || folded.contains("series") ||
                folded.contains("season") || folded.contains("موسم") -> Work.Kind.SERIES
            folded.contains("فيلم") || folded.contains("film") ||
                folded.contains("movie") -> Work.Kind.MOVIE
            url.contains("/series/") || url.contains("/episode/") -> Work.Kind.SERIES
            url.contains("/movie/") || url.contains("/film/") -> Work.Kind.MOVIE
            else -> Work.Kind.UNKNOWN
        }
    }

    /** The Latin words of a title: the original name, when the page kept it. */
    fun latinWords(title: String): List<String> =
        words(title).filter { w -> w.length >= 3 && w.all { c -> c.code < 128 } }

    fun yearOf(title: String): String =
        Regex("\\b(19\\d{2}|20\\d{2})\\b").find(title)?.value ?: ""

    /**
     * The key two rows must share to be the same work, plus whether that key is
     * strong enough to merge on its own.
     */
    fun key(title: String): Pair<String, Boolean> {
        val latin = latinWords(title)
        if (latin.isNotEmpty()) {
            val multi = latin.size > 1
            return latin.joinToString(" ") to multi
        }
        val all = words(title)
        return all.joinToString(" ") to (all.size > 1)
    }
}

/**
 * A row that is one episode of a series is not a result. Its title carries the
 * episode and often the season; the series is what the person searched for.
 * Returns the series name and the episode number when the title is an episode.
 */
object Episodes {

    private val EPISODE = Regex("""الحلقة\s*(\d+)""")
    private val SEASON = Regex("""الموسم\s*(\d+)""")
    private val LATIN = Regex("""\bS(\d{1,2})E(\d{1,3})\b""", RegexOption.IGNORE_CASE)

    data class Split(val series: String, val season: Int?, val episode: Int)

    fun split(title: String): Split? {
        val episode = EPISODE.find(title)?.groupValues?.get(1)?.toIntOrNull()
            ?: LATIN.find(title)?.groupValues?.get(2)?.toIntOrNull()
            ?: return null
        val season = SEASON.find(title)?.groupValues?.get(1)?.toIntOrNull()
            ?: LATIN.find(title)?.groupValues?.get(1)?.toIntOrNull()
        val series = title.substringBefore("الحلقة")
            .substringBefore("الموسم")
            .replace(LATIN, "")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (series.isBlank()) return null
        return Split(series, season, episode)
    }
}
