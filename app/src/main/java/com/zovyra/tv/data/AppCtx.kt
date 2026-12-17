package com.zovyra.tv.data

import android.content.Context

/**
 * The application context, for the one place that needs it without being a
 * composable or an activity: the older-Android TLS setup, which reads the
 * certificates the app ships.
 */
object AppCtx {
    @Volatile
    var context: Context? = null
}
