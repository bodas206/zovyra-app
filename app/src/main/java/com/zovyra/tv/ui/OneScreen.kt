package com.zovyra.tv.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zovyra.tv.R
import com.zovyra.tv.ui.theme.Zv

/**
 * The one screen, in his order: the mark at the top, the search field in the
 * middle of the screen and empty, two icons under it with no words,
 * «آخر بحث», and the copyright at the bottom.
 */
@Composable
fun OneScreen(
    recentSearches: List<String> = emptyList(),
    onSearch: () -> Unit = {},
    onDownloads: () -> Unit = {},
    onHistory: () -> Unit = {},
    onPickRecent: (String) -> Unit = {}
) {
    var account by remember { mutableStateOf(false) }
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(
                    Brush.verticalGradient(
                        colors = listOf(Color(0xFF0E0A15), Zv.Night),
                        startY = 0f,
                        endY = size.height * 0.9f
                    )
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Zv.Purple.copy(alpha = 0.10f), Color.Transparent),
                        center = Offset(size.width * 0.5f, size.height * 0.16f),
                        radius = size.width * 0.55f
                    ),
                    size = size
                )
            }
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // The cluster is centred, and the mark belongs to it: it sits
            // immediately above the field, not pinned to the top of the screen.
            Spacer(Modifier.weight(1f))
            Image(
                painter = painterResource(R.drawable.zovera_mark),
                contentDescription = "ZOVYRA",
                contentScale = ContentScale.Fit,
                modifier = Modifier.height(64.dp)
            )
            Spacer(Modifier.height(8.dp))
            // Letter spacing is added after the last glyph too, which pushes the
            // word left of the centre it is drawn in. The offset puts the visible
            // word - not its bounding box - on the axis, and the mark above it
            // sits on the same axis.
            Text(
                "ZOVYRA",
                color = Zv.Text,
                fontSize = 15.sp,
                fontWeight = FontWeight.Black,
                fontFamily = com.zovyra.tv.ui.theme.Alexandria,
                letterSpacing = 5.sp,
                modifier = Modifier.offset(x = 2.5.dp)
            )
            // The mark and the word read as one lockup, and the field below them
            // gets the gap that separates the two groups: 28dp, with more air
            // above the mark than below the field.
            Spacer(Modifier.height(28.dp))

            SearchField(onSearch, onAccount = { account = true })
            Spacer(Modifier.height(24.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(40.dp)) {
                LabelledIcon("تحميلاتي", onDownloads) { tint -> DownloadGlyph(tint) }
                LabelledIcon("اتفرجت", onHistory) { tint -> ClockGlyph(tint) }
            }

            Spacer(Modifier.height(34.dp))
            RecentBlock(recentSearches, onPickRecent)

            Spacer(Modifier.weight(1f))

            Text(
                "© 2026 ZOVYRA",
                color = Zv.Muted.copy(alpha = 0.55f),
                fontSize = 9.sp,
                letterSpacing = 1.2.sp,
                style = TextStyle(textDirection = TextDirection.Ltr)
            )
            Spacer(Modifier.height(14.dp))
        }

        if (account) AccountSheet(onClose = { account = false })
    }
}

/** The field: the search glyph at one end, the account entry point at the other. */
@Composable
private fun SearchField(onClick: () -> Unit, onAccount: () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(62.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Zv.Surface)
                .border(1.dp, Zv.Stroke, RoundedCornerShape(20.dp))
                .clickable { onClick() }
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = "بحث",
                tint = Zv.Muted,
                modifier = Modifier.size(21.dp)
            )
            Spacer(Modifier.size(10.dp))
            Text(
                "دوّر على فيلم أو مسلسل",
                color = Zv.Muted.copy(alpha = 0.75f),
                fontSize = 13.sp,
                style = TextStyle(textDirection = TextDirection.Rtl)
            )
            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(17.dp))
                    .background(Zv.Purple.copy(alpha = 0.16f))
                    .clickable { onAccount() },
                contentAlignment = Alignment.Center
            ) {
                Text("\u263A", color = Zv.Purple, fontSize = 16.sp)
            }
        }
    }
}

/** An entry under the field: its glyph and its word together. */
@Composable
private fun LabelledIcon(label: String, onClick: () -> Unit, glyph: @Composable (Color) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .clip(RoundedCornerShape(16.dp))
                .clickable { onClick() }
                .padding(10.dp)
        ) {
            glyph(Zv.Purple)
        }
        Spacer(Modifier.height(6.dp))
        Text(label, color = Zv.Text.copy(alpha = 0.85f), fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

/** What the account entry point opens: the truth about this install, no invented profile. */
@Composable
private fun AccountSheet(onClose: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var history by remember { mutableStateOf(0) }
    var downloads by remember { mutableStateOf(0) }
    var saved by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        history = com.zovyra.tv.data.Library.history(context).size
        downloads = com.zovyra.tv.data.Library.downloads(context).size
        saved = com.zovyra.tv.data.Library.savedIds(context).size
    }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onClose,
        confirmButton = {
            Text("تمام", color = Zv.Purple, modifier = Modifier.clickable { onClose() }.padding(8.dp))
        },
        title = { Text("حسابي", color = Zv.Text) },
        text = {
            Column {
                Text("من غير تسجيل: كل حاجة على الجهاز", color = Zv.Muted, fontSize = 12.sp)
                Spacer(Modifier.height(10.dp))
                Text("اتفرجت على " + history + " حاجة", color = Zv.Text, fontSize = 13.sp)
                Text("عندك " + downloads + " تحميل", color = Zv.Text, fontSize = 13.sp)
                Text("في قائمتك " + saved + " حاجة", color = Zv.Text, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                Text("الإصدار " + com.zovyra.tv.BuildConfig.VERSION_NAME, color = Zv.Muted, fontSize = 11.sp)
            }
        },
        containerColor = Zv.Surface
    )
}

/** An action that is only its glyph: no word under it, no tile behind it. */
@Composable
private fun BareIcon(onClick: () -> Unit, glyph: @Composable (Color) -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .padding(12.dp)
    ) {
        glyph(Zv.Purple)
    }
}

@Composable
private fun RecentBlock(recentSearches: List<String>, onPick: (String) -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.Start) {
        Text("آخر بحث", color = Zv.Text.copy(alpha = 0.72f), fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(10.dp))
        if (recentSearches.isEmpty()) {
            Text("لسه مفيش بحث", color = Zv.Muted.copy(alpha = 0.9f), fontSize = 13.sp)
        } else {
            for (query in recentSearches.take(4)) {
                Text(
                    text = query,
                    color = Zv.Text.copy(alpha = 0.85f),
                    fontSize = 14.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onPick(query) }
                        .padding(vertical = 6.dp, horizontal = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun DownloadGlyph(tint: Color) {
    Canvas(Modifier.size(26.dp)) {
        val s = size.minDimension
        val stroke = s * 0.085f
        drawLine(tint, Offset(s * 0.5f, s * 0.10f), Offset(s * 0.5f, s * 0.60f), stroke, StrokeCap.Round)
        drawLine(tint, Offset(s * 0.26f, s * 0.40f), Offset(s * 0.5f, s * 0.63f), stroke, StrokeCap.Round)
        drawLine(tint, Offset(s * 0.74f, s * 0.40f), Offset(s * 0.5f, s * 0.63f), stroke, StrokeCap.Round)
        drawLine(tint, Offset(s * 0.17f, s * 0.87f), Offset(s * 0.83f, s * 0.87f), stroke, StrokeCap.Round)
    }
}

@Composable
private fun ClockGlyph(tint: Color) {
    Canvas(Modifier.size(26.dp)) {
        val s = size.minDimension
        val stroke = s * 0.085f
        drawCircle(tint, radius = s * 0.42f, center = Offset(s * 0.5f, s * 0.5f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke))
        drawLine(tint, Offset(s * 0.5f, s * 0.26f), Offset(s * 0.5f, s * 0.52f), stroke, StrokeCap.Round)
        drawLine(tint, Offset(s * 0.5f, s * 0.52f), Offset(s * 0.69f, s * 0.62f), stroke, StrokeCap.Round)
    }
}
