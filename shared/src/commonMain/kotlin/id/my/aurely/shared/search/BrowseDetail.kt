package id.my.aurely.shared.search

import id.my.aurely.shared.core.result.getOrNull
import id.my.aurely.shared.domain.catalog.Album
import id.my.aurely.shared.domain.catalog.Artist
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.home.HomeFeedService
import id.my.aurely.shared.home.moodById
import id.my.aurely.shared.navigation.SearchView

class BrowseHints {
    data class Hint(
        val name: String? = null,
        val artist: String? = null,
        val coverUrl: String? = null,
    )

    private val map = LinkedHashMap<String, Hint>()

    fun put(
        view: SearchView,
        id: String,
        hint: Hint,
    ) {
        val key = keyOf(view, id)
        map.remove(key)
        map[key] = hint
        while (map.size > MAX_HINTS) map.remove(map.keys.first())
    }

    fun get(
        view: SearchView,
        id: String,
    ): Hint? = map[keyOf(view, id)]

    private fun keyOf(
        view: SearchView,
        id: String,
    ) = "${view.key}:$id"

    private companion object {
        const val MAX_HINTS = 40
    }
}

interface BrowseDetailSource {
    suspend fun moodTracks(query: String): List<Track>?

    suspend fun genreTracks(genreId: String): List<Track>?

    suspend fun genreArtists(genreId: String): List<Artist>?

    suspend fun genreName(genreId: String): String?

    suspend fun playlist(playlistId: String): Pair<String, List<Track>>?

    suspend fun albumSongs(
        album: Album,
        artistName: String,
    ): List<Track>?
}

class HomeBrowseSource(
    private val service: HomeFeedService,
    private val artists: ArtistSearchSource,
) : BrowseDetailSource {
    override suspend fun moodTracks(query: String) = service.moodTracks(query)

    override suspend fun genreTracks(genreId: String) = service.genreTracks(genreId)

    override suspend fun genreArtists(genreId: String) = service.genreArtists(genreId)

    override suspend fun genreName(genreId: String) = service.browseGenres()?.firstOrNull { it.id == genreId }?.name

    override suspend fun playlist(playlistId: String) =
        service.playlistDetail(playlistId)?.let { it.playlist.title to it.tracks }

    override suspend fun albumSongs(
        album: Album,
        artistName: String,
    ): List<Track>? =
        if (album.id.startsWith("MPRE")) {
            service.playlistDetail(album.id)?.tracks
        } else {
            artists.albumSongs(album, artistName).getOrNull()
        }
}

sealed interface BrowseDetailState {
    data object Loading : BrowseDetailState

    data class Ready(
        val title: String,
        val artistName: String?,
        val tracks: List<Track>,
        val artists: List<Artist>,
    ) : BrowseDetailState

    data object Error : BrowseDetailState
}

const val BROWSE_DEFAULT_TITLE = "Browse"

class BrowseDetailLoader(
    private val source: BrowseDetailSource,
    private val hints: BrowseHints,
) {
    suspend fun load(
        view: SearchView,
        id: String,
    ): BrowseDetailState {
        val hint = hints.get(view, id)
        return when (view) {
            SearchView.Mood -> {
                val mood = moodById(id) ?: return BrowseDetailState.Error
                ready(mood.title, null, source.moodTracks(mood.query), emptyList())
            }
            SearchView.Genre -> {
                val tracks = source.genreTracks(id)
                val top = source.genreArtists(id).orEmpty()
                val name = hint?.name ?: source.genreName(id) ?: BROWSE_DEFAULT_TITLE
                ready(name, null, tracks, top)
            }
            SearchView.Playlist -> {
                val loaded = source.playlist(id)
                ready(hint?.name ?: loaded?.first ?: BROWSE_DEFAULT_TITLE, null, loaded?.second, emptyList())
            }
            SearchView.Album -> {
                val album = Album(id, hint?.name.orEmpty(), hint?.coverUrl, null, "Album", false)
                val tracks = source.albumSongs(album, hint?.artist.orEmpty())
                val first = tracks?.firstOrNull()
                val title = hint?.name ?: first?.album?.takeIf { it.isNotEmpty() } ?: BROWSE_DEFAULT_TITLE
                val artist = hint?.artist ?: first?.artistText
                ready(title, artist, tracks, emptyList())
            }
            SearchView.All -> BrowseDetailState.Error
        }
    }

    private fun ready(
        title: String,
        artistName: String?,
        tracks: List<Track>?,
        artists: List<Artist>,
    ): BrowseDetailState =
        if (tracks.isNullOrEmpty()) {
            BrowseDetailState.Error
        } else {
            BrowseDetailState.Ready(title, artistName, tracks, artists)
        }
}
