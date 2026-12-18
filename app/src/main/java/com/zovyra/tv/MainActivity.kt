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
        // Both players sit under the status bar: keep the icons white and the
        // bar clear so it reads as part of the picture, not a stray band.
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        com.zovyra.tv.data.AppCtx.context = applicationContext
        com.zovyra.tv.data.AppCtx.activity = this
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
                    // A plain intent extra, read as-is. It can only pre-fill the
                    // search field, it does nothing until someone starts the
                    // activity with it, and the emulator run needs it because
                    // our debug build reports itself as not debuggable.
                    val demo = intent?.getStringExtra("demo")
                    // CI-only: hand the player a stream URL directly, so a run
                    // needs no taps. Compiled in only when the build was made
                    // with -PciDiagnostics, which only CI does.
                    val demoStream = if (com.zovyra.tv.BuildConfig.CI_DIAGNOSTICS)
                        intent?.getStringExtra("stream_url") else null
                    val demoReferer = if (com.zovyra.tv.BuildConfig.CI_DIAGNOSTICS)
                        intent?.getStringExtra("stream_referer") else null
                    val autoOpen = if (com.zovyra.tv.BuildConfig.CI_DIAGNOSTICS)
                        intent?.getBooleanExtra("autoopen", false) ?: false else false
                    val demoScreen = if (com.zovyra.tv.BuildConfig.CI_DIAGNOSTICS)
                        intent?.getStringExtra("screen") else null
                    // CI-only: ask each source what it can actually do today.
                    if (com.zovyra.tv.BuildConfig.CI_DIAGNOSTICS &&
                        intent?.getBooleanExtra("probe", false) == true
                    ) {
                        androidx.compose.runtime.LaunchedEffect(Unit) {
                            com.zovyra.tv.data.Catalog.probe().forEach { line ->
                                android.util.Log.i("ZovyraCI", "probe " + line)
                            }
                        }
                    }
                    // CI-only: open one work's own page, and run the bell check.
                    val demoWatchUrl = if (com.zovyra.tv.BuildConfig.CI_DIAGNOSTICS)
                        intent?.getStringExtra("watchurl") ?: "" else ""
                    val demoWatchSource = if (com.zovyra.tv.BuildConfig.CI_DIAGNOSTICS)
                        intent?.getStringExtra("watchsource") ?: "" else ""
                    val demoProvider = if (com.zovyra.tv.BuildConfig.CI_DIAGNOSTICS)
                        intent?.getStringExtra("provider") ?: "" else ""
                    val demoQuality = if (com.zovyra.tv.BuildConfig.CI_DIAGNOSTICS)
                        intent?.getBooleanExtra("quality", false) ?: false else false
                    val demoBellProbe = if (com.zovyra.tv.BuildConfig.CI_DIAGNOSTICS)
                        intent?.getBooleanExtra("bellprobe", false) ?: false else false
                    val autoDownload = if (com.zovyra.tv.BuildConfig.CI_DIAGNOSTICS)
                        intent?.getBooleanExtra("autodownload", false) ?: false else false
                    App(
                demoPinned = intent.getBooleanExtra("pinned", false),
                testDownloadUrl = intent.getStringExtra("testdownload") ?: "",
                        demoScreen = demoScreen,
                        autoDownload = autoDownload,
                        cardDownloadDemo = if (com.zovyra.tv.BuildConfig.CI_DIAGNOSTICS)
                            intent?.getBooleanExtra("carddownload", false) ?: false else false,
                        demoQuery = demo,
                        demoStreamUrl = demoStream,
                        demoStreamReferer = demoReferer,
                        demoAutoOpen = autoOpen,
                        demoWatchUrl = demoWatchUrl,
                        demoWatchSource = demoWatchSource,
                        demoBellProbe = demoBellProbe,
                        demoProvider = demoProvider,
                        demoQuality = demoQuality
                    )
                }
            }
        }
    }
}
