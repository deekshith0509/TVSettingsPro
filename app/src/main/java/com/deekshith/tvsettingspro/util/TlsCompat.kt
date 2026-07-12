package com.deekshith.tvsettingspro.util

import android.content.Context
import com.deekshith.tvsettingspro.R
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * TLS helper for old Android (this TV is API 22 with a 2020 CA store that no
 * longer trusts modern GitHub / Let's Encrypt roots).
 *
 * Builds an SSLSocketFactory whose trust manager accepts a certificate if it
 * validates against EITHER the system trust store OR a small bundle of modern
 * root CAs we ship in res/raw. This is far safer than disabling verification.
 */
object TlsCompat {

    private val bundledRoots = listOf(
        R.raw.ca_isrg_x1,
        R.raw.ca_isrg_x2,
        R.raw.ca_usertrust_ecc,
        R.raw.ca_usertrust_rsa
    )

    @Volatile private var cached: Pair<SSLSocketFactory, X509TrustManager>? = null

    fun socketFactory(ctx: Context): Pair<SSLSocketFactory, X509TrustManager>? {
        cached?.let { return it }
        return try {
            val system = systemTrustManager()
            val bundled = bundledTrustManager(ctx)
            val merged = MergedTrustManager(listOfNotNull(system, bundled))
            val sslCtx = SSLContext.getInstance("TLS")
            sslCtx.init(null, arrayOf<TrustManager>(merged), null)
            (sslCtx.socketFactory to merged).also { cached = it }
        } catch (_: Exception) { null }
    }

    private fun systemTrustManager(): X509TrustManager? {
        return try {
            val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            tmf.init(null as KeyStore?)
            tmf.trustManagers.filterIsInstance<X509TrustManager>().firstOrNull()
        } catch (_: Exception) { null }
    }

    private fun bundledTrustManager(ctx: Context): X509TrustManager? {
        return try {
            val cf = CertificateFactory.getInstance("X.509")
            val ks = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null, null) }
            var i = 0
            for (res in bundledRoots) {
                ctx.resources.openRawResource(res).use { input ->
                    val cert = cf.generateCertificate(input) as X509Certificate
                    ks.setCertificateEntry("bundled_${i++}", cert)
                }
            }
            val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            tmf.init(ks)
            tmf.trustManagers.filterIsInstance<X509TrustManager>().firstOrNull()
        } catch (_: Exception) { null }
    }

    /** Accepts a chain if ANY delegate trust manager accepts it. */
    private class MergedTrustManager(
        private val delegates: List<X509TrustManager>
    ) : X509TrustManager {

        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            var last: Exception? = null
            for (tm in delegates) {
                try { tm.checkClientTrusted(chain, authType); return } catch (e: Exception) { last = e }
            }
            throw last ?: java.security.cert.CertificateException("no trust manager")
        }

        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            var last: Exception? = null
            for (tm in delegates) {
                try { tm.checkServerTrusted(chain, authType); return } catch (e: Exception) { last = e }
            }
            throw last ?: java.security.cert.CertificateException("no trust manager")
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> =
            delegates.flatMap { it.acceptedIssuers.toList() }.toTypedArray()
    }
}
