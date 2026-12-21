package com.openremote.app.driver

import android.content.Context
import android.net.wifi.WifiManager
import com.openremote.app.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.net.*
import java.util.Collections

/**
 * Finds TVs two ways at once and merges them by IP:
 *  1. SSDP/UPnP broadcast: gives the real name, model and maker (works for most Samsung, LG, Sony, Philips, Roku…).
 *  2. A port scan of the local /24 for each family's control port.
 */
object Discovery {
    private val probes = listOf(
        8060 to Brand.ROKU,
        8001 to Brand.SAMSUNG, 8002 to Brand.SAMSUNG,
        3000 to Brand.LG, 3001 to Brand.LG,
        7345 to Brand.VIZIO, 9000 to Brand.VIZIO,
        6466 to Brand.ANDROID_TV, 6467 to Brand.ANDROID_TV,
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
        Socket().use { it.connect(InetSocketAddress(ip, port), 350) }
        true
    } catch (e: Exception) { false }

    private fun tag(xml: String, name: String) =
        Regex("<$name>(.*?)</$name>", RegexOption.DOT_MATCHES_ALL).find(xml)?.groupValues?.get(1)?.trim() ?: ""

    private fun ssdp(ctx: Context): Map<String, String> {
        val found = mutableMapOf<String, String>() // location -> ip
        val wifi = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val lock = wifi.createMulticastLock("openremote").apply { setReferenceCounted(false); acquire() }
        try {
            DatagramSocket(null as SocketAddress?).use { s ->
                s.reuseAddress = true
                s.bind(InetSocketAddress(0))
                s.soTimeout = 500
                val msg = ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\n" +
                    "MAN: \"ssdp:discover\"\r\nMX: 2\r\nST: ssdp:all\r\n\r\n").toByteArray()
                val group = InetAddress.getByName("239.255.255.250")
                repeat(2) { s.send(DatagramPacket(msg, msg.size, group, 1900)) }
                val end = System.currentTimeMillis() + 3000
                val buf = ByteArray(2048)
                while (System.currentTimeMillis() < end) {
                    try {
                        val p = DatagramPacket(buf, buf.size)
                        s.receive(p)
                        val text = String(p.data, 0, p.length)
                        val loc = Regex("(?im)^location:\\s*(\\S+)").find(text)?.groupValues?.get(1)
                        if (loc != null) found[loc] = p.address.hostAddress ?: ""
                    } catch (_: SocketTimeoutException) { }
                }
            }
        } catch (_: Exception) {
        } finally {
            try { lock.release() } catch (_: Exception) { }
        }
        return found
    }

    private fun describe(location: String, ip: String): Upnp? = try {
        val c = URL(location).openConnection() as HttpURLConnection
        c.connectTimeout = 1500; c.readTimeout = 1500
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

    suspend fun scan(ctx: Context): List<Tv> = withContext(Dispatchers.IO) {
        val hits = Collections.synchronizedMap(mutableMapOf<String, MutableSet<Brand>>())
        val upnp = Collections.synchronizedMap(mutableMapOf<String, Upnp>())

        coroutineScope {
            launch {
                val locations = ssdp(ctx)
                locations.map { (loc, ip) -> async { describe(loc, ip) } }.awaitAll().filterNotNull()
                    .forEach { u -> if (brandOf(u) != null) upnp.putIfAbsent(u.ip, u) }
            }
            val prefix = localPrefix()
            if (prefix != null) {
                val gate = Semaphore(150)
                for (i in 1..254) {
                    val ip = "$prefix.$i"
                    for ((port, brand) in probes) launch {
                        gate.withPermit {
                            if (open(ip, port)) hits.getOrPut(ip) { Collections.synchronizedSet(mutableSetOf()) }.add(brand)
                        }
                    }
                }
            }
        }

        (hits.keys + upnp.keys).toSet().map { ip ->
            val u = upnp[ip]
            val portBrand = priority.firstOrNull { it in (hits[ip] ?: emptySet<Brand>()) }
            val brand = (u?.let { brandOf(it) } ?: portBrand)!!
            val fallback = if (brand.label.contains("TV")) brand.label else "${brand.label} TV"
            var tv = Tv("${brand.name}-$ip", u?.name?.ifBlank { null } ?: fallback, ip, brand, u?.model ?: "")
            if (brand == Brand.ROKU) {
                val d = RokuDriver(tv)
                tv = d.fetchInfo().copy(id = tv.id)
                d.close()
            }
            tv
        }.sortedBy { it.ip.substringAfterLast('.').toIntOrNull() ?: 0 }
    }
}
