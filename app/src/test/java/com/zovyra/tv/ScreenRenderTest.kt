package com.zovyra.tv

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.LayoutDirection
import com.github.takahirom.roborazzi.captureRoboImage
import com.zovyra.tv.ui.OneScreen
import com.zovyra.tv.ui.theme.ZovyraTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The screen is not done until there is a picture of it.
 *
 * This renders the app's real composable on the JVM, in Arabic, right to left,
 * at the size of a phone, and writes the PNG. Nothing is mocked here because
 * there is nothing to mock: the screen is the app.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenRenderTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun theOneScreenDraws() {
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                ZovyraTheme {
                    OneScreen()
                }
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/screens/one-screen.png")
    }
}
