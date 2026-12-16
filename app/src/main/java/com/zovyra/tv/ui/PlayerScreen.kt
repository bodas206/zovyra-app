package com.zovyra.tv.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zovyra.tv.ui.theme.Zv

/** One episode of the series that is playing. Nothing else is ever in here. */
data class Episode(val number: Int, val title: String = "", val current: Boolean = false)

/** The still the harness supplies. Null at runtime: the decoder draws there. */
val LocalVideoFrame = androidx.compose.runtime.staticCompositionLocalOf<ImageBitmap?> { null }

private fun clock(ms: Long): String {
    val total = (ms / 1000).toInt()
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/**
 * The player.
 *
 * The picture keeps its own shape: it is fitted inside the screen and the rest
 * stays black. It is never cropped to fill a portrait screen, because that
 * throws away most of the frame.
 *
 * The controls are one row - back ten, play or pause, forward ten - with the
 * title above and the scrubber below. The scrubber and the times are pinned
 * left to right inside the Arabic screen: elapsed on the left, runtime on the
 * right, filling from the left, the way every player he uses behaves.
 */
@Composable
fun PlayerScreen(
    title: String,
    episode: String,
    positionMs: Long,
    durationMs: Long,
    onBack: () -> Unit = {},
    onTogglePlay: () -> Unit = {},
    episodes: List<Episode> = emptyList(),
    onSkip: (Long) -> Unit = {},
    onFullscreen: () -> Unit = {},
    onSelectEpisode: (Int) -> Unit = {},
    /** Called when the file ends, so the shell can advance to the next one. */
    onEnded: () -> Unit = {},
    /** The decoder's surface. Null only in a JVM render, where a still stands in. */
    video: (@Composable () -> Unit)? = null
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (video != null) {
                video()
            }
            val frame = LocalVideoFrame.current
            if (video == null && frame != null) {
                Image(
                    bitmap = frame,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent)
                        )
                    )
            )
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 18.dp, vertical = 14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "رجوع",
                        color = Color.White.copy(alpha = 0.9f),
                        fontSize = 14.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onBack() }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(episode, color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
                    }
                }

                Spacer(Modifier.weight(1f))

                // The episodes live in the player: one row, this series' own,
                // the current one lit. No screen between him and the next one.
                if (episodes.isNotEmpty()) {
                    // Pinned RTL so episode 1 sits at the reading edge and the
                    // numbers ascend outward from it. Never reversed.
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    androidx.compose.foundation.lazy.LazyRow(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 4.dp)
                    ) {
                        items(episodes.size) { index ->
                            val ep = episodes[index]
                            val bg = if (ep.current) Zv.Purple else Color.White.copy(alpha = 0.10f)
                            val fg = if (ep.current) Color.White else Color.White.copy(alpha = 0.75f)
                            Box(
                                Modifier
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(bg)
                                    .clickable { onSelectEpisode(index) }
                                    .padding(horizontal = 14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(ep.number.toString(), color = fg, fontSize = 13.sp)
                            }
                        }
                    }
                    }
                    Spacer(Modifier.height(14.dp))
                }

                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SkipArrow(back = true) { onSkip(-10_000L) }
                        Spacer(Modifier.width(30.dp))
                        Box(
                            Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(Zv.Purple)
                                .clickable { onTogglePlay() },
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(Modifier.size(22.dp)) {
                                val s = size.minDimension
                                val path = Path().apply {
                                    moveTo(s * 0.30f, s * 0.18f)
                                    lineTo(s * 0.82f, s * 0.5f)
                                    lineTo(s * 0.30f, s * 0.82f)
                                    close()
                                }
                                drawPath(path, Color.White)
                            }
                        }
                        Spacer(Modifier.width(30.dp))
                        SkipArrow(back = false) { onSkip(10_000L) }
                    }

                    Spacer(Modifier.height(26.dp))

                    val fraction = if (durationMs > 0) {
                        (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
                    } else 0f
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color.White.copy(alpha = 0.22f))
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(fraction)
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(Zv.Purple)
                        )
                    }
                    Spacer(Modifier.height(9.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(clock(positionMs), color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
                        Spacer(Modifier.weight(1f))
                        Text(clock(durationMs), color = Color.White.copy(alpha = 0.55f), fontSize = 12.sp)
                        Spacer(Modifier.width(16.dp))
                        FullscreenGlyph { onFullscreen() }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun SkipArrow(back: Boolean, onClick: () -> Unit) {
    Canvas(
        Modifier
            .size(34.dp)
            .clickable { onClick() }
            .padding(6.dp)
    ) {
        val s = size.minDimension
        val stroke = s * 0.10f
        val ink = Color.White.copy(alpha = 0.85f)
        if (back) {
            drawLine(ink, Offset(s * 0.74f, s * 0.16f), Offset(s * 0.26f, s * 0.5f), stroke, StrokeCap.Round)
            drawLine(ink, Offset(s * 0.26f, s * 0.5f), Offset(s * 0.74f, s * 0.84f), stroke, StrokeCap.Round)
        } else {
            drawLine(ink, Offset(s * 0.26f, s * 0.16f), Offset(s * 0.74f, s * 0.5f), stroke, StrokeCap.Round)
            drawLine(ink, Offset(s * 0.74f, s * 0.5f), Offset(s * 0.26f, s * 0.84f), stroke, StrokeCap.Round)
        }
    }
}

@Composable
private fun FullscreenGlyph(onClick: () -> Unit) {
    Canvas(
        Modifier
            .size(18.dp)
            .clickable { onClick() }
    ) {
        val w = size.width
        val h = size.height
        val t = w * 0.16f
        val ink = Color.White.copy(alpha = 0.7f)
        drawLine(ink, Offset(0f, t), Offset(0f, 0f), t)
        drawLine(ink, Offset(0f, 0f), Offset(t, 0f), t)
        drawLine(ink, Offset(w - t, 0f), Offset(w, 0f), t)
        drawLine(ink, Offset(w, 0f), Offset(w, t), t)
        drawLine(ink, Offset(0f, h - t), Offset(0f, h), t)
        drawLine(ink, Offset(0f, h), Offset(t, h), t)
        drawLine(ink, Offset(w - t, h), Offset(w, h), t)
        drawLine(ink, Offset(w, h), Offset(w, h - t), t)
    }
}
