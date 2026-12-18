package com.zovyra.tv.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.zovyra.tv.data.Catalog
import com.zovyra.tv.data.Library
import com.zovyra.tv.data.EpisodeRef
import com.zovyra.tv.data.StreamCandidate
import com.zovyra.tv.data.Work
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The whole app: one screen, search, and the player. There is no home screen
 * and no catalogue to browse; the search is the app.
 */
@Composable
fun App(
    demoQuery: String? = null,
    demoStreamUrl: String? = null,
    demoStreamReferer: String? = null,
    demoAutoOpen: Boolean = false,
    demoPinned: Boolean = false,
    testDownloadUrl: String = "",
    demoScreen: String? = null,
    autoDownload: Boolean = false,
    cardDownloadDemo: Boolean = false,
    /** CI only: open this work's own page directly, so a series can be photographed. */
    demoWatchUrl: String = "",
    demoWatchSource: String = "",
    /** CI only: follow the series and run the episode check, to see what it says. */
    demoBellProbe: Boolean = false,
    /** CI only: prove one named source on its own, by opening its first result. */
    demoProvider: String = "",
    /** CI only: open the quality sheet as soon as a film is up. */
    demoQuality: Boolean = false
) {
    var screen by remember { mutableStateOf<Screen>(Screen.Home) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Work>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var recent by remember { mutableStateOf<List<String>>(emptyList()) }
    var diagnostic by remember { mutableStateOf("") }
    // Where the player goes back to: the list it was opened from.
    var watchBack by remember { mutableStateOf<Screen>(Screen.Results) }
    // What each result card's own control shows, by work id.
    var cardStates by remember {
        mutableStateOf<Map<String, com.zovyra.tv.ui.CardDownload>>(emptyMap())
    }
    var autoOpenId by remember { mutableStateOf<String?>(null) }
    // What the mini player resumes into when it is tapped.
    var lastWatch by remember { mutableStateOf<Screen.Watch?>(null) }
    var posters by remember { mutableStateOf<Map<String, androidx.compose.ui.graphics.ImageBitmap>>(emptyMap()) }
    // Artwork found on a work's own page when its listing row had none.
    var resolvedPosters by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val scope = rememberCoroutineScope()
    // Only used by the CI diagnostics path.
    val ciContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val context = androidx.compose.ui.platform.LocalContext.current
    // One player for the whole app: it keeps playing when the page is left, and
    // the mini player is the same player seen smaller.
    val player = remember { androidx.media3.exoplayer.ExoPlayer.Builder(context).build() }
    androidx.compose.runtime.DisposableEffect(player) {
        onDispose { player.release() }
    }
    var searchJob by remember { mutableStateOf<Job?>(null) }

    fun runSearch(text: String) {
        searchJob?.cancel()
        if (text.isBlank()) {
            results = emptyList()
            loading = false
            return
        }
        loading = true
        searchJob = scope.launch {
            delay(350)
            val outcome = try {
                Catalog.search(text)
            } catch (t: Throwable) {
                Catalog.Outcome(emptyList(), emptyList(), listOf(t.javaClass.simpleName + ": " + t.message))
            }
            results = outcome.works
            diagnostic = (outcome.perSource + outcome.errors).joinToString(" · ")
            loading = false
            if (outcome.works.isNotEmpty()) recent = (listOf(text) + recent).distinct().take(6)
            // A CI run needs one real resolved stream to feed the player
            // directly, without tapping anything.
            if (com.zovyra.tv.BuildConfig.CI_DIAGNOSTICS && outcome.works.isNotEmpty()) {
                val first = outcome.works.first()
                val resolved = runCatching { Catalog.streams(first) }.getOrNull()
                resolved?.candidates?.firstOrNull()?.let { candidate ->
                    android.util.Log.i("ZovyraCI", "stream_url=" + candidate.url)
                    android.util.Log.i("ZovyraCI", "stream_referer=" + candidate.referer)
                    // Also written where the CI run can pull it: parsing logcat
                    // inside the workflow proved fragile.
                    runCatching {
                        val dir = ciContext?.getExternalFilesDir(null) ?: return@runCatching
                        java.io.File(dir, "stream.txt").writeText(
                            candidate.url + "\n" + candidate.referer + "\n"
                        )
                    }
                }
                // A CI run can walk straight from the results into the player:
                // no taps, no second launch, no handoff to get wrong.
                if (demoAutoOpen) autoOpenId = first.id
                resolved?.errors?.takeIf { it.isNotEmpty() }?.let {
                    android.util.Log.i("ZovyraCI", "resolve_errors=" + it.joinToString(" | "))
                }
            }
            posters = emptyMap()
            // Rows without artwork: ask the work's page for it, once per work.
            outcome.works.filter { it.poster.isBlank() }.take(16).forEach { work ->
                launch {
                    val url = Catalog.posterOf(work)
                    if (!url.isNullOrBlank()) {
                        resolvedPosters = resolvedPosters + (work.id to url)
                        Posters.load(url)?.let { bitmap -> posters = posters + (url to bitmap) }
                    }
                }
            }
            outcome.works.mapNotNull { it.poster.takeIf { url -> url.isNotBlank() } }
                .distinct().take(24).forEach { url ->
                    launch {
                        Posters.load(url)?.let { bitmap ->
                            posters = posters + (url to bitmap)
                        }
                    }
                }
        }
    }

    // Seed the cards from what is already on the phone.
    androidx.compose.runtime.LaunchedEffect(Unit) {
        cardStates = Library.downloads(context).associate { d ->
            d.workId to com.zovyra.tv.ui.CardDownload(
                progress = if (d.done) 1f else d.progress,
                done = d.done,
                failed = d.failed
            )
        }
    }

    fun downloadFromCard(work: Work, fixedUrl: String = "") {
        if (cardStates[work.id]?.done == true) return
        cardStates = cardStates + (work.id to com.zovyra.tv.ui.CardDownload(0f))
        scope.launch {
            val candidate = if (fixedUrl.isNotBlank()) {
                StreamCandidate(url = fixedUrl, source = "")
            } else runCatching {
                if (work.kind == Work.Kind.SERIES) {
                    val all = Catalog.episodes(work)
                    val first = displayEpisodes(all).firstOrNull()
                    if (first != null) {
                        Catalog.streamsFor(work, all.filter { it.number == first.number })
                    } else {
                        Catalog.streams(work)
                    }
                } else {
                    Catalog.streams(work)
                }
            }.getOrNull()?.candidates?.firstOrNull()
            if (candidate == null) {
                cardStates = cardStates + (work.id to com.zovyra.tv.ui.CardDownload(0f, failed = true))
                return@launch
            }
            Library.download(
                context = context,
                workId = work.id,
                title = work.title,
                poster = work.poster,
                url = candidate.url,
                referer = candidate.referer
            ) { progress ->
                cardStates = cardStates + (
                    work.id to com.zovyra.tv.ui.CardDownload(
                        progress = progress.progress,
                        done = progress.done
                    )
                    )
            }
            val after = Library.downloads(context).firstOrNull { it.workId == work.id }
            cardStates = cardStates + (
                work.id to com.zovyra.tv.ui.CardDownload(
                    progress = if (after?.done == true) 1f else 0f,
                    done = after?.done == true,
                    failed = after == null || after.failed
                )
                )
        }
    }

    // A test run can drive the card's own control without a finger: the first
    // result starts downloading, so the ring and the tick can be photographed.
    androidx.compose.runtime.LaunchedEffect(results, cardDownloadDemo) {
        if (cardDownloadDemo && results.isNotEmpty()) {
            downloadFromCard(results.first(), testDownloadUrl)
        }
    }

    fun open(work: Work) {
        loading = true
        scope.launch {
            val allEpisodes = runCatching { Catalog.episodes(work) }.getOrDefault(emptyList())
            val display = displayEpisodes(allEpisodes)
            val streams = try {
                if (work.kind == Work.Kind.SERIES && allEpisodes.isNotEmpty()) {
                    Catalog.streamsFor(work, allEpisodes.filter { it.number == display.first().number })
                } else {
                    Catalog.streams(work)
                }
            } catch (t: Throwable) {
                Catalog.Streams(emptyList(), listOf(t.javaClass.simpleName + ": " + t.message))
            }
            loading = false
            diagnostic = streams.errors.joinToString(" · ")
            screen = Screen.Watch(work, streams.candidates, display, allEpisodes, 0)
        }
    }

    // A CI run can prove one source on its own: search that source, open its
    // first result, and say in the log what it found and what it can play.
    androidx.compose.runtime.LaunchedEffect(demoProvider) {
        if (demoProvider.isBlank()) return@LaunchedEffect
        val rows = Catalog.searchOne(demoProvider, demoQuery ?: "love")
        android.util.Log.i("ZovyraCI", "provider=" + demoProvider + " rows=" + rows.size)
        val first = rows.firstOrNull() ?: return@LaunchedEffect
        val work = Catalog.open(demoProvider, first.url) ?: return@LaunchedEffect
        open(work)
    }

    // A CI run can open one work's own page directly: a series page is only
    // reachable by searching for it and tapping a result, and the frames that
    // matter (the bell, the episodes) need that page.
    androidx.compose.runtime.LaunchedEffect(demoWatchUrl) {
        if (demoWatchUrl.isBlank()) return@LaunchedEffect
        val work = Catalog.open(demoWatchSource.ifBlank { "akwam" }, demoWatchUrl) ?: return@LaunchedEffect
        open(work)
    }

    // A CI run can open a library screen directly, so downloads and history can
    // be photographed with real content in them.
    androidx.compose.runtime.LaunchedEffect(demoScreen) {
        when (demoScreen) {
            "downloads" -> screen = Screen.Downloads
            "history" -> screen = Screen.History
        }
    }

    // A CI run walks from the results into the player by itself.
    androidx.compose.runtime.LaunchedEffect(autoOpenId, results) {
        val id = autoOpenId ?: return@LaunchedEffect
        results.firstOrNull { it.id == id }?.let { work ->
            autoOpenId = null
            open(work)
        }
    }

    // The system back button walks the app the way Android expects: results
    // return to the one screen, the player returns to the results, and only the
    // one screen closes the app.
    androidx.activity.compose.BackHandler(enabled = screen !is Screen.Home) {
        screen = when (screen) {
            is Screen.Watch -> Screen.Results
            else -> Screen.Home
        }
    }

    // A CI run can drop straight into the player with a URL the resolver
    // produced: the only way to see what the decoder does with it without
    // touching the screen.
    androidx.compose.runtime.LaunchedEffect(demoStreamUrl) {
        if (!demoStreamUrl.isNullOrBlank()) {
            screen = Screen.Watch(
                work = Work(id = "ci", title = "CI stream", kind = Work.Kind.MOVIE),
                streams = listOf(
                    StreamCandidate(url = demoStreamUrl, source = "ci", referer = demoStreamReferer.orEmpty())
                ),
                episodes = emptyList(),
                allEpisodes = emptyList(),
                startIndex = 0
            )
        }
    }

    // Driven from a test run: open the search state with a query already typed.
    androidx.compose.runtime.LaunchedEffect(demoQuery) {
        if (!demoQuery.isNullOrBlank()) {
            query = demoQuery
            screen = Screen.Results
            runSearch(demoQuery)
        }
    }

    when (val current = screen) {
        is Screen.Home -> OneScreen(
            recentSearches = recent,
            onSearch = {
                query = ""
                results = emptyList()
                screen = Screen.Results
            },
            onDownloads = { screen = Screen.Downloads },
            onHistory = { screen = Screen.History },
            onPickRecent = { picked ->
                query = picked
                screen = Screen.Results
                runSearch(picked)
            }
        )

        is Screen.Results -> androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
        SearchScreen(
            query = query,
            results = results.map { work ->
                com.zovyra.tv.ui.Work(
                    id = work.id,
                    title = work.title,
                    // The type word has its own line under the name, and the
                    // year sits beside it: the two things a card needs to say
                    // and the name itself never has to carry.
                    fact = listOf(
                        when (work.kind) {
                            com.zovyra.tv.data.Work.Kind.SERIES -> "مسلسل"
                            com.zovyra.tv.data.Work.Kind.MOVIE -> "فيلم"
                            else -> ""
                        },
                        work.year
                    ).filter { it.isNotBlank() }.joinToString(" · "),
                    poster = posters[work.poster.ifBlank { resolvedPosters[work.id].orEmpty() }]
                )
            },
            onBack = { screen = Screen.Home },
            onOpen = { row ->
                results.firstOrNull { it.id == row.id }?.let { open(it) }
            },
            downloads = cardStates,
            onDownload = { row ->
                results.firstOrNull { it.id == row.id }?.let { downloadFromCard(it) }
            },
            onQueryChange = { text ->
                query = text
                runSearch(text)
            },
            loading = loading,
            // A driven run must not open the keyboard: it covers the cards the
            // next step has to tap.
            focus = demoQuery.isNullOrBlank(),
            diagnostic = if (com.zovyra.tv.BuildConfig.CI_DIAGNOSTICS) diagnostic else ""
        )
        MiniPlayer(
            player = player,
            visible = lastWatch != null && player.currentMediaItem != null,
            title = lastWatch?.work?.title.orEmpty(),
            onOpen = { lastWatch?.let { screen = it } },
            onClose = {
                player.pause()
                player.clearMediaItems()
                lastWatch = null
            }
        )
        }

        is Screen.Downloads -> {
            var saved by remember { mutableStateOf<List<com.zovyra.tv.data.Downloaded>>(emptyList()) }
            var rows by remember { mutableStateOf<List<LibraryRow>>(emptyList()) }
            androidx.compose.runtime.LaunchedEffect(Unit) {
                val list = Library.downloads(context)
                saved = list
                rows = list.map { d ->
                    LibraryRow(
                        title = d.title,
                        detail = when {
                            d.done -> "محفوظ · " + megabytes(d.bytes)
                            d.failed -> "ما نزلش"
                            else -> "بينزل · " + (d.progress * 100).toInt() + "%"
                        },
                        poster = Posters.load(d.poster),
                        progress = if (d.done || d.failed) 0f else d.progress
                    )
                }
            }
            LibraryScreen(
                title = "التحميلات",
                emptyLine = "مفيش تحميلات لسه",
                rows = rows,
                onBack = { screen = Screen.Home },
                // A saved row plays from the file on the phone, with no network
                // and no resolving: the film he already has, opened where it is.
                onOpen = { index ->
                    val row = saved.getOrNull(index)
                    // A failed row tries again from where it came from.
                    if (row != null && row.failed && row.url.isNotBlank()) {
                        scope.launch {
                            // Resolve the film again before trying: an address
                            // from hours ago may be signed out of life, and a
                            // retry that fails again reads as the app giving up.
                            val fresh = runCatching {
                                val found = Catalog.search(row.title).works
                                val again = found.firstOrNull { it.id == row.workId }
                                    ?: found.firstOrNull { it.title.trim() == row.title.trim() }
                                again?.let { Catalog.streams(it).candidates.firstOrNull() }
                            }.getOrNull()
                            Library.download(
                                context = context,
                                workId = row.workId,
                                title = row.title,
                                poster = row.poster,
                                url = fresh?.url ?: row.url,
                                referer = fresh?.referer ?: row.referer
                            ) { progress ->
                                rows = rows.mapIndexed { at, shown ->
                                    if (at == index) shown.copy(
                                        detail = "بينزل · " + (progress.progress * 100).toInt() + "%",
                                        progress = progress.progress
                                    ) else shown
                                }
                            }
                            val after = Library.downloads(context)
                            saved = after
                            rows = after.map { d ->
                                LibraryRow(
                                    title = d.title,
                                    detail = when {
                                        d.done -> "محفوظ · " + megabytes(d.bytes)
                                        d.failed -> "ما نزلش"
                                        else -> "بينزل · " + (d.progress * 100).toInt() + "%"
                                    },
                                    poster = Posters.load(d.poster),
                                    progress = if (d.done || d.failed) 0f else d.progress
                                )
                            }
                        }
                    }
                    if (row != null && row.done && row.path.isNotBlank()) {
                        watchBack = Screen.Downloads
                        screen = Screen.Watch(
                            work = com.zovyra.tv.data.Work(
                                id = row.workId,
                                title = row.title,
                                poster = row.poster
                            ),
                            streams = listOf(
                                com.zovyra.tv.data.StreamCandidate(url = row.path, source = "")
                            ),
                            episodes = emptyList(),
                            allEpisodes = emptyList(),
                            startIndex = 0
                        )
                    }
                }
            )
        }

        is Screen.History -> {
            var rows by remember { mutableStateOf<List<LibraryRow>>(emptyList()) }
            androidx.compose.runtime.LaunchedEffect(Unit) {
                rows = Library.history(context).map { w ->
                    LibraryRow(
                        title = w.title,
                        detail = "وقفت عند " + clock(w.positionMs),
                        poster = Posters.load(w.poster),
                        progress = w.progress
                    )
                }
            }
            LibraryScreen(
                title = "آخر مشاهدة",
                emptyLine = "لسه مفيش حاجة اتفرجت عليها",
                rows = rows,
                onBack = { screen = Screen.Home }
            )
        }

        is Screen.Watch -> WatchScreen(
            player = player,
            work = current.work,
            streams = current.streams,
            episodes = current.episodes,
            startEpisode = current.startIndex,
            diagnostic = diagnostic,
            startPinned = demoPinned,
            testDownloadUrl = testDownloadUrl,
            bellProbe = demoBellProbe,
            qualityProbe = demoQuality,
            onViewDownloads = { screen = Screen.Downloads },
            onBack = { screen = watchBack },
            onSelectEpisode = { episode ->
                loading = true
                scope.launch {
                    val streams = try {
                        Catalog.streamsFor(
                            current.work,
                            current.allEpisodes.filter { it.number == episode.number }
                        )
                    } catch (t: Throwable) {
                        Catalog.Streams(emptyList(), listOf(t.javaClass.simpleName + ": " + t.message))
                    }
                    loading = false
                    diagnostic = streams.errors.joinToString(" · ")
                    val at = current.episodes.indexOfFirst { it.number == episode.number }
                    screen = Screen.Watch(
                        current.work,
                        streams.candidates,
                        current.episodes,
                        current.allEpisodes,
                        at.coerceAtLeast(0)
                    )
                }
            },
            autoDownload = autoDownload,
            related = results
                .filter { it.id != current.work.id }
                .take(12)
                .map { it.title to posters[it.poster.ifBlank { resolvedPosters[it.id].orEmpty() }] },
            onOpenRelated = { index ->
                val others = results.filter { it.id != current.work.id }.take(12)
                others.getOrNull(index)?.let { open(it) }
            },
            onNeedsStreams = {},
            onRetry = {
                loading = true
                scope.launch {
                    val streams = try {
                        if (current.work.kind == Work.Kind.SERIES && current.allEpisodes.isNotEmpty()) {
                            val number = current.episodes.getOrNull(current.startIndex)?.number
                            Catalog.streamsFor(
                                current.work,
                                current.allEpisodes.filter { it.number == number }
                            )
                        } else Catalog.streams(current.work)
                    } catch (t: Throwable) {
                        Catalog.Streams(emptyList(), listOf(t.javaClass.simpleName + ": " + t.message))
                    }
                    loading = false
                    diagnostic = streams.errors.joinToString(" · ")
                    screen = Screen.Watch(
                        current.work,
                        streams.candidates,
                        current.episodes,
                        current.allEpisodes,
                        current.startIndex
                    )
                }
            }
        )
    }
}

/** One strip entry per episode number, in order. */
private fun megabytes(bytes: Long): String = (bytes / (1024 * 1024)).toString() + " ميجا"

private fun clock(ms: Long): String {
    val total = (ms / 1000).toInt()
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

private fun displayEpisodes(refs: List<EpisodeRef>): List<EpisodeRef> =
    refs.groupBy { it.number }.toSortedMap().map { it.value.first() }

private fun episodeWork(work: Work, episode: EpisodeRef): Work = Work(
    id = episode.url,
    title = work.title,
    year = work.year,
    kind = Work.Kind.SERIES,
    poster = work.poster,
    pageUrl = episode.url,
    rows = listOf(
        com.zovyra.tv.data.TitleRow(
            title = work.title,
            url = episode.url,
            source = episode.source,
            kind = Work.Kind.SERIES,
            year = work.year
        )
    )
)

sealed interface Screen {
    data object Home : Screen
    data object Downloads : Screen
    data object History : Screen
    data object Results : Screen
    data class Watch(
        val work: Work,
        val streams: List<StreamCandidate>,
        /** One row per episode number, for the strip. */
        val episodes: List<EpisodeRef>,
        /** Every source's entry for every episode: the fallback behind the strip. */
        val allEpisodes: List<EpisodeRef>,
        val startIndex: Int
    ) : Screen
}
