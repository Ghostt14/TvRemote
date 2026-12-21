package com.openremote.app.driver

import android.util.Base64
import com.openremote.app.data.TvStore
import java.io.ByteArrayInputStream
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * The phone's own identity for Android TV pairing: a self-signed certificate, made once and kept.
 * Built by hand (DER) so no extra crypto library is needed.
 */
object CertTool {
    private fun len(n: Int): ByteArray = when {
        n < 128 -> byteArrayOf(n.toByte())
        n < 256 -> byteArrayOf(0x81.toByte(), n.toByte())
        else -> byteArrayOf(0x82.toByte(), (n shr 8).toByte(), n.toByte())
    }

    private fun tlv(tag: Int, body: ByteArray): ByteArray = byteArrayOf(tag.toByte()) + len(body.size) + body
    private fun seq(vararg parts: ByteArray): ByteArray = tlv(0x30, parts.fold(ByteArray(0)) { a, b -> a + b })

    private val sigAlg = seq(
        byteArrayOf(0x06, 0x09, 0x2A, 0x86.toByte(), 0x48, 0x86.toByte(), 0xF7.toByte(), 0x0D, 0x01, 0x01, 0x0B),
        byteArrayOf(0x05, 0x00)
    )

    private fun name(cn: String): ByteArray =
        seq(tlv(0x31, seq(byteArrayOf(0x06, 0x03, 0x55, 0x04, 0x03), tlv(0x0C, cn.toByteArray()))))

    private fun utc(d: Date): ByteArray {
        val f = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US)
        f.timeZone = TimeZone.getTimeZone("UTC")
        return tlv(0x17, f.format(d).toByteArray())
    }

    private fun generate(): Pair<PrivateKey, X509Certificate> {
        val kp = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val now = System.currentTimeMillis()
        val serial = BigInteger(63, SecureRandom()).add(BigInteger.ONE)
        val tbs = seq(
            byteArrayOf(0xA0.toByte(), 0x03, 0x02, 0x01, 0x02),
            tlv(0x02, serial.toByteArray()),
            sigAlg,
            name("OpenRemote"),
            seq(utc(Date(now - 86_400_000L)), utc(Date(now + 20L * 365 * 86_400_000L))),
            name("OpenRemote"),
            kp.public.encoded
        )
        val sig = Signature.getInstance("SHA256withRSA").apply { initSign(kp.private); update(tbs) }.sign()
        val der = seq(tbs, sigAlg, tlv(0x03, byteArrayOf(0x00) + sig))
        val cert = CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(der)) as X509Certificate
        return kp.private to cert
    }

    /** Loads the saved identity, or makes and saves a new one. */
    fun identity(store: TvStore): Pair<PrivateKey, X509Certificate> {
        val k = store.blob("atv_key")
        val c = store.blob("atv_cert")
        if (k != null && c != null) {
            try {
                val priv = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(Base64.decode(k, Base64.NO_WRAP)))
                val cert = CertificateFactory.getInstance("X.509")
                    .generateCertificate(ByteArrayInputStream(Base64.decode(c, Base64.NO_WRAP))) as X509Certificate
                return priv to cert
            } catch (_: Exception) { }
        }
        val id = generate()
        store.saveBlob("atv_key", Base64.encodeToString(id.first.encoded, Base64.NO_WRAP))
        store.saveBlob("atv_cert", Base64.encodeToString(id.second.encoded, Base64.NO_WRAP))
        return id
    }

    /** TLS context that presents our certificate and accepts the TV's self-signed one. */
    fun sslContext(id: Pair<PrivateKey, X509Certificate>): SSLContext {
        val pass = "openremote".toCharArray()
        val ks = KeyStore.getInstance("PKCS12")
        ks.load(null, null)
        ks.setKeyEntry("remote", id.first, pass, arrayOf(id.second))
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        kmf.init(ks, pass)
        val trustAll = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
        }
        val ctx = SSLContext.getInstance("TLS")
        ctx.init(kmf.keyManagers, arrayOf<TrustManager>(trustAll), SecureRandom())
        return ctx
    }
}
