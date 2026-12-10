package com.openremote.app.driver

import com.openremote.app.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.Collections

/** Scans the local /24 for the control ports each TV family exposes. Priority = order of this list. */
object Discovery {
    private val probes = listOf(
        8060 to Brand.ROKU,
        8001 to Brand.SAMSUNG,
        3000 to Brand.LG,
        7345 to Brand.VIZIO,
        6466 to Brand.ANDROID_TV,
        5555 to Brand.FIRE_TV
    )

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

    suspend fun scan(): List<Tv> = withContext(Dispatchers.IO) {
        val prefix = localPrefix() ?: return@withContext emptyList()
        val hits = Collections.synchronizedMap(mutableMapOf<String, MutableSet<Brand>>())
        val gate = Semaphore(150)
        coroutineScope {
            for (i in 1..254) {
                val ip = "$prefix.$i"
                for ((port, brand) in probes) launch {
                    gate.withPermit {
                        if (open(ip, port)) hits.getOrPut(ip) { Collections.synchronizedSet(mutableSetOf()) }.add(brand)
                    }
                }
            }
        }
        hits.map { (ip, brands) ->
            val brand = probes.map { it.second }.first { it in brands }
            var tv = Tv("${brand.name}-$ip", "${brand.label} TV ($ip)", ip, brand)
            if (brand == Brand.ROKU) {
                val d = RokuDriver(tv)
                tv = d.fetchInfo().copy(id = tv.id)
                d.close()
            }
            tv
        }.sortedBy { it.ip.substringAfterLast('.').toInt() }
    }
}
