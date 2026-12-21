package com.musicverse.shared.data.remote

import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.result.map
import com.musicverse.shared.core.text.encodeUriComponent
import com.musicverse.shared.core.text.trimJs
import com.musicverse.shared.data.dto.ProviderListKey
import com.musicverse.shared.data.dto.parseAlbumGenreIds
import com.musicverse.shared.data.dto.parseDeezerAlbums
import com.musicverse.shared.data.dto.parseDeezerArtists
import com.musicverse.shared.data.dto.parseDeezerGenres
import com.musicverse.shared.data.dto.parseDeezerPlaylistDetail
import com.musicverse.shared.data.dto.parseDeezerPlaylists
import com.musicverse.shared.data.dto.parseDeezerReleases
import com.musicverse.shared.data.dto.parseDeezerTrackRefs
import com.musicverse.shared.data.dto.parseDeezerTracks
import com.musicverse.shared.data.dto.parseFirstTrackArtist
import com.musicverse.shared.data.dto.parseTrackDetail
import com.musicverse.shared.data.mapper.mapAlbumTracks
import com.musicverse.shared.data.mapper.mapArtistAlbums
import com.musicverse.shared.data.mapper.mapArtistChart
import com.musicverse.shared.data.mapper.mapArtistSearch
import com.musicverse.shared.data.mapper.mapDeezerTracks
import com.musicverse.shared.data.mapper.mapGenres
import com.musicverse.shared.data.mapper.mapNewReleases
import com.musicverse.shared.data.mapper.mapPlaylistDetail
import com.musicverse.shared.data.mapper.mapPlaylistHits
import com.musicverse.shared.data.mapper.mapRadioCandidates
import com.musicverse.shared.data.mapper.mapTrackArtist
import com.musicverse.shared.data.mapper.mapTrackIsrc
import com.musicverse.shared.data.mapper.mapTrackLookupRows
import com.musicverse.shared.data.mapper.mapTrackTempo
import com.musicverse.shared.domain.catalog.Album
import com.musicverse.shared.domain.catalog.Artist
import com.musicverse.shared.domain.catalog.Genre
import com.musicverse.shared.domain.catalog.NewAlbumHit
import com.musicverse.shared.domain.catalog.PlaylistHit
import com.musicverse.shared.domain.catalog.PlaylistHitWithTracks
import com.musicverse.shared.domain.catalog.RadioCandidate
import com.musicverse.shared.domain.catalog.TrackLookupRow
import com.musicverse.shared.domain.track.Track

/**
 * Klien API publik Deezer (`https://api.deezer.com`, kelas A di `09-networking.md` §2). Satu permintaan per metode,
 * memakai DTO/mapper Fase 8.4; padanan fungsi `fetch*`/`search*` di `services/artistApi.ts`. Tanpa cache (cache
 * `homeFeed.ts` = fase Beranda), tanpa coba-ulang (sama dengan legacy), batas waktu 10 dtk (legacy).
 *
 * Galat: [com.musicverse.shared.core.error.MvError.Network], `BadResponse("http_<status>")`, atau
 * `BadResponse("not_json"/"null_body"/"provider_error")`. `provider_error` = Deezer membalas HTTP 200 dengan
 * `{"error": ...}` (mis. kuota habis); legacy menganggapnya kegagalan, bukan "tidak ada hasil".
 *
 * Irisan 9.3b menambah: playlist/rilis baru Beranda, mood, radio dengan id, genre album, BPM, ISRC, dan baris pencarian
 * untuk seed/ISRC (lihat `09` §4f). Semuanya tanpa cache sesi dan tanpa pencocokan (D9-5; N20, N25).
 */
class DeezerApi(
    private val http: ApiHttp,
) {
    /** `/search/artist?q=&limit=10`. Kata kunci kosong setelah `trim` JS = daftar kosong TANPA permintaan (legacy). */
    suspend fun searchArtists(query: String): AppResult<List<Artist>> {
        val term = query.trimJs()
        if (term.isEmpty()) return Outcome.Ok(emptyList())
        return list("/search/artist?q=${encodeUriComponent(term)}&limit=10")
            .map { rows -> mapArtistSearch(parseDeezerArtists(rows)) }
    }

    /** `/artist/{id}/top?limit=100`: 100 lagu terpopuler. */
    suspend fun artistTopTracks(artistId: String): AppResult<List<Track>> =
        tracks("/artist/${encodeUriComponent(artistId)}/top?limit=100")

    /** `/artist/{id}/radio?limit={limit}` (legacy `fetchArtistRadio`; bawaan 40, Beranda memakai 20). */
    suspend fun artistRadioTracks(
        artistId: String,
        limit: Int = 40,
    ): AppResult<List<Track>> = tracks("/artist/${encodeUriComponent(artistId)}/radio?limit=$limit")

    /** `/artist/{id}/albums?limit=100`: terbaru dulu, satu per judul (`mapArtistAlbums`). */
    suspend fun artistAlbums(artistId: String): AppResult<List<Album>> =
        list("/artist/${encodeUriComponent(artistId)}/albums?limit=100")
            .map { rows -> mapArtistAlbums(parseDeezerAlbums(rows)) }

    /**
     * `/album/{id}/tracks?limit=200`. Album hasil [com.musicverse.shared.data.mapper.albumsFromTracks]
     * (`derivedLocally`, ID `local:...`) bukan album Deezer: pemanggil tidak boleh memanggil ini untuk itu
     * (legacy juga tidak; tidak ada penjagaan di sini).
     */
    suspend fun albumTracks(
        album: Album,
        artistName: String,
    ): AppResult<List<Track>> =
        list("/album/${encodeUriComponent(album.id)}/tracks?limit=200")
            .map { rows -> mapAlbumTracks(parseDeezerTracks(rows), album, artistName) }

    /** `/chart/0/tracks?limit={limit}` (legacy `fetchChartTracks`, bawaan 30). */
    suspend fun chartTracks(limit: Int = 30): AppResult<List<Track>> = tracks("/chart/0/tracks?limit=$limit")

    /** `/chart/0/artists?limit={limit}` (legacy `fetchChartArtists`, bawaan 20); urutan chart, tanpa dedupe. */
    suspend fun chartArtists(limit: Int = 20): AppResult<List<Artist>> =
        list("/chart/0/artists?limit=$limit").map { rows -> mapArtistChart(parseDeezerArtists(rows)) }

    /** `/genre`: daftar genre (baris tanpa ID, termasuk "Semua" ber-ID 0, dibuang). */
    suspend fun genres(): AppResult<List<Genre>> = list("/genre").map { rows -> mapGenres(parseDeezerGenres(rows)) }

    /** `/chart/{genreId}/tracks?limit={limit}` (legacy `fetchGenreTracks`, bawaan 50). */
    suspend fun genreTracks(
        genreId: String,
        limit: Int = 50,
    ): AppResult<List<Track>> = tracks("/chart/${encodeUriComponent(genreId)}/tracks?limit=$limit")

    /** `/chart/{genreId}/artists?limit={limit}` (legacy `fetchGenreArtists`, bawaan 12). */
    suspend fun genreArtists(
        genreId: String,
        limit: Int = 12,
    ): AppResult<List<Artist>> =
        list("/chart/${encodeUriComponent(genreId)}/artists?limit=$limit")
            .map { rows -> mapArtistChart(parseDeezerArtists(rows)) }

    /**
     * `/search?q=&limit=1`: artis dari hasil teratas pencarian bebas (legacy `searchTrackArtist`). Kosong setelah
     * `trim` JS atau tanpa hasil = `Ok(null)`; kosong tidak memicu permintaan.
     */
    suspend fun searchTrackArtist(query: String): AppResult<Artist?> {
        val term = query.trimJs()
        if (term.isEmpty()) return Outcome.Ok(null)
        return list("/search?q=${encodeUriComponent(term)}&limit=1")
            .map { rows -> mapTrackArtist(parseFirstTrackArtist(rows)) }
    }

    /**
     * `/search?q=&limit=N`: lagu hasil pencarian bebas Deezer (daftar, urutan relevansi). Dipakai sebagai cadangan
     * pencarian judul saat Spotify langsung/nexadev gagal atau tak memberi daftar "Terkait". Kosong = `Ok(emptyList())`
     * tanpa permintaan; [limit] dijepit 1..25.
     */
    suspend fun searchTracks(
        query: String,
        limit: Int = 10,
    ): AppResult<List<Track>> {
        val term = query.trimJs()
        if (term.isEmpty()) return Outcome.Ok(emptyList())
        return tracks("/search?q=${encodeUriComponent(term)}&limit=${limit.coerceIn(1, 25)}")
    }

    /* ---------- Irisan 9.3b ---------- */

    /** `/chart/0/playlists?limit={limit}` (legacy `fetchChartPlaylists`, bawaan 12): playlist komunitas yang ramai. */
    suspend fun chartPlaylists(limit: Int = 12): AppResult<List<PlaylistHit>> =
        list("/chart/0/playlists?limit=$limit").map { rows -> mapPlaylistHits(parseDeezerPlaylists(rows)) }

    /**
     * `/search/playlist?q=&limit={limit}` (legacy `searchPlaylists`, bawaan 2). Kosong setelah `trim` JS = daftar
     * kosong tanpa permintaan.
     */
    suspend fun searchPlaylists(
        query: String,
        limit: Int = 2,
    ): AppResult<List<PlaylistHit>> {
        val term = query.trimJs()
        if (term.isEmpty()) return Outcome.Ok(emptyList())
        return list("/search/playlist?q=${encodeUriComponent(term)}&limit=$limit")
            .map { rows -> mapPlaylistHits(parseDeezerPlaylists(rows)) }
    }

    /**
     * `/playlist/{id}`: deskripsi + paling banyak 100 lagu pertama, satu permintaan. `Ok(null)` = badan bukan
     * playlist (tanpa ID/judul).
     */
    suspend fun playlistDetail(playlistId: String): AppResult<PlaylistHitWithTracks?> =
        http
            .getProviderObject("$DEEZER_BASE_URL/playlist/${encodeUriComponent(playlistId)}")
            .map { body -> mapPlaylistDetail(parseDeezerPlaylistDetail(body)) }

    /** `/editorial/0/releases?limit={limit}` (legacy `fetchNewReleases`, bawaan 16): rilis baru pilihan editor. */
    suspend fun newReleases(limit: Int = 16): AppResult<List<NewAlbumHit>> =
        list("/editorial/0/releases?limit=$limit").map { rows -> mapNewReleases(parseDeezerReleases(rows)) }

    /**
     * Lagu untuk satu suasana (legacy `fetchMoodTracks`, bawaan 50): sampai 3 playlist dari `/search/playlist`; isi
     * playlist PERTAMA (berurutan) yang punya >= 10 lagu (setelah baris tanpa judul dibuang) dipakai; bila tidak ada,
     * jatuh ke `/search?q=&limit=`. Kata kunci TIDAK dipangkas dan tidak diperiksa kosong (legacy). Galat permintaan
     * mana pun (termasuk playlist ke-2/3) menggagalkan seluruhnya, seperti legacy (tanpa `try/catch`).
     */
    suspend fun moodTracks(
        query: String,
        limit: Int = 50,
    ): AppResult<List<Track>> {
        val q = encodeUriComponent(query)
        val lists =
            when (val found = list("/search/playlist?q=$q&limit=$MOOD_PLAYLIST_LIMIT")) {
                is Outcome.Err -> return Outcome.Err(found.error)
                is Outcome.Ok -> parseDeezerPlaylists(found.value)
            }
        for (hit in lists) {
            val playlistId = hit.id ?: continue
            val playlistTracks =
                when (val rows = list("/playlist/${encodeUriComponent(playlistId)}/tracks?limit=$limit")) {
                    is Outcome.Err -> return Outcome.Err(rows.error)
                    is Outcome.Ok -> mapDeezerTracks(parseDeezerTracks(rows.value))
                }
            if (playlistTracks.size >= MOOD_MIN_TRACKS) return Outcome.Ok(playlistTracks)
        }
        return tracks("/search?q=$q&limit=$limit")
    }

    /**
     * `/artist/{id}/radio?limit={limit}` dengan id lagu/album (legacy `fetchArtistRadioCandidates`, bawaan 60), untuk
     * menilai genre dan tempo. Lagu tanpa `id` selalu ber-ID `dz-0` (perilaku legacy, lihat `mapRadioCandidates`).
     */
    suspend fun artistRadioCandidates(
        artistId: String,
        limit: Int = 60,
    ): AppResult<List<RadioCandidate>> =
        list("/artist/${encodeUriComponent(artistId)}/radio?limit=$limit")
            .map { rows -> mapRadioCandidates(parseDeezerTrackRefs(rows)) }

    /**
     * `/search?q=artist:"A" track:"T"&limit=5`: baris calon "seed" radio (legacy `findDeezerSeed`). Hanya mengambil;
     * memilih baris yang cocok (judul+artis, lalu artis saja) = pemanggil (Fase 18, N25). Tanda kutip ganda di
     * [title]/[artist] dibuang semua (legacy); tanpa `trim` dan tanpa pemeriksaan kosong.
     */
    suspend fun seedLookup(
        title: String,
        artist: String,
    ): AppResult<List<TrackLookupRow>> = trackLookup(title, artist, SEED_LOOKUP_LIMIT)

    /**
     * Sama dengan [seedLookup] tetapi `limit=8`: baris calon id lagu untuk mencari ISRC (legacy `findDeezerTrackId`).
     * Pemilihan (`pickDeezerTrackId`: judul, artis, selisih durasi <= 4 dtk) = pemanggil (Fase 18, N25).
     */
    suspend fun trackIdLookup(
        title: String,
        artist: String,
    ): AppResult<List<TrackLookupRow>> = trackLookup(title, artist, TRACK_ID_LOOKUP_LIMIT)

    /**
     * `/album/{id}`: id genre album (legacy `fetchAlbumGenreIds`). Hanya angka > 0; tanpa cache sesi (N20). Badan
     * tanpa `genres.data` = daftar kosong.
     */
    suspend fun albumGenreIds(albumId: String): AppResult<List<Long>> =
        http
            .getProviderObject("$DEEZER_BASE_URL/album/${encodeUriComponent(albumId)}")
            .map { body -> parseAlbumGenreIds(body) }

    /** `/track/{id}`: tempo (BPM) lagu, null = tidak diketahui (legacy 0). Tanpa cache sesi (N20). */
    suspend fun trackTempo(deezerTrackId: String): AppResult<Double?> =
        http
            .getProviderObject("$DEEZER_BASE_URL/track/${encodeUriComponent(deezerTrackId)}")
            .map { body -> mapTrackTempo(parseTrackDetail(body)) }

    /**
     * `/track/{id}`: ISRC lagu (huruf besar), null = tidak ada. Pencarian Deezer tidak membawa ISRC, jadi perlu
     * permintaan ini (legacy `fetchTrackIsrc`). Permintaan terpisah dari [trackTempo] (legacy juga terpisah).
     */
    suspend fun trackIsrc(deezerTrackId: String): AppResult<String?> =
        http
            .getProviderObject("$DEEZER_BASE_URL/track/${encodeUriComponent(deezerTrackId)}")
            .map { body -> mapTrackIsrc(parseTrackDetail(body)) }

    private suspend fun trackLookup(
        title: String,
        artist: String,
        limit: Int,
    ): AppResult<List<TrackLookupRow>> {
        val q = "artist:\"${artist.replace("\"", "")}\" track:\"${title.replace("\"", "")}\""
        return list("/search?q=${encodeUriComponent(q)}&limit=$limit")
            .map { rows -> mapTrackLookupRows(parseDeezerTrackRefs(rows)) }
    }

    private suspend fun list(pathAndQuery: String) =
        http.getProviderList("$DEEZER_BASE_URL$pathAndQuery", ProviderListKey.DEEZER)

    private suspend fun tracks(pathAndQuery: String): AppResult<List<Track>> =
        list(pathAndQuery).map { rows -> mapDeezerTracks(parseDeezerTracks(rows)) }
}

private const val MOOD_PLAYLIST_LIMIT = 3
private const val MOOD_MIN_TRACKS = 10
private const val SEED_LOOKUP_LIMIT = 5
private const val TRACK_ID_LOOKUP_LIMIT = 8
