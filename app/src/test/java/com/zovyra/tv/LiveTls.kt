package com.zovyra.tv

import java.io.File
import java.security.KeyStore
import java.security.cert.CertificateFactory
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory

/**
 * The app trusts one media CDN's intermediate through its network security
 * config. A plain JVM has no such config, so a live test installs the same
 * certificate the same way: added to the system trust store, never replacing
 * validation. This is the test harness standing in for the app's config, not a
 * loosening of it.
 */
object LiveTls {

    fun install() {
        val system = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            val cacerts = File(System.getProperty("java.home"), "lib/security/cacerts")
            cacerts.inputStream().use { load(it, "changeit".toCharArray()) }
        }
        val extra = javaClass.classLoader!!.getResourceAsStream("akwam/intermediate.crt")!!
        val cert = CertificateFactory.getInstance("X.509").generateCertificate(extra)
        system.setCertificateEntry("akwam-intermediate", cert)
        extra.close()

        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        tmf.init(system)
        val context = SSLContext.getInstance("TLS")
        context.init(null, tmf.trustManagers, null)
        HttpsURLConnection.setDefaultSSLSocketFactory(context.socketFactory)
    }
}
