package dev.opendeck

import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager
import okhttp3.OkHttpClient

fun pinnedClient(hex: String): OkHttpClient {
    // Trust only the saved certificate fingerprint, including self-signed certificates.
    val fingerprint = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    val trust = object : X509TrustManager {
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()

        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {
            throw CertificateException("Client certificates are unsupported")
        }

        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
            val leaf = chain.firstOrNull() ?: throw CertificateException("Missing certificate")
            leaf.checkValidity()
            val actual = MessageDigest.getInstance("SHA-256").digest(leaf.encoded)
            if (!MessageDigest.isEqual(fingerprint, actual)) {
                throw CertificateException("OpenDeck certificate fingerprint mismatch")
            }
        }
    }
    val tls = SSLContext.getInstance("TLS")
    tls.init(null, arrayOf(trust), null)
    return OkHttpClient.Builder()
        // OkHttp still checks the server hostname against the pinned certificate.
        .sslSocketFactory(tls.socketFactory, trust)
        .followRedirects(false)
        .pingInterval(10, TimeUnit.SECONDS) // Detect a lost connection while the deck is idle.
        .build()
}

