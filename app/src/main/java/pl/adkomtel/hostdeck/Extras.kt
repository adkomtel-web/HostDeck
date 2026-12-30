package pl.adkomtel.hostdeck

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*

import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.NetworkInterface

/** Nowe napisy: polski albo angielski dla pozostalych jezykow. */
fun tx(strings: UiStrings, pl: String, en: String): String =
    if (strings == stringsFor(AppLanguage.PL)) pl else en

@Composable
fun KdeKeyboardPanel(client: KdeConnectClient, strings: UiStrings) {
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var modifiers by remember { mutableStateOf(emptySet<String>()) }
    // Jeden watek zachowuje kolejnosc klawiszy
    val io = remember { Dispatchers.IO.limitedParallelism(1) }

    fun key(code: Int) {
        val active = modifiers
        scope.launch(io) { client.sendSpecialKey(code, active) }
    }

    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text(tx(strings, "Tekst do wpisania", "Text to type")) },
            modifier = Modifier.fillMaxWidth()
        )
        Button(shape = buttonShapeNow(), 
            enabled = text.isNotEmpty(),
            onClick = {
                val value = text
                val active = modifiers
                text = ""
                scope.launch(io) { client.sendText(value, active) }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text(tx(strings, "Wyślij", "Send")) }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            listOf("ctrl" to "Ctrl", "alt" to "Alt", "shift" to "Shift", "super" to "Super").forEach { (id, label) ->
                FilterChip(shape = buttonShapeNow(), 
                    selected = id in modifiers,
                    onClick = { modifiers = if (id in modifiers) modifiers - id else modifiers + id },
                    label = { Text(label) }
                )
            }
        }

        val rows = listOf(
            listOf("Esc" to 14, "Tab" to 2, "⌫" to 1, "Del" to 13),
            listOf("Home" to 10, "↑" to 5, "End" to 11, "PgUp" to 8),
            listOf("←" to 4, "↓" to 7, "→" to 6, "PgDn" to 9),
            listOf("Enter" to 12),
            (1..4).map { "F$it" to 20 + it },
            (5..8).map { "F$it" to 20 + it },
            (9..12).map { "F$it" to 20 + it }
        )
        rows.forEach { row ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { (label, code) ->
                    FilledTonalButton(shape = buttonShapeNow(), 
                        onClick = { key(code) },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(2.dp)
                    ) { Text(label, maxLines = 1) }
                }
            }
        }
    }
}

private fun parseMac(value: String): ByteArray? {
    val hex = value.filter { it != ':' && it != '-' && !it.isWhitespace() }
    if (hex.length != 12 || hex.any { Character.digit(it, 16) < 0 }) return null
    return ByteArray(6) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}

private suspend fun sendWakeOnLan(mac: ByteArray): Boolean = withContext(Dispatchers.IO) {
    try {
        val data = ByteArray(102) { if (it < 6) 0xFF.toByte() else mac[(it - 6) % 6] }
        val targets = mutableSetOf(InetAddress.getByName("255.255.255.255"))
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { it.isUp && !it.isLoopback }
            .forEach { nif -> nif.interfaceAddresses.mapNotNullTo(targets) { it.broadcast } }
        var sent = false
        DatagramSocket().use { socket ->
            socket.broadcast = true
            targets.forEach { address ->
                runCatching { socket.send(DatagramPacket(data, data.size, address, 9)) }.onSuccess { sent = true }
            }
        }
        sent
    } catch (e: Exception) {
        false
    }
}

/** Zapytanie NetBIOS o adres MAC. Odpowiada Windows; Samba zwraca same zera. */
private suspend fun fetchMac(host: String): String? = withContext(Dispatchers.IO) {
    runCatching {
        val query = ByteArray(50)
        query[5] = 1
        query[12] = 32
        "CKAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA".toByteArray().copyInto(query, 13)
        query[47] = 0x21
        query[49] = 1
        DatagramSocket().use { socket ->
            socket.soTimeout = 2000
            socket.send(DatagramPacket(query, query.size, InetAddress.getByName(host), 137))
            val reply = DatagramPacket(ByteArray(1024), 1024)
            socket.receive(reply)
            val data = reply.data
            val start = 57 + (data[56].toInt() and 0xFF) * 18
            if (start + 6 > reply.length) return@use null
            val mac = data.copyOfRange(start, start + 6)
            if (mac.all { it.toInt() == 0 }) null else mac.joinToString(":") { "%02X".format(it) }
        }
    }.getOrNull()
}

@Composable
fun WakeOnLanSection(strings: UiStrings, palette: AppPalette, onHaptic: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("kodi_pro_prefs", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    var mac by remember { mutableStateOf(prefs.getString("wol_mac", "").orEmpty()) }
    var status by remember { mutableStateOf("") }

    fun update(value: String) {
        mac = value
        prefs.edit().putString("wol_mac", value).apply()
    }

    val host = prefs.getString("wol_host", "").orEmpty()

    // Zapamietaj adres MAC, poki urzadzenie jest wlaczone
    LaunchedEffect(host) {
        if (mac.isBlank() && host.isNotBlank()) fetchMac(host)?.let(::update)
    }

    Text("Wake on LAN", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = palette.textPrimary)
    OutlinedTextField(
        value = mac,
        onValueChange = { update(it) },
        label = { Text(tx(strings, "Adres MAC (AA:BB:CC:DD:EE:FF)", "MAC address (AA:BB:CC:DD:EE:FF)")) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(shape = buttonShapeNow(), 
            enabled = host.isNotBlank(),
            onClick = {
                scope.launch {
                    val found = fetchMac(host)
                    if (found != null) update(found)
                    else status = tx(strings, "Urządzenie nie podało adresu, wpisz go ręcznie", "The device gave no address, enter it manually")
                }
            },
            modifier = Modifier.weight(1f).height(76.dp)
        ) { Text(tx(strings, "Pobierz z urządzenia", "Get from device")) }
        Button(shape = buttonShapeNow(), 
            enabled = parseMac(mac) != null,
            onClick = {
                onHaptic()
                val bytes = parseMac(mac) ?: return@Button
                scope.launch {
                    status = if (sendWakeOnLan(bytes)) tx(strings, "Wysłano pakiet budzenia", "Wake packet sent")
                    else tx(strings, "Błąd wysyłania", "Sending failed")
                }
            },
            modifier = Modifier.weight(1f).height(76.dp)
        ) { Text(tx(strings, "Obudź", "Wake")) }
    }
    if (status.isNotEmpty()) Text(status, color = palette.textSecondary)
}

/** Uspienie i wylaczenie laptopa przez polecenie KDE Connect. */
@Composable
fun PowerRow(kodi: KodiClient?, kde: KdeConnectClient, deviceName: String?, strings: UiStrings, palette: AppPalette, onHaptic: () -> Unit) {
    val scope = rememberCoroutineScope()
    val prefs = LocalContext.current.getSharedPreferences("kodi_pro_prefs", Context.MODE_PRIVATE)
    var pending by remember { mutableStateOf<Boolean?>(null) } // true = uspienie
    var status by remember { mutableStateOf("") }
    val sleepTitle = tx(strings, "Uśpij system", "Suspend system")

    fun viaKde(sleep: Boolean) {
        pending = null
        scope.launch {
            // Kodi na tym samym komputerze: dziala bez konfiguracji, jak w 1.0.0
            val host = prefs.getString("wol_host", "").orEmpty()
            if (kodi != null && host.isNotEmpty() && prefs.getString("ip", "").orEmpty().trim() == host) {
                val reply = if (sleep) kodi.suspendSystem() else kodi.shutdownSystem()
                if (reply != null && !reply.has("error")) {
                    status = tx(strings, "Wysłano do urządzenia", "Sent to the device")
                    return@launch
                }
            }
            status = when (withContext(Dispatchers.IO) { kde.runPowerCommand(sleep) }) {
                PowerResult.SENT -> tx(strings, "Wysłano do urządzenia", "Sent to the device")
                PowerResult.SETUP -> tx(
                    strings,
                    "Na komputerze otwiera się konfiguracja poleceń. Dodaj polecenie o nazwie „" + (if (sleep) "Uśpij" else "Wyłącz") + "” i naciśnij przycisk ponownie",
                    "The command setup is opening on the computer. Add a command named “" + (if (sleep) "Suspend" else "Shutdown") + "” and press the button again"
                )
                PowerResult.NO_ANSWER -> tx(strings, "Brak odpowiedzi. Włącz na komputerze wtyczkę „Uruchamianie poleceń”", "No answer. Enable the “Run commands” plugin on the computer")
                PowerResult.NOT_CONNECTED -> tx(strings, "Brak połączenia. Sparuj urządzenie na ekranie Mysz", "Not connected. Pair the device on the Mouse screen")
            }
        }
    }

    Text("${deviceName ?: tx(strings, "Sparowane urządzenie", "Paired device")} (KDE Connect)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = palette.accent)

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ActionTile(sleepTitle, Icons.Default.Bedtime, Modifier.weight(1f), palette = palette) {
            onHaptic(); pending = true
        }
        ActionTile(strings.shutdownSystem, Icons.Default.PowerSettingsNew, Modifier.weight(1f), danger = true, palette = palette) {
            onHaptic(); pending = false
        }
    }
    if (status.isNotEmpty()) Text(status, color = palette.textSecondary)

    pending?.let { sleep ->
        AlertDialog(
            shape = panelShape(),
            onDismissRequest = { pending = null },
            title = { Text(if (sleep) sleepTitle else strings.shutdownSystem, color = palette.accent) },
            confirmButton = {
                TextButton(shape = buttonShapeNow(), onClick = { viaKde(sleep) }) { Text("OK") }
            },
            dismissButton = {
                TextButton(shape = buttonShapeNow(), onClick = { pending = null }) { Text(strings.cancel) }
            }
        )
    }
}
