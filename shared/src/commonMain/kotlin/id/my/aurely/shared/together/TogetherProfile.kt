package id.my.aurely.shared.together

const val PROFILE_MAX_SONGS = 5
const val PROFILE_MAX_ARTISTS = 8

data class PublicProfileSong(
    val title: String,
    val artist: String,
    val cover: String? = null,
    val count: Int = 0,
)

data class PublicProfileArtist(
    val name: String,
    val count: Int = 0,
    val img: String? = null,
)

data class PublicProfileSummary(
    val handle: String? = null,
    val libSongs: Int = 0,
    val libLists: Int = 0,
    val libLikes: Int = 0,
    val totalPlays: Int = 0,
    val topArtist: String? = null,
    val persona: String? = null,
    val hourly: List<Int> = emptyList(),
    val weekly: List<Int> = emptyList(),
    val uniqueTracks: Int = 0,
    val uniqueArtists: Int = 0,
    val activeDays: Int = 0,
    val newTracks: Int = 0,
    val minutes: Int = 0,
    val plays: Int = 0,
    val songs: List<PublicProfileSong> = emptyList(),
    val artists: List<PublicProfileArtist> = emptyList(),
)

data class PublicProfile(
    val id: String,
    val name: String,
    val handle: String?,
    val avatar: String?,
    val sinceMs: Long,
    val libSongs: Int,
    val libLists: Int,
    val libLikes: Int,
    val totalPlays: Int,
    val topArtist: String?,
    val persona: String?,
    val hourly: List<Int>,
    val weekly: List<Int>,
    val uniqueTracks: Int,
    val uniqueArtists: Int,
    val activeDays: Int,
    val newTracks: Int,
    val minutes: Int,
    val plays: Int,
    val songs: List<PublicProfileSong>,
    val artists: List<PublicProfileArtist>,
)

sealed interface PublicProfileEntry {
    data object Loading : PublicProfileEntry

    data class Found(
        val profile: PublicProfile,
    ) : PublicProfileEntry

    data object Missing : PublicProfileEntry
}

fun profileHandleOf(displayName: String): String? {
    val h = displayName.lowercase().filter { it in 'a'..'z' || it in '0'..'9' || it == '.' || it == '_' }.take(24)
    return h.takeIf { it.length >= 2 }
}

fun buildProfileSummary(
    log: List<id.my.aurely.shared.domain.history.PlayLogEntry>,
    displayName: String,
    nowMs: Long,
    librarySongs: Int = 0,
    libraryPlaylists: Int = 0,
    libraryLikes: Int = 0,
    offsetMs: (Long) -> Long,
): PublicProfileSummary {
    val stats = id.my.aurely.shared.history.computeRecap(log, id.my.aurely.shared.history.RecapPeriod.Month, nowMs, offsetMs)
    val coverByArtist = HashMap<String, String>()
    for (e in log.sortedByDescending { it.at }) {
        val cover = e.track.coverUrl?.takeIf { it.startsWith("https://") } ?: continue
        for (a in id.my.aurely.shared.home.splitArtists(e.track.artistText)) coverByArtist.getOrPut(a) { cover }
        if (coverByArtist.size >= 200) break
    }
    return PublicProfileSummary(
        handle = profileHandleOf(displayName),
        libSongs = librarySongs,
        libLists = libraryPlaylists,
        libLikes = libraryLikes,
        totalPlays = log.size,
        topArtist = id.my.aurely.shared.home.topArtistsOf(log, 1).firstOrNull()?.name,
        persona = stats.persona.name,
        hourly = stats.hourly,
        weekly = stats.weekly,
        uniqueTracks = stats.uniqueTracks,
        uniqueArtists = stats.uniqueArtists,
        activeDays = stats.activeDays,
        newTracks = stats.newTracks,
        minutes = (stats.listeningMs / 60_000L).coerceAtMost(10_000_000L).toInt(),
        plays = stats.plays,
        songs = stats.topTracks.take(PROFILE_MAX_SONGS).map { PublicProfileSong(it.track.title, it.track.artistText, it.track.coverUrl, it.count) },
        artists = stats.topArtists.take(PROFILE_MAX_ARTISTS).map { PublicProfileArtist(it.name, it.count, coverByArtist[it.name]) },
    )
}
