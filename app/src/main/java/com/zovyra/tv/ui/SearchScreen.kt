package com.zovyra.tv.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zovyra.tv.ui.theme.Zv

/** One work, as search returns it: one row per work, never one per source. */
data class Work(
    val id: String = "",
    val title: String,
    val fact: String = "",
    val poster: ImageBitmap? = null
)

/** What a card's own control shows: nothing, a ring filling, or the saved tick. */
data class CardDownload(
    val progress: Float = 0f,
    val done: Boolean = false,
    val failed: Boolean = false
)

/** A poster seam, so a JVM render can show real artwork without a device. */
val LocalWorkPoster = androidx.compose.runtime.staticCompositionLocalOf<ImageBitmap?> { null }

/**
 * Search results. A result is only here because its title carried every word
 * that was typed; when nothing qualifies the screen says so and stops.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    query: String,
    results: List<Work>,
    onBack: () -> Unit = {},
    onOpen: (Work) -> Unit = {},
    onQuery: () -> Unit = {},
    onQueryChange: (String) -> Unit = {},
    loading: Boolean = false,
    focus: Boolean = false,
    downloads: Map<String, CardDownload> = emptyMap(),
    onDownload: (Work) -> Unit = {},
    /** The diagnostic build's only difference: the failure, in words, on screen. */
    diagnostic: String = "",
    onRetry: () -> Unit = {}
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Column(
            Modifier
                .fillMaxSize()
                .background(Zv.Night)
                .statusBarsPadding()
                // Nothing may sit under the status bar, and the keyboard must
                // push the field up rather than cover it.
                .imePadding()
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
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
                Spacer(Modifier.width(10.dp))
                Row(
                    Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Zv.Surface)
                        .border(1.dp, Zv.Stroke, RoundedCornerShape(16.dp))
                        .clickable { onQuery() }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    var value by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(query)) }
                    // A recent search picked from the one screen lands here too.
                    androidx.compose.runtime.LaunchedEffect(query) {
                        if (value.text != query) value = androidx.compose.ui.text.input.TextFieldValue(query)
                    }
                    val focusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
                    androidx.compose.foundation.text.BasicTextField(
                        value = value,
                        onValueChange = { v ->
                            value = v
                            onQueryChange(v.text)
                        },
                        singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(
                            color = Zv.Text,
                            fontSize = 16.sp
                        ),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(Zv.Purple),
                        modifier = Modifier
                            .weight(1f)
                            .then(if (focus) Modifier.focusRequester(focusRequester) else Modifier)
                    )
                    Icon(Icons.Rounded.Search, null, tint = Zv.Muted, modifier = Modifier.size(19.dp))
                    if (focus) {
                        androidx.compose.runtime.LaunchedEffect(Unit) { focusRequester.requestFocus() }
                    }
                }
            }

            androidx.compose.material3.pulltorefresh.PullToRefreshBox(
                isRefreshing = loading && results.isNotEmpty(),
                onRefresh = { onRetry() },
                modifier = Modifier.fillMaxSize()
            ) {
            if (loading && results.isEmpty()) {
                // Skeletons in the shape of the real cards: the screen is never
                // an empty hole and never a spinner.
                SkeletonGrid()
            } else if (results.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("مش موجود", color = Zv.Muted, fontSize = 15.sp)
                }
            } else {
                // The count belongs in the page's own flow, above the cards and
                // clear of them: laid over the grid it landed on the corner of
                // the second card.
                Column(Modifier.fillMaxSize()) {
                Text(
                    // Arabic counts by the number: three to ten take the plural,
                    // eleven and up take the singular.
                    results.size.toString() + if (results.size in 3..10) " نتائج" else " نتيجة",
                    color = Zv.Muted,
                    fontSize = 12.sp,
                    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 10.dp)
                )
                androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                    columns = androidx.compose.foundation.lazy.grid.GridCells.Fixed(2),
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 16.dp, end = 16.dp, top = 0.dp, bottom = 28.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(results.size) { index ->
                        val work = results[index]
                        WorkCard(work, onOpen, downloads[work.id], onDownload)
                    }
                }
                }
            }
            }
        }
    }
}

/**
 * The card's own download control, on the artwork itself. Nothing while the
 * card is just a result, a ring that fills while the film comes down, the
 * tick once it is on the phone, and the arrow again if it stopped.
 */
@Composable
private fun CardDownloadControl(
    state: CardDownload?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val done = state?.done == true
    val running = state != null && !done && !state.failed
    Box(
        modifier
            .size(30.dp)
            .clip(RoundedCornerShape(15.dp))
            .background(Color.Black.copy(alpha = 0.56f))
            .clickable(enabled = !running) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        when {
            done -> androidx.compose.foundation.Canvas(Modifier.size(15.dp)) {
                val stroke = size.minDimension * 0.16f
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(size.width * 0.14f, size.height * 0.52f)
                    lineTo(size.width * 0.40f, size.height * 0.78f)
                    lineTo(size.width * 0.88f, size.height * 0.22f)
                }
                drawPath(
                    path = path,
                    color = Zv.Purple,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(
                        width = stroke,
                        cap = androidx.compose.ui.graphics.StrokeCap.Round,
                        join = androidx.compose.ui.graphics.StrokeJoin.Round
                    )
                )
            }
            running -> androidx.compose.foundation.Canvas(Modifier.size(16.dp)) {
                val stroke = size.minDimension * 0.14f
                drawCircle(
                    color = Color.White.copy(alpha = 0.22f),
                    radius = size.minDimension / 2f - stroke / 2f,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke)
                )
                drawArc(
                    color = Color.White.copy(alpha = 0.95f),
                    startAngle = -90f,
                    sweepAngle = 360f * (state?.progress ?: 0f).coerceIn(0f, 1f),
                    useCenter = false,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(
                        width = stroke,
                        cap = androidx.compose.ui.graphics.StrokeCap.Round
                    )
                )
            }
            else -> Text(
                "\u2935",
                color = Color.White.copy(alpha = 0.94f),
                fontSize = 15.sp
            )
        }
    }
}

/**
 * A card where the artwork is the thing, and the title belongs to it.
 *
 * A work with no artwork is never dropped and never a hole: the card gets a
 * designed cover in the brand gradient with its own title on it, in the same
 * shape and corner radius as a real poster, so the grid stays even.
 */
@Composable
private fun WorkCard(
    work: Work,
    onOpen: (Work) -> Unit,
    state: CardDownload?,
    onDownload: (Work) -> Unit
) {
    val poster = work.poster ?: LocalWorkPoster.current
    Column(
        Modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable { onOpen(work) },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.7f)
                .clip(RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (poster != null) {
                Image(
                    bitmap = poster,
                    contentDescription = work.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                GeneratedCover(work.title, work.fact)
            }
            // The card's own control, on the artwork: a ring that fills while
            // the film comes down, then the tick that says it is here.
            CardDownloadControl(
                state = state,
                onClick = { onDownload(work) },
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            work.title,
            color = Zv.Text,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            style = titleStyle(work.title),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)
        )
        if (work.fact.isNotBlank()) {
            Spacer(Modifier.height(3.dp))
            Text(
                work.fact,
                color = Zv.Muted,
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * A name is read in its own direction. The screen is Arabic, so a Latin title
 * inside it is laid out right to left unless it says otherwise, and the words
 * come apart: the name is Latin, so the name is left to right.
 */
private fun titleStyle(title: String): androidx.compose.ui.text.TextStyle =
    if (title.any { it in '\u0600'..'\u06FF' }) androidx.compose.ui.text.TextStyle()
    else androidx.compose.ui.text.TextStyle(
        textDirection = androidx.compose.ui.text.style.TextDirection.Ltr
    )

/** The cover for a work nobody gave us artwork for: brand gradient, own title. */
@Composable
private fun GeneratedCover(title: String, fact: String) {
    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    listOf(Zv.Purple.copy(alpha = 0.55f), Zv.Deep.copy(alpha = 0.35f), Zv.Surface)
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.padding(horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                title,
                color = Zv.Text,
                fontSize = if (title.length > 40) 12.sp else 15.sp,
                fontWeight = FontWeight.Black,
                textAlign = TextAlign.Center,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis
            )
            if (fact.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(fact, color = Zv.Text.copy(alpha = 0.75f), fontSize = 10.sp, textAlign = TextAlign.Center)
            }
        }
    }
}

/** The loading state: cards of the same size, breathing. */
@Composable
private fun SkeletonGrid() {
    val pulse = remember { androidx.compose.animation.core.Animatable(0.35f) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        while (true) {
            pulse.animateTo(0.75f, androidx.compose.animation.core.tween(900))
            pulse.animateTo(0.35f, androidx.compose.animation.core.tween(900))
        }
    }
    androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
        columns = androidx.compose.foundation.lazy.grid.GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp
        ),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        items(6) {
            Column(Modifier.clip(RoundedCornerShape(18.dp))) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(0.7f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Zv.Surface.copy(alpha = pulse.value))
                )
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier
                        .fillMaxWidth(0.8f)
                        .height(12.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Zv.Surface.copy(alpha = pulse.value))
                )
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier
                        .fillMaxWidth(0.4f)
                        .height(10.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Zv.Surface.copy(alpha = pulse.value * 0.8f))
                )
            }
        }
    }
}

@Composable
private fun ResultRow(work: Work, onOpen: (Work) -> Unit, showFact: Boolean) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onOpen(work) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val poster = work.poster ?: LocalWorkPoster.current
        Box(
            Modifier
                .width(48.dp)
                .height(66.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (poster == null) Zv.Purple.copy(alpha = 0.22f) else Zv.Surface),
            contentAlignment = Alignment.Center
        ) {
            if (poster != null) {
                Image(
                    bitmap = poster,
                    contentDescription = work.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                // No artwork is not a hole in the list: the title's own letter,
                // in the brand colour, stands in until the poster arrives.
                Text(
                    work.title.trim().take(1),
                    color = Zv.Text,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Black
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                work.title,
                color = Zv.Text,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            // A line that says the same thing on every row is noise, so it
            // only appears when it actually separates one row from another.
            if (showFact && work.fact.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(work.fact, color = Zv.Muted, fontSize = 12.sp)
            }
        }
    }
}
