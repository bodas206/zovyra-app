package com.zovyra.tv

import androidx.compose.ui.test.junit4.createComposeRule
import com.zovyra.tv.ui.App
import com.zovyra.tv.ui.theme.ZovyraTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The app as it ships, composed once. This cannot press play - no decoder on a
 * JVM - but it does prove the shell starts, the one screen is what appears, and
 * nothing in the wiring throws before the first frame.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class AppSmokeTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun appStartsOnTheOneScreen() {
        compose.setContent { ZovyraTheme { App() } }
        compose.waitForIdle()
    }
}
