package com.openremote.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.openremote.app.data.TvStore
import com.openremote.app.driver.Discovery
import com.openremote.app.driver.DriverFactory
import com.openremote.app.driver.TvDriver
import com.openremote.app.driver.Wol
import kotlinx.coroutines.Dispatchers
import com.openremote.app.model.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class RemoteViewModel(app: Application) : AndroidViewModel(app) {
    private val store = TvStore(app)

    /** TVs found on the network right now. Nothing is stored: every scan starts fresh. */
    val found = MutableStateFlow<List<Tv>>(emptyList())
    val current = MutableStateFlow<Tv?>(null)
    val conn = MutableStateFlow<ConnState>(ConnState.Idle)
    val scanning = MutableStateFlow(false)
    val settings = MutableStateFlow(store.loadSettings())
    val inputs = MutableStateFlow(store.loadInputs())
    val toast = MutableSharedFlow<String>(extraBufferCapacity = 4)

    private var driver: TvDriver? = null
    private var loop: Job? = null

    init {
        val last = store.loadLast()
        if (last != null) {
            if (settings.value.autoConnect) select(last) else current.value = last
        }
    }

    /** Connects and then keeps the link alive, reconnecting silently whenever it drops. */
    fun select(tv: Tv) {
        loop?.cancel()
        driver?.close()
        current.value = tv
        store.saveLast(tv)
        conn.value = ConnState.Connecting
        val d = DriverFactory.create(tv, getApplication<Application>(), store)
        driver = d
        loop = viewModelScope.launch {
            while (isActive) {
                val r = d.connect()
                conn.value = r
                if (r is ConnState.Connected) {
                    val info = d.fetchInfo()
                    if (info != current.value) { current.value = info; store.saveLast(info) }
                    while (isActive && d.ping()) delay(5000)
                    conn.value = ConnState.Failed("Connection lost")
                }
                delay(3000)
            }
        }
    }

    fun key(k: Key) {
        // Power while the TV is unreachable = try Wake-on-LAN (needs the TV's MAC, known after the first connection).
        if (k == Key.POWER && conn.value !is ConnState.Connected) {
            val mac = current.value?.mac.orEmpty()
            if (mac.isNotBlank()) viewModelScope.launch(Dispatchers.IO) { Wol.send(mac) }
        }
        driver?.key(k)
    }
    fun input(i: Int) { driver?.setInput(i) }
    fun text(s: String) { driver?.sendText(s) }
    fun launch(app: AppEntry) {
        val ok = driver?.launch(app) ?: false
        if (!ok) toast.tryEmit("${app.name} isn't available on this TV yet")
    }

    fun scan() {
        if (scanning.value) return
        viewModelScope.launch {
            scanning.value = true
            found.value = Discovery.scan(getApplication<Application>())
            scanning.value = false
        }
    }

    fun addManual(ip: String, brand: Brand) {
        val name = if (brand.label.contains("TV")) brand.label else "${brand.label} TV"
        select(Tv("${brand.name}-${ip.trim()}", name, ip.trim(), brand))
    }

    fun addDemo() {
        select(Tv("demo", "Living Room (demo)", "0.0.0.0", Brand.DEMO, "Demo Model X1", "AA:BB:CC:DD:EE:FF"))
    }

    fun setSettings(s: Settings) { settings.value = s; store.saveSettings(s) }

    fun setInputConfig(index: Int, c: InputConfig) {
        inputs.value = inputs.value + (index to c)
        store.saveInput(index, c)
    }

    override fun onCleared() { loop?.cancel(); driver?.close() }
}
