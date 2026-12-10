package com.openremote.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.openremote.app.data.TvStore
import com.openremote.app.driver.Discovery
import com.openremote.app.driver.DriverFactory
import com.openremote.app.driver.TvDriver
import com.openremote.app.model.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class RemoteViewModel(app: Application) : AndroidViewModel(app) {
    private val store = TvStore(app)

    val tvs = MutableStateFlow(store.loadTvs())
    val current = MutableStateFlow<Tv?>(null)
    val conn = MutableStateFlow<ConnState>(ConnState.Idle)
    val scanning = MutableStateFlow(false)
    val settings = MutableStateFlow(store.loadSettings())
    val hdmi = MutableStateFlow(store.loadHdmi())
    val toast = MutableSharedFlow<String>(extraBufferCapacity = 4)

    private var driver: TvDriver? = null
    private var loop: Job? = null

    init {
        val last = tvs.value.firstOrNull { it.id == store.lastId() }
        if (last != null) {
            if (settings.value.autoConnect) select(last) else current.value = last
        }
    }

    /** Connects and then keeps the link alive, reconnecting silently whenever it drops. */
    fun select(tv: Tv) {
        loop?.cancel()
        driver?.close()
        current.value = tv
        store.saveLast(tv.id)
        conn.value = ConnState.Connecting
        val d = DriverFactory.create(tv)
        driver = d
        loop = viewModelScope.launch {
            while (isActive) {
                val r = d.connect()
                conn.value = r
                if (r is ConnState.Connected) {
                    val info = d.fetchInfo()
                    if (info != current.value) updateTv(info)
                    while (isActive && d.ping()) delay(5000)
                    conn.value = ConnState.Failed("Connection lost · retrying")
                }
                delay(3000)
            }
        }
    }

    private fun updateTv(tv: Tv) {
        tvs.value = tvs.value.map { if (it.id == tv.id) tv else it }
        current.value = tv
        store.saveTvs(tvs.value)
    }

    fun key(k: Key) { driver?.key(k) }
    fun input(i: Int) { driver?.setInput(i) }
    fun text(s: String) { driver?.sendText(s) }
    fun launch(app: AppEntry) {
        val ok = driver?.launch(app) ?: false
        if (!ok) toast.tryEmit("${app.name}: not available on this TV yet")
    }

    fun scan() {
        if (scanning.value) return
        viewModelScope.launch {
            scanning.value = true
            val found = Discovery.scan()
            val known = tvs.value.map { it.id }.toSet()
            val fresh = found.filter { it.id !in known }
            tvs.value = tvs.value + fresh
            store.saveTvs(tvs.value)
            scanning.value = false
            toast.tryEmit(if (found.isEmpty()) "No TVs found on this Wi-Fi" else "Found ${found.size} TV(s), ${fresh.size} new")
        }
    }

    fun addManual(ip: String, brand: Brand) {
        val tv = Tv("${brand.name}-$ip", "${brand.label} TV ($ip)", ip.trim(), brand)
        if (tvs.value.none { it.id == tv.id }) {
            tvs.value = tvs.value + tv
            store.saveTvs(tvs.value)
        }
        select(tvs.value.first { it.id == tv.id })
    }

    fun addDemo() {
        val tv = Tv("demo", "Living Room (demo)", "0.0.0.0", Brand.DEMO, "Demo Model X1", "AA:BB:CC:DD:EE:FF")
        if (tvs.value.none { it.id == "demo" }) {
            tvs.value = tvs.value + tv
            store.saveTvs(tvs.value)
        }
        select(tv)
    }

    fun remove(tv: Tv) {
        tvs.value = tvs.value.filter { it.id != tv.id }
        store.saveTvs(tvs.value)
        if (current.value?.id == tv.id) {
            loop?.cancel(); driver?.close(); driver = null
            current.value = null; conn.value = ConnState.Idle
        }
    }

    fun setSettings(s: Settings) { settings.value = s; store.saveSettings(s) }

    fun setHdmiDevice(index: Int, d: HdmiDevice) {
        hdmi.value = hdmi.value + (index to d)
        store.saveHdmi(index, d)
    }

    override fun onCleared() { loop?.cancel(); driver?.close() }
}
