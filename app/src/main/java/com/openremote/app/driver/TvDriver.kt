package com.openremote.app.driver

import android.content.Context
import com.openremote.app.data.TvStore
import com.openremote.app.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel

/**
 * One implementation per TV family. The UI only ever talks to this interface.
 * All send functions are non-blocking: they queue work on a single ordered background worker.
 */
interface TvDriver {
    var tv: Tv
    /** Called by a driver to say something to the user (shown as a short toast). */
    var notify: (String) -> Unit
    /** Called when the TV tells us its real volume (0-100). */
    var onVolume: (Int) -> Unit
    suspend fun connect(): ConnState
    suspend fun ping(): Boolean
    suspend fun fetchInfo(): Tv
    /** Apps really installed on the TV (empty if the TV can't tell us). */
    suspend fun listApps(): List<TvApp> = emptyList()
    /** Submit a pairing code. Returns true when pairing worked. */
    suspend fun submitPin(pin: String): Boolean = false
    /** Ask the TV to show a fresh pairing code. */
    suspend fun retryPin() { }
    fun key(key: Key)
    fun launch(app: TvApp): Boolean
    /** 1..4 = HDMI 1..4, 5 = tuner, 6 = AV */
    fun setInput(index: Int)
    fun sendText(text: String)
    fun close()
}

abstract class BaseDriver : TvDriver {
    override var notify: (String) -> Unit = { }
    override var onVolume: (Int) -> Unit = { }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queue = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    init {
        scope.launch {
            for (job in queue) {
                try { job() } catch (_: Exception) { }
            }
        }
    }

    protected fun enqueue(job: suspend () -> Unit) { queue.trySend(job) }

    override fun close() {
        queue.close()
        scope.cancel()
    }
}

object DriverFactory {
    fun create(tv: Tv, ctx: Context, store: TvStore): TvDriver = when (tv.brand) {
        Brand.ROKU -> RokuDriver(tv)
        Brand.SAMSUNG -> SamsungDriver(tv, store)
        Brand.LG -> LgDriver(tv, store)
        Brand.FIRE_TV -> FireTvDriver(tv, ctx.applicationContext, store)
        Brand.ANDROID_TV -> AndroidTvDriver(tv, ctx.applicationContext, store)
        else -> StubDriver(tv)
    }
}
