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
