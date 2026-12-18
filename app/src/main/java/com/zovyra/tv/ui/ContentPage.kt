package com.zovyra.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.Image
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zovyra.tv.ui.theme.Zv

/**
 * The content page. Two states of the same page:
 *
 *  - resting (Player 1): the picture as a card with a small margin, the work's
 *    information under it, more to watch below.
 *  - pinned (Player 2): the picture edge to edge and square, starting just
 *    under the status bar, held there while the title, the actions and the
 *    cards scroll up underneath it. No comments and no like/dislike: what is
 *    under the picture is the episode strip and the related content.
 *
 * Around a picture that does not fill its box the box is not raw black: it
 * carries a soft glow in our purple rather than a flat void.
 */
@Composable
fun ContentPage(
    title: String,
    subtitle: String,
    progress: Float,
    elapsed: String,
    total: String,
    playing: Boolean,
    onBack: () -> Unit,
    onTogglePlay: () -> Unit,
    onSkip: (Long) -> Unit,
    onDownload: () -> Unit,
    onSettings: () -> Unit,
    onMinimize: () -> Unit = {},
    buffered: Float = 0f,
    pinned: Boolean = false,
    backdrop: ImageBitmap? = null,
    enlargedTint: Color? = null,
    /** The film's own colours fill the space around the picture. */
    ambient: Boolean = true,
    /** And a soft glow of the same colours sits around its edge. */
    ambientGlow: Boolean = true,
    videoAspect: Float = 16f / 9f,
    meta: String = "",
    episodes: List<com.zovyra.tv.data.EpisodeRef> = emptyList(),
    currentEpisode: Int = -1,
    onSelectEpisode: (com.zovyra.tv.data.EpisodeRef) -> Unit = {},
    onShare: () -> Unit = {},
    /** A series still running carries a bell; a finished one never does. */
    bell: Boolean = false,
    bellOn: Boolean = false,
    onBell: () -> Unit = {},
    onSave: () -> Unit = {},
    saved: Boolean = false,
    onViewDownloads: () -> Unit = {},
    onExpand: () -> Unit = {},
    onExpandWide: () -> Unit = onExpand,
    wide: Boolean = false,
    video: @Composable () -> Unit,
    below: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    val scroll = rememberScrollState()
    // Where the picture actually sits, so the ground behind it lines up with it
    // exactly instead of guessing from the layout.
    var groundCoords by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
    var pictureTop by remember { mutableStateOf(-1f) }
    var pictureHeight by remember { mutableStateOf(0f) }
    val picturePlacement = Modifier.onGloballyPositioned { placed ->
        pictureHeight = placed.size.height.toFloat()
        pictureTop = groundCoords?.let { ground -> ground.localPositionOf(placed, Offset.Zero).y } ?: -1f
    }
    // Player 2 idle state: bare video with a faint progress line. A tap brings
    // the three controls up, a second tap (or four quiet seconds) takes them
    // away again.
    var controls by remember { mutableStateOf(true) }
    var dragY by remember { mutableStateOf(0f) }
    var dragX by remember { mutableStateOf(0f) }
    // Coming up into an enlarged player shows its controls for the usual two
    // seconds, then they go: the picture should never open bare with no sign of
    // how to leave it.
    LaunchedEffect(pinned) {
        if (pinned) controls = true
    }

    LaunchedEffect(playing, controls) {
        if (com.zovyra.tv.BuildConfig.CI_DIAGNOSTICS) {
            android.util.Log.i("ZovyraCI", "controls=" + controls + " playing=" + playing)
        }
        if (playing && controls) {
            kotlinx.coroutines.delay(2_000)
            controls = false
        }
    }

    if (pinned) {
        // The enlarged player, built the way the film wants it: the picture is
        // the surface, edge to edge with square corners, and everything else is
        // laid over it and fades away together. Landscape fills the screen and
        // crops what does not fit; portrait keeps the film's own shape under the
        // status bar. Nothing is drawn around the picture: no band, no inset, no
        // empty space eating into it.
        val fade by androidx.compose.animation.core.animateFloatAsState(
            targetValue = if (controls) 1f else 0f,
            animationSpec = androidx.compose.animation.core.tween(durationMillis = 180),
            label = "chrome"
        )
        var locked by remember { mutableStateOf(false) }
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                // A tap anywhere brings the chrome or takes it away, including
                // on the ground under the picture, so the screen never becomes
                // a dead surface.
                .clickable(
                    indication = null,
                    interactionSource = remember {
                        androidx.compose.foundation.interaction.MutableInteractionSource()
                    }
                ) {
                    if (locked) {
                        locked = false
                        controls = true
                    } else {
                        controls = !controls
                    }
                }
        ) {
            // The film's own colour behind everything, flat and even, the same
            // hint at the top of the screen as at the bottom.
            Box(
                Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { groundCoords = it }
                    .drawBehind {
                        val tint = enlargedTint
                        if (tint != null) drawRect(tint.copy(alpha = 0.13f))
                    }
            )
            val aspect = if (videoAspect > 0f) videoAspect else 16f / 9f
            val screenAspect = maxWidth.value / maxHeight.value.coerceAtLeast(1f)
            // Ambient mode: the film's own colours, blurred and stretched, fill
            // everything around the picture instead of black. Taken from the
            // frame the player already holds, so nothing new is decoded.
            if (ambient) {
                backdrop?.let { frame ->
                    Image(
                        bitmap = frame,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = 0.55f }
                            .blur(48.dp)
                    )
                }
            }
            // Landscape is the screen. Portrait is the film's own shape, full
            // width, and the page's chrome below it never intrudes on it.
            val pictureH = if (wide) maxHeight else (maxWidth / aspect).coerceAtMost(maxHeight)
            // The glow: the same colours, blurred, reaching a little past the
            // picture on every side and fading out, so the film sits in its own
            // light rather than on a hard edge.
            if (ambientGlow) {
                backdrop?.let { frame ->
                    Box(
                        Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .height(pictureH)
                            .drawBehind {
                                val reach = 40.dp.toPx()
                                drawImage(
                                    image = frame,
                                    dstOffset = androidx.compose.ui.unit.IntOffset(
                                        -reach.toInt(), -reach.toInt()
                                    ),
                                    dstSize = androidx.compose.ui.unit.IntSize(
                                        (size.width + reach * 2).toInt(),
                                        (size.height + reach * 2).toInt()
                                    ),
                                    alpha = 0.35f,
                                    filterQuality = androidx.compose.ui.graphics.FilterQuality.Low
                                )
                            }
                            .blur(28.dp)
                            .graphicsLayer { alpha = 0.45f }
                    )
                }
            }
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(pictureH)
                    .then(picturePlacement)
                    .graphicsLayer {
                        // Landscape crops rather than letterboxes: the film
                        // covers the screen instead of sitting in a box on it.
                        val cover = if (wide && aspect > screenAspect) aspect / screenAspect else 1f
                        translationY = if (wide) 0f else dragY * 0.45f
                        scaleX = cover
                        scaleY = cover
                    }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { dragY = 0f },
                            onDragEnd = {
                                if (dragY > 120f) onMinimize()
                                dragY = 0f
                            },
                            onDragCancel = { dragY = 0f }
                        ) { _, amount -> dragY += amount.y }
                    }
                    .clickable(
                        indication = null,
                        interactionSource = remember {
                            androidx.compose.foundation.interaction.MutableInteractionSource()
                        }
                    ) {
                        // A locked picture takes no taps: the lock is the only
                        // thing that answers until it is unlocked.
                        if (locked) {
                            locked = false
                            controls = true
                        } else {
                            controls = !controls
                        }
                    }
            ) {
                video()
                // One scrim over the whole picture, darker at the two edges:
                // the title, the times and the icons stay readable over a
                // bright frame without dimming the film in the middle.
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = if (locked) 0.45f else fade }
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0.55f),
                                0.28f to Color.Black.copy(alpha = 0.08f),
                                0.62f to Color.Black.copy(alpha = 0.10f),
                                1f to Color.Black.copy(alpha = 0.62f)
                            )
                        )
                )
            }
            // The dim behind a paused picture, under the chrome so the controls
            // still take their taps, so a still frame does not read as playing.
            if (!playing) {
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(pictureH)
                        .background(Color.Black.copy(alpha = 0.20f))
                )
            }
            // The chrome, over the picture and moving as one: title, lock,
            // actions and the seek bar appear and go together.
            if (fade > 0.01f) {
                Column(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(pictureH)
                        .graphicsLayer { alpha = fade }
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(start = 20.dp, end = 14.dp, top = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // The title first, which in a right-to-left layout is
                        // the right edge: the same corner in both players, and
                        // a little larger and further in than before.
                        if (!locked) Text(
                            title,
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Black,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.size(10.dp))
                        // The lock and the settings, never over the middle of
                        // the film.
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .clickable {
                                    locked = !locked
                                    controls = true
                                }
                                .padding(8.dp)
                        ) {
                            LockGlyph(locked = locked)
                        }
                        if (!locked) GearGlyph { onSettings() }
                    }
                    Spacer(Modifier.weight(1f))
                    if (!locked) {
                        // One row of everything the player can do, inset from
                        // the screen edge rather than running into the corner.
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                Modifier
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(Color.Black.copy(alpha = 0.34f))
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TallAction("\u2935") { onDownload() }
                                TallAction(if (saved) "\u2605" else "\uFF0B", if (saved) Zv.Purple else Color.White) {
                                    onSave()
                                }
                                TallAction("\u2197") { onShare() }
                            }
                            // Shrinking is his: the button that does it sits at
                            // the far end of the row, clear of the corner.
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(Color.Black.copy(alpha = 0.34f))
                                    .clickable { onMinimize() }
                                    .padding(horizontal = 12.dp, vertical = 9.dp)
                            ) {
                                Text(
                                    "\u2199",
                                    color = Color.White,
                                    fontSize = 15.sp
                                )
                            }
                        }
                    }
                    // The seek bar belongs to the picture's bottom edge: full
                    // width of the film, sitting on it, not floating below it.
                    PlayerScrub(
                        progress = progress,
                        elapsed = elapsed,
                        total = total,
                        paused = !playing,
                        showTimes = true,
                        buffered = buffered
                    )
                }
            }
        }
        return
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Zv.Night)
    ) {
        // From the status bar down to the row of things to watch: the film's
        // colour, quietened a little at the top, then the page's own ground.
        Box(
            Modifier
                .fillMaxSize()
                .onGloballyPositioned { groundCoords = it }
                .drawBehind {
                    val tint = enlargedTint
                    if (tint != null && pictureTop >= 0f) {
                        drawRect(tint.copy(alpha = 0.13f))
                        drawRect(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0.06f),
                                0.20f to Color.Black.copy(alpha = 0.22f),
                                0.34f to Color.Black.copy(alpha = 0.52f),
                                0.46f to Zv.Night,
                                1f to Zv.Night
                            )
                        )
                    }
                }
        )
        val barInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val sidePad = 0.dp
        val topPad = if (pinned) 0.dp else 10.dp
        val bottomPad = if (pinned) 0.dp else 10.dp
        val videoW = maxWidth - sidePad * 2
        val pictureH = (videoW / if (videoAspect > 0f) videoAspect else 16f / 9f)
            .coerceAtMost(maxHeight * 0.62f)
        val growth by androidx.compose.animation.core.animateFloatAsState(
            targetValue = if (pinned) 1f else 0f,
            animationSpec = androidx.compose.animation.core.tween(durationMillis = 280),
            label = "growth"
        )
        val regionH = pictureH + 88.dp * growth
        val videoH = regionH
        // The picture runs under the status bar; the bar is a frosted slice of
        // the same surface, not a band laid on top of the app.
        val headerH = barInset + topPad + videoH + bottomPad
        val pageHeight = maxHeight
        val frosted: Brush? = backdrop?.let { image ->
            remember(image) {
                androidx.compose.ui.graphics.ShaderBrush(
                    android.graphics.BitmapShader(
                        image.asAndroidBitmap(),
                        android.graphics.Shader.TileMode.CLAMP,
                        android.graphics.Shader.TileMode.CLAMP
                    )
                )
            }
        }

        // No page scroll: the picture has to feel the finger for the two drags,
        // and a scroll container swallows the drag before the picture sees it.
        // The grid under the header keeps its own scroll.
        Column(Modifier.fillMaxSize()) {
            Spacer(Modifier.height(headerH))
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 12.dp, top = 12.dp)
                    // The block under the picture: pull it down and the tall
                    // player opens, the block travelling with the finger.
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { dragY = 0f },
                            onDragEnd = {
                                if (dragY > 90f) onExpand()
                                dragY = 0f
                            },
                            onDragCancel = { dragY = 0f }
                        ) { _, amount -> dragY += amount.y }
                    }
                    .graphicsLayer { translationY = dragY * 0.4f },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        title,
                        color = Zv.Text,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Black,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (meta.isNotBlank()) {
                        Text(
                            meta,
                            color = Zv.Muted,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    // The page's actions, together under the title at the
                    // reading edge: a named download, and the bell beside it
                    // when this series is still running.
                    Row(
                        Modifier.padding(top = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(Color.White.copy(alpha = 0.07f))
                                .clickable { onDownload() }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "\u2935",
                                color = Zv.Text.copy(alpha = 0.92f),
                                fontSize = 16.sp
                            )
                            Spacer(Modifier.size(8.dp))
                            Text(
                                "\u062A\u062D\u0645\u064A\u0644",
                                color = Zv.Text.copy(alpha = 0.92f),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        if (bell) {
                            Box(
                                Modifier
                                    .padding(start = 8.dp)
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(Color.White.copy(alpha = 0.07f))
                                    .clickable { onBell() }
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                BellGlyph(on = bellOn)
                            }
                        }
                    }
                }
            }

            if (episodes.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text(
                    "\u0627\u0644\u062D\u0644\u0642\u0627\u062A",
                    color = Zv.Text,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
                )
                // The episodes are laid out to fit: whole tiles only, the same
                // inset on both ends as the rest of the page, and a tile that
                // says there are more rather than a tile cut in half at the
                // edge. Everything is reachable, including a series with
                // hundreds of episodes.
                var allEpisodes by remember(episodes.size) { mutableStateOf(false) }
                val gap = 8.dp
                val tile = 56.dp
                val inset = 16.dp
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val fits = (((maxWidth - inset * 2 + gap) / (tile + gap)).toInt()).coerceAtLeast(2)
                    val more = episodes.size > fits
                    val shown = if (more) fits - 1 else episodes.size
                    if (allEpisodes) {
                        androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                            columns = androidx.compose.foundation.lazy.grid.GridCells.Fixed(fits),
                            modifier = Modifier.fillMaxWidth().height(216.dp),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = inset),
                            horizontalArrangement = Arrangement.spacedBy(gap),
                            verticalArrangement = Arrangement.spacedBy(gap)
                        ) {
                            items(episodes.size) { index ->
                                EpisodeTile(
                                    number = episodes[index].number,
                                    current = index == currentEpisode,
                                    onClick = { if (index != currentEpisode) onSelectEpisode(episodes[index]) }
                                )
                            }
                        }
                    } else {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = inset),
                            horizontalArrangement = Arrangement.spacedBy(gap)
                        ) {
                            for (index in 0 until shown) {
                                EpisodeTile(
                                    number = episodes[index].number,
                                    current = index == currentEpisode,
                                    onClick = { if (index != currentEpisode) onSelectEpisode(episodes[index]) }
                                )
                            }
                            if (more) {
                                Box(
                                    Modifier
                                        .width(tile)
                                        .height(40.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Zv.Surface)
                                        .clickable { allEpisodes = true },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        "\u00B7\u00B7\u00B7",
                                        color = Zv.Text,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Black
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            // A fixed height, so the grid below keeps its own scroll instead of
            // asking this column for an infinite one.
            Column(Modifier.fillMaxWidth().height(pageHeight)) { below() }
        }

        Column(
            Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .then(if (pinned) Modifier else Modifier.statusBarsPadding())
                .padding(top = topPad, bottom = bottomPad)
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = sidePad)
                    .height(regionH)
                    .then(
                        if (com.zovyra.tv.BuildConfig.CI_DIAGNOSTICS) Modifier.onSizeChanged {
                            android.util.Log.i("ZovyraCI", "regionBox=" + it.height)
                        } else Modifier
                    )

            ) {
                // The frosted frame is the region's first child: painted before
                // the picture, so it is underneath it whatever the picture box
                // does with its own bounds.
                if (backdrop != null && pinned) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .drawBehind {
                                drawImage(
                                    image = backdrop,
                                    dstSize = androidx.compose.ui.unit.IntSize(
                                        size.width.toInt().coerceAtLeast(1),
                                        size.height.toInt().coerceAtLeast(1)
                                    ),
                                    filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium
                                )
                                drawRect(Color.Black.copy(alpha = 0.62f))
                            }
                    )
                }
                // The area the picture does not fill is the picture's own frame,
                // blurred and darkened: one continuous frosted surface with the
                // status bar above it, never a coloured slab.
                if (com.zovyra.tv.BuildConfig.CI_DIAGNOSTICS) {
                    androidx.compose.runtime.SideEffect {
                        android.util.Log.i(
                            "ZovyraCI",
                            "backdrop=" + (if (backdrop != null) "present" else "null") +
                                " region=" + regionH.value.toInt() + " picture=" + pictureH.value.toInt()
                        )
                    }
                }

                Box(
                    Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth()
                        .height(pictureH)
                        .then(picturePlacement)
                        // Pull up on the picture and it follows the finger,
                        // then opens the wide player.
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { dragY = 0f },
                                onDragEnd = {
                                    if (dragY < -110f) onExpandWide()
                                    dragY = 0f
                                },
                                onDragCancel = { dragY = 0f }
                            ) { _, amount -> dragY += amount.y }
                        }
                        .clickable(
                            indication = null,
                            interactionSource = remember {
                                androidx.compose.foundation.interaction.MutableInteractionSource()
                            }
                        ) { controls = !controls }
                        .graphicsLayer { translationY = dragY * 0.5f }
                        .then(
                            if (com.zovyra.tv.BuildConfig.CI_DIAGNOSTICS) Modifier.onSizeChanged {
                                android.util.Log.i("ZovyraCI", "pictureBox=" + it.height)
                            } else Modifier
                        )

                        .then(
                            if (pinned) Modifier.clickable(
                                indication = null,
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                            ) { controls = !controls } else Modifier
                        )
                ) {
                video()

                // His rule, both players: while it plays the controls go after
                // two seconds and only the picture and the thin line stay; a tap
                // brings them back, and a pause keeps them.
                val shown = controls


                // The glyph alone: no circle, no plate, nothing behind it.
                if (shown) Box(
                    Modifier
                        .align(Alignment.Center)
                        .clickable { onTogglePlay() }
                        .padding(28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (playing) "❚❚" else "▶",
                        color = Color.White,
                        fontSize = 30.sp
                    )
                }

                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                    PlayerScrub(
                        progress = progress,
                        elapsed = elapsed,
                        total = total,
                        paused = !playing,
                        // On the page the line and its time never go: it is the
                        // picture's own edge, not a control.
                        showTimes = true,
                        buffered = buffered
                    )
                }

                }
            }
        }
    }
}

/**
 * Played, loaded and not yet loaded are three different things and read as
 * three: the played part in the accent, what the player has buffered ahead of
 * it in the deep accent, the rest quiet.
 */
/**
 * The scrubber is part of the picture, not a widget floating over it: it sits on
 * the very bottom edge, runs the full width, and has no track of its own. Only
 * the watched part is coloured. The times sit beside it, small and close.
 */
@Composable
fun PlayerScrub(
    progress: Float,
    elapsed: String,
    total: String,
    paused: Boolean,
    showTimes: Boolean,
    buffered: Float = 0f
) {
    val thin = !showTimes
    val height = if (thin) 3.dp else 4.dp
    // The bar belongs to the picture: full width, on its very bottom edge, and
    // always visible - the watched part in the accent, what is loaded ahead of
    // it lighter, and the rest of the line just enough to see.
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalLayoutDirection provides
            androidx.compose.ui.unit.LayoutDirection.Ltr
    ) {
        Column(Modifier.fillMaxWidth()) {
            // One small string above the line, the way every player he uses
            // shows it.
            if (showTimes) {
                Text(
                    elapsed + " / " + total,
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 10.sp,
                    modifier = Modifier.padding(start = 10.dp, bottom = 3.dp)
                )
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(height)
                    .background(Color.White.copy(alpha = if (thin) 0.24f else 0.20f))
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(buffered.coerceIn(0f, 1f))
                        .height(height)
                        .background(Color.White.copy(alpha = 0.30f))
                )
                Box(
                    Modifier
                        .fillMaxWidth(progress.coerceIn(0f, 1f))
                        .height(height)
                        .background(Zv.Purple)
                )
            }
        }
    }
}

/** An action carries its icon and its word together: neither alone. */
@Composable
private fun ActionPill(glyph: String, label: String, onClick: () -> Unit, active: Boolean = false) {
    Row(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) Zv.Purple.copy(alpha = 0.22f) else Zv.Surface)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(glyph, color = if (active) Zv.Purple else Zv.Text, fontSize = 13.sp)
        Spacer(Modifier.size(6.dp))
        Text(label, color = if (active) Zv.Purple else Zv.Text, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

/** An action with no word on it: the shape carries the meaning. */
@Composable
private fun IconAction(glyph: String, label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Zv.Surface)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(glyph, color = Zv.Text, fontSize = 17.sp)
    }
}

@Composable
private fun Pill(label: String, onClick: () -> Unit = {}) {
    Box(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Zv.Surface)
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(label, color = Zv.Text, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

/** One action of the tall player, on the colour under the picture. */
@Composable
private fun TallAction(glyph: String, tint: Color = Color.White, onClick: () -> Unit) {
    Box(
        Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(glyph, color = tint.copy(alpha = 0.96f), fontSize = 18.sp)
    }
}

/** A settings gear drawn, not typed: a glyph from a fallback font came out mirrored. */
@Composable
private fun GearGlyph(onClick: () -> Unit) {
    androidx.compose.foundation.Canvas(
        Modifier
            .size(26.dp)
            .clickable { onClick() }
            .padding(3.dp)
    ) {
        val ink = Color.White.copy(alpha = 0.92f)
        val radius = size.minDimension * 0.26f
        val stroke = size.minDimension * 0.10f
        drawCircle(
            color = ink,
            radius = radius,
            center = center,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke)
        )
        for (index in 0 until 8) {
            val angle = index * 45.0 * Math.PI / 180.0
            val inner = radius * 1.3f
            val outer = radius * 1.85f
            drawLine(
                color = ink,
                start = Offset(
                    center.x + (inner * kotlin.math.cos(angle)).toFloat(),
                    center.y + (inner * kotlin.math.sin(angle)).toFloat()
                ),
                end = Offset(
                    center.x + (outer * kotlin.math.cos(angle)).toFloat(),
                    center.y + (outer * kotlin.math.sin(angle)).toFloat()
                ),
                strokeWidth = stroke,
                cap = androidx.compose.ui.graphics.StrokeCap.Round
            )
        }
    }
}


/**
 * The bell, drawn rather than shipped as a glyph: filled when it is on,
 * outlined when it is not, in the app's one accent.
 */
@Composable
private fun BellGlyph(on: Boolean, size: androidx.compose.ui.unit.Dp = 20.dp) {
    val tint = if (on) Zv.Purple else Zv.Text.copy(alpha = 0.9f)
    androidx.compose.foundation.Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val body = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.18f, h * 0.70f)
            cubicTo(w * 0.18f, h * 0.28f, w * 0.30f, h * 0.12f, w * 0.50f, h * 0.12f)
            cubicTo(w * 0.70f, h * 0.12f, w * 0.82f, h * 0.28f, w * 0.82f, h * 0.70f)
            close()
        }
        if (on) {
            drawPath(body, tint, style = androidx.compose.ui.graphics.drawscope.Fill)
        } else {
            drawPath(
                body, tint,
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = w * 0.085f,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                )
            )
        }
        drawLine(
            tint,
            androidx.compose.ui.geometry.Offset(w * 0.10f, h * 0.73f),
            androidx.compose.ui.geometry.Offset(w * 0.90f, h * 0.73f),
            strokeWidth = w * 0.085f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round
        )
        drawCircle(tint, radius = w * 0.075f, center = androidx.compose.ui.geometry.Offset(w * 0.50f, h * 0.90f))
    }
}


/** One episode, always the same size, so a row of them can be counted at a glance. */
@Composable
private fun EpisodeTile(number: Int, current: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .width(56.dp)
            .height(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (current) Zv.Purple else Zv.Surface)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            number.toString().padStart(2, '0'),
            color = if (current) Color.White else Zv.Text,
            fontSize = 13.sp,
            fontWeight = if (current) FontWeight.Black else FontWeight.Medium
        )
    }
}


/** A small padlock, drawn: shut when the picture is locked, open when it is not. */
@Composable
private fun LockGlyph(locked: Boolean, size: androidx.compose.ui.unit.Dp = 18.dp) {
    androidx.compose.foundation.Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val tint = Color.White.copy(alpha = 0.95f)
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
            width = w * 0.11f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round
        )
        // The body.
        drawRoundRect(
            color = tint,
            topLeft = androidx.compose.ui.geometry.Offset(w * 0.16f, h * 0.46f),
            size = androidx.compose.ui.geometry.Size(w * 0.68f, h * 0.46f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.12f),
            style = androidx.compose.ui.graphics.drawscope.Fill
        )
        // The shackle: closed it meets the body, open it leans away.
        val path = androidx.compose.ui.graphics.Path().apply {
            if (locked) {
                moveTo(w * 0.30f, h * 0.46f)
                lineTo(w * 0.30f, h * 0.30f)
                cubicTo(w * 0.30f, h * 0.10f, w * 0.70f, h * 0.10f, w * 0.70f, h * 0.30f)
                lineTo(w * 0.70f, h * 0.46f)
            } else {
                moveTo(w * 0.34f, h * 0.46f)
                lineTo(w * 0.34f, h * 0.28f)
                cubicTo(w * 0.34f, h * 0.08f, w * 0.74f, h * 0.06f, w * 0.80f, h * 0.24f)
            }
        }
        drawPath(path, tint, style = stroke)
    }
}
