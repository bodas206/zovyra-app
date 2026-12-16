package com.zovyra.tv.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.zovyra.tv.R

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

/**
 * Alexandria, bundled rather than borrowed from the phone: one family for the
 * whole app, black for the wordmark and headings, lighter weights for text.
 * The font ships inside the APK, so it looks the same on every device.
 */
val Alexandria = FontFamily(
    Font(R.font.alexandria_variable, FontWeight.Normal),
    Font(R.font.alexandria_variable, FontWeight.Medium),
    Font(R.font.alexandria_variable, FontWeight.Bold),
    Font(R.font.alexandria_variable, FontWeight.Black)
)

/** One type scale, used everywhere: nothing picks its own size off the cuff. */
object ZvType {
    val Display = TextStyle(fontFamily = Alexandria, fontWeight = FontWeight.Black)
    val Title = TextStyle(fontFamily = Alexandria, fontWeight = FontWeight.Black)
    val Body = TextStyle(fontFamily = Alexandria, fontWeight = FontWeight.Medium)
    val Label = TextStyle(fontFamily = Alexandria, fontWeight = FontWeight.Medium)
    val Caption = TextStyle(fontFamily = Alexandria, fontWeight = FontWeight.Normal)
}

private val Scheme = darkColorScheme(
    primary = Zv.Purple,
    onPrimary = Zv.Night,
    background = Zv.Night,
    onBackground = Zv.Text,
    surface = Zv.Surface,
    onSurface = Zv.Text
)

private val AppTypography = Typography(
    displayLarge = ZvType.Display,
    displayMedium = ZvType.Display,
    headlineLarge = ZvType.Title,
    headlineMedium = ZvType.Title,
    titleLarge = ZvType.Title,
    titleMedium = ZvType.Body,
    bodyLarge = ZvType.Body,
    bodyMedium = ZvType.Body,
    bodySmall = ZvType.Caption,
    labelLarge = ZvType.Label,
    labelMedium = ZvType.Label,
    labelSmall = ZvType.Caption
)

@Composable
fun ZovyraTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = AppTypography) {
        // Every Text inherits the family even where a screen sets its own size,
        // so no widget can fall back to the system font by accident.
        CompositionLocalProvider(
            LocalTextStyle provides TextStyle(fontFamily = Alexandria, color = Zv.Text),
            content = content
        )
    }
}
