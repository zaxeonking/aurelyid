package com.musicverse.shared.home

import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.result.getOrNull
import com.musicverse.shared.core.text.normalizeSearchText
import com.musicverse.shared.domain.catalog.Artist
import com.musicverse.shared.domain.catalog.Genre
import com.musicverse.shared.domain.catalog.NewAlbumHit
import com.musicverse.shared.domain.catalog.PlaylistHit
import com.musicverse.shared.domain.catalog.PlaylistHitWithTracks
import com.musicverse.shared.domain.track.Track
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private const val CHART_TRACKS_LIMIT = 30
private const val RADIO_LIMIT = 20
private const val GENRE_TRACKS_LIMIT = 50
private const val GENRE_ARTISTS_LIMIT = 12
private const val MOOD_TRACKS_LIMIT = 50
private const val CHART_PLAYLISTS_LIMIT = 14
private const val NEW_RELEASES_LIMIT = 16

/**
 * Bahan Beranda dan tab Cari (legacy `services/homeFeed.ts`): semuanya dari Deezer lewat [HomeDataSource], disimpan
 * di [HomeCache] dengan masa berlaku. Tidak ada fungsi di sini yang melempar galat jaringan: gagal + ada salinan
 * lama = salinan lama; gagal tanpa salinan = null, dan bagian itu tidak tampil.
 *
 * Dua jenis "kosong" yang SENGAJA berbeda (cermin legacy):
 *  - Daftar yang diambil apa adanya (chart, radio artis, genre, rilis baru): daftar kosong adalah jawaban sah dan
 *    ikut di-cache.
 *  - Yang di legacy melempar `Error('empty')` (suasana, deretan playlist, detail playlist): kosong = gagal, tidak
 *    di-cache dan tidak menimpa salinan lama (D21-4).
 *
 * Tidak dibawa: `searchCache` memori di `artistSearchStore.cachedArtistSearch`. Hasilnya sudah di-cache 30 hari per
 * nama oleh [resolveArtistByName]; cache memori itu hanya menghemat permintaan pada sesi yang sama.
 */
class HomeFeedService(
    private val source: HomeDataSource,
    private val cache: HomeCache,
) {
    private val tracksCodec = ListCodec(TrackCodec)
    private val artistsCodec = ListCodec(ArtistCodec)
    private val playlistsCodec = ListCodec(PlaylistHitCodec)

    suspend fun chartTracks(): List<Track>? =
        cache.cached(HomeCacheKeys.CHART_TRACKS, HomeTtl.CHART, tracksCodec) {
            source.chartTracks(CHART_TRACKS_LIMIT).getOrNull()
        }

    /** Lagu rekomendasi (radio artis) untuk satu benih. */
    suspend fun artistRadio(artistId: String): List<Track>? =
        cache.cached(HomeCacheKeys.radio(artistId), HomeTtl.RADIO, tracksCodec) {
            source.artistRadio(artistId, RADIO_LIMIT).getOrNull()
        }

    /**
     * Artis (dengan foto) dari nama artis yang pernah didengar: hasil pertama pencarian artis. Nama kosong (setelah
     * normalisasi) = null tanpa permintaan; tanpa hasil = null dan TIDAK di-cache (legacy melempar `not found`).
     */
    suspend fun resolveArtistByName(name: String): Artist? {
        val key = normalizeSearchText(name)
        if (key.isEmpty()) return null
        return cache.cached(HomeCacheKeys.artistByName(key), HomeTtl.ARTIST, ArtistCodec) {
            // Pilih yang namanya paling cocok (persis, lalu mengandung), bukan sekadar hasil pertama:
            // hasil pertama Deezer sering artis lain. Tanpa kecocokan = null (tidak disimpan di cache).
            val results = source.searchArtists(name).getOrNull().orEmpty()
            results.firstOrNull { normalizeSearchText(it.name) == key }
                ?: results.firstOrNull { sameArtist(it.name, name) }
        }
    }

    /** Artis dari kata kunci yang pernah dicari (judul atau nama artis): artis dari hasil teratas pencarian bebas. */
    suspend fun resolveArtistByQuery(query: String): Artist? {
        val key = normalizeSearchText(query)
        if (key.isEmpty()) return null
        return cache.cached(HomeCacheKeys.artistBySeed(key), HomeTtl.ARTIST, ArtistCodec) {
            source.searchTrackArtist(query).getOrNull()
        }
    }

    /**
     * Id genre artis (lewat album salah satu lagunya). Disimpan sebagai teks "1,2" di cache; "-" = sudah dicek dan
     * memang tidak ada genre (supaya tidak ditanyakan lagi tiap Beranda dibuka). Gagal jaringan = null, tidak di-cache.
     */
    suspend fun artistGenreIds(
        artist: String,
        sampleTitle: String,
    ): List<Long>? {
        val key = normalizeSearchText(artist)
        if (key.isEmpty() || sampleTitle.isBlank()) return null
        val text =
            cache.cached(HomeCacheKeys.artistGenres(key), HomeTtl.ARTIST, TextCodec) {
                source.artistGenreIds(artist, sampleTitle).getOrNull()?.joinToString(",")?.ifEmpty { "-" }
            } ?: return null
        return text.split(',').mapNotNull { it.toLongOrNull() }
    }

    /* ---------- Tab Cari (kosong) ---------- */

    suspend fun genres(): List<Genre>? =
        cache.cached(HomeCacheKeys.GENRES, HomeTtl.GENRES, ListCodec(GenreCodec)) {
            source.genres().getOrNull()
        }

    suspend fun browseGenres(): List<Genre>? =
        cache.cached("mv:browse:ytm-genres:k1", HomeTtl.LIST, ListCodec(GenreCodec)) {
            source.browseGenres().getOrNull()
        }

    suspend fun genreTracks(genreId: String): List<Track>? =
        cache.cached(HomeCacheKeys.genreTracks(genreId), HomeTtl.LIST, tracksCodec) {
            source.genreTracks(genreId, GENRE_TRACKS_LIMIT).getOrNull()
        }

    suspend fun genreArtists(genreId: String): List<Artist>? =
        cache.cached(HomeCacheKeys.genreArtists(genreId), HomeTtl.LIST, artistsCodec) {
            source.genreArtists(genreId, GENRE_ARTISTS_LIMIT).getOrNull()
        }

    /** Lagu satu suasana; kosong = gagal (legacy `empty`). Kunci cache = kata kunci yang dinormalkan. */
    suspend fun moodTracks(query: String): List<Track>? =
        cache.cached(HomeCacheKeys.mood(normalizeSearchText(query)), HomeTtl.MOOD, tracksCodec) {
            source.moodTracks(query, MOOD_TRACKS_LIMIT).getOrNull()?.takeIf { it.isNotEmpty() }
        }

    /* ---------- Beranda ala StreamBeats ---------- */

    suspend fun chartPlaylists(): List<PlaylistHit>? =
        cache.cached(HomeCacheKeys.CHART_PLAYLISTS, HomeTtl.CHART, playlistsCodec) {
            source.chartPlaylists(CHART_PLAYLISTS_LIMIT).getOrNull()
        }

    suspend fun newReleases(): List<NewAlbumHit>? =
        cache.cached(HomeCacheKeys.NEW_RELEASES, HomeTtl.CHART, ListCodec(NewAlbumHitCodec)) {
            source.newReleases(NEW_RELEASES_LIMIT).getOrNull()
        }

    /**
     * Gabungan playlist dari beberapa kata kunci (satu permintaan per kata kunci; hasilnya di-cache per deretan).
     * Playlist tanpa sampul dan duplikat (menurut id) dibuang; kata kunci yang gagal dilewati dan sisanya tetap
     * dipakai; tidak ada yang tersisa = gagal.
     */
    suspend fun shelfPlaylists(
        shelfId: String,
        queries: List<String>,
        perQuery: Int,
    ): List<PlaylistHit>? =
        cache.cached(HomeCacheKeys.shelf(shelfId), HomeTtl.SHELF, playlistsCodec) {
            val seen = HashSet<String>()
            val out = ArrayList<PlaylistHit>()
            for (query in queries) {
                when (val found = source.searchPlaylists(query, perQuery)) {
                    is Outcome.Ok ->
                        for (hit in found.value) {
                            if (hit.id in seen || hit.coverUrl.isNullOrEmpty()) continue
                            seen += hit.id
                            out += hit
                        }
                    // Satu kata kunci gagal: lainnya tetap dipakai. Pembatalan sungguhan tetap merambat.
                    is Outcome.Err -> currentCoroutineContext().ensureActive()
                }
            }
            out.takeIf { it.isNotEmpty() }
        }

    /** Deretan dari definisinya; null bila sumbernya bukan daftar playlist kata kunci. */
    suspend fun shelfPlaylists(shelf: ShelfDef): List<PlaylistHit>? {
        val def = shelf.source as? ShelfSource.Playlists ?: return null
        return shelfPlaylists(shelf.id, def.queries, def.perQuery)
    }

    /** Deskripsi + lagu satu playlist (halaman detail); tanpa lagu = gagal (legacy `empty`). */
    suspend fun playlistDetail(playlistId: String): PlaylistHitWithTracks? =
        cache.cached(HomeCacheKeys.playlist(playlistId), HomeTtl.PLAYLIST, PlaylistHitWithTracksCodec) {
            source.playlistDetail(playlistId).getOrNull()?.takeIf { it.tracks.isNotEmpty() }
        }
}
