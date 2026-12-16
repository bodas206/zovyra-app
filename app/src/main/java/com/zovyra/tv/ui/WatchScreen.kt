package com.zovyra.tv.ui

import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.zovyra.tv.data.EpisodeRef
import com.zovyra.tv.data.Http
import com.zovyra.tv.data.StreamCandidate
import com.zovyra.tv.data.Work

/**
 * The picture and the decoder.
 *
 * A stream that fails is not shown to anyone: the next candidate behind the
 * same work is tried silently, which is why a work carries every source's
 * rendition rather than one.
 */
@Composable
fun WatchScreen(
    work: Work,
    streams: List<StreamCandidate>,
    episodes: List<EpisodeRef>,
    startEpisode: Int,
    diagnostic: String = "",
    onBack: () -> Unit,
    onSelectEpisode: (EpisodeRef) -> Unit,
    onNeedsStreams: (EpisodeRef) -> Unit,
    onRetry: () -> Unit = {},
    autoDownload: Boolean = false
) {
    val context = LocalContext.current
    var index by remember(streams) { mutableStateOf(0) }
    var playing by remember { mutableStateOf(true) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var failure by remember { mutableStateOf("") }
    var buffering by remember { mutableStateOf(true) }

    val player = remember {
        ExoPlayer.Builder(context).build().apply { playWhenReady = true }
    }

    DisposableEffect(player) {
        onDispose { player.release() }
    }

    fun playAt(i: Int) {
        val candidate = streams.getOrNull(i) ?: return
        // The same identity the resolving hop used, on the media request and
        // across every redirect: a CDN that checks the Referer answers 503 to a
        // bare request, which is exactly the failure this fixes.
        val headers = mutableMapOf("Accept-Language" to "ar,en;q=0.9")
        if (candidate.referer.isNotBlank()) headers["Referer"] = candidate.referer
        if (candidate.origin.isNotBlank()) headers["Origin"] = candidate.origin
        val factory = DefaultHttpDataSource.Factory()
            .setUserAgent(Http.UA)
            .setAllowCrossProtocolRedirects(true)
            .setDefaultRequestProperties(headers)
        val source = if (candidate.hls) {
            HlsMediaSource.Factory(factory).createMediaSource(MediaItem.fromUri(candidate.url))
        } else {
            ProgressiveMediaSource.Factory(factory).createMediaSource(MediaItem.fromUri(candidate.url))
        }
        if (com.zovyra.tv.BuildConfig.CI_DIAGNOSTICS) {
            android.util.Log.i("ZovyraCI", "stream_url=" + candidate.url)
            android.util.Log.i("ZovyraCI", "stream_referer=" + candidate.referer)
        }
        player.setMediaSource(source)
        player.prepare()
        player.play()
    }

    // CI only: save the stream that is playing, so the downloads screen has a
    // real file in it rather than a promise.
    LaunchedEffect(streams, autoDownload) {
        if (autoDownload) {
            streams.firstOrNull()?.let { candidate ->
                com.zovyra.tv.data.Library.download(
                    context = context,
                    workId = work.id,
                    title = work.title,
                    poster = work.poster,
                    url = candidate.url,
                    referer = candidate.referer
                ) { }
            }
        }
    }

    LaunchedEffect(streams) {
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING || state == Player.STATE_IDLE
            }

            override fun onPlayerError(error: PlaybackException) {
                val code = error.cause?.let { cause ->
                    (cause as? androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)?.responseCode
                }
                val detail = (error.cause?.message ?: error.message).orEmpty().take(140)
                failure = error.errorCodeName + (code?.let { " HTTP $it" } ?: "") +
                    " · " + (error.cause?.javaClass?.simpleName ?: error.javaClass.simpleName) +
                    (if (detail.isNotBlank()) "\n" + detail else "")
                if (index + 1 < streams.size) {
                    index += 1
                    playAt(index)
                }
            }
        })
        if (streams.isNotEmpty()) playAt(0)
    }

    // What was watched, and where it stopped: written every few seconds so a
    // kill or a crash still leaves an honest position behind.
    LaunchedEffect(work.id) {
        while (true) {
            kotlinx.coroutines.delay(5_000)
            val position = player.currentPosition
            val duration = player.duration
            if (position > 3_000 && duration > 0) {
                com.zovyra.tv.data.Library.remember(
                    context,
                    com.zovyra.tv.data.Watched(
                        workId = work.id,
                        title = work.title,
                        poster = work.poster,
                        positionMs = position,
                        durationMs = duration,
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }
        }
    }

    LaunchedEffect(player) {
        while (true) {
            position = player.currentPosition.coerceAtLeast(0L)
            duration = player.duration.coerceAtLeast(0L)
            playing = player.isPlaying
            kotlinx.coroutines.delay(400)
        }
    }

    Box(Modifier.fillMaxSize()) {
        PlayerScreen(
            title = work.title,
            episode = episodes.getOrNull(startEpisode)?.let { "الحلقة " + it.number }.orEmpty(),
            positionMs = position,
            durationMs = duration,
            onBack = onBack,
            onTogglePlay = {
                if (player.isPlaying) player.pause() else player.play()
            },
            episodes = episodes.mapIndexed { i, ep ->
                Episode(number = ep.number, current = i == startEpisode)
            },
            onSkip = { delta -> player.seekTo((player.currentPosition + delta).coerceAtLeast(0L)) },
            onSelectEpisode = { i ->
                episodes.getOrNull(i)?.let { ep ->
                    player.pause()
                    onSelectEpisode(ep)
                }
            },
            onEnded = {
                episodes.getOrNull(startEpisode + 1)?.let { onSelectEpisode(it) }
            },
            video = {
                if (streams.isEmpty()) {
                    androidx.compose.foundation.layout.Column(
                        Modifier.fillMaxSize(),
                        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
                    ) {
                        androidx.compose.material3.Text(
                            "مفيش تشغيل",
                            color = androidx.compose.ui.graphics.Color.White,
                            fontSize = 15.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                        androidx.compose.foundation.layout.Spacer(Modifier.height(10.dp))
                        androidx.compose.foundation.layout.Box(
                            Modifier
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                                .background(com.zovyra.tv.ui.theme.Zv.Purple)
                                .clickable { onRetry() }
                                .padding(horizontal = 18.dp, vertical = 10.dp)
                        ) {
                            androidx.compose.material3.Text("جرّب تاني", color = androidx.compose.ui.graphics.Color.White, fontSize = 13.sp)
                        }
                        if (diagnostic.isNotBlank()) {
                            androidx.compose.foundation.layout.Spacer(Modifier.height(12.dp))
                            androidx.compose.material3.Text(
                                diagnostic,
                                color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.7f),
                                fontSize = 10.sp,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 24.dp),
                                style = androidx.compose.ui.text.TextStyle(
                                    textDirection = androidx.compose.ui.text.style.TextDirection.Ltr
                                )
                            )
                        }
                    }
                } else AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            useController = false
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            this.player = player
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        )
        if (streams.isNotEmpty() && buffering && failure.isBlank()) {
            androidx.compose.material3.Text(
                "بيحاول يشغّل…",
                color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.7f),
                fontSize = 12.sp,
                modifier = Modifier.align(androidx.compose.ui.Alignment.Center)
            )
        }
        if (failure.isNotBlank() && streams.isNotEmpty()) {
            androidx.compose.material3.Text(
                failure,
                color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.9f),
                fontSize = 12.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier
                    .align(androidx.compose.ui.Alignment.Center)
                    .padding(horizontal = 20.dp),
                style = androidx.compose.ui.text.TextStyle(
                    textDirection = androidx.compose.ui.text.style.TextDirection.Ltr
                )
            )
        }
    }
}
