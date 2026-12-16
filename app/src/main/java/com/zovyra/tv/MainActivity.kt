package com.zovyra.tv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import com.zovyra.tv.ui.App
import com.zovyra.tv.ui.theme.ZovyraTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent {
            // The whole app reads right to left, whatever the phone's locale is:
            // this is an Arabic app, not an Arabic translation.
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalLayoutDirection provides
                    androidx.compose.ui.unit.LayoutDirection.Rtl
            ) {
                ZovyraTheme {
                    // A debug-only hook so an emulator run can drive the app
                    // deterministically: am start -e demo "love". Release builds
                    // ignore it because BuildConfig.DEBUG is false there.
                    // Gated on the app actually being debuggable, not on
                    // BuildConfig.DEBUG: our debug build type sets debuggable
                    // false so the phone never shows the "debuggable app" dialog,
                    // which also turns BuildConfig.DEBUG off.
                    val debuggable = (applicationInfo.flags and
                        android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
                    val demo = if (debuggable) intent?.getStringExtra("demo") else null
                    App(demoQuery = demo)
                }
            }
        }
    }
}
