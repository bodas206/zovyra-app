package com.zovyra.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zovyra.tv.ui.theme.Zv

/**
 * The content page: the video as a card at the top of a page, the work's own
 * information under it, and more to watch below. Not a black screen with
 * buttons floating on it.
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
    video: @Composable () -> Unit,
    below: @Composable () -> Unit
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(Zv.Night)
            .statusBarsPadding()
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color.Black)
                .aspectRatio(16f / 9f)
        ) {
            video()

            Row(
                Modifier.fillMaxWidth().padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "رجوع",
                    color = Color.White.copy(alpha = 0.92f),
                    fontSize = 12.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onBack() }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onSettings() }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text("⚙", color = Color.White.copy(alpha = 0.92f), fontSize = 15.sp)
                }
            }

            Row(
                Modifier.align(Alignment.Center).fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "‹‹",
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 18.sp,
                    modifier = Modifier.clickable { onSkip(-10_000L) }.padding(horizontal = 16.dp)
                )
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
                Text(
                    "››",
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 18.sp,
                    modifier = Modifier.clickable { onSkip(10_000L) }.padding(horizontal = 16.dp)
                )
            }

            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.White.copy(alpha = 0.25f))
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(progress.coerceIn(0f, 1f))
                            .height(3.dp)
                            .background(Zv.Purple)
                    )
                }
                Spacer(Modifier.height(4.dp))
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalLayoutDirection provides
                        androidx.compose.ui.unit.LayoutDirection.Ltr
                ) {
                    Row(Modifier.fillMaxWidth()) {
                        Text(elapsed, color = Color.White.copy(alpha = 0.85f), fontSize = 10.sp)
                        Spacer(Modifier.weight(1f))
                        Text(total, color = Color.White.copy(alpha = 0.85f), fontSize = 10.sp)
                    }
                }
            }
        }

        Text(
            title,
            color = Zv.Text,
            fontSize = 16.sp,
            fontWeight = FontWeight.Black,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )
        Text(
            subtitle,
            color = Zv.Muted,
            fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 16.dp)
        )

        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Pill("أعجبني")
            Pill("مشاركة")
            Pill("تحميل", onClick = onDownload)
            Pill("حفظ")
        }

        Spacer(Modifier.height(16.dp))
        below()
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
