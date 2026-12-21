package com.openremote.app.driver

import android.util.Base64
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

/** Samsung Tizen (2016+): WebSocket remote channel. The TV asks "Allow?" once; the token is then stored. */
class SamsungDriver(override var tv: Tv, private val store: TvStore) : BaseDriver() {
    private var ws: WebSocket? = null
    @Volatile private var ready = false
    @Volatile private var gen = 0
    @Volatile private var appsWait: CompletableDeferred<JSONArray?>? = null

    private suspend fun attempt(url: String, waitMs: Long): Boolean {
        val g = ++gen
        val done = CompletableDeferred<Boolean>()
        val sock = Net.client.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                val o = try { JSONObject(text) } catch (e: Exception) { return }
                when (o.optString("event")) {
                    "ed.installedApp.get" -> appsWait?.complete(o.optJSONObject("data")?.optJSONArray("data"))
                    "ms.channel.connect" -> {
                        val t = o.optJSONObject("data")?.optString("token") ?: ""
                        if (t.isNotBlank()) store.saveToken(tv.id, t)
                        if (g == gen) ready = true
                        done.complete(true)
                    }
                    "ms.channel.timeOut", "ms.channel.unauthorized", "ms.error" -> done.complete(false)
                }
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (g == gen) ready = false
                done.complete(false)
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (g == gen) ready = false
                done.complete(false)
            }
        })
        val ok = withTimeoutOrNull(waitMs) { done.await() } ?: false
        if (ok) ws = sock else sock.cancel()
        return ok
    }

    override suspend fun connect(): ConnState = withContext(Dispatchers.IO) {
        ws?.cancel(); ws = null; ready = false
        val name = Base64.encodeToString("OpenRemote".toByteArray(), Base64.NO_WRAP)
        val tok = store.token(tv.id)
        val q = "name=$name" + (if (tok != null) "&token=$tok" else "")
        val ok = attempt("wss://${tv.ip}:8002/api/v2/channels/samsung.remote.control?$q", 30000) ||
            attempt("ws://${tv.ip}:8001/api/v2/channels/samsung.remote.control?$q", 30000)
        if (ok) ConnState.Connected("Samsung") else ConnState.Failed("Tap Allow on the TV")
    }

    override suspend fun ping(): Boolean = ready && ws != null

    override suspend fun fetchInfo(): Tv = withContext(Dispatchers.IO) {
        try {
            val d = JSONObject(Net.get("http://${tv.ip}:8001/api/v2/")).optJSONObject("device")
            if (d != null) {
                tv = tv.copy(
                    name = d.optString("name").ifBlank { tv.name },
                    model = d.optString("modelName").ifBlank { tv.model },
                    mac = d.optString("wifiMac").ifBlank { tv.mac }
                )
            }
        } catch (_: Exception) { }
        tv
    }

    private fun code(k: Key) = when (k) {
        Key.UP -> "KEY_UP"; Key.DOWN -> "KEY_DOWN"; Key.LEFT -> "KEY_LEFT"; Key.RIGHT -> "KEY_RIGHT"
        Key.OK -> "KEY_ENTER"; Key.BACK -> "KEY_RETURN"; Key.HOME -> "KEY_HOME"; Key.MUTE -> "KEY_MUTE"
        Key.VOL_UP -> "KEY_VOLUP"; Key.VOL_DOWN -> "KEY_VOLDOWN"; Key.CH_UP -> "KEY_CHUP"; Key.CH_DOWN -> "KEY_CHDOWN"
        Key.POWER -> "KEY_POWER"; Key.MIC -> "KEY_BT_VOICE"; Key.MENU -> "KEY_MENU"; Key.PREV -> "KEY_REWIND"; Key.PLAY_PAUSE -> "KEY_PLAY"; Key.NEXT -> "KEY_FF"
    }

    private fun sendKey(c: String) {
        ws?.send(
            """{"method":"ms.remote.control","params":{"Cmd":"Click","DataOfCmd":"$c","Option":"false","TypeOfRemote":"SendRemoteKey"}}"""
        )
    }

    private var playing = false
    override fun key(key: Key) {
        if (key == Key.PLAY_PAUSE) { playing = !playing; sendKey(if (playing) "KEY_PLAY" else "KEY_PAUSE") }
        else sendKey(code(key))
    }

    override suspend fun listApps(): List<TvApp> = withContext(Dispatchers.IO) {
        val wait = CompletableDeferred<JSONArray?>()
        appsWait = wait
        ws?.send("""{"method":"ms.channel.emit","params":{"event":"ed.installedApp.get","to":"host"}}""")
        val arr = withTimeoutOrNull(4000) { wait.await() }
        appsWait = null
        val list = ArrayList<TvApp>()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("appId")
                val name = o.optString("name")
                if (id.isNotBlank() && name.isNotBlank()) list.add(TvApp(id, name, null, o.optInt("app_type").toString()))
            }
        }
        // Newer models don't answer the installed-apps question: fall back to the well-known apps.
        if (list.isEmpty()) Catalog.all.filter { it.samsungId != null }.forEach { list.add(TvApp(it.samsungId!!, it.name, null, "2")) }
        list
    }

    override fun launch(app: TvApp): Boolean {
        val type = if (app.extra == "2") "DEEP_LINK" else "NATIVE_LAUNCH"
        ws?.send(
            """{"method":"ms.channel.emit","params":{"event":"ed.apps.launch","to":"host","data":{"action_type":"$type","appId":"${app.id}"}}}"""
        )
        return true
    }

    /** Direct HDMI keys; some Samsung models ignore them. */
    override fun setInput(index: Int) = sendKey(
        when (index) { in 1..4 -> "KEY_HDMI$index"; 5 -> "KEY_TV"; else -> "KEY_AV1" }
    )

    override fun sendText(text: String) {
        val b64 = Base64.encodeToString(text.toByteArray(), Base64.NO_WRAP)
        ws?.send("""{"method":"ms.remote.control","params":{"Cmd":"$b64","DataOfCmd":"base64","TypeOfRemote":"SendInputString"}}""")
    }

    override fun close() {
        ready = false
        ws?.cancel()
        super.close()
    }
}
