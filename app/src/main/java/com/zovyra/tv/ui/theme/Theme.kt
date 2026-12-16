package com.zovyra.tv.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * The palette is the logo's own purple family. Nothing else is allowed in:
 * no cyan, no green, no second accent. The purple carries the mood, the
 * neutrals lean purple rather than blue, and the ground is purple-black.
 */
object Zv {
    val Night = Color(0xFF0A070F)
    val Surface = Color(0xFF16111F)
    val Stroke = Color(0xFF261C36)
    val Purple = Color(0xFFBB42FF)
    val Deep = Color(0xFF6C0CFF)
    val Text = Color(0xFFF4F1F8)
    val Muted = Color(0xFF8B7F9C)
}

private val Scheme = darkColorScheme(
    primary = Zv.Purple,
    onPrimary = Zv.Night,
    background = Zv.Night,
    onBackground = Zv.Text,
    surface = Zv.Surface,
    onSurface = Zv.Text
)

@Composable
fun ZovyraTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, content = content)
}
