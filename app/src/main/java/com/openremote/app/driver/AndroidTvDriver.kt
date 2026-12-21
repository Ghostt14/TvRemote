package com.openremote.app.driver

import android.content.Context
import com.openremote.app.data.TvStore
import com.openremote.app.model.*
import kotlinx.coroutines.*
import java.io.OutputStream
import java.math.BigInteger
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.security.interfaces.RSAPublicKey
import java.security.cert.X509Certificate
import javax.net.ssl.SSLSocket

/**
 * Android TV / Google TV "Remote v2" (Sony, Philips, TCL, Xiaomi, Nvidia Shield, Chromecast with Google TV…).
 * Pair once with the 6-character code on the TV, then reconnect silently with the stored certificate.
 */
class AndroidTvDriver(override var tv: Tv, ctx: Context, private val store: TvStore) : BaseDriver() {
    // Created lazily: making the key takes a moment, so it must not happen on the UI thread.
    private val identity by lazy { CertTool.identity(store) }
    private val ssl by lazy { CertTool.sslContext(identity) }
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var pairSock: SSLSocket? = null
    private var remote: SSLSocket? = null
    private var remoteOut: OutputStream? = null
    private val writeLock = Any()
    @Volatile private var ready = false
    @Volatile private var gen = 0

    private fun open(port: Int, soTimeout: Int): SSLSocket {
        val s = ssl.socketFactory.createSocket() as SSLSocket
        s.connect(InetSocketAddress(tv.ip, port), 4000)
        s.soTimeout = soTimeout
        s.startHandshake()
        return s
    }

    private fun isPaired() = store.token(tv.id) == "paired"

    // ---------------- pairing (port 6467) ----------------
    private fun pairingMsg(build: Pb.() -> Unit): ByteArray {
        val p = Pb().varint(1, 2).varint(2, 200)
        p.build()
        return p.frame()
    }

    private fun hexEncoding() = Pb().varint(1, 3).varint(2, 6)

    private fun startPairing(): ConnState {
        try { pairSock?.close() } catch (_: Exception) { }
        return try {
            val s = open(6467, 10000)
            pairSock = s
            val out = s.outputStream
            val inp = s.inputStream
            out.write(pairingMsg { msg(10, Pb().str(1, "atvremote").str(2, "OpenRemote")) }); out.flush()
            inp.let { PbMsg.readFrame(it) } ?: throw IllegalStateException("no ack")
            out.write(pairingMsg { msg(20, Pb().msg(1, hexEncoding()).varint(3, 1)) }); out.flush()
            PbMsg.readFrame(inp) ?: throw IllegalStateException("no option")
            out.write(pairingMsg { msg(30, Pb().msg(1, hexEncoding()).varint(2, 1)) }); out.flush()
            PbMsg.readFrame(inp) ?: throw IllegalStateException("no config ack")
            ConnState.NeedsPin(6, true)
        } catch (e: Exception) {
            ConnState.Failed("Couldn't start pairing with the TV")
        }
    }

    private fun hexBytes(n: BigInteger): ByteArray {
        var h = n.toString(16)
        if (h.length % 2 == 1) h = "0$h"
        return ByteArray(h.length / 2) { h.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    override suspend fun submitPin(pin: String): Boolean = withContext(Dispatchers.IO) {
        val s = pairSock ?: return@withContext false
        try {
            val code = pin.trim().uppercase()
            if (code.length != 6 || !code.all { it in '0'..'9' || it in 'A'..'F' }) return@withContext false
            val serverCert = s.session.peerCertificates[0] as X509Certificate
            val sk = serverCert.publicKey as RSAPublicKey
            val ck = identity.second.publicKey as RSAPublicKey
            val md = MessageDigest.getInstance("SHA-256")
            md.update(hexBytes(ck.modulus)); md.update(hexBytes(ck.publicExponent))
            md.update(hexBytes(sk.modulus)); md.update(hexBytes(sk.publicExponent))
            md.update(ByteArray(2) { code.substring(2 + it * 2, 4 + it * 2).toInt(16).toByte() })
            val hash = md.digest()
            if ((hash[0].toInt() and 0xFF) != code.substring(0, 2).toInt(16)) {
                startPairing() // wrong code: TV shows a fresh one
                return@withContext false
            }
            val out = s.outputStream
            out.write(pairingMsg { msg(40, Pb().bytes(1, hash)) }); out.flush()
            val reply = PbMsg.readFrame(s.inputStream)?.let { PbMsg(it) }
            if (reply != null && reply.has(41)) {
                store.saveToken(tv.id, "paired")
                try { s.close() } catch (_: Exception) { }
                pairSock = null
                true
            } else {
                startPairing()
                false
            }
        } catch (e: Exception) {
            startPairing()
            false
        }
    }

    override suspend fun retryPin() { withContext(Dispatchers.IO) { startPairing() } }

    // ---------------- remote session (port 6466) ----------------
    private fun send(bytes: ByteArray) {
        synchronized(writeLock) {
            try { remoteOut?.write(bytes); remoteOut?.flush() } catch (e: Exception) { ready = false }
        }
    }

    private fun remoteMsg(build: Pb.() -> Unit): ByteArray { val p = Pb(); p.build(); return p.frame() }

    override suspend fun connect(): ConnState = withContext(Dispatchers.IO) {
        ready = false
        try { remote?.close() } catch (_: Exception) { }
        if (!isPaired()) return@withContext startPairing()
        val g = ++gen
        try {
            val s = open(6466, 30000)
            remote = s
            remoteOut = s.outputStream
            val done = CompletableDeferred<Boolean>()
            io.launch {
                try {
                    val inp = s.inputStream
                    while (true) {
                        val m = PbMsg(PbMsg.readFrame(inp) ?: break)
                        when {
                            m.has(1) -> send(remoteMsg {
                                msg(1, Pb().varint(1, 622).msg(2,
                                    Pb().str(1, "OpenRemote").str(2, "OpenRemote").varint(3, 1).str(4, "1")
                                        .str(5, "com.openremote.app").str(6, "1.0.0")))
                            })
                            m.has(2) -> {
                                send(remoteMsg { msg(2, Pb().varint(1, 622)) })
                                if (g == gen) ready = true
                                done.complete(true)
                            }
                            m.has(50) -> {
                                val sv = m.sub(50)
                                val max = sv?.long(6) ?: 0L
                                val lvl = sv?.long(7) ?: 0L
                                if (max > 0) onVolume((lvl * 100 / max).toInt())
                            }
                            m.has(8) -> {
                                val v = m.sub(8)?.long(1) ?: 0L
                                send(remoteMsg { msg(9, Pb().varint(1, v)) })
                            }
                        }
                    }
                } catch (_: Exception) { }
                if (g == gen) ready = false
                done.complete(false)
            }
            val ok = withTimeoutOrNull(6000) { done.await() } ?: false
            if (ok) ConnState.Connected("Android TV")
            else { store.clearToken(tv.id); ConnState.Failed("Pairing was rejected, try again") }
        } catch (e: Exception) {
            ConnState.Failed("Android TV is off or unreachable")
        }
    }

    override suspend fun ping(): Boolean = ready && remote?.isClosed == false
    override suspend fun fetchInfo(): Tv = tv

    private fun code(k: Key) = when (k) {
        Key.UP -> 19; Key.DOWN -> 20; Key.LEFT -> 21; Key.RIGHT -> 22; Key.OK -> 23
        Key.BACK -> 4; Key.HOME -> 3; Key.MUTE -> 164; Key.VOL_UP -> 24; Key.VOL_DOWN -> 25
        Key.CH_UP -> 166; Key.CH_DOWN -> 167; Key.POWER -> 26; Key.MIC -> 231; Key.MENU -> 82; Key.PREV -> 88; Key.PLAY_PAUSE -> 85; Key.NEXT -> 87
    }

    override fun key(key: Key) {
        val c = code(key).toLong()
        enqueue { send(remoteMsg { msg(10, Pb().varint(1, c).varint(2, 3)) }) }
    }

    /** Android TV can't list its apps over this protocol, so we offer well-known ones that have a link. */
    override suspend fun listApps(): List<TvApp> =
        Catalog.all.filter { it.appLink != null }.map { TvApp(it.appLink!!, it.name) }

    override fun launch(app: TvApp): Boolean {
        enqueue { send(remoteMsg { msg(90, Pb().str(1, app.id)) }) }
        return true
    }

    /** Direct input keys: HDMI 1-4, TV tuner, composite. */
    override fun setInput(index: Int) {
        val c = when (index) { in 1..4 -> 242L + index; 5 -> 170L; else -> 247L }
        enqueue { send(remoteMsg { msg(10, Pb().varint(1, c).varint(2, 3)) }) }
    }

    override fun sendText(text: String) { notify("Typing isn't supported on Android TV yet") }

    override fun close() {
        ready = false
        io.cancel()
        try { remote?.close() } catch (_: Exception) { }
        try { pairSock?.close() } catch (_: Exception) { }
        super.close()
    }
}
