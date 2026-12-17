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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.Image
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.font.FontWeight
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
    enlargedBackdrop: ImageBitmap? = null,
    videoAspect: Float = 16f / 9f,
    meta: String = "",
    episodes: List<com.zovyra.tv.data.EpisodeRef> = emptyList(),
    currentEpisode: Int = -1,
    onSelectEpisode: (com.zovyra.tv.data.EpisodeRef) -> Unit = {},
    onShare: () -> Unit = {},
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
    // Player 2 idle state: bare video with a faint progress line. A tap brings
    // the three controls up, a second tap (or four quiet seconds) takes them
    // away again.
    var controls by remember { mutableStateOf(true) }
    var dragY by remember { mutableStateOf(0f) }
    var dragX by remember { mutableStateOf(0f) }
    LaunchedEffect(playing, controls) {
        if (playing && controls) {
            kotlinx.coroutines.delay(2_000)
            controls = false
        }
    }

    if (pinned) {
        // Player 2: a black screen with a soft purple glow behind a centred
        // picture, controls over it, straight edges everywhere. Nothing pinned
        // to the top, nothing rounded, nothing cut.
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .drawBehind {
                    val frame = enlargedBackdrop
                    if (frame != null) {
                        drawImage(
                            image = frame,
                            dstSize = androidx.compose.ui.unit.IntSize(
                                size.width.toInt().coerceAtLeast(1),
                                size.height.toInt().coerceAtLeast(1)
                            ),
                            filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium
                        )
                        // The film's colour, quieted. The two ends of the
                        // screen go to black over a long run of stops, so the
                        // colour bleeds in instead of starting at an edge.
                        drawRect(Color.Black.copy(alpha = 0.34f))
                        drawRect(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0.96f),
                                0.10f to Color.Black.copy(alpha = 0.72f),
                                0.20f to Color.Black.copy(alpha = 0.40f),
                                0.30f to Color.Black.copy(alpha = 0.16f),
                                0.42f to Color.Transparent,
                                0.58f to Color.Transparent,
                                0.70f to Color.Black.copy(alpha = 0.16f),
                                0.80f to Color.Black.copy(alpha = 0.40f),
                                0.90f to Color.Black.copy(alpha = 0.72f),
                                1f to Color.Black.copy(alpha = 0.96f)
                            )
                        )
                    }
                }
        ) {
            val pageTall = maxHeight > maxWidth
            val pictureW = maxWidth
            val pictureH = (pictureW / if (videoAspect > 0f) videoAspect else 16f / 9f)
                .coerceAtMost(maxHeight * 0.86f)
            Box(
                Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .height(pictureH)
                    .graphicsLayer {
                        translationY = dragY * 0.45f
                        val shrink = (kotlin.math.abs(dragY) / 1400f).coerceIn(0f, 0.35f)
                        scaleX = 1f - shrink
                        scaleY = 1f - shrink
                    }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { dragY = 0f },
                            onDragEnd = {
                                if (dragY > 120f) onExpand()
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
            ) {
                video()

                val shown = controls
                val tall = !wide
                if (shown) Row(
                    Modifier.fillMaxWidth().padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (tall) {
                        Text(
                            title,
                            color = Color.White.copy(alpha = 0.92f),
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(Modifier.size(6.dp))
                    }
                    Text(
                        "\u2304",
                        color = Color.White.copy(alpha = 0.94f),
                        fontSize = 22.sp,
                        modifier = Modifier
                            .clickable { onMinimize() }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                    if (!tall) {
                        Text(
                            title,
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    Text(
                        "\u2699",
                        color = Color.White.copy(alpha = 0.94f),
                        fontSize = 16.sp,
                        modifier = Modifier
                            .clickable { onSettings() }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                if (shown && tall) Row(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(26.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "\u2935",
                        color = Color.White.copy(alpha = 0.94f),
                        fontSize = 17.sp,
                        modifier = Modifier.clickable { onDownload() }.padding(4.dp)
                    )
                    Text(
                        "\u2934",
                        color = Color.White.copy(alpha = 0.94f),
                        fontSize = 17.sp,
                        modifier = Modifier.clickable { onShare() }.padding(4.dp)
                    )
                    Text(
                        if (saved) "\u2605" else "\uFF0B",
                        color = if (saved) Zv.Purple else Color.White.copy(alpha = 0.94f),
                        fontSize = 17.sp,
                        modifier = Modifier.clickable { onSave() }.padding(4.dp)
                    )
                }
                if (shown && !tall) Row(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 8.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "\u2935",
                        color = Color.White.copy(alpha = 0.94f),
                        fontSize = 16.sp,
                        modifier = Modifier
                            .clickable { onDownload() }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                    Text(
                        "\u2921",
                        color = Color.White.copy(alpha = 0.94f),
                        fontSize = 15.sp,
                        modifier = Modifier
                            .clickable { onExpand() }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }
                if (!pinned && shown) Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 8.dp, bottom = 10.dp)
                        .size(34.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(Color.Black.copy(alpha = 0.45f))
                        .clickable { onExpand() },
                    contentAlignment = Alignment.Center
                ) {
                    Text("\u2921", color = Color.White, fontSize = 15.sp)
                }
                if (shown) Box(
                    Modifier.align(Alignment.Center),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (playing) "\u275A\u275A" else "\u25B6",
                        color = Color.White,
                        fontSize = 30.sp,
                        modifier = Modifier
                            .clickable { onTogglePlay() }
                            .padding(horizontal = 18.dp, vertical = 10.dp)
                    )
                }
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                    PlayerScrub(
                        progress = progress,
                        elapsed = elapsed,
                        total = total,
                        paused = !playing,
                        showTimes = shown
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
            .drawBehind {
                val frame = enlargedBackdrop
                if (frame != null) {
                    drawImage(
                        image = frame,
                        dstSize = androidx.compose.ui.unit.IntSize(
                            size.width.toInt().coerceAtLeast(1),
                            size.height.toInt().coerceAtLeast(1)
                        ),
                        filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium
                    )
                    drawRect(
                        // From the status bar down to the row of things to
                        // watch: the film's colour, lightened at the top so it
                        // reads behind the bar, then the page's own ground.
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.08f),
                            0.20f to Color.Black.copy(alpha = 0.26f),
                            0.34f to Color.Black.copy(alpha = 0.55f),
                            0.46f to Zv.Night,
                            1f to Zv.Night
                        )
                    )
                }
            }
    ) {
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

        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Spacer(Modifier.height(headerH))
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 12.dp),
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
                }
                Spacer(Modifier.size(10.dp))
                IconAction("\u2935", "\u062A\u062D\u0645\u064A\u0644", onDownload)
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
                androidx.compose.foundation.lazy.LazyRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp)
                ) {
                    items(episodes.size) { index ->
                        val ep = episodes[index]
                        val current = index == currentEpisode
                        Box(
                            Modifier
                                .height(40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (current) Zv.Purple else Zv.Surface)
                                .clickable { if (!current) onSelectEpisode(ep) }
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                ep.number.toString().padStart(2, '0'),
                                color = if (current) Color.White else Zv.Text,
                                fontSize = 13.sp,
                                fontWeight = if (current) FontWeight.Black else FontWeight.Medium
                            )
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

                val shown = !pinned || controls


                if (shown) Row(
                    Modifier.fillMaxWidth().padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (pinned) "⌄" else "رجوع",
                        color = Color.White.copy(alpha = 0.94f),
                        fontSize = if (pinned) 22.sp else 12.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onBack() }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                    Spacer(Modifier.weight(1f))
                    if (pinned) {
                        // The set he named, and nothing else: play/pause in the
                        // middle, download and enlarge here. Each one works.
                        Text(
                            "⤓",
                            color = Color.White.copy(alpha = 0.94f),
                            fontSize = 17.sp,
                            modifier = Modifier
                                .clickable { onDownload() }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Text(
                        "⤢",
                        color = Color.White.copy(alpha = 0.94f),
                        fontSize = 15.sp,
                        modifier = Modifier
                            .clickable { onExpand() }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }

                if (shown) Box(
                    Modifier.align(Alignment.Center),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(26.dp))
                            .background(Zv.Purple)
                            .clickable { onTogglePlay() },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(if (playing) "❚❚" else "▶", color = Color.White, fontSize = 18.sp)
                    }
                }

                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                    PlayerScrub(
                        progress = progress,
                        elapsed = elapsed,
                        total = total,
                        paused = !playing,
                        showTimes = shown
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
    showTimes: Boolean
) {
    val thin = !showTimes
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(if (thin) 2.dp else 3.dp)
        ) {
            Box(
                Modifier
                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                    .height(if (thin) 2.dp else 3.dp)
                    .background(Zv.Purple.copy(alpha = if (thin) 0.55f else 1f))
            )
        }
        if (showTimes) {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalLayoutDirection provides
                    androidx.compose.ui.unit.LayoutDirection.Ltr
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 10.dp, top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(elapsed, color = Color.White.copy(alpha = 0.9f), fontSize = 10.sp)
                    Text("/", color = Color.White.copy(alpha = 0.55f), fontSize = 10.sp)
                    Text(total, color = Color.White.copy(alpha = 0.75f), fontSize = 10.sp)
                }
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
