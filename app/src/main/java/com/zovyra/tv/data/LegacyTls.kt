package com.zovyra.tv.data

import android.os.Build
import java.security.KeyStore
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * Android 5 and 6 do not trust the authorities the sources are signed by, and
 * their TLS stack ignores the network security config, which only arrived in
 * Android 7. Without this, every request on those phones fails the handshake and
 * search finds nothing at all: the app looks broken when it is only distrusted.
 *
 * So on those versions the app trusts its own shipped certificates as well as
 * the phone's own: the Google Trust Services root that all three sources chain
 * to, and the media CDN's missing intermediate. The phone's store is still
 * consulted first and nothing is disabled; a certificate that neither store
 * accepts is still rejected.
 */
object LegacyTls {

    private var context: SSLContext? = null
    private var tried = false

    /** Applies the older-Android trust store to one connection. */
    fun apply(connection: HttpsURLConnection) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) return
        val ctx = context() ?: return
        connection.sslSocketFactory = ctx.socketFactory
    }

    @Synchronized
    private fun context(): SSLContext? {
        if (tried) return context
        tried = true
        context = runCatching { build() }.getOrNull()
        return context
    }

    private fun build(): SSLContext? {
        val app = AppCtx.context ?: return null
        val factory = CertificateFactory.getInstance("X.509")
        val extra = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null, null) }
        var added = 0
        for (id in listOf(com.zovyra.tv.R.raw.gts_root_r1, com.zovyra.tv.R.raw.akwam_intermediate)) {
            val stream = app.resources.openRawResource(id)
            val certificate = stream.use { factory.generateCertificate(it) }
            extra.setCertificateEntry("extra" + added, certificate)
            added++
        }
        if (added == 0) return null
        val mine = trustManager(extra) ?: return null
        val phone = trustManager(null) ?: return null
        val both = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) =
                phone.checkClientTrusted(chain, authType)

            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
                try {
                    phone.checkServerTrusted(chain, authType)
                } catch (e: CertificateException) {
                    // The phone's own store said no; ours may still know it.
                    if (com.zovyra.tv.BuildConfig.CI_DIAGNOSTICS) {
                        android.util.Log.i(
                            "ZovyraCI",
                            "legacy tls: phone store rejected, using the shipped anchors"
                        )
                    }
                    mine.checkServerTrusted(chain, authType)
                }
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = phone.acceptedIssuers
        }
        return SSLContext.getInstance("TLS").apply { init(null, arrayOf(both), null) }
    }

    private fun trustManager(store: KeyStore?): X509TrustManager? =
        TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            .apply { init(store) }
            .trustManagers
            .filterIsInstance<X509TrustManager>()
            .firstOrNull()
}
