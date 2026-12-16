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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zovyra.tv.ui.theme.Zv

/** One work, as search returns it: one row per work, never one per source. */
data class Work(
    val title: String,
    val fact: String = "",
    val poster: ImageBitmap? = null
)

/** A poster seam, so a JVM render can show real artwork without a device. */
val LocalWorkPoster = androidx.compose.runtime.staticCompositionLocalOf<ImageBitmap?> { null }

/**
 * Search results. A result is only here because its title carried every word
 * that was typed; when nothing qualifies the screen says so and stops.
 */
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

            if (diagnostic.isNotBlank()) {
                androidx.compose.foundation.layout.Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "إعادة المحاولة",
                        color = Zv.Purple,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onRetry() }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Text(
                    diagnostic,
                    color = Zv.Muted.copy(alpha = 0.8f),
                    fontSize = 10.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    style = androidx.compose.ui.text.TextStyle(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr)
                )
            }

            if (results.isEmpty()) {
                // No results: one short line, and nothing else.
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(if (loading) "…" else "مفيش بحث", color = Zv.Muted, fontSize = 15.sp)
                }
            } else {
                // A count above the rows, so a short list reads as a complete
                // answer instead of as a failure.
                Text(
                    results.size.toString() + " نتائج",
                    color = Zv.Muted,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 8.dp)
                )
                val showFact = results.map { it.fact }.distinct().size > 1
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 16.dp, end = 16.dp, top = 0.dp, bottom = 24.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(results) { work -> ResultRow(work, onOpen, showFact) }
                }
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
