package com.openremote.app.driver

import okhttp3.OkHttpClient
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

object Net {
    /** TVs use self-signed certificates on the local network, so this client accepts them. LAN use only. */
    val client: OkHttpClient by lazy {
        val trustAll = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
        }
        val ssl = SSLContext.getInstance("TLS")
        ssl.init(null, arrayOf<TrustManager>(trustAll), SecureRandom())
        OkHttpClient.Builder()
            .sslSocketFactory(ssl.socketFactory, trustAll)
            .hostnameVerifier { _, _ -> true }
            .pingInterval(10, TimeUnit.SECONDS)
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .build()
    }

    fun get(url: String, timeoutMs: Int = 2000): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = timeoutMs
        c.readTimeout = timeoutMs
        return c.inputStream.bufferedReader().use { it.readText() }
    }
}

/** Wake-on-LAN: lets the power button turn a sleeping TV on (needs the TV's MAC and "Power on with Wi-Fi/LAN" enabled). */
object Wol {
    fun send(mac: String) {
        try {
            val parts = mac.split(":", "-").map { it.trim().toInt(16).toByte() }
            if (parts.size != 6) return
            val payload = ByteArray(6) { 0xFF.toByte() } + (1..16).flatMap { parts }.toByteArray()
            DatagramSocket().use { s ->
                s.broadcast = true
                s.send(DatagramPacket(payload, payload.size, InetAddress.getByName("255.255.255.255"), 9))
            }
        } catch (_: Exception) { }
    }
}
