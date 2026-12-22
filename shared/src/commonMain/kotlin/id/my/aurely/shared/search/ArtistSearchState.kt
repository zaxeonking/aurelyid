package id.my.aurely.shared.search

import id.my.aurely.shared.core.text.normalizeSearchText
import id.my.aurely.shared.data.mapper.albumsFromTracks
import id.my.aurely.shared.domain.catalog.Album
import id.my.aurely.shared.domain.catalog.Artist
import id.my.aurely.shared.domain.track.Track

enum class SearchMode { Track, Artist, Podcast }

enum class ArtistPhase { Idle, Searching, List, Loading, Songs, Error }

enum class ArtistSort { Popular, Az }

enum class ArtistTab { Songs, Albums }

enum class LoadPhase { Idle, Loading, Ready, Error }

const val MAX_RECENT_ARTISTS = 8

data class ArtistSearchState(
    val mode: SearchMode = SearchMode.Track,
    val submitted: String = "",
    val phase: ArtistPhase = ArtistPhase.Idle,
    val artists: List<Artist> = emptyList(),
    val selected: Artist? = null,
    val songs: List<Track> = emptyList(),
    val sort: ArtistSort = ArtistSort.Popular,
    val tab: ArtistTab = ArtistTab.Songs,
    val albums: List<Album> = emptyList(),
    val albumsPhase: LoadPhase = LoadPhase.Idle,
    val album: Album? = null,
    val albumSongs: List<Track> = emptyList(),
    val albumPhase: LoadPhase = LoadPhase.Idle,
    val recent: List<Artist> = emptyList(),
    val openedFromRecent: Boolean = false,
)

private fun ArtistSearchState.noAlbum() =
    copy(
        tab = ArtistTab.Songs,
        albums = emptyList(),
        albumsPhase = LoadPhase.Idle,
        album = null,
        albumSongs = emptyList(),
        albumPhase = LoadPhase.Idle,
    )

sealed interface ArtistEvent {
    data class SetMode(
        val mode: SearchMode,
    ) : ArtistEvent

    data class SetSort(
        val sort: ArtistSort,
    ) : ArtistEvent

    data class SearchStarted(
        val query: String,
        val cached: List<Artist>?,
    ) : ArtistEvent

    data class SearchDone(
        val artists: List<Artist>,
    ) : ArtistEvent

    data object SearchFailed : ArtistEvent

    data class Opened(
        val artist: Artist,
        val fromRecent: Boolean,
        val recent: List<Artist>,
        val cached: List<Track>?,
    ) : ArtistEvent

    data class SongsLoaded(
        val songs: List<Track>,
    ) : ArtistEvent

    data object SongsFailed : ArtistEvent

    data class SetTab(
        val tab: ArtistTab,
    ) : ArtistEvent

    data object AlbumsLoading : ArtistEvent

    data class AlbumsReady(
        val albums: List<Album>,
    ) : ArtistEvent

    data class AlbumsFallback(
        val failed: Boolean,
    ) : ArtistEvent

    data class AlbumOpened(
        val album: Album,
        val songs: List<Track>?,
    ) : ArtistEvent

    data class AlbumSongsLoaded(
        val songs: List<Track>,
    ) : ArtistEvent

    data object AlbumSongsFailed : ArtistEvent

    data object CloseAlbum : ArtistEvent

    data object Back : ArtistEvent

    data object Clear : ArtistEvent

    data class RecentLoaded(
        val recent: List<Artist>,
    ) : ArtistEvent

    data object RecentCleared : ArtistEvent
}

fun recentWith(
    artist: Artist,
    recent: List<Artist>,
): List<Artist> = (listOf(artist) + recent.filter { it.id != artist.id }).take(MAX_RECENT_ARTISTS)

fun reduceArtistSearch(
    s: ArtistSearchState,
    e: ArtistEvent,
): ArtistSearchState =
    when (e) {
        is ArtistEvent.SetMode -> if (e.mode == s.mode) s else s.copy(mode = e.mode)
        is ArtistEvent.SetSort -> if (e.sort == s.sort) s else s.copy(sort = e.sort)
        is ArtistEvent.SearchStarted ->
            s
                .copy(
                    submitted = e.query,
                    phase = if (e.cached != null) ArtistPhase.List else ArtistPhase.Searching,
                    artists = e.cached.orEmpty(),
                    selected = null,
                    songs = emptyList(),
                    openedFromRecent = false,
                ).noAlbum()
        is ArtistEvent.SearchDone -> s.copy(artists = e.artists, phase = ArtistPhase.List)
        ArtistEvent.SearchFailed -> s.copy(phase = ArtistPhase.Error)
        is ArtistEvent.Opened ->
            s
                .copy(
                    selected = e.artist,
                    songs = e.cached.orEmpty(),
                    phase = if (e.cached != null) ArtistPhase.Songs else ArtistPhase.Loading,
                    recent = e.recent,
                    openedFromRecent = e.fromRecent,
                ).noAlbum()
        is ArtistEvent.SongsLoaded -> s.copy(songs = e.songs, phase = ArtistPhase.Songs)
        ArtistEvent.SongsFailed -> s.copy(phase = ArtistPhase.Error)
        is ArtistEvent.SetTab -> if (e.tab == s.tab) s else s.copy(tab = e.tab)
        ArtistEvent.AlbumsLoading -> s.copy(albumsPhase = LoadPhase.Loading)
        is ArtistEvent.AlbumsReady -> s.copy(albums = e.albums, albumsPhase = LoadPhase.Ready)
        is ArtistEvent.AlbumsFallback -> {
            val derived = albumsFromTracks(s.songs)
            if (derived.isNotEmpty()) {
                s.copy(albums = derived, albumsPhase = LoadPhase.Ready)
            } else {
                s.copy(albums = emptyList(), albumsPhase = if (e.failed) LoadPhase.Error else LoadPhase.Ready)
            }
        }
        is ArtistEvent.AlbumOpened ->
            s.copy(
                album = e.album,
                albumSongs = e.songs.orEmpty(),
                albumPhase = if (e.songs != null) LoadPhase.Ready else LoadPhase.Loading,
            )
        is ArtistEvent.AlbumSongsLoaded -> s.copy(albumSongs = e.songs, albumPhase = LoadPhase.Ready)
        ArtistEvent.AlbumSongsFailed -> s.copy(albumPhase = LoadPhase.Error)
        ArtistEvent.CloseAlbum -> s.copy(album = null, albumSongs = emptyList(), albumPhase = LoadPhase.Idle)
        ArtistEvent.Back -> {
            val toList = !s.openedFromRecent && (s.artists.isNotEmpty() || s.submitted != "")
            s.copy(selected = null, songs = emptyList(), phase = if (toList) ArtistPhase.List else ArtistPhase.Idle).noAlbum()
        }
        ArtistEvent.Clear ->
            s
                .copy(
                    submitted = "",
                    phase = ArtistPhase.Idle,
                    artists = emptyList(),
                    selected = null,
                    songs = emptyList(),
                    openedFromRecent = false,
                ).noAlbum()
        is ArtistEvent.RecentLoaded -> if (s.recent.isEmpty()) s.copy(recent = e.recent) else s
        ArtistEvent.RecentCleared -> s.copy(recent = emptyList())
    }

fun ArtistSearchState.sortedSongs(): List<Track> =
    if (sort == ArtistSort.Az) songs.sortedBy { normalizeSearchText(it.title) } else songs
