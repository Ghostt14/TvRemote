package com.openremote.app.driver

import android.content.Context
import android.net.wifi.WifiManager
import com.openremote.app.model.*
import kotlinx.coroutines.*
import java.net.*
import java.util.concurrent.Executors

/**
 * Finds TVs two ways at the same time and reports each one the moment it answers:
 *  1. SSDP/UPnP broadcast: real name, model and maker (usually answers within a second).
 *  2. A fast parallel scan of the local /24 for each family's control port.
 * Results for the same IP are merged; later, better info replaces earlier guesses.
 */
object Discovery {
    private val probes = listOf(
        8060 to Brand.ROKU,
        8001 to Brand.SAMSUNG, 8002 to Brand.SAMSUNG,
        3000 to Brand.LG, 3001 to Brand.LG,
        7345 to Brand.VIZIO,
        6466 to Brand.ANDROID_TV,
        5555 to Brand.FIRE_TV
    )
    private val priority = listOf(Brand.ROKU, Brand.SAMSUNG, Brand.LG, Brand.VIZIO, Brand.ANDROID_TV, Brand.FIRE_TV)

    private class Upnp(val ip: String, val maker: String, val name: String, val model: String, val type: String)

    private fun localPrefix(): String? =
        (NetworkInterface.getNetworkInterfaces()?.toList() ?: emptyList())
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.interfaceAddresses }
            .map { it.address }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { it.isSiteLocalAddress }
            ?.hostAddress?.substringBeforeLast('.')

    private fun open(ip: String, port: Int): Boolean = try {
        Socket().use { it.connect(InetSocketAddress(ip, port), 200) }
        true
    } catch (e: Exception) { false }

    private fun tag(xml: String, name: String) =
        Regex("<$name>(.*?)</$name>", RegexOption.DOT_MATCHES_ALL).find(xml)?.groupValues?.get(1)?.trim() ?: ""

    /** Blocking: listens ~2.5 s and calls back for every new device location as it arrives. */
    private fun ssdpListen(ctx: Context, onLocation: (String, String) -> Unit) {
        val wifi = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val lock = wifi.createMulticastLock("openremote").apply { setReferenceCounted(false); acquire() }
        try {
            DatagramSocket(null as SocketAddress?).use { s ->
                s.reuseAddress = true
                s.bind(InetSocketAddress(0))
                s.soTimeout = 300
                val msg = ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\n" +
                    "MAN: \"ssdp:discover\"\r\nMX: 1\r\nST: ssdp:all\r\n\r\n").toByteArray()
                val group = InetAddress.getByName("239.255.255.250")
                val seen = HashSet<String>()
                val buf = ByteArray(2048)
                val end = System.currentTimeMillis() + 2500
                var sent = 0
                while (System.currentTimeMillis() < end) {
                    if (sent < 3) { s.send(DatagramPacket(msg, msg.size, group, 1900)); sent++ }
                    try {
                        val p = DatagramPacket(buf, buf.size)
                        s.receive(p)
                        val loc = Regex("(?im)^location:\\s*(\\S+)").find(String(p.data, 0, p.length))?.groupValues?.get(1)
                        if (loc != null && seen.add(loc)) onLocation(loc, p.address.hostAddress ?: "")
                    } catch (_: SocketTimeoutException) { }
                }
            }
        } catch (_: Exception) {
        } finally {
            try { lock.release() } catch (_: Exception) { }
        }
    }

    private fun describe(location: String, ip: String): Upnp? = try {
        val c = URL(location).openConnection() as HttpURLConnection
        c.connectTimeout = 1000; c.readTimeout = 1000
        val xml = c.inputStream.bufferedReader().use { it.readText() }
        Upnp(ip, tag(xml, "manufacturer"), tag(xml, "friendlyName"), tag(xml, "modelName"), tag(xml, "deviceType"))
    } catch (e: Exception) { null }

    private fun brandOf(u: Upnp): Brand? {
        val m = u.maker.lowercase()
        val model = u.model.uppercase()
        val renderer = u.type.contains("MediaRenderer", true)
        return when {
            "samsung" in m && renderer && !model.startsWith("HW-") -> Brand.SAMSUNG
            ("lg electronics" in m || m == "lg") && renderer -> Brand.LG
            "roku" in m -> Brand.ROKU
            "vizio" in m -> Brand.VIZIO
            "amazon" in m && (renderer || model.startsWith("AFT")) -> Brand.FIRE_TV
            "sony" in m && ("BRAVIA" in model || "BRAVIA" in u.name.uppercase()) -> Brand.ANDROID_TV
            ("philips" in m || "tcl" in m || "hisense" in m || "xiaomi" in m) && renderer -> Brand.ANDROID_TV
            else -> null
        }
    }

    suspend fun scan(ctx: Context, onTv: (Tv) -> Unit) {
        val pool = Executors.newFixedThreadPool(300).asCoroutineDispatcher()
        try {
            coroutineScope {
                val scope = this
                val lock = Any()
                val hits = HashMap<String, MutableSet<Brand>>()
                val upnp = HashMap<String, Upnp>()
                val names = HashMap<String, String>()
                val sent = HashMap<String, Tv>()

                fun consider(ip: String) {
                    val tv = synchronized(lock) {
                        val u = upnp[ip]
                        val pb = priority.firstOrNull { it in (hits[ip] ?: emptySet<Brand>()) }
                        val brand = (u?.let { brandOf(it) } ?: pb) ?: return
                        val fallback = if (brand.label.contains("TV")) brand.label else "${brand.label} TV"
                        val t = Tv("${brand.name}-$ip", names[ip] ?: u?.name?.ifBlank { null } ?: fallback, ip, brand, u?.model ?: "")
                        if (sent[ip] == t) return
                        sent[ip] = t
                        t
                    }
                    onTv(tv)
                }

                launch(Dispatchers.IO) {
                    ssdpListen(ctx) { loc, ip ->
                        scope.launch(pool) {
                            val u = describe(loc, ip)
                            if (u != null && brandOf(u) != null) {
                                synchronized(lock) { upnp.putIfAbsent(ip, u) }
                                consider(ip)
                            }
                        }
                    }
                }

                val prefix = localPrefix()
                if (prefix != null) {
                    for (i in 1..254) {
                        val ip = "$prefix.$i"
                        for ((port, brand) in probes) launch(pool) {
                            if (open(ip, port)) {
                                val first = synchronized(lock) { hits.getOrPut(ip) { HashSet() }.add(brand) }
                                consider(ip)
                                if (brand == Brand.ROKU && first) {
                                    val d = RokuDriver(Tv("ROKU-$ip", "Roku", ip, Brand.ROKU))
                                    val info = d.fetchInfo()
                                    d.close()
                                    synchronized(lock) { names[ip] = info.name }
                                    consider(ip)
                                }
                            }
                        }
                    }
                }
            }
        } finally {
            pool.close()
        }
    }
}
