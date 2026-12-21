package com.musicverse.shared.search

import com.musicverse.shared.core.result.getOrNull
import com.musicverse.shared.domain.catalog.Album
import com.musicverse.shared.domain.catalog.Artist
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.home.HomeFeedService
import com.musicverse.shared.home.moodById
import com.musicverse.shared.navigation.SearchView

/**
 * Petunjuk tampilan untuk halaman detail yang dibuka dari kartu (legacy membawanya di alamat: `name`, `artist`,
 * `cover`; [com.musicverse.shared.navigation.AppRoute.Search] hanya punya `view` dan `id`, D21-13). Pemanggil
 * mengisi [put] SEBELUM berpindah halaman; detail membacanya. Satu per proses, hanya memori (hilang saat proses
 * dimatikan: detail lalu memakai cadangan dari data yang dimuat). Bukan thread-safe; panggil dari thread UI.
 */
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

/** Yang detail butuh dari jaringan; semuanya `null` = gagal (legacy `getXxx` mengembalikan `null`). */
interface BrowseDetailSource {
    suspend fun moodTracks(query: String): List<Track>?

    suspend fun genreTracks(genreId: String): List<Track>?

    suspend fun genreArtists(genreId: String): List<Artist>?

    /** Nama genre menurut id (dari daftar genre ber-cache); null bila tak ketemu. */
    suspend fun genreName(genreId: String): String?

    /** Judul + lagu playlist Deezer. */
    suspend fun playlist(playlistId: String): Pair<String, List<Track>>?

    suspend fun albumSongs(
        album: Album,
        artistName: String,
    ): List<Track>?
}

/** [BrowseDetailSource] di atas [HomeFeedService] (mood/genre/playlist, ber-cache) dan [ArtistSearchSource] (album). */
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

/** Status halaman detail (legacy `Phase`: loading/ready/error). */
sealed interface BrowseDetailState {
    data object Loading : BrowseDetailState

    data class Ready(
        val title: String,
        /** Album: nama artis (legacy `${artist} · N lagu`); kosong untuk jenis lain. */
        val artistName: String?,
        val tracks: List<Track>,
        /** Hanya genre: artis teratas. */
        val artists: List<Artist>,
    ) : BrowseDetailState

    data object Error : BrowseDetailState
}

/** Judul cadangan bila tak ada petunjuk dan data tak memberi (legacy `title = mood?.title ?? name ?? 'Jelajah'`). */
const val BROWSE_DEFAULT_TITLE = "Browse"

/**
 * Pemuat isi satu suasana/genre/playlist/album (legacy `BrowseDetail.tsx`). Fungsi suspend tanpa status sendiri:
 * pemanggil memakai `LaunchedEffect(view, id)` supaya pembatalan otomatis menggantikan flag `off` legacy.
 * [CancellationException][kotlinx.coroutines.CancellationException] tidak ditelan.
 *
 * - Suasana tak dikenal -> [BrowseDetailState.Error] tanpa memanggil jaringan.
 * - Genre: lagu, LALU artis teratas (berurutan seperti legacy; artis gagal = daftar kosong, bukan galat).
 * - Daftar lagu kosong atau null = Error.
 * - Judul: suasana = judul katalog; lainnya petunjuk `name`, lalu data (nama genre, judul playlist, album dari lagu
 *   pertama), lalu [BROWSE_DEFAULT_TITLE] (D21-21).
 */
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
