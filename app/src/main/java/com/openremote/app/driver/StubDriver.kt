package com.openremote.app.driver

import com.openremote.app.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Placeholder for brands whose protocol isn't written yet (Android TV, Fire TV, Samsung, LG, Vizio).
 * It proves the TV is reachable and keeps the connection state honest; key presses do nothing yet.
 */
class StubDriver(override var tv: Tv) : BaseDriver() {

    private fun port() = when (tv.brand) {
        Brand.ANDROID_TV -> 6466
        Brand.FIRE_TV -> 5555
        Brand.SAMSUNG -> 8001
        Brand.LG -> 3000
        Brand.VIZIO -> 7345
        else -> 0
    }

    private fun reachable(): Boolean {
        if (tv.brand == Brand.DEMO) return true
        return try {
            Socket().use { it.connect(InetSocketAddress(tv.ip, port()), 1500) }
            true
        } catch (e: Exception) { false }
    }

    override suspend fun connect(): ConnState = withContext(Dispatchers.IO) {
        when {
            tv.brand == Brand.DEMO -> ConnState.Connected("Demo mode · no real TV")
            reachable() -> ConnState.Connected("Reachable · ${tv.brand.label} control not built yet")
            else -> ConnState.Failed("Can't reach ${tv.ip}")
        }
    }

    override suspend fun ping(): Boolean = withContext(Dispatchers.IO) { reachable() }
    override suspend fun fetchInfo(): Tv = tv
    private var told = false
    override fun key(key: Key) {
        if (tv.brand != Brand.DEMO && !told) { told = true; notify("${tv.brand.label} control isn't available yet") }
    }
    override suspend fun listApps(): List<TvApp> =
        if (tv.brand == Brand.DEMO) Catalog.all.map { TvApp(it.name, it.name) } else emptyList()
    override fun launch(app: TvApp): Boolean = tv.brand == Brand.DEMO
    override fun setInput(index: Int) { }
    override fun sendText(text: String) { }
}
