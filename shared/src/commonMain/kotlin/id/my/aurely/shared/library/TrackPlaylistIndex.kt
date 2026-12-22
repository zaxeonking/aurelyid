package id.my.aurely.shared.library

import id.my.aurely.shared.domain.playlist.isBuiltInPlaylistId
import id.my.aurely.shared.domain.playlist.LIKED_ID
import id.my.aurely.shared.domain.playlist.UserPlaylist
import id.my.aurely.shared.domain.playlist.trackIdentity
import id.my.aurely.shared.domain.track.Track

class TrackPlaylistIndex internal constructor(
    private val names: Map<String, List<String>>,
    private val titleNames: Map<String, List<String>> = emptyMap(),
) {
    fun namesOf(track: Track): List<String> =
        names[trackIdentity(track)]
            ?: titleKey(track)?.let { titleNames[it] }
            ?: emptyList()

    fun labelOf(track: Track): TrackPlaylistLabel? = trackPlaylistLabel(namesOf(track))

    val isEmpty: Boolean get() = names.isEmpty()

    companion object {
        val Empty = TrackPlaylistIndex(emptyMap())
    }
}

data class TrackPlaylistLabel(
    val first: String,
    val more: Int,
)

private val FEAT_GROUP = Regex("""[(\[]\s*(feat|ft|with)\b[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
private val NON_ALNUM = Regex("""[^\p{L}\p{N}]+""")

private fun normalizeTitle(text: String): String = text.replace(FEAT_GROUP, " ").lowercase().replace(NON_ALNUM, "")

internal fun titleKey(track: Track): String? {
    val title = normalizeTitle(track.title)
    val artist = normalizeTitle(track.artistText.split(',', '&', ';').firstOrNull().orEmpty())
    return if (title.isEmpty() || artist.isEmpty()) null else "$title|$artist"
}

internal fun trackPlaylistLabel(names: List<String>): TrackPlaylistLabel? {
    val first = names.firstOrNull() ?: return null
    return TrackPlaylistLabel(first, names.size - 1)
}

fun buildTrackPlaylistIndex(
    playlists: List<UserPlaylist>,
    collections: List<Pair<String, List<Track>>> = emptyList(),
    likedName: String? = null,
    extras: List<Pair<String, List<Track>>> = emptyList(),
): TrackPlaylistIndex {
    val map = HashMap<String, MutableList<String>>()
    val byTitle = HashMap<String, MutableList<String>>()

    fun record(
        name: String,
        tracks: List<Track>,
    ) {
        val seen = HashSet<String>()
        val seenTitle = HashSet<String>()
        for (t in tracks) {
            val key = trackIdentity(t)
            if (seen.add(key)) map.getOrPut(key) { ArrayList(1) }.add(name)
            val tk = titleKey(t)
            if (tk != null && seenTitle.add(tk)) byTitle.getOrPut(tk) { ArrayList(1) }.add(name)
        }
    }
    for (p in arrangeUserPlaylists(playlists)) {
        if (isBuiltInPlaylistId(p.id) || p.name.isBlank()) continue
        record(p.name, p.tracks)
    }
    for ((name, tracks) in collections) {
        if (name.isBlank()) continue
        record(name, tracks)
    }
    if (likedName != null && likedName.isNotBlank()) {
        playlists.firstOrNull { it.id == LIKED_ID }?.let { record(likedName, it.tracks) }
    }
    for ((name, tracks) in extras) {
        if (name.isBlank()) continue
        record(name, tracks)
    }
    return if (map.isEmpty()) TrackPlaylistIndex.Empty else TrackPlaylistIndex(map, byTitle)
}

data class PlaylistRemoval(
    val playlistId: String,
    val playlistName: String,
    val entryId: String,
)

fun removalTarget(
    playlists: List<UserPlaylist>,
    track: Track,
): PlaylistRemoval? {
    val identity = trackIdentity(track)
    var best: PlaylistRemoval? = null
    var bestAt = Long.MIN_VALUE
    for (p in arrangeUserPlaylists(playlists)) {
        if (isBuiltInPlaylistId(p.id)) continue
        val entry = p.tracks.firstOrNull { trackIdentity(it) == identity } ?: continue
        if (p.updatedAt > bestAt) {
            bestAt = p.updatedAt
            best = PlaylistRemoval(p.id, p.name, entry.id.value)
        }
    }
    return best
}
