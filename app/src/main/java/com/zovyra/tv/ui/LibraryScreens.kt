package com.zovyra.tv.ui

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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zovyra.tv.ui.theme.Zv

/** One row in the library screens: artwork, title, and a line of state. */
data class LibraryRow(
    val title: String,
    val detail: String,
    val poster: ImageBitmap? = null,
    val progress: Float = 0f
)

/**
 * Downloads and history share this shape on purpose: they are the same kind of
 * list - something the person already has - and they should read that way.
 */
@Composable
fun LibraryScreen(
    title: String,
    emptyLine: String,
    rows: List<LibraryRow>,
    onBack: () -> Unit,
    onOpen: (Int) -> Unit = {}
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(Zv.Night)
            .statusBarsPadding()
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "رجوع",
                color = Zv.Muted,
                fontSize = 14.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onBack() }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            )
            Spacer(Modifier.width(12.dp))
            Text(title, color = Zv.Text, fontSize = 18.sp, fontWeight = FontWeight.Black)
        }

        if (rows.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(emptyLine, color = Zv.Muted, fontSize = 14.sp, textAlign = TextAlign.Center)
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 16.dp, end = 16.dp, bottom = 24.dp
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(rows.size) { index ->
                    LibraryCard(rows[index]) { onOpen(index) }
                }
            }
        }
    }
}

@Composable
private fun LibraryCard(row: LibraryRow, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Zv.Surface)
            .clickable { onClick() }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .width(52.dp)
                .height(72.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Zv.Stroke),
            contentAlignment = Alignment.Center
        ) {
            val poster = row.poster
            if (poster != null) {
                Image(
                    bitmap = poster,
                    contentDescription = row.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(row.title.trim().take(1), color = Zv.Text, fontSize = 22.sp, fontWeight = FontWeight.Black)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                row.title,
                color = Zv.Text,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(row.detail, color = Zv.Muted, fontSize = 11.sp)
            if (row.progress > 0f) {
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Zv.Stroke)
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(row.progress.coerceIn(0f, 1f))
                            .height(3.dp)
                            .background(Zv.Purple)
                    )
                }
            }
        }
    }
}

/**
 * The mini player: the same player seen smaller, pinned to the bottom of the
 * reading edge. It never sits in the middle of the screen, and a paused video
 * stays paused - no audio from something he stopped.
 */
@Composable
fun MiniPlayer(
    player: androidx.media3.exoplayer.ExoPlayer,
    visible: Boolean,
    title: String,
    onOpen: () -> Unit,
    onClose: () -> Unit
) {
    if (!visible) return
    androidx.compose.foundation.layout.Box(
        Modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomStart
    ) {
        Row(
            Modifier
                .padding(12.dp)
                .width(230.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Zv.Surface)
                .clickable { onOpen() }
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .width(56.dp)
                    .height(34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Zv.Stroke),
                contentAlignment = Alignment.Center
            ) {
                Text("▶", color = Zv.Text, fontSize = 12.sp)
            }
            Spacer(Modifier.width(8.dp))
            Text(
                title,
                color = Zv.Text,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                if (player.isPlaying) "❚❚" else "▶",
                color = Zv.Text,
                fontSize = 12.sp,
                modifier = Modifier
                    .clickable { if (player.isPlaying) player.pause() else player.play() }
                    .padding(horizontal = 8.dp)
            )
            Text(
                "✕",
                color = Zv.Muted,
                fontSize = 12.sp,
                modifier = Modifier
                    .clickable { onClose() }
                    .padding(4.dp)
            )
        }
    }
}
