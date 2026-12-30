package pl.adkomtel.hostdeck

data class NowPlayingState(
    val isActive: Boolean = false,
    val playerId: Int = 1,
    val title: String = "Nic nie jest odtwarzane",
    val subtitle: String = "",
    val percentage: Float = 0f,
    val elapsedSeconds: Int = 0,
    val totalSeconds: Int = 0,
    val speed: Int = 0,
    val volume: Int = 100,
    val isMuted: Boolean = false
)

data class MediaItem(
    val id: Int,
    val title: String,
    val year: Int = 0,
    val rating: Double = 0.0,
    val plot: String = "",
    val file: String = "",
    val artist: String = "",
    val album: String = "",
    val type: String = "movie" // movie, tvshow, song
)

data class AddonItem(
    val addonId: String,
    val name: String,
    val summary: String
)
