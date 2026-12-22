package id.my.aurely.shared.sync.remote

internal enum class SpotifyKind(
    val prefix: String,
) {
    Album("album:"),
    Artist("artist:"),
    Show("show:"),
}

internal fun spotifyKindOf(id: String): SpotifyKind? = SpotifyKind.entries.firstOrNull { id.startsWith(it.prefix) }

internal fun spotifyRawId(id: String): String = spotifyKindOf(id)?.let { id.removePrefix(it.prefix) } ?: id

fun isSpotifyPlaylistId(id: String): Boolean = spotifyKindOf(id) == null

fun isSpotifyArtistId(id: String): Boolean = spotifyKindOf(id) == SpotifyKind.Artist
