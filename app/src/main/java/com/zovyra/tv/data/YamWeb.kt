package com.zovyra.tv.data

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * One source answers a plain request with a browser challenge instead of a page.
 * A challenge is solved by running the page's own JavaScript, so this holds a
 * single hidden WebView, lets the page run, and hands back the finished HTML.
 *
 * It is invisible: one pixel, no alpha, behind everything, and it is only ever
 * created the first time that source is asked for something. Whatever clearance
 * the page sets is kept by the WebView's own cookie store, in the app's data,
 * so the challenge is not solved again on the next screen or the next launch.
 */
object YamWeb {

    private const val TIMEOUT_MS = 12_000L
    private const val POLL_MS = 400L

    private var web: WebView? = null

    @SuppressLint("SetJavaScriptEnabled")
    private fun view(context: Context): WebView {
        web?.let { return it }
        val created = WebView(context.applicationContext)
        created.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT
            userAgentString = USER_AGENT
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            allowFileAccess = false
            allowContentAccess = false
        }
        created.setBackgroundColor(0x00000000)
        created.alpha = 0f
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(created, true)
        // A WebView needs a window to run a page's scripts. It is put inside the
        // app's own window, one transparent pixel in the corner, behind
        // everything: no overlay permission, nothing ever drawn.
        runCatching {
            val root = AppCtx.activity?.window?.decorView as? android.view.ViewGroup
            root?.addView(
                created,
                android.view.ViewGroup.LayoutParams(1, 1)
            )
            created.translationX = -2f
            created.translationY = -2f
        }
        web = created
        return created
    }

    /**
     * The finished HTML at [url], after the page's own scripts have had their
     * say. Null when it never settled: the caller treats that as "this source
     * answered nothing", which is what lets another source fill the screen.
     */
    suspend fun fetch(context: Context, url: String, referer: String? = null): String? =
        withContext(Dispatchers.Main) {
            if (com.zovyra.tv.BuildConfig.CI_DIAGNOSTICS) {
                android.util.Log.i("ZovyraCI", "yamweb start " + url.take(90) +
                    " window=" + (AppCtx.activity?.window?.decorView != null))
            }
            val web = view(context)
            withTimeoutOrNull(TIMEOUT_MS) {
                suspendCancellableCoroutine<String?> { cont ->
                    var settled = false
                    val handler = Handler(Looper.getMainLooper())
                    val poll = object : Runnable {
                        override fun run() {
                            if (settled) return
                            web.evaluateJavascript("(function(){var t=document.title||'';var b=document.body?document.body.innerText.length:0;return t+'|'+b;})()") { raw ->
                                val text = raw.orEmpty()
                                val blocked = text.contains("Just a moment") || text.contains("Attention Required")
                                if (com.zovyra.tv.BuildConfig.CI_DIAGNOSTICS) {
                                    android.util.Log.i("ZovyraCI", "yamweb title=" + text.take(60) + " url=" + url.take(80))
                                }
                                if (!blocked && text.substringAfter('|').trim('"').toIntOrNull().let { (it ?: 0) > 0 }) {
                                    settled = true
                                    web.evaluateJavascript("document.documentElement.outerHTML") { html ->
                                        cont.resume(decode(html))
                                    }
                                } else {
                                    handler.postDelayed(this, POLL_MS)
                                }
                            }
                        }
                    }
                    web.webViewClient = object : WebViewClient() {
                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {}
                        override fun onPageFinished(view: WebView?, finished: String?) {
                            handler.post(poll)
                        }
                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: WebResourceError?
                        ) {
                            if (request?.isForMainFrame == true && !settled) {
                                settled = true
                                cont.resume(null)
                            }
                        }
                    }
                    if (referer != null) {
                        web.loadUrl(url, mapOf("Referer" to referer))
                    } else {
                        web.loadUrl(url)
                    }
                    cont.invokeOnCancellation {
                        settled = true
                        handler.removeCallbacksAndMessages(null)
                    }
                }
            }
        }

    /** evaluateJavascript hands back a JSON string: unescape what it wrapped. */
    private fun decode(raw: String?): String {
        if (raw.isNullOrBlank() || raw == "null") return ""
        val quoted = raw.startsWith("\"") && raw.endsWith("\"")
        val body = if (quoted) raw.substring(1, raw.length - 1) else raw
        return body
            .replace("\\u003c", "<")
            .replace("\\u003e", ">")
            .replace("\\n", "\n")
            .replace("\\\"", "\"")
            .replace("\\\\", "\\")
    }

    /**
     * A real phone browser's own user agent: a challenge is far more willing to
     * hand a page to one of these than to a string it has never seen.
     */
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 13; SM-A536B) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
}
