package com.musicverse.shared.search

import com.musicverse.shared.core.text.normalizeSearchText
import com.musicverse.shared.data.mapper.albumsFromTracks
import com.musicverse.shared.domain.catalog.Album
import com.musicverse.shared.domain.catalog.Artist
import com.musicverse.shared.domain.track.Track

/** Jenis pencarian di kolom cari (legacy `SearchMode`): lagu (alur lama), artis, atau podcast (pil baru). */
enum class SearchMode { Track, Artist, Podcast }

enum class ArtistPhase { Idle, Searching, List, Loading, Songs, Error }

/** Urutan lagu di halaman artis: populer (urutan sumber) atau A-Z. */
enum class ArtistSort { Popular, Az }

enum class ArtistTab { Songs, Albums }

enum class LoadPhase { Idle, Loading, Ready, Error }

/** Maks. artis di "Terakhir dibuka" (legacy `MAX_RECENT`). */
const val MAX_RECENT_ARTISTS = 8

/**
 * Status pencarian artis (legacy `ArtistSearchState`, `utils/artistSearchStore.ts`). Hidup selama aplikasi berjalan di
 * [ArtistSearchRunner]; hanya [recent] yang disimpan. [openedFromRecent] = legacy `openedFromRecent` (variabel modul):
 * artis dibuka dari riwayat, jadi "kembali" menuju riwayat, bukan daftar hasil.
 */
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

    /** [cached] != null = daftar dari cache, langsung `List`. */
    data class SearchStarted(
        val query: String,
        val cached: List<Artist>?,
    ) : ArtistEvent

    data class SearchDone(
        val artists: List<Artist>,
    ) : ArtistEvent

    data object SearchFailed : ArtistEvent

    /** [cached] != null = lagu dari cache, langsung `Songs`. */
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

    /** Daftar album Deezer kosong/gagal: susun dari lagu yang sudah dimuat. [failed] = gagal (bukan sekadar kosong). */
    data class AlbumsFallback(
        val failed: Boolean,
    ) : ArtistEvent

    /** [songs] != null = sudah ada (album lokal atau cache) -> `Ready`; null -> `Loading`. */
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

/** Riwayat baru: artis di depan, tanpa duplikat id, maks. [MAX_RECENT_ARTISTS]. */
fun recentWith(
    artist: Artist,
    recent: List<Artist>,
): List<Artist> = (listOf(artist) + recent.filter { it.id != artist.id }).take(MAX_RECENT_ARTISTS)

/** Padanan `artistSearch.*` legacy; semua aturan status ada di sini, pelari hanya menjalankan permintaan. */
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

/** Daftar lagu halaman artis menurut urutan: urutan tampil = urutan putar (A-Z dengan sortir stabil, huruf/aksen diabaikan). */
fun ArtistSearchState.sortedSongs(): List<Track> =
    if (sort == ArtistSort.Az) songs.sortedBy { normalizeSearchText(it.title) } else songs
