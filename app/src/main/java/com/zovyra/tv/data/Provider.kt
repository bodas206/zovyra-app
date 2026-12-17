package com.zovyra.tv.data

/**
 * One source, behind one interface.
 *
 * The app never names a source, so every source is interchangeable here: search
 * returns rows, a row becomes a work, and a work yields the streams that can
 * play it. Nothing above this interface knows where anything came from.
 *
 * Two of the three sources do not hand back a plain mp4: the player they embed
 * encrypts the head of the media and derives its key from a config in the page.
 * That is why a stream carries an [Unwrap] rather than being a bare URL - the
 * decryption step belongs to the provider that resolved it, not to the player.
 */
interface Provider {
    val id: String

    /** Titles matching what he typed. The every-word rule is applied above this. */
    suspend fun search(query: String): List<TitleRow>

    /** The work behind one row: its own page, its own artwork, its own kind. */
    suspend fun detail(row: TitleRow): Work

    /** Every way this provider can play that work, best first. */
    suspend fun streams(work: Work): List<StreamCandidate>

    /**
     * The episodes this provider has for a series, oldest first. A film returns
     * nothing. Episodes are merged across sources the same way works are, so one
     * source's gap is another source's episode.
     */
    suspend fun episodes(work: Work): List<EpisodeRef> = emptyList()
}

/**
 * Whether a scraped address is really a media address. A page can yield the
 * player's own swf or a half-escaped config value, and either one looks like a
 * stream until the player fails on it: better to drop it where it was found.
 */
fun looksLikeMedia(url: String): Boolean {
    if (!url.startsWith("http://") && !url.startsWith("https://")) return false
    if (url.contains("&quot;") || url.contains("&amp;") || url.contains("\"")) return false
    if (url.any { it == ' ' || it == '<' || it == '>' }) return false
    if (url.endsWith(".swf") || url.contains(".swf?")) return false
    return true
}

/** What must happen to a stream before the player can read it. */
sealed interface Unwrap {
    /** A plain URL that plays as it is. */
    data object None : Unwrap

    /**
     * The media's first bytes are encrypted and the rest follows in the clear.
     * The key and IV come from the page's own config; the provider derives them,
     * the player only applies them.
     */
    data class AesCtr(
        val key: ByteArray,
        val iv: ByteArray,
        val encryptedHeadBytes: Int
    ) : Unwrap
}

/** One episode as a source lists it, before any merging. */
data class EpisodeRef(
    val number: Int,
    val title: String,
    val url: String,
    val source: String,
    /**
     * When the source says this episode went up, in epoch millis, or 0 when it
     * does not say. This is the only thing that tells a series still running
     * from one that finished years ago: nothing in either source's markup
     * carries a "completed" flag.
     */
    val publishedAt: Long = 0L
)
