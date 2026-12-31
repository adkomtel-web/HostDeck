@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package pl.adkomtel.hostdeck

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

private data class Entry(
    val title: String,
    val info: String = "",
    val open: Page? = null,
    val play: JSONObject? = null,
    val run: (suspend (KodiClient) -> Unit)? = null
)

private data class Page(val title: String, val load: suspend (KodiClient) -> List<Entry>?)

/** Trzyma wybrana zakladke i otwarte menu po przejsciu na inny ekran. */
private object MediaMemory {
    var strings: UiStrings? = null
    var tab by mutableIntStateOf(0)
    val stacks = mutableStateMapOf<Int, List<Page>>()

    fun reset(value: UiStrings) {
        strings = value
        stacks.clear()
    }
}

private fun obj(key: String, value: Any) = JSONObject().put(key, value)
private fun array(vararg values: String) = JSONArray(values.toList())

/** Wywoluje metode listujaca i mapuje elementy. null = blad, pusta lista = brak danych. */
private suspend fun KodiClient.list(
    method: String,
    key: String,
    params: JSONObject = JSONObject(),
    map: (JSONObject) -> Entry
): List<Entry>? {
    val result = query(method, params) ?: return null
    val items = result.optJSONArray(key) ?: return emptyList()
    return (0 until items.length()).map { map(items.getJSONObject(it)) }
}

private val kodiTags = Regex("\\[/?(B|I|COLOR|UPPERCASE|LOWERCASE|CAPITALIZE|LIGHT|CR)[^\\]]*]")

private fun JSONObject.name(): String =
    optString("title").ifEmpty { optString("label") }.replace(kodiTags, "").trim()

private fun playable(o: JSONObject, idKey: String, info: String = "") =
    Entry(o.name(), info, play = obj(idKey, o.getInt(idKey)))

private fun yearOf(o: JSONObject) = o.optInt("year").takeIf { it > 0 }?.toString().orEmpty()

private fun movies(title: String, method: String = "VideoLibrary.GetMovies", filter: JSONObject? = null) = Page(title) { k ->
    val params = obj("properties", array("title", "year"))
    if (filter != null) params.put("filter", filter)
    k.list(method, "movies", params) { playable(it, "movieid", yearOf(it)) }
}

private fun movieSets(title: String) = Page(title) { k ->
    k.list("VideoLibrary.GetMovieSets", "sets") {
        Entry(it.name(), open = movies(it.name(), filter = obj("setid", it.getInt("setid"))))
    }
}

private fun episodes(o: JSONObject) = playable(o, "episodeid", o.optString("showtitle"))

private fun seasons(showId: Int, title: String) = Page(title) { k ->
    k.list("VideoLibrary.GetSeasons", "seasons", obj("tvshowid", showId).put("properties", array("season"))) { s ->
        val number = s.optInt("season")
        Entry(s.name(), open = Page(s.name()) { kk ->
            kk.list(
                "VideoLibrary.GetEpisodes", "episodes",
                obj("tvshowid", showId).put("season", number)
                    .put("properties", array("title", "episode"))
                    .put("sort", obj("method", "episode"))
            ) { e -> playable(e, "episodeid", "E${e.optInt("episode")}") }
        })
    }
}

private fun shows(title: String) = Page(title) { k ->
    k.list("VideoLibrary.GetTVShows", "tvshows", obj("properties", array("title", "year"))) {
        Entry(it.name(), yearOf(it), open = seasons(it.getInt("tvshowid"), it.name()))
    }
}

private fun songs(title: String, filter: JSONObject? = null) = Page(title) { k ->
    val params = obj("properties", array("title", "displayartist", "track"))
    params.put("sort", obj("method", if (filter == null) "title" else "track"))
    if (filter != null) params.put("filter", filter)
    k.list("AudioLibrary.GetSongs", "songs", params) { playable(it, "songid", it.optString("displayartist")) }
}

private fun albums(title: String, filter: JSONObject? = null) = Page(title) { k ->
    val params = obj("properties", array("title", "displayartist"))
    if (filter != null) params.put("filter", filter)
    k.list("AudioLibrary.GetAlbums", "albums", params) {
        val id = it.getInt("albumid")
        Entry(it.name(), it.optString("displayartist"), open = songs(it.name(), obj("albumid", id)), play = obj("albumid", id))
    }
}

private fun artists(title: String) = Page(title) { k ->
    k.list("AudioLibrary.GetArtists", "artists") {
        Entry(it.optString("artist"), open = albums(it.optString("artist"), obj("artistid", it.getInt("artistid"))))
    }
}

private fun channels(title: String, type: String) = Page(title) { k ->
    k.list("PVR.GetChannelGroups", "channelgroups", obj("channeltype", type)) { group ->
        Entry(group.name(), open = Page(group.name()) { kk ->
            kk.list(
                "PVR.GetChannels", "channels",
                obj("channelgroupid", group.getInt("channelgroupid")).put("properties", array("broadcastnow"))
            ) { c ->
                playable(c, "channelid", c.optJSONObject("broadcastnow")?.optString("title").orEmpty())
            }
        })
    }
}

private fun recordings(title: String) = Page(title) { k ->
    k.list("PVR.GetRecordings", "recordings", obj("properties", array("title", "channel"))) {
        playable(it, "recordingid", it.optString("channel"))
    }
}

private fun timers(title: String) = Page(title) { k ->
    k.list("PVR.GetTimers", "timers", obj("properties", array("title", "starttime", "state"))) {
        Entry(it.name(), "${it.optString("starttime")} ${it.optString("state")}")
    }
}

private fun directory(title: String, path: String, media: String): Page = Page(title) { k ->
    k.list("Files.GetDirectory", "files", obj("directory", path).put("media", media)) {
        val file = it.optString("file")
        if (it.optString("filetype") == "directory") {
            Entry(it.name(), open = directory(it.name(), file, media))
        } else {
            Entry(it.name(), play = obj("file", file))
        }
    }
}

private fun sources(title: String, media: String) = Page(title) { k ->
    k.list("Files.GetSources", "sources", obj("media", media)) {
        Entry(it.name(), open = directory(it.name(), it.optString("file"), media))
    }
}

private fun favourites(title: String) = Page(title) { k ->
    k.list("Favourites.GetFavourites", "favourites", obj("properties", array("path", "window", "windowparameter"))) { f ->
        when (f.optString("type")) {
            "media" -> Entry(f.name(), play = obj("file", f.optString("path")))
            "window" -> Entry(f.name(), run = {
                it.query(
                    "GUI.ActivateWindow",
                    obj("window", f.optString("window")).put("parameters", array(f.optString("windowparameter")))
                )
            })
            else -> Entry(f.name())
        }
    }
}

private fun addons(title: String) = Page(title) { k ->
    // Wtyczki otwieraja swoje menu w aplikacji, skrypty uruchamiaja sie na telewizorze
    val plugins = k.getAddons().map { a ->
        Entry(a.name, a.summary, open = directory(a.name, "plugin://${a.addonId}/", "files"))
    }
    val scripts = k.list(
        "Addons.GetAddons", "addons",
        obj("type", "xbmc.python.script").put("properties", array("name", "summary"))
    ) { s ->
        Entry(s.optString("name"), s.optString("summary"), run = { it.openAddon(s.getString("addonid")) })
    }.orEmpty()
    plugins + scripts
}

private fun menu(title: String, vararg pages: Page) = Page(title) { _ -> pages.map { Entry(it.title, open = it) } }

private fun rootPages(s: UiStrings): List<Page> {
    fun t(pl: String, en: String) = tx(s, pl, en)
    return listOf(
        menu(
            "TV",
            channels(t("Kanały TV", "TV channels"), "tv"),
            channels("Radio", "radio"),
            recordings(t("Nagrania", "Recordings")),
            timers(t("Zaplanowane nagrania", "Timers"))
        ),
        menu(
            s.subMovies,
            movies(t("Wszystkie filmy", "All movies")),
            movies(t("Ostatnio dodane", "Recently added"), "VideoLibrary.GetRecentlyAddedMovies"),
            movieSets(t("Kolekcje", "Sets"))
        ),
        menu(
            s.subShows,
            shows(t("Wszystkie seriale", "All TV shows")),
            Page(t("Ostatnie odcinki", "Recent episodes")) { k ->
                k.list(
                    "VideoLibrary.GetRecentlyAddedEpisodes", "episodes",
                    obj("properties", array("title", "showtitle"))
                ) { episodes(it) }
            }
        ),
        menu(
            s.subMusic,
            artists(t("Wykonawcy", "Artists")),
            albums(t("Albumy", "Albums")),
            songs(t("Utwory", "Songs"))
        ),
        menu(
            t("Więcej", "More"),
            Page(t("Teledyski", "Music videos")) { k ->
                k.list("VideoLibrary.GetMusicVideos", "musicvideos", obj("properties", array("title"))) {
                    playable(it, "musicvideoid")
                }
            },
            favourites(t("Ulubione", "Favourites")),
            sources(t("Pliki wideo", "Video files"), "video"),
            sources(t("Pliki muzyczne", "Music files"), "music"),
            sources(t("Zdjęcia", "Pictures"), "pictures"),
            directory(t("Listy wideo", "Video playlists"), "special://videoplaylists/", "video"),
            directory(t("Listy muzyczne", "Music playlists"), "special://musicplaylists/", "music")
        ),
        addons(s.subAddons)
    )
}

@Composable
private fun TvControls(kodi: KodiClient, strings: UiStrings) {
    val scope = rememberCoroutineScope()
    fun action(name: String) {
        scope.launch { kodi.query("Input.ExecuteAction", obj("action", name)) }
    }
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        FilledTonalButton(shape = buttonShapeNow(), onClick = { action("channelup") }) { Text("CH +") }
        FilledTonalButton(shape = buttonShapeNow(), onClick = { action("channeldown") }) { Text("CH −") }
        FilledTonalButton(shape = buttonShapeNow(), onClick = {
            scope.launch { kodi.query("GUI.ActivateWindow", obj("window", "tvguide")) }
        }) { Text(tx(strings, "Przewodnik", "Guide")) }
        FilledTonalButton(shape = buttonShapeNow(), onClick = { action("record") }) { Text(tx(strings, "Nagrywaj", "Record")) }
        (0..9).forEach { n -> OutlinedButton(shape = buttonShapeNow(), onClick = { action("number$n") }) { Text("$n") } }
    }
}

@Composable
fun MediaLibraryTabScreen(
    kodi: KodiClient?,
    strings: UiStrings,
    palette: AppPalette,
    onHaptic: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val roots = remember(strings) { rootPages(strings) }
    if (MediaMemory.strings != strings) MediaMemory.reset(strings)
    val tab = MediaMemory.tab
    val stack = MediaMemory.stacks[tab] ?: listOf(roots[tab])
    fun show(next: List<Page>) { MediaMemory.stacks[tab] = next }
    val page = stack.last()
    var entries by remember { mutableStateOf<List<Entry>?>(null) }
    var loading by remember { mutableStateOf(true) }

    BackHandler(enabled = stack.size > 1) { show(stack.dropLast(1)) }

    LaunchedEffect(kodi, page) {
        loading = true
        entries = kodi?.let { page.load(it) }
        loading = false
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PrimaryScrollableTabRow(selectedTabIndex = tab, containerColor = palette.topBarBg, edgePadding = 4.dp) {
            roots.forEachIndexed { index, root ->
                Tab(selected = tab == index, onClick = { MediaMemory.tab = index }, text = { Text(root.title, maxLines = 1) })
            }
        }
        if (tab == 0 && kodi != null) TvControls(kodi, strings)
        if (stack.size > 1) {
            TextButton(shape = buttonShapeNow(), onClick = { show(stack.dropLast(1)) }) { Text("← ${page.title}") }
        }

        val current = entries
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = palette.accent)
            }
            current == null -> Text(
                when {
                    kodi?.lastError == KodiError.AUTH -> tx(strings, "Błędna nazwa użytkownika lub hasło Kodi", "Wrong Kodi username or password")
                    kodi?.lastError == KodiError.REJECTED && tab == 0 -> tx(strings, "Telewizja niedostępna. Zainstaluj i włącz w Kodi dodatek TV (klient PVR)", "TV is not available. Install and enable a TV add-on (PVR client) in Kodi")
                    kodi?.lastError == KodiError.REJECTED -> tx(strings, "Kodi odrzuciło żądanie", "Kodi rejected the request")
                    else -> tx(strings, "Brak odpowiedzi z Kodi", "No response from Kodi")
                },
                color = palette.textSecondary
            )
            current.isEmpty() -> Text(tx(strings, "Brak pozycji", "Nothing here"), color = palette.textSecondary)
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(current) { entry ->
                    Card(shape = panelShape(), 
                        modifier = Modifier.fillMaxWidth().clickable {
                            onHaptic()
                            val next = entry.open
                            if (next != null) show(stack + next)
                            else if (kodi != null) scope.launch {
                                if (entry.play != null) kodi.query("Player.Open", obj("item", entry.play))
                                else entry.run?.invoke(kodi)
                            }
                        },
                        colors = CardDefaults.cardColors(containerColor = palette.surfaceCard)
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(entry.title, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                                if (entry.info.isNotBlank()) {
                                    Text(
                                        entry.info,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = palette.textSecondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (entry.play != null) {
                                FilledIconButton(shape = buttonShapeNow(), onClick = {
                                    onHaptic()
                                    scope.launch { kodi?.query("Player.Open", obj("item", entry.play)) }
                                }) { Icon(Icons.Default.PlayArrow, contentDescription = strings.play) }
                            }
                        }
                    }
                }
            }
        }
    }
}
