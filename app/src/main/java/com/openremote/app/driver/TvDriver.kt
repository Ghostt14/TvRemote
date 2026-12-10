package com.openremote.app.driver

import com.openremote.app.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel

/**
 * One implementation per TV family. The UI only ever talks to this interface.
 * All send functions are non-blocking: they queue work on a single ordered background worker.
 */
interface TvDriver {
    var tv: Tv
    suspend fun connect(): ConnState
    suspend fun ping(): Boolean
    suspend fun fetchInfo(): Tv
    fun key(key: Key)
    fun launch(app: AppEntry): Boolean
    /** 1..4 = HDMI 1..4, 5 = tuner, 6 = AV */
    fun setInput(index: Int)
    fun sendText(text: String)
    fun close()
}

abstract class BaseDriver : TvDriver {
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
    fun create(tv: Tv): TvDriver = when (tv.brand) {
        Brand.ROKU -> RokuDriver(tv)
        else -> StubDriver(tv)
    }
}
