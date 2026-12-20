package com.openremote.app.driver

import android.content.Context
import com.openremote.app.model.*
import dadb.AdbKeyPair
import dadb.Dadb
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import java.io.File

/**
 * Fire TV (and any Android TV with network debugging on) over ADB, port 5555.
 * One-time setup on the TV: enable ADB debugging, then tick "Always allow" on the prompt.
 * Key presses that queue up while a command runs are merged into one command, so holding volume stays smooth.
 */
class FireTvDriver(override var tv: Tv, private val ctx: Context) : BaseDriver() {
    @Volatile private var adb: Dadb? = null
    private val keys = Channel<Int>(Channel.UNLIMITED)
    private val worker = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        worker.launch {
            for (first in keys) {
                val batch = mutableListOf(first)
                while (batch.size < 20) {
                    val next = keys.tryReceive().getOrNull() ?: break
                    batch.add(next)
                }
                sh("input keyevent ${batch.joinToString(" ")}")
            }
        }
    }

    private fun sh(cmd: String): String? = try {
        adb?.shell(cmd)?.output
    } catch (e: Exception) {
        adb = null
        null
    }

    override suspend fun connect(): ConnState = withContext(Dispatchers.IO) {
        try { adb?.close() } catch (_: Exception) { }
        adb = null
        try {
            val priv = File(ctx.filesDir, "adbkey")
            val pub = File(ctx.filesDir, "adbkey.pub")
            if (!priv.exists() || !pub.exists()) AdbKeyPair.generate(priv, pub)
            val d = Dadb.create(tv.ip, 5555, AdbKeyPair.read(priv, pub))
            val r = d.shell("echo ok")
            if (r.exitCode != 0) throw IllegalStateException("shell failed")
            adb = d
            ConnState.Connected("Fire TV")
        } catch (e: Exception) {
            ConnState.Failed("Allow USB debugging on the TV")
        }
    }

    override suspend fun ping(): Boolean = withContext(Dispatchers.IO) {
        val d = adb
        d != null && try { d.shell("echo 1").exitCode == 0 } catch (e: Exception) { adb = null; false }
    }

    override suspend fun fetchInfo(): Tv = withContext(Dispatchers.IO) {
        val model = sh("getprop ro.product.model")?.trim().orEmpty()
        val mac = sh("cat /sys/class/net/wlan0/address")?.trim().orEmpty()
        tv = tv.copy(
            model = model.ifBlank { tv.model },
            mac = if (mac.count { it == ':' } == 5) mac else tv.mac
        )
        tv
    }

    private fun code(k: Key) = when (k) {
        Key.UP -> 19; Key.DOWN -> 20; Key.LEFT -> 21; Key.RIGHT -> 22; Key.OK -> 23
        Key.BACK -> 4; Key.HOME -> 3; Key.MUTE -> 164; Key.VOL_UP -> 24; Key.VOL_DOWN -> 25
        Key.CH_UP -> 166; Key.CH_DOWN -> 167; Key.POWER -> 26; Key.MIC -> 231
    }

    override fun key(key: Key) { keys.trySend(code(key)) }

    override fun launch(app: AppEntry): Boolean {
        val pkg = app.fireTvPkg ?: app.androidPkg ?: return false
        enqueue {
            val out = sh("monkey -p $pkg -c android.intent.category.LEANBACK_LAUNCHER 1")
            if (out == null || out.contains("No activities found")) sh("monkey -p $pkg -c android.intent.category.LAUNCHER 1")
        }
        return true
    }

    /** Fire TV sticks have no selectable inputs. */
    override fun setInput(index: Int) { }

    override fun sendText(text: String) {
        val safe = text.replace("'", "").replace(" ", "%s").replace(Regex("[^A-Za-z0-9%@._-]")) { "\\" + it.value }
        enqueue { sh("input text '$safe'") }
    }

    override fun close() {
        keys.close()
        worker.cancel()
        try { adb?.close() } catch (_: Exception) { }
        super.close()
    }
}
