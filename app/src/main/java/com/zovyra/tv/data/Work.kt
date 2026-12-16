package com.zovyra.tv.data

/**
 * One work, and every place it can be played from.
 *
 * The app shows works, never sources: a row on screen is a film or a series,
 * and the streams behind it are its own business. The player walks
 * [streams] in order until one plays and moves on silently when one does not,
 * so nothing about where a stream came from ever reaches the screen.
 */
data class Work(
    val id: String,
    val title: String,
    val year: String = "",
    val kind: Kind = Kind.UNKNOWN,
    val poster: String = "",
    val streams: List<StreamCandidate> = emptyList(),
    /** Where this work's own page lives, used to read its episodes. */
    val pageUrl: String = "",
    /** Every source's row for this work: the fill behind one result. */
    val rows: List<TitleRow> = emptyList()
) {
    enum class Kind { MOVIE, SERIES, UNKNOWN }
}

/** One way to play a work. Never shown to anyone. */
data class StreamCandidate(
    val url: String,
    val source: String,
    val quality: String = "",
    /** The Referer the host demands, empty when it does not. */
    val referer: String = "",
    /** The Origin some hosts demand, empty when they do not. */
    val origin: String = "",
    /** What the player must do to this stream before it can read it. */
    val unwrap: Unwrap = Unwrap.None,
    /** An HLS playlist rather than a file; the player feeds it a media source, not bytes. */
    val hls: Boolean = false
)

/** A row as a crawl produces it, before any merging. */
data class TitleRow(
    val title: String,
    val url: String,
    val source: String,
    val kind: Work.Kind = Work.Kind.UNKNOWN,
    val year: String = "",
    val poster: String = ""
)
