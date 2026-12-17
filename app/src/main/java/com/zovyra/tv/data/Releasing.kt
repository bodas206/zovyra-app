package com.zovyra.tv.data

/**
 * Whether a series is still running.
 *
 * Neither source carries a "completed" flag anywhere in its markup, so this is
 * the one place the app makes a judgement rather than reading a fact: a series
 * counts as still running while its newest episode is younger than the window
 * below, and as finished once it is older. A weekly show gains an episode every
 * seven days and often takes a break, so the window is wide enough to survive a
 * gap without keeping a bell on something that ended months ago.
 *
 * Everything else here is read, not guessed: the newest episode's own date is
 * printed on the page, and the episode numbers are the source's own.
 */
object Releasing {

    /** Days after its newest episode a series stops counting as still running. */
    const val WINDOW_DAYS = 30L

    private const val DAY_MS = 24L * 60L * 60L * 1000L

    /** The most recent episode the source dated, or null when it dated none. */
    fun newest(episodes: List<EpisodeRef>): EpisodeRef? =
        episodes.filter { it.publishedAt > 0L }.maxByOrNull { it.publishedAt }

    fun isReleasing(episodes: List<EpisodeRef>, now: Long = System.currentTimeMillis()): Boolean {
        val latest = newest(episodes) ?: return false
        val age = now - latest.publishedAt
        return age >= 0L && age <= WINDOW_DAYS * DAY_MS
    }
}
