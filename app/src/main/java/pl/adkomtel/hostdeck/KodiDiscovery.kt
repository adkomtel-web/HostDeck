package pl.adkomtel.hostdeck

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.net.InetSocketAddress
import java.net.Socket

data class DiscoveredKodi(
    val name: String,
    val host: String,
    val port: Int
)

class KodiDiscovery(
    context: Context,
    private val onDevicesChanged: (List<DiscoveredKodi>) -> Unit
) {
    private val appContext = context.applicationContext
    private val nsdManager = appContext.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private var multicastLock: WifiManager.MulticastLock? = null

    private val foundDevices = LinkedHashMap<String, DiscoveredKodi>()
    private var isDiscovering = false
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val serviceTypes = listOf(
        "_xbmc-jsonrpc-h._tcp.",
        "_xbmc-jsonrpc._tcp."
    )
    private val discoveryListeners = LinkedHashMap<String, NsdManager.DiscoveryListener>()
    private val scanSemaphore = Semaphore(12)
    @Volatile private var shouldScan = false

    private fun createDiscoveryListener(): NsdManager.DiscoveryListener = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(regType: String) {
            isDiscovering = true
        }

        override fun onServiceFound(service: NsdServiceInfo) {
            if (service.serviceType.startsWith("_xbmc-jsonrpc")) {
                nsdManager.resolveService(service, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}

                    override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                        val ip = extractHostAddress(serviceInfo) ?: return
                        val device = DiscoveredKodi(
                            name = serviceInfo.serviceName ?: "Kodi",
                            host = ip,
                            port = 8080
                        )
                        synchronized(foundDevices) {
                            foundDevices["$ip:8080"] = device
                            publishDevices()
                        }
                    }
                })
            }
        }

        override fun onServiceLost(service: NsdServiceInfo) {
            val targetName = service.serviceName ?: return
            synchronized(foundDevices) {
                val iterator = foundDevices.entries.iterator()
                while (iterator.hasNext()) {
                    if (iterator.next().value.name == targetName) {
                        iterator.remove()
                    }
                }
                publishDevices()
            }
        }

        override fun onDiscoveryStopped(serviceType: String) {
            isDiscovering = false
        }

        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
            isDiscovering = false
        }

        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
            isDiscovering = false
        }
    }

    private fun extractHostAddress(info: NsdServiceInfo): String? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val addresses = info.hostAddresses.filter { !it.isLoopbackAddress }
            val ipv4 = addresses.firstOrNull { it.address.size == 4 }
            (ipv4 ?: addresses.firstOrNull())?.hostAddress
        } else {
            @Suppress("DEPRECATION")
            info.host?.takeUnless { it.isLoopbackAddress }?.hostAddress
        }
    }

    private fun publishDevices() {
        val snapshot = synchronized(foundDevices) { foundDevices.values.toList() }
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            onDevicesChanged(snapshot)
        }
    }

    fun start() {
        if (discoveryListeners.isNotEmpty()) return
        isDiscovering = true
        ioScope.launch {
            try {
                if (multicastLock == null) {
                    multicastLock = wifiManager.createMulticastLock("kodi_mdns_lock").apply {
                        setReferenceCounted(true)
                        acquire()
                    }
                }
                synchronized(foundDevices) {
                    foundDevices.clear()
                }
                serviceTypes.forEach { type ->
                    val listener = createDiscoveryListener()
                    discoveryListeners[type] = listener
                    nsdManager.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener)
                }
                shouldScan = true
                ioScope.launch {
                    while (shouldScan) {
                        scanLocalNetwork()
                        delay(3000)
                    }
                }
            } catch (e: Exception) {
                isDiscovering = false
                e.printStackTrace()
            }
        }
    }

    private fun scanLocalNetwork() {
        @Suppress("DEPRECATION")
        val ipAddress = wifiManager.connectionInfo.ipAddress
        if (ipAddress == 0) return
        val gatewayCandidate = listOf(
            ipAddress and 0xff,
            (ipAddress ushr 8) and 0xff,
            (ipAddress ushr 16) and 0xff,
            1
        ).joinToString(".")
        ioScope.launch {
            scanSemaphore.withPermit {
                probeKodi(gatewayCandidate, 8080)
            }
        }
        val prefix = (
            listOf(
                ipAddress and 0xff,
                (ipAddress ushr 8) and 0xff,
                (ipAddress ushr 16) and 0xff
            ).joinToString(".")
            )
        for (hostNumber in 1..254) {
            ioScope.launch {
                scanSemaphore.withPermit {
                    val host = "$prefix.$hostNumber"
                    probeKodi(host, 8080)
                }
            }
        }
    }

    private fun probeKodi(host: String, port: Int) {
        try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), 180)
                socket.soTimeout = 350
                val body = """{"jsonrpc":"2.0","method":"JSONRPC.Ping","id":1}"""
                val request =
                    "POST /jsonrpc HTTP/1.1\r\n" +
                        "Host: $host:$port\r\n" +
                        "Content-Type: application/json\r\n" +
                        "Content-Length: ${body.toByteArray(Charsets.UTF_8).size}\r\n" +
                        "Connection: close\r\n\r\n$body"
                socket.getOutputStream().write(request.toByteArray(Charsets.UTF_8))
                socket.getOutputStream().flush()
                val response = socket.getInputStream().bufferedReader().use { it.readText() }
                val looksLikeKodi = response.contains("\"pong\"", ignoreCase = true) ||
                    response.contains("401 Unauthorized", ignoreCase = true) &&
                    (response.contains("Kodi", ignoreCase = true) ||
                        response.contains("XBMC", ignoreCase = true) ||
                        response.contains("WWW-Authenticate", ignoreCase = true))
                if (looksLikeKodi) {
                    val device = DiscoveredKodi(name = "Kodi", host = host, port = port)
                    synchronized(foundDevices) {
                        foundDevices["$host:$port"] = device
                        publishDevices()
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    fun stop() {
        if (discoveryListeners.isEmpty()) return
        isDiscovering = false
        shouldScan = false
        ioScope.launch {
            try {
                synchronized(discoveryListeners) {
                    discoveryListeners.values.forEach { listener ->
                        try {
                            nsdManager.stopServiceDiscovery(listener)
                        } catch (_: Exception) {}
                    }
                    discoveryListeners.clear()
                }
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                try {
                    if (multicastLock?.isHeld == true) {
                        multicastLock?.release()
                    }
                } catch (_: Exception) {}
            }
        }
    }
}
