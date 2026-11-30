package com.andrewjsohn.hitstay.net

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import java.io.Closeable
import java.net.Inet4Address
import java.net.NetworkInterface

/** A table found on the local network. */
data class FoundTable(val name: String, val host: String, val port: Int)

/** This phone's address on the local network (Wi-Fi, or its own hotspot), for the join code. */
fun localIpv4(): String? = runCatching {
    NetworkInterface.getNetworkInterfaces().toList()
        .filter { it.isUp && !it.isLoopback }
        .flatMap { ni -> ni.inetAddresses.toList().filterIsInstance<Inet4Address>().map { ni.name to it } }
        .filter { it.second.isSiteLocalAddress }
        // Prefer Wi-Fi and hotspot interfaces over cellular or VPN ones.
        .sortedBy { (name, _) -> if (name.startsWith("wlan") || name.startsWith("ap") || name.startsWith("swlan") || name.startsWith("eth")) 0 else 1 }
        .firstOrNull()?.second?.hostAddress
}.getOrNull()

/**
 * Finds and advertises tables with Android's network service discovery (mDNS), so players can tap
 * a table instead of typing its code. Typing the code always works as a fallback when a router
 * blocks discovery.
 */
class TableDiscovery(context: Context) {
    private val app = context.applicationContext
    private val nsd = app.getSystemService(NsdManager::class.java)
    private val wifi = app.getSystemService(WifiManager::class.java)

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
        runCatching { nsd?.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
        return Closeable { runCatching { nsd?.unregisterService(listener) } }
    }

    fun discover(onChange: (List<FoundTable>) -> Unit): Closeable {
        val found = LinkedHashMap<String, FoundTable>()
        val queue = ArrayDeque<NsdServiceInfo>()
        var resolving = false
        val lock = wifi?.createMulticastLock("hitstay-discovery")?.apply { setReferenceCounted(false) }
        runCatching { lock?.acquire() }

        fun publish() = onChange(found.values.toList())

        // Older Android versions resolve one service at a time.
        fun resolveNext() {
            if (resolving) return
            val next = synchronized(queue) { queue.removeFirstOrNull() } ?: return
            resolving = true
            @Suppress("DEPRECATION")
            nsd?.resolveService(
                next,
                object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                        resolving = false
                        resolveNext()
                    }

                    override fun onServiceResolved(info: NsdServiceInfo) {
                        @Suppress("DEPRECATION")
                        val address = info.host?.hostAddress
                        if (address != null && info.host is Inet4Address) {
                            synchronized(found) { found[info.serviceName] = FoundTable(info.serviceName, address, info.port) }
                            publish()
                        }
                        resolving = false
                        resolveNext()
                    }
                },
            ) ?: run { resolving = false }
        }

        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit

            override fun onServiceFound(info: NsdServiceInfo) {
                synchronized(queue) { queue.addLast(info) }
                resolveNext()
            }

            override fun onServiceLost(info: NsdServiceInfo) {
                synchronized(found) { found.remove(info.serviceName) }
                publish()
            }
        }
        runCatching { nsd?.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }
        return Closeable {
            runCatching { nsd?.stopServiceDiscovery(listener) }
            runCatching { lock?.release() }
        }
    }
}
