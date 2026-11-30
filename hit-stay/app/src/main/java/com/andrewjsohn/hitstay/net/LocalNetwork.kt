package com.andrewjsohn.hitstay.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.io.Closeable
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.Socket

/** A table found on the local network. */
data class FoundTable(val name: String, val host: String, val port: Int)

/**
 * This phone's address on the local network (Wi-Fi, or its own hotspot), for the join code; null
 * when it has none. Cellular and VPN interfaces never count, even when they carry a private address.
 */
@Suppress("DEPRECATION") // allNetworks: still the simplest way to list every network, including tethering-adjacent ones
fun localIpv4(context: Context): String? = runCatching {
    val cm = context.getSystemService(ConnectivityManager::class.java)
    val excluded = mutableSetOf<String>()
    val preferred = mutableSetOf<String>()
    cm?.allNetworks?.forEach { n ->
        val caps = cm.getNetworkCapabilities(n) ?: return@forEach
        val iface = cm.getLinkProperties(n)?.interfaceName ?: return@forEach
        when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) || caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> excluded += iface
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> preferred += iface
        }
    }
    NetworkInterface.getNetworkInterfaces().toList()
        .filter { it.isUp && !it.isLoopback && it.name !in excluded && !it.name.startsWith(CELLULAR_OR_VPN_PREFIXES) }
        .flatMap { ni -> ni.inetAddresses.toList().filterIsInstance<Inet4Address>().map { ni.name to it } }
        .filter { (_, a) -> !a.isLoopbackAddress && !a.isLinkLocalAddress }
        // Wi-Fi first, then hotspot-style interfaces (not networks of their own), then anything else;
        // private addresses before public ones.
        .sortedWith(
            compareBy<Pair<String, Inet4Address>>(
                { (name, _) -> if (name in preferred) 0 else if (name.startsWith(WIFI_PREFIXES)) 1 else 2 },
                { (_, a) -> if (a.isSiteLocalAddress) 0 else 1 },
            ),
        )
        .firstOrNull()?.second?.hostAddress
}.getOrNull()

private fun String.startsWith(prefixes: List<String>) = prefixes.any { startsWith(it) }
private val WIFI_PREFIXES = listOf("wlan", "swlan", "ap", "softap", "eth")
private val CELLULAR_OR_VPN_PREFIXES = listOf("rmnet", "ccmni", "pdp", "ppp", "tun", "ipsec", "clat", "v4-")

/**
 * A socket for reaching [host] on the local network. Android sends unbound sockets over the default
 * network, which is mobile data when the Wi-Fi (a travel router, say) has no internet; binding to
 * the network whose subnet holds [host] keeps the connection on the Wi-Fi.
 */
@Suppress("DEPRECATION")
fun localSocketFor(context: Context, host: String): Socket {
    val socket = Socket()
    runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return@runCatching
        val target = InetAddress.getByName(host) as? Inet4Address ?: return@runCatching
        val network: Network? = cm.allNetworks
            .filter { n -> cm.getLinkProperties(n)?.linkAddresses?.any { la -> la.address is Inet4Address && sameSubnet(la.address as Inet4Address, target, la.prefixLength) } == true }
            .minByOrNull { n -> if (cm.getNetworkCapabilities(n)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) 0 else 1 }
        network?.bindSocket(socket)
    }
    return socket
}

private fun sameSubnet(a: Inet4Address, b: Inet4Address, prefix: Int): Boolean {
    if (prefix !in 1..32) return false
    val x = a.address.fold(0) { acc, byte -> (acc shl 8) or (byte.toInt() and 0xFF) }
    val y = b.address.fold(0) { acc, byte -> (acc shl 8) or (byte.toInt() and 0xFF) }
    val mask = if (prefix == 32) -1 else ((1 shl prefix) - 1) shl (32 - prefix)
    return (x and mask) == (y and mask)
}

/**
 * Finds and advertises tables with Android's network service discovery (mDNS), so players can tap
 * a table instead of typing its code. Typing the code always works as a fallback when a router
 * blocks discovery.
 */
class TableDiscovery(context: Context) {
    private val app = context.applicationContext
    private val nsd = app.getSystemService(NsdManager::class.java)
    private val wifi = app.getSystemService(WifiManager::class.java)
    private val main = Handler(Looper.getMainLooper())

    fun advertise(tableName: String, port: Int): Closeable {
        val info = NsdServiceInfo().apply {
            serviceName = tableName.take(60)
            serviceType = SERVICE_TYPE
            setPort(port)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
        }
        val registered = runCatching { nsd?.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }.isSuccess && nsd != null
        return Closeable { if (registered) runCatching { nsd?.unregisterService(listener) } }
    }

    /**
     * Reports the tables currently advertised nearby to [onChange] (on the main thread) until the
     * returned handle is closed. Every piece of state below is only touched on the main thread.
     */
    fun discover(onChange: (List<FoundTable>) -> Unit): Closeable {
        val found = LinkedHashMap<String, FoundTable>()
        val advertised = mutableSetOf<String>()
        val queue = ArrayDeque<Pending>()
        var current: NsdManager.ResolveListener? = null
        var closed = false
        val lock = wifi?.createMulticastLock("hitstay-discovery")?.apply { setReferenceCounted(false) }
        runCatching { lock?.acquire() }

        fun publish() {
            if (!closed) onChange(found.values.toList())
        }

        lateinit var resolveNext: () -> Unit

        fun finish(listener: NsdManager.ResolveListener, p: Pending, info: NsdServiceInfo?, errorCode: Int? = null) {
            val address = info?.let(::ipv4Of)
            if (current !== listener) {
                // A late answer after this resolve timed out: still worth listing.
                if (!closed && info != null && address != null && p.name in advertised && p.name !in found) {
                    found[p.name] = FoundTable(p.name, address, info.port)
                    publish()
                }
                return
            }
            current = null
            if (info != null && address != null) {
                found[p.name] = FoundTable(p.name, address, info.port)
                publish()
            } else if (errorCode == NsdManager.FAILURE_ALREADY_ACTIVE && p.busy < MAX_BUSY_RETRIES && !closed) {
                // Before Android 14 the resolver handles one request at a time: wait for it to free up.
                main.postDelayed({
                    if (!closed && p.name in advertised && p.name !in found && queue.none { it.name == p.name }) {
                        queue.addLast(p.copy(busy = p.busy + 1))
                        resolveNext()
                    }
                }, BUSY_RETRY_DELAY_MS)
            } else if (p.tries < MAX_RESOLVE_TRIES && !closed) {
                // Busy resolver, a flaky network, or only an IPv6 answer so far: try again shortly.
                main.postDelayed({
                    if (!closed && p.name in advertised && p.name !in found && queue.none { it.name == p.name }) {
                        queue.addLast(p.copy(tries = p.tries + 1))
                        resolveNext()
                    }
                }, RETRY_DELAY_MS * (p.tries + 1))
            }
            resolveNext()
        }

        resolveNext = next@{
            // Older Android versions resolve one service at a time.
            if (closed || current != null) return@next
            val p = queue.removeFirstOrNull() ?: return@next
            if (p.name !in advertised) {
                resolveNext()
                return@next
            }
            val listener = object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                    main.post { finish(this, p, null, errorCode) }
                }

                override fun onServiceResolved(info: NsdServiceInfo) {
                    main.post { finish(this, p, info) }
                }
            }
            current = listener
            // Some resolvers never call back: don't let one table block the rest. Before Android 14 a
            // resolve can't be cancelled and blocks the next one anyway, so give it longer.
            main.postDelayed({
                if (current === listener) {
                    stopResolution(listener)
                    finish(listener, p, null)
                }
            }, if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) RESOLVE_TIMEOUT_MS else LEGACY_RESOLVE_TIMEOUT_MS)
            @Suppress("DEPRECATION")
            val started = runCatching { nsd?.resolveService(p.info, listener) }.isSuccess && nsd != null
            if (!started) finish(listener, p, null)
        }

        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit

            override fun onServiceFound(info: NsdServiceInfo) {
                main.post {
                    if (closed) return@post
                    val name = info.serviceName
                    advertised += name
                    // The same table can be announced on several interfaces: resolve it once.
                    if (name !in found && queue.none { it.name == name }) {
                        queue.addLast(Pending(name, info))
                        resolveNext()
                    }
                }
            }

            override fun onServiceLost(info: NsdServiceInfo) {
                main.post {
                    if (closed) return@post
                    advertised -= info.serviceName
                    queue.removeAll { it.name == info.serviceName }
                    if (found.remove(info.serviceName) != null) publish()
                }
            }
        }
        val started = runCatching { nsd?.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }.isSuccess && nsd != null
        return Closeable {
            main.post {
                if (closed) return@post
                closed = true
                current?.let(::stopResolution)
                current = null
                queue.clear()
                if (started) runCatching { nsd?.stopServiceDiscovery(listener) }
                runCatching { lock?.release() }
            }
        }
    }

    private fun stopResolution(listener: NsdManager.ResolveListener) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) runCatching { nsd?.stopServiceResolution(listener) }
    }

    private fun ipv4Of(info: NsdServiceInfo): String? {
        val addresses = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            info.hostAddresses
        } else {
            @Suppress("DEPRECATION")
            listOfNotNull(info.host)
        }
        return addresses.firstOrNull { it is Inet4Address }?.hostAddress
    }

    private data class Pending(val name: String, val info: NsdServiceInfo, val tries: Int = 0, val busy: Int = 0)

    private companion object {
        const val MAX_RESOLVE_TRIES = 3
        const val RETRY_DELAY_MS = 600L
        const val RESOLVE_TIMEOUT_MS = 5_000L
        const val LEGACY_RESOLVE_TIMEOUT_MS = 15_000L
        const val MAX_BUSY_RETRIES = 20
        const val BUSY_RETRY_DELAY_MS = 750L
    }
}
