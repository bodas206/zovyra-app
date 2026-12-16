package com.zovyra.tv

import android.graphics.BitmapFactory
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.LayoutDirection
import com.github.takahirom.roborazzi.captureRoboImage
import com.zovyra.tv.ui.LocalVideoFrame
import com.zovyra.tv.ui.PlayerScreen
import com.zovyra.tv.ui.SearchScreen
import com.zovyra.tv.ui.Work
import com.zovyra.tv.ui.theme.ZovyraTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Search and the player, drawn from real material: the rows and their artwork
 * come from a page captured off the site, and the frame in the player is a real
 * frame cut from the stream that answered with video bytes.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class NewScreensRenderTest {

    @get:Rule
    val compose = createComposeRule()

    private fun image(name: String): ImageBitmap {
        val bytes = javaClass.classLoader.getResourceAsStream(name)!!.use { it.readBytes() }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size).asImageBitmap()
    }

    /** Six real works from the captured listing, each with its own artwork. */
    private fun works(): List<Work> = listOf(
        Triple("حب أسود", "مسلسل", "SJfQd.png"),
        Triple("سكرة الحب", "مسلسل", "IBgJY.png"),
        Triple("احلى نصيب", "مسلسل", "ric4v.png"),
        Triple("اسطنبول راسا على عقب مدبلج", "مسلسل", "97AJz.png"),
        Triple("الصهر العودة مدبلج", "مسلسل", "xXQQS.png"),
        Triple("رحلة لاكشمي الموسم السابع مدبلج", "مسلسل", "XhZFq.jpg")
    ).map { (title, fact, file) -> Work(title = title, fact = fact, poster = image("posters/$file")) }

    @Test
    fun theSearchResultsDraw() {
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                ZovyraTheme {
                    SearchScreen(query = "أسود", results = works())
                }
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/screens/search-results.png")
    }

    @Test
    fun theEmptySearchDraws() {
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                ZovyraTheme {
                    SearchScreen(query = "الاختيار", results = emptyList())
                }
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/screens/search-empty.png")
    }

    @Test
    fun thePlayerDraws() {
        val frame = image("frames/frame.jpg")
        compose.setContent {
            CompositionLocalProvider(
                LocalLayoutDirection provides LayoutDirection.Rtl,
                LocalVideoFrame provides frame
            ) {
                ZovyraTheme {
                    PlayerScreen(
                        title = "حب أسود",
                        episode = "الحلقة 53",
                        positionMs = 312_000L,
                        durationMs = 2_562_069L,
                        // a fresh open: episode 1 at the reading edge, lit
                        episodes = (1..53).map { n ->
                            com.zovyra.tv.ui.Episode(number = n, current = n == 1)
                        }
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/screens/player.png")
    }
}
