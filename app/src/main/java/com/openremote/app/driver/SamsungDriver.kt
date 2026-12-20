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
import org.json.JSONObject

/** Samsung Tizen (2016+): WebSocket remote channel. The TV asks "Allow?" once; the token is then stored. */
class SamsungDriver(override var tv: Tv, private val store: TvStore) : BaseDriver() {
    private var ws: WebSocket? = null
    @Volatile private var ready = false
    @Volatile private var gen = 0

    private suspend fun attempt(url: String, waitMs: Long): Boolean {
        val g = ++gen
        val done = CompletableDeferred<Boolean>()
        val sock = Net.client.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                val o = try { JSONObject(text) } catch (e: Exception) { return }
                when (o.optString("event")) {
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
        Key.POWER -> "KEY_POWER"; Key.MIC -> "KEY_BT_VOICE"
    }

    private fun sendKey(c: String) {
        ws?.send(
            """{"method":"ms.remote.control","params":{"Cmd":"Click","DataOfCmd":"$c","Option":"false","TypeOfRemote":"SendRemoteKey"}}"""
        )
    }

    override fun key(key: Key) = sendKey(code(key))

    override fun launch(app: AppEntry): Boolean {
        val id = app.samsungId ?: return false
        ws?.send(
            """{"method":"ms.channel.emit","params":{"event":"ed.apps.launch","to":"host","data":{"action_type":"DEEP_LINK","appId":"$id"}}}"""
        )
        return true
    }

    /** Samsung has no "go to HDMI n" command, so this opens/cycles the source list. */
    override fun setInput(index: Int) = sendKey(if (index == 5) "KEY_TV" else if (index == 6) "KEY_AV1" else "KEY_HDMI")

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
