package com.openremote.app.driver

import com.openremote.app.data.TvStore
import com.openremote.app.model.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * LG webOS: SSAP WebSocket for volume/channel/apps/inputs/text, plus the pointer socket for D-pad buttons.
 * EXPERIMENTAL: uses an unsigned pairing manifest, so some TV firmwares may refuse it.
 */
class LgDriver(override var tv: Tv, private val store: TvStore) : BaseDriver() {
    private var ws: WebSocket? = null
    private var pointer: WebSocket? = null
    @Volatile private var ready = false
    @Volatile private var pointerReady = false
    @Volatile private var gen = 0
    private val pending = ConcurrentHashMap<String, CompletableDeferred<JSONObject>>()
    private val counter = AtomicInteger(0)

    private fun registerMessage(): String {
        val perms = JSONArray(
            listOf(
                "CONTROL_INPUT_TEXT", "CONTROL_MOUSE_AND_KEYBOARD", "CONTROL_POWER", "CONTROL_AUDIO",
                "CONTROL_INPUT_TV", "LAUNCH", "LAUNCH_WEBAPP", "READ_INSTALLED_APPS", "READ_CURRENT_CHANNEL"
            )
        )
        val payload = JSONObject()
            .put("forcePairing", false)
            .put("pairingType", "PROMPT")
            .put("manifest", JSONObject().put("manifestVersion", 1).put("appVersion", "1.0").put("permissions", perms))
        store.token(tv.id)?.let { payload.put("client-key", it) }
        return JSONObject().put("type", "register").put("id", "register_0").put("payload", payload).toString()
    }

    private suspend fun attempt(url: String, waitMs: Long): Boolean {
        val g = ++gen
        val done = CompletableDeferred<Boolean>()
        val sock = Net.client.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { webSocket.send(registerMessage()) }
            override fun onMessage(webSocket: WebSocket, text: String) {
                val o = try { JSONObject(text) } catch (e: Exception) { return }
                val type = o.optString("type")
                val id = o.optString("id")
                if (type == "registered") {
                    val key = o.optJSONObject("payload")?.optString("client-key") ?: ""
                    if (key.isNotBlank()) store.saveToken(tv.id, key)
                    if (g == gen) ready = true
                    done.complete(true)
                } else if (type == "error" && id.startsWith("register")) {
                    done.complete(false)
                } else {
                    pending.remove(id)?.complete(o)
                }
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (g == gen) { ready = false; pointerReady = false }
                done.complete(false)
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (g == gen) { ready = false; pointerReady = false }
                done.complete(false)
            }
        })
        val ok = withTimeoutOrNull(waitMs) { done.await() } ?: false
        if (ok) ws = sock else sock.cancel()
        return ok
    }

    private suspend fun request(uri: String, payload: JSONObject? = null): JSONObject? {
        val id = "r${counter.incrementAndGet()}"
        val d = CompletableDeferred<JSONObject>()
        pending[id] = d
        val m = JSONObject().put("type", "request").put("id", id).put("uri", uri)
        if (payload != null) m.put("payload", payload)
        if (ws?.send(m.toString()) != true) { pending.remove(id); return null }
        val r = withTimeoutOrNull(3000) { d.await() }
        pending.remove(id)
        return r
    }

    private fun fire(uri: String, payload: JSONObject? = null) {
        val m = JSONObject().put("type", "request").put("id", "f${counter.incrementAndGet()}").put("uri", uri)
        if (payload != null) m.put("payload", payload)
        ws?.send(m.toString())
    }

    private suspend fun openPointer() {
        val path = request("ssap://com.webos.service.networkinput/getPointerInputSocket")
            ?.optJSONObject("payload")?.optString("socketPath") ?: return
        if (path.isBlank()) return
        pointer?.cancel()
        val g = gen
        pointer = Net.client.newWebSocket(Request.Builder().url(path).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { if (g == gen) pointerReady = true }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { if (g == gen) pointerReady = false }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { if (g == gen) pointerReady = false }
        })
    }

    override suspend fun connect(): ConnState = withContext(Dispatchers.IO) {
        ws?.cancel(); pointer?.cancel(); ws = null; pointer = null
        ready = false; pointerReady = false
        val ok = attempt("wss://${tv.ip}:3001", 30000) || attempt("ws://${tv.ip}:3000", 30000)
        if (!ok) return@withContext ConnState.Failed("Accept the prompt on the TV")
        openPointer()
        ConnState.Connected("LG")
    }

    private var lgPlaying = false

    override suspend fun ping(): Boolean {
        if (!ready || ws == null) return false
        try {
            val p = request("ssap://audio/getVolume")?.optJSONObject("payload")
            val v = p?.optInt("volume", -1) ?: -1
            val nested = p?.optJSONObject("volumeStatus")?.optInt("volume", -1) ?: -1
            val vol = if (v >= 0) v else nested
            if (vol >= 0) onVolume(vol)
        } catch (_: Exception) { }
        return ready
    }

    override suspend fun fetchInfo(): Tv = withContext(Dispatchers.IO) {
        try {
            val si = request("ssap://system/getSystemInfo")?.optJSONObject("payload")
            val ci = request("ssap://com.webos.service.connectionmanager/getinfo")?.optJSONObject("payload")
            val mac = ci?.optJSONObject("wifiInfo")?.optString("macAddress").orEmpty()
                .ifBlank { ci?.optJSONObject("wiredInfo")?.optString("macAddress").orEmpty() }
            tv = tv.copy(model = si?.optString("modelName").orEmpty().ifBlank { tv.model }, mac = mac.ifBlank { tv.mac })
        } catch (_: Exception) { }
        tv
    }

    private fun button(name: String) { pointer?.send("type:button\nname:$name\n\n") }

    override fun key(key: Key) {
        when (key) {
            Key.UP -> button("UP"); Key.DOWN -> button("DOWN"); Key.LEFT -> button("LEFT"); Key.RIGHT -> button("RIGHT")
            Key.OK -> button("ENTER"); Key.BACK -> button("BACK"); Key.HOME -> button("HOME"); Key.MUTE -> button("MUTE")
            Key.VOL_UP -> fire("ssap://audio/volumeUp")
            Key.VOL_DOWN -> fire("ssap://audio/volumeDown")
            Key.CH_UP -> fire("ssap://tv/channelUp")
            Key.CH_DOWN -> fire("ssap://tv/channelDown")
            Key.POWER -> fire("ssap://system/turnOff")
            Key.MENU -> button("MENU")
            Key.PREV -> fire("ssap://media.controls/rewind")
            Key.NEXT -> fire("ssap://media.controls/fastForward")
            Key.PLAY_PAUSE -> { lgPlaying = !lgPlaying; fire(if (lgPlaying) "ssap://media.controls/play" else "ssap://media.controls/pause") }
            Key.MIC -> notify("This TV has no voice assistant key we can reach")
        }
    }

    override suspend fun listApps(): List<TvApp> = withContext(Dispatchers.IO) {
        val list = ArrayList<TvApp>()
        try {
            val arr = request("ssap://com.webos.applicationManager/listLaunchPoints")
                ?.optJSONObject("payload")?.optJSONArray("launchPoints")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("appId").ifBlank { o.optString("id") }
                    val title = o.optString("title")
                    val icon = o.optString("largeIcon").ifBlank { o.optString("icon") }
                    if (id.isNotBlank() && title.isNotBlank()) {
                        list.add(TvApp(id, title, if (icon.startsWith("http")) icon else null))
                    }
                }
            }
        } catch (_: Exception) { }
        if (list.isEmpty()) Catalog.all.filter { it.lgId != null }.forEach { list.add(TvApp(it.lgId!!, it.name)) }
        list
    }

    override fun launch(app: TvApp): Boolean {
        fire("ssap://system.launcher/launch", JSONObject().put("id", app.id))
        return true
    }

    override fun setInput(index: Int) {
        if (index in 1..4) fire("ssap://tv/switchInput", JSONObject().put("inputId", "HDMI_$index"))
        else if (index == 5) fire("ssap://system.launcher/launch", JSONObject().put("id", "com.webos.app.livetv"))
        else fire("ssap://tv/switchInput", JSONObject().put("inputId", "AV_1"))
    }

    override fun sendText(text: String) {
        fire("ssap://com.webos.service.ime/insertText", JSONObject().put("text", text).put("replace", 0))
    }

    override fun close() {
        ready = false
        ws?.cancel(); pointer?.cancel()
        super.close()
    }
}
