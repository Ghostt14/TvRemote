package com.openremote.app.driver

import android.content.Context
import com.openremote.app.data.TvStore
import com.openremote.app.model.*
import dadb.AdbKeyPair
import dadb.Dadb
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap

/**
 * Fire TV through the same local HTTPS service Amazon's own phone app uses (port 8080).
 * Pair once with the 4-digit code shown on the TV; the token is then stored.
 * That service has no volume/mute commands, so those use ADB when the TV has ADB debugging switched on.
 */
class FireTvDriver(override var tv: Tv, private val ctx: Context, private val store: TvStore) : BaseDriver() {
    private val json = "application/json; charset=utf-8".toMediaType()
    private val base get() = "https://${tv.ip}:8080"
    @Volatile private var ready = false

    // ---- optional ADB side channel (volume, mute) ----
    @Volatile private var adb: Dadb? = null
    private var adbWarned = false
    private val adbKeys = Channel<Int>(Channel.UNLIMITED)
    private val adbWorker = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        adbWorker.launch {
            for (first in adbKeys) {
                val batch = mutableListOf(first)
                while (batch.size < 20) {
                    val next = adbKeys.tryReceive().getOrNull() ?: break
                    batch.add(next)
                }
                if (ensureAdb()) {
                    try { adb?.shell("input keyevent ${batch.joinToString(" ")}") } catch (e: Exception) { adb = null }
                }
            }
        }
    }

    private fun ensureAdb(): Boolean {
        if (adb != null) return true
        val open = try { Socket().use { it.connect(InetSocketAddress(tv.ip, 5555), 400) }; true } catch (e: Exception) { false }
        if (!open) {
            if (!adbWarned) { adbWarned = true; notify("Volume on Fire TV needs ADB debugging (Settings > My Fire TV > Developer options)") }
            return false
        }
        return try {
            val priv = File(ctx.filesDir, "adbkey")
            val pub = File(ctx.filesDir, "adbkey.pub")
            if (!priv.exists() || !pub.exists()) AdbKeyPair.generate(priv, pub)
            val d = Dadb.create(tv.ip, 5555, AdbKeyPair.read(priv, pub))
            d.shell("echo ok")
            adb = d
            true
        } catch (e: Exception) {
            if (!adbWarned) { adbWarned = true; notify("Allow USB debugging on the Fire TV to enable volume control") }
            false
        }
    }

    // ---- HTTPS remote service ----
    private class Reply(val code: Int, val body: String)

    private fun call(method: String, path: String, body: String? = null, absolute: String? = null): Reply? = try {
        val rb = (body ?: "").toByteArray().toRequestBody(json)
        val b = Request.Builder().url(absolute ?: (base + path))
            .header("X-Api-Key", "0987654321")
            .header("User-Agent", "okhttp/4.10.0")
        store.token(tv.id)?.let { b.header("X-Client-Token", it) }
        if (method == "GET") b.get() else b.method(method, rb)
        Net.client.newCall(b.build()).execute().use { Reply(it.code, it.body?.string() ?: "") }
    } catch (e: Exception) { null }

    private fun wake() { call("POST", "", absolute = "http://${tv.ip}:8009/apps/FireTVRemote") }

    private suspend fun showPin(): ConnState {
        wake()
        delay(1500)
        val r = call("POST", "/v1/FireTV/pin/display", """{"friendlyName":"OpenRemote"}""")
        return if (r != null && r.code in 200..299) ConnState.NeedsPin(4, false)
        else ConnState.Failed("Couldn't show the code on the Fire TV")
    }

    override suspend fun connect(): ConnState = withContext(Dispatchers.IO) {
        ready = false
        if (store.token(tv.id) == null) return@withContext showPin()
        val r = call("GET", "/v1/FireTV/status")
        when {
            r == null -> ConnState.Failed("Fire TV is asleep or unreachable")
            r.code == 401 || r.code == 403 -> { store.clearToken(tv.id); showPin() }
            r.code in 200..299 -> { ready = true; ConnState.Connected("Fire TV") }
            else -> ConnState.Failed("Fire TV said ${r.code}")
        }
    }

    override suspend fun submitPin(pin: String): Boolean = withContext(Dispatchers.IO) {
        val r = call("POST", "/v1/FireTV/pin/verify", JSONObject().put("pin", pin.trim()).toString()) ?: return@withContext false
        val token = try { JSONObject(r.body).optString("description") } catch (e: Exception) { "" }
        if (r.code in 200..299 && token.isNotBlank()) { store.saveToken(tv.id, token); true } else false
    }

    override suspend fun retryPin() { withContext(Dispatchers.IO) { showPin() } }

    override suspend fun ping(): Boolean = withContext(Dispatchers.IO) {
        val ok = call("GET", "/v1/FireTV/status")?.code?.let { it in 200..299 } ?: false
        ready = ok
        ok
    }

    override suspend fun fetchInfo(): Tv = withContext(Dispatchers.IO) {
        try {
            val o = JSONObject(call("GET", "/v1/FireTV/status")?.body ?: "{}")
            val os = o.optString("osVersion")
            if (os.isNotBlank()) tv = tv.copy(model = "Fire OS $os")
        } catch (_: Exception) { }
        tv
    }

    /** The app list's exact shape isn't documented, so this reads it leniently. */
    override suspend fun listApps(): List<TvApp> = withContext(Dispatchers.IO) {
        val out = ArrayList<TvApp>()
        try {
            val body = call("GET", "/v1/FireTV/appsV2")?.body ?: return@withContext out
            var arr: JSONArray? = if (body.trim().startsWith("[")) JSONArray(body) else null
            if (arr == null) {
                val o = JSONObject(body)
                val keys = o.keys()
                while (keys.hasNext()) { val v = o.opt(keys.next()); if (v is JSONArray) { arr = v; break } }
            }
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    fun pick(vararg k: String): String = k.map { o.optString(it) }.firstOrNull { it.isNotBlank() } ?: ""
                    val id = pick("packageName", "package", "appId", "id", "pkg")
                    var name = pick("appName", "name", "title", "label", "displayName")
                    if (name.isBlank()) name = Catalog.byPackage(id)?.name ?: id.substringAfterLast('.').replaceFirstChar { it.uppercase() }
                    val icon = pick("iconUrl", "icon", "imageUrl", "image", "iconUri", "icon_url")
                    if (id.isNotBlank()) out.add(TvApp(id, name, icon.ifBlank { null }))
                }
            }
        } catch (_: Exception) { }
        out
    }

    private fun post(path: String) { enqueue { call("POST", path) } }

    // Volume/channel/mute: Fire TV smart TVs accept these on the fast HTTPS service; sticks don't, so we fall back to ADB.
    private val restOk = ConcurrentHashMap<String, Boolean>()

    private fun vol(action: String, adbCode: Int) {
        if (restOk[action] == false) { adbKeys.trySend(adbCode); return }
        enqueue {
            val r = call("POST", "/v1/FireTV?action=$action")
            if (r != null && r.code in 200..299) restOk[action] = true
            else if (restOk[action] != true) { restOk[action] = false; adbKeys.trySend(adbCode) }
        }
    }

    private fun scan(direction: String) {
        enqueue {
            for (a in listOf("keyDown", "keyUp")) {
                call("POST", "/v1/media?action=scan",
                    JSONObject().put("direction", direction).put("keyAction", JSONObject().put("keyActionType", a)).toString())
                if (a == "keyDown") delay(120)
            }
        }
    }

    override fun key(key: Key) {
        when (key) {
            Key.UP -> post("/v1/FireTV?action=dpad_up")
            Key.DOWN -> post("/v1/FireTV?action=dpad_down")
            Key.LEFT -> post("/v1/FireTV?action=dpad_left")
            Key.RIGHT -> post("/v1/FireTV?action=dpad_right")
            Key.OK -> post("/v1/FireTV?action=select")
            Key.BACK -> post("/v1/FireTV?action=back")
            Key.HOME -> post("/v1/FireTV?action=home")
            Key.POWER -> if (ready) post("/v1/FireTV?action=power") else enqueue { wake() }
            Key.VOL_UP -> vol("volume_up", 24)
            Key.VOL_DOWN -> vol("volume_down", 25)
            Key.MUTE -> vol("mute", 164)
            Key.CH_UP -> vol("channel_up", 166)
            Key.CH_DOWN -> vol("channel_down", 167)
            Key.PLAY_PAUSE -> post("/v1/media?action=play")
            Key.PREV -> scan("back")
            Key.NEXT -> scan("forward")
            Key.MENU -> post("/v1/FireTV?action=menu")
            Key.MIC -> adbKeys.trySend(231)
        }
    }

    override fun launch(app: TvApp): Boolean {
        post("/v1/FireTV/app/${app.id}")
        return true
    }

    /** Only Fire TV Edition TVs have inputs; this uses ADB like volume does. */
    override fun setInput(index: Int) {
        adbKeys.trySend(when (index) { in 1..4 -> 242 + index; 5 -> 170; else -> 247 })
    }

    override fun sendText(text: String) {
        enqueue { call("POST", "/v1/FireTV/keyboard", JSONObject().put("text", text).toString()) }
    }

    override fun close() {
        ready = false
        adbKeys.close()
        adbWorker.cancel()
        try { adb?.close() } catch (_: Exception) { }
        super.close()
    }
}
