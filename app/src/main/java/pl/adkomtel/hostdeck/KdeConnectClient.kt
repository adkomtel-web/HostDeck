package pl.adkomtel.hostdeck

import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.math.BigInteger
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.Principal
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.Date
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509KeyManager
import javax.net.ssl.X509TrustManager
import javax.security.auth.x500.X500Principal

data class KdeConnectDevice(
    val id: String,
    val name: String,
    val host: String = "",
    val port: Int = 0
)

data class KdeAudioSink(
    val name: String,
    val description: String,
    val volume: Int,
    val maxVolume: Int,
    val muted: Boolean,
    val isDefault: Boolean
)

data class KdeConnectState(
    val devices: List<KdeConnectDevice> = emptyList(),
    val connectedDeviceId: String? = null,
    val connectedDeviceName: String? = null,
    val pairedDeviceId: String? = null,
    val pairedDeviceName: String? = null,
    val waitingForPairing: Boolean = false,
    val incomingPairRequest: Boolean = false,
    val verificationKey: String? = null,
    val sinks: List<KdeAudioSink> = emptyList(),
    val supportsMouse: Boolean = false,
    val supportsVolume: Boolean = false,
    val error: String? = null
)

sealed interface MouseCommand {
    data class Move(val dx: Int, val dy: Int) : MouseCommand
    data class Click(val button: String) : MouseCommand
    data class Scroll(val amount: Int) : MouseCommand
}

class KdeConnectClient(
    context: Context,
    private val onStateChanged: (KdeConnectState) -> Unit
) {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    private val nsdManager = appContext.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val backgroundLockMonitor = Any()
    private val screenOffWakeLock = powerManager.newWakeLock(
        PowerManager.PARTIAL_WAKE_LOCK,
        "HostDeck:KdeConnect"
    ).apply { setReferenceCounted(false) }
    @Suppress("DEPRECATION")
    private val screenOffWifiLock = wifiManager.createWifiLock(
        WifiManager.WIFI_MODE_FULL_HIGH_PERF,
        "HostDeck:KdeConnect"
    ).apply { setReferenceCounted(false) }
    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF || intent?.action == Intent.ACTION_SCREEN_ON) {
                updateBackgroundLocks()
            }
        }
    }
    private val mainHandler = Handler(Looper.getMainLooper())
    private val networkExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "hostdeck-kdeconnect-network").apply { isDaemon = true }
    }
    private val stateLock = Any()
    private val devices = LinkedHashMap<String, KdeConnectDevice>()
    private val pendingResolves = ArrayDeque<NsdServiceInfo>()
    private val localDeviceId = getOrCreateDeviceId()
    private val localDeviceName = "${Build.MODEL.ifBlank { "Android" }.take(64)} (HostDeck)"
    private val multicastLock = wifiManager.createMulticastLock("hostdeck_kdeconnect")
    private val announceRunnable = object : Runnable {
        override fun run() {
            if (!running) return
            if (activeSocket == null) {
                val endpoints = synchronized(stateLock) { devices.values.toList() }
                postNetworkTask {
                    if (activeSocket == null) {
                        endpoints.forEach { device ->
                            if (device.host.isNotBlank()) {
                                try {
                                    sendUdpIdentity(
                                        listOf(InetAddress.getByName(device.host)),
                                        serviceSocketPort()
                                    )
                                } catch (error: IOException) {
                                    Log.w(TAG, "Could not resolve KDE Connect device address", error)
                                }
                            }
                        }
                    }
                }
            }
            mainHandler.postDelayed(this, ANNOUNCE_INTERVAL_MS)
        }
    }

    @Volatile private var running = false
    @Volatile private var screenStateReceiverRegistered = false
    @Volatile private var serverSocket: ServerSocket? = null
    @Volatile private var activeSocket: SSLSocket? = null
    @Volatile private var activeDevice: KdeConnectDevice? = null
    @Volatile private var activeCertificate: X509Certificate? = null
    @Volatile private var pairingRequestedFor: String? = null
    @Volatile private var incomingPairRequest = false
    @Volatile private var errorMessage: String? = null
    @Volatile private var waitingForPairing = false
    @Volatile private var verificationKey: String? = null
    @Volatile private var supportsMouse = false
    @Volatile private var supportsVolume = false
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var resolving = false
    private var currentSinks: List<KdeAudioSink> = emptyList()

    fun start() {
        synchronized(stateLock) {
            if (running) return
            running = true
        }
        try {
            ensureDeviceCertificate()
            val listener = openKdeConnectServer()
            serverSocket = listener
            Thread({ acceptConnections(listener) }, "hostdeck-kdeconnect-accept").start()
            if (!multicastLock.isHeld) multicastLock.acquire()
            registerDevice(listener.localPort)
            registerScreenStateReceiver()
            discoverDevices()
            mainHandler.postDelayed(announceRunnable, ANNOUNCE_INTERVAL_MS)
        } catch (error: Exception) {
            Log.e(TAG, "Could not start KDE Connect", error)
            setError("Could not start KDE Connect: ${error.message ?: error.javaClass.simpleName}")
            stop()
        }
    }

    fun stop() {
        synchronized(stateLock) {
            if (!running && serverSocket == null) return
            running = false
        }
        unregisterScreenStateReceiver()
        updateBackgroundLocks()
        val closing = activeSocket
        if (closing != null) Thread({ closing.closeQuietly() }, "hostdeck-kdeconnect-close").start()
        mainHandler.removeCallbacks(announceRunnable)
        activeSocket = null
        activeDevice = null
        activeCertificate = null
        networkExecutor.shutdownNow()
        serverSocket?.closeQuietly()
        serverSocket = null
        discoveryListener?.let {
            try {
                nsdManager.stopServiceDiscovery(it)
            } catch (_: IllegalArgumentException) {
            } catch (error: RuntimeException) {
                Log.w(TAG, "Could not stop service discovery", error)
            }
        }
        discoveryListener = null
        registrationListener?.let {
            try {
                nsdManager.unregisterService(it)
            } catch (_: IllegalArgumentException) {
            } catch (error: RuntimeException) {
                Log.w(TAG, "Could not unregister KDE Connect service", error)
            }
        }
        registrationListener = null
        synchronized(stateLock) {
            pendingResolves.clear()
            resolving = false
            devices.clear()
            currentSinks = emptyList()
            waitingForPairing = false
            incomingPairRequest = false
            verificationKey = null
        }
        if (multicastLock.isHeld) multicastLock.release()
        publishState()
    }

    private fun registerScreenStateReceiver() {
        if (screenStateReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.registerReceiver(screenStateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                appContext.registerReceiver(screenStateReceiver, filter)
            }
            screenStateReceiverRegistered = true
        } catch (error: RuntimeException) {
            Log.w(TAG, "Could not observe screen state for KDE Connect", error)
        }
        updateBackgroundLocks()
    }

    private fun unregisterScreenStateReceiver() {
        if (!screenStateReceiverRegistered) return
        try {
            appContext.unregisterReceiver(screenStateReceiver)
        } catch (error: IllegalArgumentException) {
            Log.w(TAG, "KDE Connect screen-state receiver was already unregistered", error)
        } finally {
            screenStateReceiverRegistered = false
        }
    }

    private fun updateBackgroundLocks() {
        val shouldHoldLocks = running &&
            preferences.getString(KEY_PAIRED_DEVICE_ID, null) != null &&
            !powerManager.isInteractive
        synchronized(backgroundLockMonitor) {
            if (shouldHoldLocks) {
                if (!screenOffWakeLock.isHeld) screenOffWakeLock.acquire()
                if (!screenOffWifiLock.isHeld) screenOffWifiLock.acquire()
            } else {
                if (screenOffWakeLock.isHeld) screenOffWakeLock.release()
                if (screenOffWifiLock.isHeld) screenOffWifiLock.release()
            }
        }
    }

    fun refreshDiscovery() {
        if (!running) return
        discoveryListener?.let {
            try {
                nsdManager.stopServiceDiscovery(it)
            } catch (_: RuntimeException) {
            }
        }
        discoveryListener = null
        synchronized(stateLock) {
            devices.clear()
            pendingResolves.clear()
            resolving = false
        }
        discoverDevices()
        publishState()
    }

    fun pair(deviceId: String) {
        val device = activeDevice
        if (device == null || device.id != deviceId || activeSocket?.isClosed != false) {
            setError("Select a device with an active KDE Connect connection first.")
            return
        }
        pairingRequestedFor = deviceId
        waitingForPairing = true
        incomingPairRequest = false
        errorMessage = null
        val timestamp = System.currentTimeMillis() / 1000L
        verificationKey = createVerificationKey(timestamp)
        if (verificationKey == null) {
            waitingForPairing = false
            pairingRequestedFor = null
            setError("Could not calculate the KDE Connect pairing verification key.")
            return
        }
        try {
            sendPacket(
                PACKET_PAIR,
                JSONObject()
                    .put("pair", true)
                    .put("timestamp", timestamp)
            )
        } catch (error: Exception) {
            waitingForPairing = false
            pairingRequestedFor = null
            verificationKey = null
            setError("Could not request KDE Connect pairing: ${error.message ?: "connection lost"}")
        }
        publishState()
    }

    fun acceptPairing() {
        val device = activeDevice ?: return
        val certificate = activeCertificate ?: return
        if (!incomingPairRequest) return
        try {
            sendPacket(PACKET_PAIR, JSONObject().put("pair", true))
            saveTrustedDevice(device, certificate)
            incomingPairRequest = false
            waitingForPairing = false
            pairingRequestedFor = null
            verificationKey = null
            errorMessage = null
        } catch (error: Exception) {
            setError("Could not accept KDE Connect pairing: ${error.message ?: "connection lost"}")
        }
        publishState()
    }

    fun rejectPairing() {
        if (!incomingPairRequest) return
        try {
            sendPacket(PACKET_PAIR, JSONObject().put("pair", false))
        } catch (error: Exception) {
            Log.w(TAG, "Could not reject KDE Connect pairing", error)
        }
        incomingPairRequest = false
        verificationKey = null
        publishState()
    }

    fun unpair() {
        val device = activeDevice
        if (device != null) {
            try {
                sendPacket(PACKET_PAIR, JSONObject().put("pair", false))
            } catch (error: Exception) {
                Log.w(TAG, "Could not send KDE Connect unpair request", error)
            }
        }
        preferences.edit()
            .remove(KEY_PAIRED_DEVICE_ID)
            .remove(KEY_PAIRED_DEVICE_NAME)
            .remove(KEY_PAIRED_CERTIFICATE)
            .apply()
        updateBackgroundLocks()
        waitingForPairing = false
        incomingPairRequest = false
        pairingRequestedFor = null
        verificationKey = null
        publishState()
    }

    fun sendMouseCommand(command: MouseCommand) {
        if (!isPairedWithActiveDevice() || !supportsMouse) return
        val body = when (command) {
            is MouseCommand.Move -> JSONObject().put("dx", command.dx.toDouble()).put("dy", command.dy.toDouble())
            is MouseCommand.Click -> JSONObject().put(
                if (command.button == "right") "rightclick" else "singleclick",
                true
            )
            is MouseCommand.Scroll -> JSONObject()
                .put("scroll", true)
                .put("dx", 0)
                .put("dy", command.amount * 40.0)
        }
        sendPacketSafely(PACKET_MOUSEPAD_REQUEST, body)
    }

    /** Wysyla tekst na komputer, znak po znaku, opcjonalnie z modyfikatorami (ctrl, alt, shift, super). */
    fun sendText(text: String, modifiers: Set<String> = emptySet()) {
        var i = 0
        while (i < text.length) {
            val end = i + Character.charCount(text.codePointAt(i))
            when (val part = text.substring(i, end)) {
                "\n" -> sendSpecialKey(12, modifiers)
                "\t" -> sendSpecialKey(2, modifiers)
                "\r" -> Unit
                else -> sendKeyPacket(JSONObject().put("key", part), modifiers)
            }
            i = end
        }
    }

    /** Kody klawiszy specjalnych zgodne z protokolem KDE Connect. */
    fun sendSpecialKey(code: Int, modifiers: Set<String> = emptySet()) {
        sendKeyPacket(JSONObject().put("specialKey", code), modifiers)
    }

    private fun sendKeyPacket(body: JSONObject, modifiers: Set<String>) {
        if (!isPairedWithActiveDevice() || !supportsMouse) return
        modifiers.forEach { body.put(it, true) }
        sendPacketSafely(PACKET_MOUSEPAD_REQUEST, body)
    }

    @Volatile private var commandList: JSONObject? = null

    /** Uruchamia na komputerze polecenie o pasujacej nazwie. Wywolywac poza watkiem UI. */
    suspend fun runPowerCommand(sleep: Boolean): PowerResult {
        if (!isPairedWithActiveDevice()) return PowerResult.NOT_CONNECTED
        commandList = null
        sendPacketSafely("kdeconnect.runcommand.request", JSONObject().put("requestCommandList", true))
        var tries = 0
        while (commandList == null && tries++ < 20) kotlinx.coroutines.delay(100)
        val list = commandList ?: return PowerResult.NO_ANSWER
        val words = if (sleep) listOf("uśpij", "uspij", "suspend", "sleep")
        else listOf("wyłącz", "wylacz", "shutdown", "shut down", "power off", "poweroff")
        val key = list.keys().asSequence().firstOrNull { id ->
            val name = list.optJSONObject(id)?.optString("name").orEmpty().lowercase()
            words.any { it in name }
        }
        if (key == null) {
            // Jak w oficjalnej aplikacji: komputer otwiera okno konfiguracji polecen
            sendPacketSafely("kdeconnect.runcommand.request", JSONObject().put("setup", true))
            return PowerResult.SETUP
        }
        sendPacketSafely("kdeconnect.runcommand.request", JSONObject().put("key", key))
        return PowerResult.SENT
    }

    fun setVolume(sink: KdeAudioSink, volume: Int) {
        if (!isPairedWithActiveDevice() || !supportsVolume) return
        sendPacketSafely(
            PACKET_SYSTEMVOLUME_REQUEST,
            JSONObject().put("name", sink.name).put("volume", volume.coerceIn(0, sink.maxVolume))
        )
    }

    fun setMuted(sink: KdeAudioSink, muted: Boolean) {
        if (!isPairedWithActiveDevice() || !supportsVolume) return
        sendPacketSafely(
            PACKET_SYSTEMVOLUME_REQUEST,
            JSONObject().put("name", sink.name).put("muted", muted)
        )
    }

    private fun openKdeConnectServer(): ServerSocket {
        var port = MIN_PORT
        var lastError: IOException? = null
        while (port <= MAX_PORT) {
            try {
                return ServerSocket(port)
            } catch (error: IOException) {
                lastError = error
                port++
            }
        }
        throw IOException("No KDE Connect TCP port is available", lastError)
    }

    private fun registerDevice(tcpPort: Int) {
        val info = NsdServiceInfo().apply {
            serviceName = localDeviceId
            serviceType = SERVICE_TYPE
            port = tcpPort
            setAttribute("id", localDeviceId)
            setAttribute("name", localDeviceName)
            setAttribute("type", "phone")
            setAttribute("protocol", PROTOCOL_VERSION.toString())
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                Log.i(TAG, "Registered KDE Connect service ${serviceInfo.serviceName}")
            }

            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                setError("KDE Connect could not advertise this phone (error $errorCode).")
            }

            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {
                Log.i(TAG, "Unregistered KDE Connect service ${serviceInfo.serviceName}")
            }

            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                Log.w(TAG, "KDE Connect service unregister failed: $errorCode")
            }
        }
        registrationListener = listener
        nsdManager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
    }

    private fun discoverDevices() {
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit

            override fun onServiceFound(service: NsdServiceInfo) {
                val id = service.serviceName ?: return
                if (id == localDeviceId || !DEVICE_ID_PATTERN.matches(id)) return
                val name = service.attributes["name"]?.toString(Charsets.UTF_8)
                    ?.takeIf { it.isNotBlank() } ?: id
                synchronized(stateLock) {
                    devices[id] = KdeConnectDevice(id, name)
                    if (pendingResolves.none { it.serviceName == service.serviceName }) {
                        pendingResolves.addLast(service)
                    }
                    resolveNextLocked()
                }
                publishState()
            }

            override fun onServiceLost(service: NsdServiceInfo) {
                val id = service.serviceName ?: return
                synchronized(stateLock) { devices.remove(id) }
                publishState()
            }

            override fun onDiscoveryStopped(serviceType: String) = Unit

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                setError("KDE Connect discovery failed (error $errorCode).")
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                Log.w(TAG, "KDE Connect discovery stop failed: $errorCode")
            }
        }
        discoveryListener = listener
        try {
            nsdManager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (error: RuntimeException) {
            setError("Could not search for KDE Connect devices: ${error.message ?: error.javaClass.simpleName}")
        }
    }

    private fun resolveNextLocked() {
        if (resolving || pendingResolves.isEmpty() || !running) return
        val service = pendingResolves.removeFirst()
        resolving = true
        try {
            nsdManager.resolveService(service, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    synchronized(stateLock) {
                        resolving = false
                        resolveNextLocked()
                    }
                }

                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                    val id = serviceInfo.serviceName
                    val addresses = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        serviceInfo.hostAddresses
                    } else {
                        @Suppress("DEPRECATION")
                        listOfNotNull(serviceInfo.host)
                    }
                    val name = serviceInfo.attributes["name"]?.toString(Charsets.UTF_8)
                        ?.takeIf { it.isNotBlank() } ?: id
                    synchronized(stateLock) {
                        if (id != localDeviceId && DEVICE_ID_PATTERN.matches(id)) {
                            devices[id] = KdeConnectDevice(
                                id,
                                name,
                                addresses.firstOrNull()?.hostAddress.orEmpty(),
                                serviceInfo.port
                            )
                        }
                        resolving = false
                        resolveNextLocked()
                    }
                    postNetworkTask { sendUdpIdentity(addresses, serviceSocketPort()) }
                    publishState()
                }
            })
        } catch (error: RuntimeException) {
            resolving = false
            resolveNextLocked()
            Log.w(TAG, "Could not resolve KDE Connect service", error)
        }
    }

    private fun sendUdpIdentity(addresses: List<InetAddress>, tcpPort: Int) {
        if (addresses.isEmpty() || tcpPort !in MIN_PORT..MAX_PORT) return
        val bytes = packet(
            PACKET_IDENTITY,
            JSONObject()
                .put("deviceId", localDeviceId)
                .put("deviceName", localDeviceName)
                .put("protocolVersion", PROTOCOL_VERSION)
                .put("tcpPort", tcpPort)
        ).toByteArray(Charsets.UTF_8)
        try {
            DatagramSocket().use { socket ->
                socket.broadcast = true
                addresses.forEach { address ->
                    try {
                        socket.send(DatagramPacket(bytes, bytes.size, address, MIN_PORT))
                    } catch (error: IOException) {
                        Log.w(TAG, "Could not announce HostDeck to KDE Connect at $address", error)
                    }
                }
            }
        } catch (error: IOException) {
            Log.w(TAG, "Could not announce HostDeck to KDE Connect", error)
        }
    }

    private fun postNetworkTask(task: () -> Unit) {
        if (!running) return
        try {
            networkExecutor.execute {
                if (running) task()
            }
        } catch (error: RejectedExecutionException) {
            if (running) Log.w(TAG, "Could not queue KDE Connect network task", error)
        }
    }

    private fun serviceSocketPort(): Int = serverSocket?.localPort ?: -1

    private fun acceptConnections(listener: ServerSocket) {
        while (running && !listener.isClosed) {
            try {
                val socket = listener.accept()
                socket.tcpNoDelay = true
                socket.soTimeout = SOCKET_TIMEOUT_MS
                Thread({ handleConnection(socket) }, "hostdeck-kdeconnect-peer").start()
            } catch (error: IOException) {
                if (running) Log.w(TAG, "KDE Connect accept failed", error)
            }
        }
    }

    private fun handleConnection(rawSocket: Socket) {
        var secureSocket: SSLSocket? = null
        var connectionTransferred = false
        try {
            val initialIdentity = JSONObject(readLine(rawSocket.getInputStream()))
            if (initialIdentity.optString("type") != PACKET_IDENTITY) {
                throw IOException("KDE Connect peer did not send an identity packet")
            }
            val initialBody = initialIdentity.optJSONObject("body")
                ?: throw IOException("KDE Connect identity packet has no body")
            val peerId = initialBody.optString("deviceId")
            val peerName = initialBody.optString("deviceName").ifBlank { peerId }
            val peerVersion = initialBody.optInt("protocolVersion", 0)
            if (!DEVICE_ID_PATTERN.matches(peerId) || peerVersion < PROTOCOL_VERSION) {
                throw IOException("Unsupported KDE Connect device or protocol version")
            }
            val targetDeviceId = initialBody.optString("targetDeviceId")
            if (targetDeviceId.isNotBlank() && targetDeviceId != localDeviceId) {
                throw SSLPeerUnverifiedException("Connection was addressed to another device")
            }
            val targetProtocolVersion = initialBody.optInt("targetProtocolVersion", PROTOCOL_VERSION)
            if (targetProtocolVersion != PROTOCOL_VERSION) {
                throw IOException("KDE Connect peer requested an unsupported protocol version")
            }
            val pairedId = preferences.getString(KEY_PAIRED_DEVICE_ID, null)
            if (pairedId != null && pairedId != peerId) {
                throw SSLPeerUnverifiedException("Connection is not from the paired KDE Connect device")
            }

            val sslContext = createSslContext(peerId)
            secureSocket = sslContext.socketFactory.createSocket(
                rawSocket,
                rawSocket.inetAddress.hostAddress,
                rawSocket.port,
                true
            ) as SSLSocket
            secureSocket.useClientMode = true
            secureSocket.soTimeout = SOCKET_TIMEOUT_MS
            secureSocket.startHandshake()
            val peerCertificate = secureSocket.session.peerCertificates.firstOrNull() as? X509Certificate
                ?: throw SSLPeerUnverifiedException("KDE Connect peer did not provide a certificate")
            if (!certificateMatchesDevice(peerCertificate, peerId)) {
                throw SSLPeerUnverifiedException("KDE Connect certificate does not match the device identity")
            }

            sendPacketTo(secureSocket, identityPacket())
            val secureIdentity = JSONObject(readLine(secureSocket.inputStream))
            if (secureIdentity.optString("type") != PACKET_IDENTITY) {
                throw IOException("KDE Connect peer did not send a secure identity packet")
            }
            val identityBody = secureIdentity.optJSONObject("body")
                ?: throw IOException("KDE Connect secure identity packet has no body")
            if (identityBody.optString("deviceId") != peerId ||
                identityBody.optInt("protocolVersion", 0) != peerVersion
            ) {
                throw SSLPeerUnverifiedException("KDE Connect identity changed during the handshake")
            }
            if (peerVersion != PROTOCOL_VERSION) {
                throw IOException("KDE Connect protocol version $peerVersion is not supported")
            }

            val device = KdeConnectDevice(peerId, identityBody.optString("deviceName", peerName))
            val incoming = jsonStringSet(identityBody.optJSONArray("incomingCapabilities"))
            synchronized(stateLock) {
                activeSocket?.closeQuietly()
                activeSocket = secureSocket
                activeDevice = device
                activeCertificate = peerCertificate
                supportsMouse = "kdeconnect.mousepad.request" in incoming
                supportsVolume = "kdeconnect.systemvolume.request" in incoming
                currentSinks = emptyList()
                errorMessage = null
            }
            secureSocket.soTimeout = 0
            val connectedSocket = secureSocket
            secureSocket = null
            connectionTransferred = true
            publishState()
            if (supportsVolume) {
                sendPacketSafely(
                    PACKET_SYSTEMVOLUME_REQUEST,
                    JSONObject().put("requestSinks", true)
                )
            }
            readPackets(connectedSocket, peerId, peerCertificate)
        } catch (error: Exception) {
            Log.w(TAG, "KDE Connect connection failed", error)
            if (running) setError(error.message ?: "KDE Connect connection failed")
        } finally {
            secureSocket?.closeQuietly()
            if (!connectionTransferred) rawSocket.closeQuietly()
        }
    }

    private fun readPackets(socket: SSLSocket, peerId: String, certificate: X509Certificate) {
        try {
            while (running && !socket.isClosed) {
                val json = JSONObject(readLine(socket.inputStream))
                val type = json.optString("type")
                val body = json.optJSONObject("body") ?: JSONObject()
                when (type) {
                    PACKET_PAIR -> handlePairPacket(body, peerId, certificate)
                    PACKET_SYSTEMVOLUME -> handleVolumePacket(body)
                    "kdeconnect.runcommand" -> runCatching { commandList = JSONObject(body.getString("commandList")) }
                }
            }
        } catch (error: Exception) {
            if (running) Log.i(TAG, "KDE Connect peer disconnected: ${error.message}")
        } finally {
            synchronized(stateLock) {
                if (activeSocket === socket) {
                    activeSocket = null
                    activeDevice = null
                    activeCertificate = null
                    currentSinks = emptyList()
                    supportsMouse = false
                    supportsVolume = false
                    waitingForPairing = false
                    pairingRequestedFor = null
                    incomingPairRequest = false
                    verificationKey = null
                }
            }
            socket.closeQuietly()
            publishState()
        }
    }

    private fun handlePairPacket(body: JSONObject, peerId: String, certificate: X509Certificate) {
        if (!body.has("pair")) return
        val pair = body.optBoolean("pair")
        if (!pair) {
            val isCurrentPairing = pairingRequestedFor == peerId
            if (preferences.getString(KEY_PAIRED_DEVICE_ID, null) == peerId) {
                preferences.edit()
                    .remove(KEY_PAIRED_DEVICE_ID)
                    .remove(KEY_PAIRED_DEVICE_NAME)
                    .remove(KEY_PAIRED_CERTIFICATE)
                    .apply()
                updateBackgroundLocks()
            }
            pairingRequestedFor = null
            waitingForPairing = false
            incomingPairRequest = false
            verificationKey = null
            if (isCurrentPairing) {
                errorMessage = "KDE Connect pairing was declined."
            }
        } else if (pairingRequestedFor == peerId) {
            val device = activeDevice ?: return
            saveTrustedDevice(device, certificate)
            pairingRequestedFor = null
            waitingForPairing = false
            incomingPairRequest = false
            verificationKey = null
            errorMessage = null
        } else if (preferences.getString(KEY_PAIRED_DEVICE_ID, null) != peerId) {
            incomingPairRequest = true
            val timestamp = body.optLong("timestamp", -1L)
            verificationKey = if (timestamp > 0) createVerificationKey(timestamp) else null
            if (verificationKey == null) {
                Log.w(TAG, "Incoming KDE Connect pairing request has no verification key")
            }
        }
        publishState()
    }

    private fun handleVolumePacket(body: JSONObject) {
        val sinkList = body.optJSONArray("sinkList")
        if (sinkList != null) {
            val sinks = buildList {
                for (index in 0 until sinkList.length()) {
                    val sink = sinkList.optJSONObject(index) ?: continue
                    val max = sink.optDouble("maxVolume", 100.0).toInt().coerceAtLeast(1)
                    add(
                        KdeAudioSink(
                            name = sink.optString("name"),
                            description = sink.optString("description", sink.optString("name")),
                            volume = sink.optDouble("volume", 0.0).toInt().coerceIn(0, max),
                            maxVolume = max,
                            muted = sink.optBoolean("muted"),
                            isDefault = sink.optBoolean("enabled")
                        )
                    )
                }
            }
            synchronized(stateLock) { currentSinks = sinks }
        } else {
            val name = body.optString("name")
            synchronized(stateLock) {
                currentSinks = currentSinks.map { sink ->
                    if (sink.name != name) sink else sink.copy(
                        volume = if (body.has("volume")) body.optDouble("volume").toInt().coerceIn(0, sink.maxVolume) else sink.volume,
                        muted = if (body.has("muted")) body.optBoolean("muted") else sink.muted,
                        isDefault = if (body.has("enabled")) body.optBoolean("enabled") else sink.isDefault
                    )
                }
            }
        }
        publishState()
    }

    private fun identityPacket(): String {
        val incoming = JSONArray()
            .put("kdeconnect.systemvolume")
            .put("kdeconnect.mousepad.keyboardstate")
            .put("kdeconnect.runcommand")
        val outgoing = JSONArray()
            .put("kdeconnect.mousepad.request")
            .put("kdeconnect.systemvolume.request")
            .put("kdeconnect.runcommand.request")
        return packet(
            PACKET_IDENTITY,
            JSONObject()
                .put("deviceId", localDeviceId)
                .put("deviceName", localDeviceName)
                .put("deviceType", "phone")
                .put("protocolVersion", PROTOCOL_VERSION)
                .put("incomingCapabilities", incoming)
                .put("outgoingCapabilities", outgoing)
        )
    }

    private fun sendPacket(type: String, body: JSONObject) {
        val socket = activeSocket ?: throw IOException("KDE Connect is not connected")
        if (socket.isClosed) throw IOException("KDE Connect connection is closed")
        if (!socket.tcpNoDelay) socket.tcpNoDelay = true
        synchronized(socket) {
            socket.outputStream.write(packet(type, body).toByteArray(Charsets.UTF_8))
            socket.outputStream.flush()
        }
    }

    private fun sendPacketSafely(type: String, body: JSONObject) {
        try {
            sendPacket(type, body)
        } catch (error: Exception) {
            setError("Could not send KDE Connect command: ${error.message ?: "connection lost"}")
        }
    }

    private fun sendPacketTo(socket: Socket, content: String) {
        socket.outputStream.write(content.toByteArray(Charsets.UTF_8))
        socket.outputStream.flush()
    }

    private fun saveTrustedDevice(device: KdeConnectDevice, certificate: X509Certificate) {
        preferences.edit()
            .putString(KEY_PAIRED_DEVICE_ID, device.id)
            .putString(KEY_PAIRED_DEVICE_NAME, device.name)
            .putString(KEY_PAIRED_CERTIFICATE, Base64.encodeToString(certificate.encoded, Base64.NO_WRAP))
            .apply()
        updateBackgroundLocks()
    }

    private fun createVerificationKey(timestamp: Long): String? {
        val remoteKey = activeCertificate?.publicKey?.encoded ?: return null
        return try {
            val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
            val localKey = keyStore.getCertificate(KEY_LOCAL_CERTIFICATE)?.publicKey?.encoded ?: return null
            val orderedKeys = if (compareUnsigned(remoteKey, localKey) < 0) {
                localKey + remoteKey
            } else {
                remoteKey + localKey
            }
            val hash = MessageDigest.getInstance("SHA-256")
                .digest(orderedKeys + timestamp.toString().toByteArray(Charsets.UTF_8))
            hash.take(4).joinToString("") {
                (it.toInt() and 0xff).toString(16).padStart(2, '0')
            }.uppercase()
        } catch (error: Exception) {
            Log.e(TAG, "Could not calculate KDE Connect pairing verification key", error)
            null
        }
    }

    private fun compareUnsigned(first: ByteArray, second: ByteArray): Int {
        for (index in 0 until minOf(first.size, second.size)) {
            val result = (first[index].toInt() and 0xff).compareTo(second[index].toInt() and 0xff)
            if (result != 0) return result
        }
        return first.size.compareTo(second.size)
    }

    private fun isPairedWithActiveDevice(): Boolean {
        val peerId = activeDevice?.id ?: return false
        return preferences.getString(KEY_PAIRED_DEVICE_ID, null) == peerId
    }

    private fun createSslContext(peerId: String): SSLContext {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        val localCertificate = keyStore.getCertificate(KEY_LOCAL_CERTIFICATE) as? X509Certificate
            ?: throw SSLPeerUnverifiedException("HostDeck certificate is missing")
        val localPrivateKey = keyStore.getKey(KEY_LOCAL_CERTIFICATE, null) as? PrivateKey
            ?: throw SSLPeerUnverifiedException("HostDeck private key is missing")
        val localAlias = KEY_LOCAL_CERTIFICATE
        val keyManager = object : X509KeyManager {
            private fun supportsKeyType(keyType: String): Boolean =
                keyType.equals(localCertificate.publicKey.algorithm, ignoreCase = true) ||
                    (localCertificate.publicKey.algorithm == "EC" && keyType.equals("ECDSA", ignoreCase = true))

            private fun acceptsIssuer(issuers: Array<out Principal>?): Boolean =
                issuers.isNullOrEmpty() || issuers.any {
                    it == localCertificate.issuerX500Principal ||
                        it == localCertificate.subjectX500Principal
                }

            override fun chooseClientAlias(
                keyType: Array<out String>?,
                issuers: Array<out Principal>?,
                socket: Socket?
            ): String? {
                val alias = if (keyType?.any(::supportsKeyType) == true && acceptsIssuer(issuers)) {
                    localAlias
                } else {
                    null
                }
                Log.d(TAG, "TLS client certificate requested; types=${keyType?.contentToString()}, selected=${alias != null}")
                return alias
            }

            override fun getClientAliases(
                keyType: String?,
                issuers: Array<out Principal>?
            ): Array<String>? =
                if (keyType != null && supportsKeyType(keyType) && acceptsIssuer(issuers)) {
                    arrayOf(localAlias)
                } else {
                    null
                }

            override fun getCertificateChain(alias: String?): Array<X509Certificate>? {
                val chain = if (alias == localAlias) arrayOf(localCertificate) else null
                Log.d(TAG, "TLS requested client certificate chain; available=${chain != null}")
                return chain
            }

            override fun getPrivateKey(alias: String?): PrivateKey? {
                val key = if (alias == localAlias) localPrivateKey else null
                Log.d(TAG, "TLS requested client private key; available=${key != null}, algorithm=${key?.algorithm}")
                return key
            }

            override fun chooseServerAlias(
                keyType: String?,
                issuers: Array<out Principal>?,
                socket: Socket?
            ): String? = null

            override fun getServerAliases(
                keyType: String?,
                issuers: Array<out Principal>?
            ): Array<String>? = null
        }
        val pinnedCertificate = loadPinnedCertificate(peerId)
        if (preferences.getString(KEY_PAIRED_DEVICE_ID, null) == peerId && pinnedCertificate == null) {
            throw SSLPeerUnverifiedException("Saved KDE Connect certificate is missing or invalid")
        }
        val trustManager = object : X509TrustManager {
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()

            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                verifyPinnedCertificate(chain, pinnedCertificate)
            }

            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                verifyPinnedCertificate(chain, pinnedCertificate)
            }
        }
        return SSLContext.getInstance("TLSv1.2").apply {
            init(arrayOf(keyManager), arrayOf(trustManager), SecureRandom())
        }
    }

    private fun verifyPinnedCertificate(
        chain: Array<out X509Certificate>?,
        pinnedCertificate: X509Certificate?
    ) {
        val certificate = chain?.firstOrNull()
            ?: throw SSLPeerUnverifiedException("KDE Connect peer did not provide a certificate")
        if (pinnedCertificate != null && !certificate.encoded.contentEquals(pinnedCertificate.encoded)) {
            throw SSLPeerUnverifiedException("KDE Connect certificate changed; pairing is no longer trusted")
        }
    }

    private fun loadPinnedCertificate(peerId: String): X509Certificate? {
        if (preferences.getString(KEY_PAIRED_DEVICE_ID, null) != peerId) return null
        val encoded = preferences.getString(KEY_PAIRED_CERTIFICATE, null) ?: return null
        return try {
            val der = Base64.decode(encoded, Base64.DEFAULT)
            CertificateFactory.getInstance("X.509")
                .generateCertificate(ByteArrayInputStream(der)) as X509Certificate
        } catch (error: Exception) {
            Log.e(TAG, "Saved KDE Connect certificate is invalid", error)
            null
        }
    }

    private fun ensureDeviceCertificate() {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        if (keyStore.containsAlias(KEY_LOCAL_CERTIFICATE)) {
            val certificate = keyStore.getCertificate(KEY_LOCAL_CERTIFICATE) as? X509Certificate
            if (
                certificate != null &&
                certificate.publicKey.algorithm == KeyProperties.KEY_ALGORITHM_EC &&
                certificateMatchesDevice(certificate, localDeviceId)
            ) return
            keyStore.deleteEntry(KEY_LOCAL_CERTIFICATE)
        }
        val keyPairGenerator = KeyPairGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_EC,
            ANDROID_KEY_STORE
        )
        val now = System.currentTimeMillis()
        keyPairGenerator.initialize(
            KeyGenParameterSpec.Builder(
                KEY_LOCAL_CERTIFICATE,
                KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
            )
                .setCertificateSubject(X500Principal("CN=$localDeviceId,O=HostDeck"))
                .setCertificateSerialNumber(BigInteger.ONE)
                .setCertificateNotBefore(Date(now - CERTIFICATE_MARGIN_MS))
                .setCertificateNotAfter(Date(now + CERTIFICATE_LIFETIME_MS))
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_NONE)
                .build()
        )
        keyPairGenerator.generateKeyPair()
    }

    private fun certificateMatchesDevice(certificate: X509Certificate, deviceId: String): Boolean {
        val names = certificate.subjectX500Principal.name
            .split(',')
            .map { it.trim() }
        return names.any { it.equals("CN=$deviceId", ignoreCase = true) }
    }

    private fun getOrCreateDeviceId(): String {
        val saved = preferences.getString(KEY_LOCAL_DEVICE_ID, null)
        if (saved != null && DEVICE_ID_PATTERN.matches(saved)) return saved
        val newId = UUID.randomUUID().toString().replace("-", "")
        preferences.edit().putString(KEY_LOCAL_DEVICE_ID, newId).apply()
        return newId
    }

    private fun readLine(input: InputStream): String {
        val bytes = ByteArrayOutputStream()
        while (bytes.size() <= MAX_PACKET_BYTES) {
            val value = input.read()
            if (value == -1) throw IOException("KDE Connect closed the connection")
            if (value == '\n'.code) return bytes.toByteArray().toString(Charsets.UTF_8)
            bytes.write(value)
        }
        throw IOException("KDE Connect packet exceeded the size limit")
    }

    private fun jsonStringSet(array: JSONArray?): Set<String> {
        if (array == null) return emptySet()
        return buildSet {
            for (index in 0 until array.length()) {
                array.optString(index).takeIf { it.isNotBlank() }?.let(::add)
            }
        }
    }

    private fun packet(type: String, body: JSONObject): String =
        JSONObject()
            .put("id", System.currentTimeMillis())
            .put("type", type)
            .put("body", body)
            .toString() + "\n"

    private fun setError(message: String) {
        errorMessage = message
        publishState()
    }

    private fun publishState() {
        val snapshot = synchronized(stateLock) {
            KdeConnectState(
                devices = devices.values.toList(),
                connectedDeviceId = activeDevice?.id,
                connectedDeviceName = activeDevice?.name,
                pairedDeviceId = preferences.getString(KEY_PAIRED_DEVICE_ID, null),
                pairedDeviceName = preferences.getString(KEY_PAIRED_DEVICE_NAME, null),
                waitingForPairing = waitingForPairing,
                incomingPairRequest = incomingPairRequest,
                verificationKey = verificationKey,
                sinks = currentSinks,
                supportsMouse = supportsMouse,
                supportsVolume = supportsVolume,
                error = errorMessage
            )
        }
        mainHandler.post { onStateChanged(snapshot) }
    }

    private fun Socket.closeQuietly() {
        try {
            close()
        } catch (_: Exception) {
        }
    }

    private fun ServerSocket.closeQuietly() {
        try {
            close()
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val TAG = "HostDeckKdeConnect"
        private const val PREFERENCES = "hostdeck_kdeconnect"
        private const val KEY_LOCAL_DEVICE_ID = "device_id"
        private const val KEY_PAIRED_DEVICE_ID = "paired_device_id"
        private const val KEY_PAIRED_DEVICE_NAME = "paired_device_name"
        private const val KEY_PAIRED_CERTIFICATE = "paired_certificate"
        private const val KEY_LOCAL_CERTIFICATE = "hostdeck_kdeconnect_identity_v2"
        private const val ANDROID_KEY_STORE = "AndroidKeyStore"
        private const val SERVICE_TYPE = "_kdeconnect._udp"
        private const val PROTOCOL_VERSION = 8
        private const val MIN_PORT = 1716
        private const val MAX_PORT = 1764
        private const val SOCKET_TIMEOUT_MS = 15_000
        private const val ANNOUNCE_INTERVAL_MS = 10_000L
        private const val MAX_PACKET_BYTES = 512 * 1024
        private const val CERTIFICATE_MARGIN_MS = 365L * 24 * 60 * 60 * 1000
        private const val CERTIFICATE_LIFETIME_MS = 3650L * 24 * 60 * 60 * 1000
        private const val PACKET_IDENTITY = "kdeconnect.identity"
        private const val PACKET_PAIR = "kdeconnect.pair"
        private const val PACKET_MOUSEPAD_REQUEST = "kdeconnect.mousepad.request"
        private const val PACKET_SYSTEMVOLUME = "kdeconnect.systemvolume"
        private const val PACKET_SYSTEMVOLUME_REQUEST = "kdeconnect.systemvolume.request"
        private val DEVICE_ID_PATTERN = Regex("^[a-zA-Z0-9_-]{32,38}$")
    }
}

enum class PowerResult { SENT, SETUP, NO_ANSWER, NOT_CONNECTED }
