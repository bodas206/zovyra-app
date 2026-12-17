package com.zovyra.tv.ui

import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.graphics.asImageBitmap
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
import kotlinx.coroutines.launch

/**
 * The picture and the decoder.
 *
 * A stream that fails is not shown to anyone: the next candidate behind the
 * same work is tried silently, which is why a work carries every source's
 * rendition rather than one.
 */
private fun clockOf(ms: Long): String {
    val total = (ms / 1000).toInt()
    val h = total / 3600
    val m = (total % 3600) / 60
    val sec = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}


/**
 * One frame of the film, shrunk small so drawing it back up is a blur. A film
 * often opens on black, so a few places in the file are tried and the brightest
 * frame wins: the colour behind the picture has to be the film's own, not the
 * inside of a lens cap.
 */
private fun grabFrame(
    candidate: StreamCandidate,
    atMs: Long,
    durationMs: Long
): androidx.compose.ui.graphics.ImageBitmap? {
    return try {
        val headers = mutableMapOf<String, String>()
        if (candidate.referer.isNotBlank()) headers["Referer"] = candidate.referer
        val probe = (java.net.URL(candidate.url).openConnection() as java.net.HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 15_000
            readTimeout = 15_000
            setRequestProperty("User-Agent", Http.UA)
            if (candidate.referer.isNotBlank()) setRequestProperty("Referer", candidate.referer)
        }
        probe.connect()
        val resolved = probe.url.toString()
        probe.disconnect()
        val retriever = android.media.MediaMetadataRetriever()
        retriever.setDataSource(resolved, headers)
        val times = ArrayList<Long>()
        times.add(atMs.coerceAtLeast(0L))
        if (durationMs > 60_000L) {
            times.add((durationMs * 0.35).toLong())
            times.add((durationMs * 0.65).toLong())
        } else {
            times.add(atMs.coerceAtLeast(0L) + 45_000L)
            times.add(atMs.coerceAtLeast(0L) + 180_000L)
        }
        var best: android.graphics.Bitmap? = null
        var bestLum = -1.0
        for (at in times) {
            val frame = try {
                retriever.getFrameAtTime(
                    at * 1000L,
                    android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                )
            } catch (t: Throwable) {
                null
            }
            if (frame == null || frame.width <= 0) continue
            val small = android.graphics.Bitmap.createScaledBitmap(
                frame,
                56,
                (56f * frame.height / frame.width).toInt().coerceAtLeast(1),
                true
            )
            val pixels = IntArray(small.width * small.height)
            small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
            var sum = 0.0
            for (pixel in pixels) {
                sum += (pixel shr 16 and 0xFF) * 0.299 +
                    (pixel shr 8 and 0xFF) * 0.587 +
                    (pixel and 0xFF) * 0.114
            }
            val lum = sum / pixels.size
            if (com.zovyra.tv.BuildConfig.CI_DIAGNOSTICS) {
                android.util.Log.i("ZovyraCI", "frameTry at=" + at + " lum=" + lum.toInt())
            }
            if (lum > bestLum) {
                bestLum = lum
                best = small
            }
            if (lum > 42.0) break
        }
        retriever.release()
        // A frame squeezed to 56 columns still has hard columns in it, and
        // stretching them up the page draws stripes. Squeezing it to ten and
        // back softens them into a wash, while the rows stay where they were so
        // the colour still lines up with the picture.
        best?.let { frame ->
            val narrow = android.graphics.Bitmap.createScaledBitmap(frame, 10, frame.height, true)
            android.graphics.Bitmap.createScaledBitmap(narrow, 56, frame.height, true)
                .asImageBitmap()
        }
    } catch (t: Throwable) {
        null
    }
}

@Composable
fun WatchScreen(
    player: ExoPlayer,
    work: Work,
    streams: List<StreamCandidate>,
    episodes: List<EpisodeRef>,
    startEpisode: Int,
    diagnostic: String = "",
    onBack: () -> Unit,
    onSelectEpisode: (EpisodeRef) -> Unit,
    onNeedsStreams: (EpisodeRef) -> Unit,
    onRetry: () -> Unit = {},
    autoDownload: Boolean = false,
    onViewDownloads: () -> Unit = {},
    testDownloadUrl: String = "",
    startPinned: Boolean = false,
    related: List<Pair<String, androidx.compose.ui.graphics.ImageBitmap?>> = emptyList(),
    onOpenRelated: (Int) -> Unit = {}
) {
    val context = LocalContext.current
    var index by remember(streams) { mutableStateOf(0) }
    var playing by remember { mutableStateOf(true) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var failure by remember { mutableStateOf("") }
    var buffering by remember { mutableStateOf(true) }
    var showSettings by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(startPinned) }
    var wide by remember { mutableStateOf(false) }
    var bufferedMs by remember { mutableLongStateOf(0L) }
    var videoAspect by remember { mutableStateOf(16f / 9f) }
    var backdrop by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var saved by remember { mutableStateOf(false) }
    var enlargedBackdrop by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    val activity = context as? android.app.Activity
    var speed by remember { mutableStateOf(1f) }
    var downloading by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableStateOf(0f) }

    var pendingDownload by remember { mutableStateOf(false) }

    fun startDownload() {
        streams.firstOrNull()?.let { candidate ->
            downloading = true
            downloadProgress = 0f
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                com.zovyra.tv.data.Library.download(
                    context = context,
                    workId = work.id,
                    title = work.title,
                    poster = work.poster,
                    url = candidate.url,
                    referer = candidate.referer
                ) { row -> downloadProgress = row.progress }
                downloading = false
            }
        }
    }

    val permission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) startDownload() }
    fun downloadWithPermission() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q ||
            androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            startDownload()
        } else {
            permission.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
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
        val local = candidate.url.startsWith("content://") || candidate.url.startsWith("file://")
        val source = if (local) {
            // A downloaded film lives on the phone: read it through the
            // platform, not through an HTTP client.
            ProgressiveMediaSource.Factory(
                androidx.media3.datasource.DefaultDataSource.Factory(context)
            ).createMediaSource(MediaItem.fromUri(candidate.url))
        } else if (candidate.hls) {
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

    LaunchedEffect(work.id) {
        saved = com.zovyra.tv.data.Library.savedIds(context).contains(work.id)
    }

    // The surface around the picture is the work's own artwork, soft and dark:
    // the poster is an ordinary image the app already trusts, so it cannot be
    // swallowed by a video surface and it renders on every Android version.
    LaunchedEffect(work.poster, streams) {
        backdrop = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            var image: androidx.compose.ui.graphics.ImageBitmap? = null
            if (work.poster.isNotBlank()) {
                try {
                    val connection = (java.net.URL(Http.encodePath(work.poster)).openConnection()
                        as java.net.HttpURLConnection).apply {
                        connectTimeout = 15_000
                        readTimeout = 15_000
                        instanceFollowRedirects = true
                        setRequestProperty("User-Agent", Http.UA)
                    }
                    val decoded = android.graphics.BitmapFactory.decodeStream(connection.inputStream)
                    if (decoded != null) {
                        val small = android.graphics.Bitmap.createScaledBitmap(
                            decoded,
                            48,
                            (48f * decoded.height / decoded.width).toInt().coerceAtLeast(1),
                            true
                        )
                        image = small.asImageBitmap()
                    }
                } catch (t: Throwable) {
                    image = null
                }
            }
            if (com.zovyra.tv.BuildConfig.CI_DIAGNOSTICS) {
                android.util.Log.i("ZovyraCI", "poster=" + (if (image != null) "ok" else "none"))
            }
            image
        }
    }

    // The ground of both enlarged players is one frame of the film itself,
    // taken from the same file that is playing: the whole frame, shrunk small
    // and stretched back over the page, so what he sees around the picture is
    // the film's own colour and nothing else.
    LaunchedEffect(expanded, streams) {
        val candidate = streams.firstOrNull()
        if (candidate == null) {
            enlargedBackdrop = null
            return@LaunchedEffect
        }
        val at = if (expanded) player.currentPosition.coerceAtLeast(3_000L) else 3_000L
        val total = player.duration.coerceAtLeast(0L)
        enlargedBackdrop = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            grabFrame(candidate, at, total)
        }
        if (com.zovyra.tv.BuildConfig.CI_DIAGNOSTICS) {
            android.util.Log.i(
                "ZovyraCI",
                "frameGrab=" + (if (enlargedBackdrop != null) "ok" else "none") + " at=" + at
            )
        }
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

    // CI only: the honest playback measurement. gfxinfo cannot see frames the
    // decoder draws, so the player reports its own dropped frames.
    LaunchedEffect(player) {
        if (!com.zovyra.tv.BuildConfig.CI_DIAGNOSTICS) return@LaunchedEffect
        var dropped = 0
        var rendered = 0
        player.addAnalyticsListener(object : androidx.media3.exoplayer.analytics.AnalyticsListener {
            override fun onDroppedVideoFrames(
                eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
                droppedFrames: Int,
                elapsedMs: Long
            ) {
                dropped += droppedFrames
            }

        })
        while (true) {
            kotlinx.coroutines.delay(5_000)
            android.util.Log.i(
                "ZovyraCI",
                "playback pos=" + player.currentPosition + " droppedFrames=" + dropped +
                    " firstFrames=" + rendered + " playing=" + player.isPlaying
            )
        }
    }

    LaunchedEffect(player) {
        while (true) {
            position = player.currentPosition.coerceAtLeast(0L)
            bufferedMs = player.bufferedPosition.coerceAtLeast(0L)
            val size = player.videoSize
            if (size.width > 0 && size.height > 0) {
                videoAspect = size.width.toFloat() / size.height.toFloat()
            }
            duration = player.duration.coerceAtLeast(0L)
            playing = player.isPlaying
            kotlinx.coroutines.delay(400)
        }
    }

    Box(Modifier.fillMaxSize()) {
        ContentPage(
            title = work.title,
            subtitle = episodes.getOrNull(startEpisode)?.let { "الحلقة " + it.number }.orEmpty(),
            progress = if (duration > 0) position.toFloat() / duration else 0f,
            buffered = if (duration > 0) bufferedMs.toFloat() / duration else 0f,
            elapsed = clockOf(position),
            total = clockOf(duration),
            playing = playing,
            onBack = onBack,
            onTogglePlay = { if (player.isPlaying) player.pause() else player.play() },
            onSkip = { delta -> player.seekTo((player.currentPosition + delta).coerceAtLeast(0L)) },
            onDownload = { downloadWithPermission() },
            onSettings = { showSettings = true },
            pinned = expanded,
            wide = wide,
            backdrop = backdrop,
            enlargedBackdrop = enlargedBackdrop,
            videoAspect = videoAspect,
            meta = listOf(
                work.year,
                when (work.kind) {
                    Work.Kind.SERIES -> "مسلسل"
                    Work.Kind.MOVIE -> "فيلم"
                    else -> ""
                },
                if (episodes.isNotEmpty()) episodes.size.toString() + " حلقة" else ""
            ).filter { it.isNotBlank() }.joinToString(" · "),
            episodes = if (work.kind == Work.Kind.SERIES && episodes.size > 1) episodes else emptyList(),
            currentEpisode = startEpisode,
            onSelectEpisode = onSelectEpisode,
            saved = saved,
            onSave = {
                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                    val now = com.zovyra.tv.data.Library.toggleSaved(context, work.id)
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { saved = now }
                }
            },
            onShare = {
                val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(android.content.Intent.EXTRA_TEXT, work.title)
                }
                context.startActivity(android.content.Intent.createChooser(send, "مشاركة"))
            },
            onViewDownloads = onViewDownloads,
            onMinimize = {
                activity?.requestedOrientation =
                    android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                expanded = false
                onBack()
            },
            onExpand = {
                wide = false
                expanded = true
                activity?.requestedOrientation =
                    android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            },
            onExpandWide = {
                wide = true
                expanded = true
                activity?.requestedOrientation =
                    android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            },
            video = {
                if (streams.isEmpty()) {
                    androidx.compose.foundation.layout.Box(
                        Modifier.fillMaxSize(),
                        contentAlignment = androidx.compose.ui.Alignment.Center
                    ) {
                        androidx.compose.material3.Text(
                            "مفيش تشغيل",
                            color = androidx.compose.ui.graphics.Color.White,
                            fontSize = 13.sp
                        )
                    }
                } else AndroidView(
                    factory = { ctx ->
                        // A TextureView, not a SurfaceView: a SurfaceView is a
                        // separate system window, and nothing drawn behind or
                        // around it shows. This one lives in the view hierarchy.
                        android.view.TextureView(ctx).apply {
                            player.setVideoTextureView(this)
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                    onRelease = { player.setVideoTextureView(null) }
                )
            },
            below = {
                if (related.isNotEmpty()) {
                    androidx.compose.material3.Text(
                        "ممكن تشوف كمان",
                        color = com.zovyra.tv.ui.theme.Zv.Text,
                        fontSize = 14.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Black,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp)
                    )
                    androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                        columns = androidx.compose.foundation.lazy.grid.GridCells.Fixed(2),
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            start = 12.dp, end = 12.dp, bottom = 24.dp
                        ),
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)
                    ) {
                        items(related.size) { index ->
                            val row = related[index]
                            androidx.compose.foundation.layout.Column(
                                Modifier
                                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                                    .clickable { onOpenRelated(index) },
                                horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally
                            ) {
                                androidx.compose.foundation.layout.Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(0.7f)
                                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                                        .background(com.zovyra.tv.ui.theme.Zv.Surface)
                                ) {
                                    val poster = row.second
                                    if (poster != null) {
                                        androidx.compose.foundation.Image(
                                            bitmap = poster,
                                            contentDescription = row.first,
                                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                androidx.compose.material3.Text(
                                    row.first,
                                    color = com.zovyra.tv.ui.theme.Zv.Text,
                                    fontSize = 12.sp,
                                    maxLines = 2,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
        )

        if (showSettings) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { showSettings = false },
                confirmButton = {
                    androidx.compose.material3.Text(
                        "تمام",
                        color = com.zovyra.tv.ui.theme.Zv.Purple,
                        modifier = Modifier
                            .clickable { showSettings = false }
                            .padding(8.dp)
                    )
                },
                title = { androidx.compose.material3.Text("إعدادات التشغيل", color = com.zovyra.tv.ui.theme.Zv.Text) },
                text = {
                    androidx.compose.foundation.layout.Column {
                        androidx.compose.material3.Text(
                            "الجودة: " + (streams.firstOrNull()?.quality?.ifBlank { "تلقائي" } ?: "تلقائي"),
                            color = com.zovyra.tv.ui.theme.Zv.Muted,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(vertical = 6.dp)
                        )
                        androidx.compose.material3.Text(
                            "السرعة: " + speed + "x",
                            color = com.zovyra.tv.ui.theme.Zv.Muted,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .clickable {
                                    speed = when (speed) {
                                        1f -> 1.25f
                                        1.25f -> 1.5f
                                        1.5f -> 2f
                                        2f -> 0.75f
                                        else -> 1f
                                    }
                                    player.setPlaybackSpeed(speed)
                                }
                                .padding(vertical = 6.dp)
                        )
                        androidx.compose.material3.Text(
                            "الترجمة: مقفولة",
                            color = com.zovyra.tv.ui.theme.Zv.Muted,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(vertical = 6.dp)
                        )
                    }
                },
                containerColor = com.zovyra.tv.ui.theme.Zv.Surface
            )
        }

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
