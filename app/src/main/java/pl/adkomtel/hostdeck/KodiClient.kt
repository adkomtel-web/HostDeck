package pl.adkomtel.hostdeck

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class KodiClient(
    private val host: String,
    private val port: Int = 8080,
    private val username: String = "kodi",
    private val password: String = ""
) {
    /** Powod ostatniego niepowodzenia, do czytelnych komunikatow. */
    @Volatile var lastError: KodiError = KodiError.NONE
        private set

    companion object {
        private val sharedClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(2500, TimeUnit.MILLISECONDS)
                .readTimeout(3500, TimeUnit.MILLISECONDS)
                .build()
        }
    }

    private val client = sharedClient

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val url = "http://$host:$port/jsonrpc"

    suspend fun sendCommand(method: String, params: JSONObject? = null): JSONObject? = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject().apply {
                put("jsonrpc", "2.0")
                put("method", method)
                put("id", 1)
                if (params != null) put("params", params)
            }

            val requestBuilder = Request.Builder()
                .url(url)
                .post(payload.toString().toRequestBody(jsonMediaType))

            if (password.isNotEmpty()) {
                val credential = Credentials.basic(username, password)
                requestBuilder.header("Authorization", credential)
            }

            client.newCall(requestBuilder.build()).execute().use { response ->
                if (response.code == 401) {
                    lastError = KodiError.AUTH
                    return@withContext null
                }
                val body = response.body?.string() ?: return@withContext null
                lastError = KodiError.NONE
                return@withContext JSONObject(body)
            }
        } catch (e: Exception) {
            lastError = KodiError.NETWORK
            return@withContext null
        }
    }

    private val slowClient by lazy { sharedClient.newBuilder().readTimeout(20, TimeUnit.SECONDS).build() }

    /** Zapytanie z dluzszym limitem czasu, dla duzych bibliotek. Zwraca null przy bledzie. */
    suspend fun query(method: String, params: JSONObject = JSONObject()): JSONObject? = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject().put("jsonrpc", "2.0").put("method", method).put("id", 1).put("params", params)
            val request = Request.Builder().url(url).post(payload.toString().toRequestBody(jsonMediaType))
            if (password.isNotEmpty()) request.header("Authorization", Credentials.basic(username, password))
            slowClient.newCall(request.build()).execute().use { response ->
                if (response.code == 401) {
                    lastError = KodiError.AUTH
                    null
                } else {
                    val json = JSONObject(response.body.string())
                    lastError = if (json.has("error")) KodiError.REJECTED else KodiError.NONE
                    json.optJSONObject("result")
                }
            }
        } catch (e: Exception) {
            lastError = KodiError.NETWORK
            null
        }
    }

    suspend fun ping(): Boolean {
        val res = sendCommand("JSONRPC.Ping")
        return res?.optString("result")?.equals("pong", ignoreCase = true) == true
    }

    suspend fun getConnectedDeviceName(): String? {
        val infoRes = sendCommand(
            "XBMC.GetInfoLabels",
            JSONObject().put("labels", JSONArray(listOf("System.FriendlyName")))
        )?.optJSONObject("result")
        val friendly = infoRes?.optString("System.FriendlyName").orEmpty().trim()
        if (friendly.isNotEmpty()) return friendly

        val appRes = sendCommand(
            "Application.GetProperties",
            JSONObject().put("properties", JSONArray(listOf("name")))
        )?.optJSONObject("result")
        val appName = appRes?.optString("name").orEmpty().trim()
        return appName.ifEmpty { null }
    }

    // --- NAWIGACJA PODSTAWOWA ---
    suspend fun up() = sendCommand("Input.Up")
    suspend fun down() = sendCommand("Input.Down")
    suspend fun left() = sendCommand("Input.Left")
    suspend fun right() = sendCommand("Input.Right")
    suspend fun select() = sendCommand("Input.Select")
    suspend fun back() = sendCommand("Input.Back")
    suspend fun home() = sendCommand("Input.Home")
    suspend fun info() = sendCommand("Input.Info")
    suspend fun contextMenu() = sendCommand("Input.ContextMenu")
    suspend fun showOSD() = sendCommand("Input.ShowOSD")
    suspend fun showCodec() = sendCommand("Input.ExecuteAction", JSONObject().put("action", "codecinfo"))

    // --- ODTWARZACZ, NAPISY, SCIEZKI AUDIO ---
    suspend fun getActivePlayerId(): Int {
        val res = sendCommand("Player.GetActivePlayers")
        val arr = res?.optJSONArray("result") ?: return 1
        return if (arr.length() > 0) arr.getJSONObject(0).optInt("playerid", 1) else 1
    }

    suspend fun playPause() {
        val pid = getActivePlayerId()
        sendCommand("Player.PlayPause", JSONObject().put("playerid", pid))
    }

    suspend fun stop() {
        val pid = getActivePlayerId()
        sendCommand("Player.Stop", JSONObject().put("playerid", pid))
    }

    suspend fun nextTrack() {
        val pid = getActivePlayerId()
        sendCommand("Player.GoTo", JSONObject().put("playerid", pid).put("to", "next"))
    }

    suspend fun prevTrack() {
        val pid = getActivePlayerId()
        sendCommand("Player.GoTo", JSONObject().put("playerid", pid).put("to", "previous"))
    }

    suspend fun seekPercentage(percent: Float) {
        val pid = getActivePlayerId()
        val params = JSONObject().apply {
            put("playerid", pid)
            put("value", JSONObject().put("percentage", percent.coerceIn(0f, 100f)))
        }
        sendCommand("Player.Seek", params)
    }

    suspend fun seekStep(step: String) {
        val pid = getActivePlayerId()
        val params = JSONObject().apply {
            put("playerid", pid)
            put("value", JSONObject().put("step", step))
        }
        sendCommand("Player.Seek", params)
    }

    suspend fun nextSubtitle() {
        val pid = getActivePlayerId()
        sendCommand("Player.SetSubtitle", JSONObject().put("playerid", pid).put("subtitle", "next").put("enable", true))
    }

    suspend fun toggleSubtitles() {
        sendCommand("Input.ExecuteAction", JSONObject().put("action", "showsubtitles"))
    }

    suspend fun nextAudioStream() {
        val pid = getActivePlayerId()
        sendCommand("Player.SetAudioStream", JSONObject().put("playerid", pid).put("stream", "next"))
    }

    // --- GLOSNOSC I SYSTEM ---
    suspend fun setVolume(volume: Int) {
        sendCommand("Application.SetVolume", JSONObject().put("volume", volume.coerceIn(0, 100)))
    }

    suspend fun volumeUp() {
        sendCommand("Application.SetVolume", JSONObject().put("volume", "increment"))
    }

    suspend fun volumeDown() {
        sendCommand("Application.SetVolume", JSONObject().put("volume", "decrement"))
    }

    suspend fun mute() {
        sendCommand("Application.SetMute", JSONObject().put("mute", "toggle"))
    }

    suspend fun sendText(text: String, done: Boolean = true) {
        val params = JSONObject().apply {
            put("text", text)
            put("done", done)
        }
        sendCommand("Input.SendText", params)
    }

    suspend fun scanVideoLibrary() = sendCommand("VideoLibrary.Scan")
    suspend fun cleanVideoLibrary() = sendCommand("VideoLibrary.Clean")
    suspend fun scanAllLibraries() {
        scanVideoLibrary()
        sendCommand("AudioLibrary.Scan")
    }
    suspend fun cleanAllLibraries() {
        cleanVideoLibrary()
        sendCommand("AudioLibrary.Clean")
    }
    suspend fun rebootSystem() = sendCommand("System.Reboot")
    suspend fun suspendSystem() = sendCommand("System.Suspend")
    suspend fun shutdownSystem() = sendCommand("System.Shutdown")
    suspend fun quitKodi() = sendCommand("Application.Quit")

    // --- STATUS TERAZ ODTWARZANE (NOW PLAYING) ---
    suspend fun getNowPlaying(defaultTitle: String = "Nic nie jest odtwarzane"): NowPlayingState {
        val (appRes, playersRes) = coroutineScope {
            val app = async {
                sendCommand(
                    "Application.GetProperties",
                    JSONObject().put("properties", JSONArray(listOf("volume", "muted")))
                )
            }
            val players = async { sendCommand("Player.GetActivePlayers") }
            app.await() to players.await()
        }
        val appProps = appRes?.optJSONObject("result")

        val volume = appProps?.optInt("volume", 100) ?: 100
        val isMuted = appProps?.optBoolean("muted", false) ?: false

        val players = playersRes?.optJSONArray("result")
        if (players == null || players.length() == 0) {
            return NowPlayingState(isActive = false, title = defaultTitle, volume = volume, isMuted = isMuted)
        }

        val playerId = players.getJSONObject(0).optInt("playerid", 1)

        val (itemRes, propsRes) = coroutineScope {
            val item = async {
                sendCommand(
                    "Player.GetItem",
                    JSONObject().apply {
                        put("playerid", playerId)
                        put("properties", JSONArray(listOf("title", "showtitle", "season", "episode", "artist", "album")))
                    }
                )?.optJSONObject("result")?.optJSONObject("item")
            }
            val properties = async {
                sendCommand(
                    "Player.GetProperties",
                    JSONObject().apply {
                        put("playerid", playerId)
                        put("properties", JSONArray(listOf("percentage", "time", "totaltime", "speed")))
                    }
                )?.optJSONObject("result")
            }
            item.await() to properties.await()
        }

        val rawTitle = itemRes?.optString("title").orEmpty().ifEmpty {
            itemRes?.optString("label").orEmpty().ifEmpty { "Odtwarzanie" }
        }
        val showTitle = itemRes?.optString("showtitle").orEmpty()
        val season = itemRes?.optInt("season", -1) ?: -1
        val episode = itemRes?.optInt("episode", -1) ?: -1
        val artistArr = itemRes?.optJSONArray("artist")
        val artist = if (artistArr != null && artistArr.length() > 0) artistArr.optString(0) else ""

        val subtitle = when {
            showTitle.isNotEmpty() && season >= 0 && episode >= 0 -> "$showTitle • S${season}E${episode}"
            showTitle.isNotEmpty() -> showTitle
            artist.isNotEmpty() -> artist
            else -> ""
        }

        val percentage = propsRes?.optDouble("percentage", 0.0)?.toFloat() ?: 0f
        val speed = propsRes?.optInt("speed", 0) ?: 0
        val timeObj = propsRes?.optJSONObject("time")
        val totalObj = propsRes?.optJSONObject("totaltime")

        val elapsed = (timeObj?.optInt("hours", 0) ?: 0) * 3600 +
                (timeObj?.optInt("minutes", 0) ?: 0) * 60 +
                (timeObj?.optInt("seconds", 0) ?: 0)
        val total = (totalObj?.optInt("hours", 0) ?: 0) * 3600 +
                (totalObj?.optInt("minutes", 0) ?: 0) * 60 +
                (totalObj?.optInt("seconds", 0) ?: 0)

        return NowPlayingState(
            isActive = true,
            playerId = playerId,
            title = rawTitle,
            subtitle = subtitle,
            percentage = percentage,
            elapsedSeconds = elapsed,
            totalSeconds = total,
            speed = speed,
            volume = volume,
            isMuted = isMuted
        )
    }

    // --- BIBLIOTEKA MEDIOW I WTYCZKI ---
    suspend fun getMovies(limit: Int = 50): List<MediaItem> {
        val params = JSONObject().apply {
            put("properties", JSONArray(listOf("title", "year", "rating", "plot", "file")))
            put("limits", JSONObject().put("start", 0).put("end", limit))
            put("sort", JSONObject().put("order", "ascending").put("method", "label"))
        }
        val arr = sendCommand("VideoLibrary.GetMovies", params)
            ?.optJSONObject("result")?.optJSONArray("movies") ?: return emptyList()

        val list = mutableListOf<MediaItem>()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            list.add(
                MediaItem(
                    id = obj.optInt("movieid"),
                    title = obj.optString("title", obj.optString("label")),
                    year = obj.optInt("year", 0),
                    rating = obj.optDouble("rating", 0.0),
                    plot = obj.optString("plot", ""),
                    file = obj.optString("file", ""),
                    type = "movie"
                )
            )
        }
        return list
    }

    suspend fun getTVShows(limit: Int = 50): List<MediaItem> {
        val params = JSONObject().apply {
            put("properties", JSONArray(listOf("title", "year", "rating", "plot")))
            put("limits", JSONObject().put("start", 0).put("end", limit))
            put("sort", JSONObject().put("order", "ascending").put("method", "label"))
        }
        val arr = sendCommand("VideoLibrary.GetTVShows", params)
            ?.optJSONObject("result")?.optJSONArray("tvshows") ?: return emptyList()

        val list = mutableListOf<MediaItem>()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            list.add(
                MediaItem(
                    id = obj.optInt("tvshowid"),
                    title = obj.optString("title", obj.optString("label")),
                    year = obj.optInt("year", 0),
                    rating = obj.optDouble("rating", 0.0),
                    plot = obj.optString("plot", ""),
                    type = "tvshow"
                )
            )
        }
        return list
    }

    suspend fun playMovie(movieId: Int) {
        val params = JSONObject().put("item", JSONObject().put("movieid", movieId))
        sendCommand("Player.Open", params)
    }

    suspend fun getSongs(limit: Int = 60): List<MediaItem> {
        val params = JSONObject().apply {
            put("properties", JSONArray(listOf("title", "artist", "album", "year", "file")))
            put("limits", JSONObject().put("start", 0).put("end", limit))
            put("sort", JSONObject().put("order", "ascending").put("method", "label"))
        }
        val arr = sendCommand("AudioLibrary.GetSongs", params)
            ?.optJSONObject("result")?.optJSONArray("songs") ?: return emptyList()

        val list = mutableListOf<MediaItem>()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val artistArr = obj.optJSONArray("artist")
            val artistName = if (artistArr != null && artistArr.length() > 0) artistArr.optString(0) else ""
            list.add(
                MediaItem(
                    id = obj.optInt("songid"),
                    title = obj.optString("title", obj.optString("label")),
                    year = obj.optInt("year", 0),
                    file = obj.optString("file", ""),
                    artist = artistName,
                    album = obj.optString("album", ""),
                    type = "song"
                )
            )
        }
        return list
    }

    suspend fun playSong(songId: Int) {
        val params = JSONObject().put("item", JSONObject().put("songid", songId))
        sendCommand("Player.Open", params)
    }

    suspend fun getAddons(contentFilter: String? = null): List<AddonItem> {
        val params = JSONObject().apply {
            put("type", "xbmc.python.pluginsource")
            if (!contentFilter.isNullOrBlank()) {
                put("content", contentFilter)
            }
            put("properties", JSONArray(listOf("name", "summary", "enabled")))
        }
        val arr = sendCommand("Addons.GetAddons", params)
            ?.optJSONObject("result")?.optJSONArray("addons") ?: return emptyList()

        val list = mutableListOf<AddonItem>()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            if (obj.has("enabled") && !obj.optBoolean("enabled", true)) continue
            list.add(
                AddonItem(
                    addonId = obj.optString("addonid"),
                    name = obj.optString("name", obj.optString("addonid")),
                    summary = obj.optString("summary", "")
                )
            )
        }
        return list.sortedBy { it.name.lowercase() }
    }

    suspend fun openAddon(addonId: String) {
        sendCommand("Addons.ExecuteAddon", JSONObject().put("addonid", addonId))
    }

    suspend fun playUrl(mediaUrl: String) {
        val params = JSONObject().put("item", JSONObject().put("file", mediaUrl))
        sendCommand("Player.Open", params)
    }
}

enum class KodiError { NONE, AUTH, REJECTED, NETWORK }
