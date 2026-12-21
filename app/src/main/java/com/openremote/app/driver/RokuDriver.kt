package com.openremote.app.driver

import com.openremote.app.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Roku External Control Protocol: plain HTTP on :8060, no pairing, works for every Roku / Roku TV. */
class RokuDriver(override var tv: Tv) : BaseDriver() {

    private val base get() = "http://${tv.ip}:8060"

    private fun http(method: String, path: String, timeoutMs: Int = 1200): String {
        val c = URL(base + path).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = timeoutMs
        c.readTimeout = timeoutMs
        if (method == "POST") {
            c.doOutput = true
            c.outputStream.use { }
        }
        val code = c.responseCode
        val stream = if (code in 200..299) c.inputStream else c.errorStream
        val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
        if (code !in 200..299) throw IOException("HTTP $code")
        return body
    }

    private fun tag(xml: String, name: String): String =
        Regex("<$name>(.*?)</$name>", RegexOption.DOT_MATCHES_ALL).find(xml)?.groupValues?.get(1)?.trim() ?: ""

    override suspend fun connect(): ConnState = withContext(Dispatchers.IO) {
        try {
            http("GET", "/query/device-info", 2000)
            ConnState.Connected("Connected · Roku ECP")
        } catch (e: Exception) {
            ConnState.Failed("Can't reach ${tv.ip}")
        }
    }

    override suspend fun ping(): Boolean = withContext(Dispatchers.IO) {
        try { http("GET", "/query/device-info", 2000); true } catch (e: Exception) { false }
    }

    override suspend fun fetchInfo(): Tv = withContext(Dispatchers.IO) {
        try {
            val xml = http("GET", "/query/device-info", 2000)
            val name = tag(xml, "user-device-name").ifBlank { tag(xml, "friendly-device-name") }
            val model = listOf(tag(xml, "model-name"), tag(xml, "model-number")).filter { it.isNotBlank() }.joinToString(" · ")
            val mac = tag(xml, "wifi-mac").ifBlank { tag(xml, "ethernet-mac") }
            tv = tv.copy(
                name = name.ifBlank { tv.name },
                model = model.ifBlank { tv.model },
                mac = mac.ifBlank { tv.mac }
            )
        } catch (_: Exception) { }
        tv
    }

    private fun ecp(k: Key) = when (k) {
        Key.UP -> "Up"; Key.DOWN -> "Down"; Key.LEFT -> "Left"; Key.RIGHT -> "Right"
        Key.OK -> "Select"; Key.BACK -> "Back"; Key.HOME -> "Home"
        Key.MUTE -> "VolumeMute"; Key.VOL_UP -> "VolumeUp"; Key.VOL_DOWN -> "VolumeDown"
        Key.CH_UP -> "ChannelUp"; Key.CH_DOWN -> "ChannelDown"
        Key.POWER -> "Power"; Key.MIC -> "Search"; Key.MENU -> "Info"; Key.PREV -> "Rev"; Key.PLAY_PAUSE -> "Play"; Key.NEXT -> "Fwd"
    }

    override fun key(key: Key) = enqueue { http("POST", "/keypress/${ecp(key)}", 800) }

    override suspend fun listApps(): List<TvApp> = withContext(Dispatchers.IO) {
        try {
            val xml = http("GET", "/query/apps", 3000)
            Regex("<app id=\"([^\"]+)\"([^>]*)>(.*?)</app>", RegexOption.DOT_MATCHES_ALL).findAll(xml)
                .filter { it.groupValues[2].contains("type=\"appl\"") }
                .map {
                    val id = it.groupValues[1]
                    val name = it.groupValues[3].trim().replace("&amp;", "&").replace("&apos;", "'").replace("&quot;", "\"")
                    TvApp(id, name, "http://${tv.ip}:8060/query/icon/$id")
                }.toList()
        } catch (e: Exception) { emptyList() }
    }

    override fun launch(app: TvApp): Boolean {
        enqueue { http("POST", "/launch/${app.id}", 2000) }
        return true
    }

    override fun setInput(index: Int) {
        val name = when (index) { in 1..4 -> "InputHDMI$index"; 5 -> "InputTuner"; else -> "InputAV1" }
        enqueue { http("POST", "/keypress/$name", 1000) }
    }

    override fun sendText(text: String) {
        text.forEach { ch ->
            enqueue { http("POST", "/keypress/Lit_${URLEncoder.encode(ch.toString(), "UTF-8")}", 800) }
        }
    }
}
