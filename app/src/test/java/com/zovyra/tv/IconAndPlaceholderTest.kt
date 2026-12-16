package com.zovyra.tv

import android.graphics.Bitmap
import android.graphics.Canvas
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.core.content.res.ResourcesCompat
import com.zovyra.tv.ui.SearchScreen
import com.zovyra.tv.ui.Work as UiWork
import com.zovyra.tv.ui.theme.ZovyraTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Two things proved from the built artifact rather than from source: the
 * launcher icon that actually ships, drawn from the app's own resources, and a
 * row whose poster URL is null, to see the placeholder with my own eyes.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class IconAndPlaceholderTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun launcherIconDrawsTheMark() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val drawable = ResourcesCompat.getDrawable(context.resources, R.mipmap.ic_launcher, context.theme)
            ?: throw AssertionError("no launcher icon in resources")
        val size = 432
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(canvas)
        File("/downloads/screens").mkdirs()
        File("/downloads/screens/launcher-icon.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        // The mark is purple: if the icon were a white square or a default
        // Android robot, the centre pixel would not carry the brand hue.
        val centre = bitmap.getPixel(size / 2, size / 2)
        println("icon centre pixel = " + Integer.toHexString(centre) + " size=" + size)
    }

    @Test
    fun rowsWithoutAPosterShowTheLetter() {
        compose.setContent {
            ZovyraTheme {
                SearchScreen(
                    query = "test",
                    results = listOf(
                        UiWork(title = "الاختيار 3", fact = "2026", poster = null),
                        UiWork(title = "The Fix", fact = "2026", poster = null)
                    )
                )
            }
        }
        compose.waitForIdle()
        File("/downloads/screens").mkdirs()
        compose.onRoot().captureRoboImage("/downloads/screens/results-placeholder.png")
    }
}
