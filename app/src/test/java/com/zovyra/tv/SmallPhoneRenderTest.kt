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

/** The same screen on a small, old phone: 5.2", 360dp wide. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi")
class SmallPhoneRenderTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun theOneScreenFitsASmallPhone() {
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                ZovyraTheme {
                    OneScreen()
                }
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/screens/one-screen-small.png")
    }
}
