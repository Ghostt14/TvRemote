package com.openremote.app

import android.app.Application
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.openremote.app.data.TvStore
import com.openremote.app.driver.Discovery
import com.openremote.app.driver.DriverFactory
import com.openremote.app.driver.Net
import com.openremote.app.driver.TvDriver
import com.openremote.app.driver.Wol
import com.openremote.app.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request

data class PinRequest(val tvName: String, val digits: Int, val hex: Boolean, val wrong: Boolean = false)

class RemoteViewModel(app: Application) : AndroidViewModel(app) {
    private val store = TvStore(app)

    /** TVs found on the network right now. Nothing is stored: every scan starts fresh. */
    val found = MutableStateFlow<List<Tv>>(emptyList())
    val current = MutableStateFlow<Tv?>(null)
    val conn = MutableStateFlow<ConnState>(ConnState.Idle)
    val scanning = MutableStateFlow(false)
    val settings = MutableStateFlow(store.loadSettings())
    val inputs = MutableStateFlow(store.loadInputs())
    /** Apps really installed on the connected TV, most popular first. */
    val apps = MutableStateFlow<List<TvApp>>(emptyList())
    val icons = MutableStateFlow<Map<String, ImageBitmap>>(emptyMap())
    val pin = MutableStateFlow<PinRequest?>(null)
    val toast = MutableSharedFlow<String>(extraBufferCapacity = 8)
    /** TV volume 0-100: real when the TV reports it, otherwise a running estimate from our presses. */
    val volume = MutableStateFlow(30)
    val pinnedApps = MutableStateFlow<List<String>>(emptyList())
    val pinnedInputs = MutableStateFlow(store.loadPinnedInputs())

    private var driver: TvDriver? = null
    private var loop: Job? = null
    private var iconJob: Job? = null
    private var scanJob: Job? = null
    private var lastFail: String? = null

    init {
        val last = store.loadLast()
        if (last != null) {
            if (settings.value.autoConnect) select(last) else current.value = last
        }
    }

    /** Connects and then keeps the link alive, reconnecting silently whenever it drops. */
    fun select(tv: Tv) {
        loop?.cancel(); iconJob?.cancel()
        driver?.close()
        current.value = tv
        store.saveLast(tv)
        conn.value = ConnState.Connecting
        apps.value = emptyList(); icons.value = emptyMap(); pin.value = null; lastFail = null
        pinnedApps.value = store.loadPinnedApps(tv.id)
        val d = DriverFactory.create(tv, getApplication<Application>(), store)
        d.notify = { toast.tryEmit(it) }
        d.onVolume = { volume.value = it.coerceIn(0, 100) }
        driver = d
        loop = viewModelScope.launch {
            while (isActive) {
                val r = d.connect()
                conn.value = r
                when (r) {
                    is ConnState.NeedsPin -> {
                        pin.value = PinRequest(current.value?.name ?: "TV", r.digits, r.hex)
                        return@launch // wait for the user to type the code
                    }
                    is ConnState.Connected -> {
                        if (lastFail != null) toast.tryEmit("Connected to ${current.value?.name ?: "TV"}")
                        lastFail = null
                        val info = d.fetchInfo()
                        if (info != current.value) { current.value = info; store.saveLast(info) }
                        loadApps(d)
                        while (isActive && d.ping()) delay(5000)
                        conn.value = ConnState.Failed("Connection lost")
                    }
                    is ConnState.Failed -> {
                        if (r.reason != lastFail) { lastFail = r.reason; toast.tryEmit(r.reason) }
                    }
                    else -> { }
                }
                delay(3000)
            }
        }
    }

    private suspend fun loadApps(d: TvDriver) {
        val list = d.listApps().sortedWith(compareBy<TvApp>({ Catalog.rank(it.name) }, { it.name.lowercase() }))
        apps.value = list
        iconJob?.cancel()
        iconJob = viewModelScope.launch(Dispatchers.IO) {
            for (a in list) {
                val url = a.iconUrl ?: continue
                try {
                    val bytes: ByteArray? = when {
                        url.startsWith("http") -> Net.client.newCall(Request.Builder().url(url).build()).execute().use { it.body?.bytes() }
                        url.startsWith("data:") -> Base64.decode(url.substringAfter(","), Base64.DEFAULT)
                        url.length > 200 && !url.contains(' ') -> Base64.decode(url, Base64.DEFAULT)
                        else -> null
                    }
                    val bmp = bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } ?: continue
                    icons.value = icons.value + (a.id to bmp.asImageBitmap())
                } catch (_: Exception) { }
            }
        }
    }

    fun submitPin(code: String) {
        val d = driver ?: return
        viewModelScope.launch {
            if (d.submitPin(code)) {
                pin.value = null
                current.value?.let { select(it) }
            } else {
                pin.value = pin.value?.copy(wrong = true)
            }
        }
    }

    fun resendPin() {
        val d = driver ?: return
        viewModelScope.launch { d.retryPin(); pin.value = pin.value?.copy(wrong = false) }
    }

    fun dismissPin() { pin.value = null }

    fun key(k: Key) {
        // Power while the TV is unreachable = try Wake-on-LAN (needs the TV's MAC, known after the first connection).
        if (k == Key.POWER && conn.value !is ConnState.Connected) {
            val mac = current.value?.mac.orEmpty()
            if (mac.isNotBlank()) viewModelScope.launch(Dispatchers.IO) { Wol.send(mac) }
        }
        if (k == Key.VOL_UP) volume.value = minOf(100, volume.value + 1)
        if (k == Key.VOL_DOWN) volume.value = maxOf(0, volume.value - 1)
        driver?.key(k)
    }

    /** Slider: jump to an absolute volume by sending the right number of up/down presses. */
    fun setVolume(target: Int) {
        val t = target.coerceIn(0, 100)
        val diff = t - volume.value
        volume.value = t
        val k = if (diff > 0) Key.VOL_UP else Key.VOL_DOWN
        repeat(kotlin.math.abs(diff)) { driver?.key(k) }
    }

    fun togglePinApp(app: TvApp) {
        val tvId = current.value?.id ?: return
        val cur = pinnedApps.value
        val next = when {
            app.id in cur -> cur - app.id
            cur.size < MAX_PINS -> cur + app.id
            else -> { toast.tryEmit("You can pin up to $MAX_PINS. Unpin one first."); return }
        }
        pinnedApps.value = next
        store.savePinnedApps(tvId, next)
    }

    fun togglePinInput(i: Int) {
        val cur = pinnedInputs.value
        val next = when {
            i in cur -> cur - i
            cur.size < MAX_PINS -> cur + i
            else -> { toast.tryEmit("You can pin up to $MAX_PINS. Unpin one first."); return }
        }
        pinnedInputs.value = next
        store.savePinnedInputs(next)
    }

    fun input(i: Int) { driver?.setInput(i) }
    fun text(s: String) { driver?.sendText(s) }
    fun launch(app: TvApp) {
        if (driver?.launch(app) != true) toast.tryEmit("${app.name} can't be opened on this TV")
    }

    /** Scans repeatedly while the finder is open; each TV appears the moment it answers. */
    fun startScan() {
        if (scanJob?.isActive == true) return
        found.value = emptyList()
        scanJob = viewModelScope.launch {
            while (isActive) {
                scanning.value = true
                Discovery.scan(getApplication<Application>()) { tv ->
                    found.update { list ->
                        (list.filter { it.ip != tv.ip } + tv).sortedBy { it.ip.substringAfterLast('.').toIntOrNull() ?: 0 }
                    }
                }
                scanning.value = false
                delay(1200)
            }
        }
    }

    fun stopScan() {
        scanJob?.cancel()
        scanning.value = false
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

    override fun onCleared() { loop?.cancel(); iconJob?.cancel(); scanJob?.cancel(); driver?.close() }
}
