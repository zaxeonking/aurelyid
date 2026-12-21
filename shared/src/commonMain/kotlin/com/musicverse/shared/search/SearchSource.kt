package com.musicverse.shared.search

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.remote.AppleMusicLinkApi
import com.musicverse.shared.data.remote.DeezerApi
import com.musicverse.shared.data.dto.YoutubeHitDto
import com.musicverse.shared.data.remote.SpotifySourceApi
import com.musicverse.shared.data.remote.YOUTUBE_MUSIC_ORIGIN
import com.musicverse.shared.data.remote.YoutubeApi
import com.musicverse.shared.domain.audio.PlaybackMetadata
import com.musicverse.shared.domain.playlist.RemotePlaylist
import com.musicverse.shared.domain.track.ImportLink
import com.musicverse.shared.domain.track.PlaylistUrlValidation
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.extractSpotifyTrackId
import com.musicverse.shared.sync.remote.SpotifyOembedCovers
import com.musicverse.shared.sync.remote.YoutubeMusicLinkApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

/**
 * Sumber data untuk [SearchRunner] (D21-1: pemetaan jenis masukan -> API). Antarmuka kecil supaya pelari bisa dites
 * tanpa jaringan; satu-satunya implementasi produksi adalah [SpotifySearchSource].
 */
interface SearchSource {
    /** Hasil teratas pencarian judul (legacy `searchTrackByTitle`). */
    suspend fun searchTop(query: String): AppResult<PlaybackMetadata>

    /** Info satu lagu dari tautan Spotify yang sudah dinormalkan (legacy `searchTrackByLink`). */
    suspend fun trackByLink(url: String): AppResult<PlaybackMetadata>

    /** Playlist dari tautan yang SUDAH divalidasi (legacy `fetchPlaylist`). */
    suspend fun fetchPlaylist(target: PlaylistUrlValidation.Valid): AppResult<RemotePlaylist>

    /** Lagu "Terkait" (legacy `searchRelatedTracks`); gagal = daftar kosong, tidak pernah galat. */
    suspend fun related(query: String): List<PlaybackMetadata>

    /**
     * Isi tautan Apple Music / YouTube Music (playlist, album, artis, lagu). Bawaan: [MvError.Unsupported] supaya
     * sumber lain (mis. tiruan di tes) tidak wajib mengimplementasikannya.
     */
    suspend fun fetchLink(link: ImportLink): AppResult<RemotePlaylist> = Outcome.Err(MvError.Unsupported)
}

/**
 * [SearchSource] di atas [SpotifySourceApi] (Spotify langsung + nexadev sebagai cadangan; sudah ditulis di 9.5).
 *
 * [deezer] (opsional) = cadangan BARU (beda dari legacy): token anonim Spotify sering ditolak, jadi tanpa ini hasil
 * judul hanya satu lagu dan "Terkait" kosong. Dengan [deezer]: hasil teratas jatuh ke Deezer bila Spotify DAN nexadev
 * gagal, dan "Terkait" jatuh ke daftar lagu Deezer bila Spotify kosong.
 */
class SpotifySearchSource(
    private val api: SpotifySourceApi,
    private val deezer: DeezerApi? = null,
    private val oembed: SpotifyOembedCovers? = null,
    private val apple: AppleMusicLinkApi? = null,
    private val youtube: YoutubeMusicLinkApi? = null,
    /** Sumber utama pencarian judul (satu permintaan untuk hasil teratas + "Terkait"); null = rantai lama saja. */
    private val youtubeSearch: YoutubeApi? = null,
) : SearchSource {
    private val songsLock = Mutex()

    /** Hasil per kata kunci selama aplikasi hidup, paling banyak [SONGS_CACHE_MAX]. */
    private val songsCache = LinkedHashMap<String, List<PlaybackMetadata>>()

    /** `searchTop` dan `related` berjalan bersamaan: kunci ini membuat keduanya berbagi satu permintaan. */
    private suspend fun youtubeSongs(query: String): List<PlaybackMetadata> {
        val api = youtubeSearch ?: return emptyList()
        val key = query.trim().lowercase()
        return songsLock.withLock {
            songsCache[key] ?: (api.searchSongs(query, YOUTUBE_SEARCH_TIMEOUT_MS) as? Outcome.Ok)
                ?.value
                .orEmpty()
                .map { it.toMetadata() }
                .also { found ->
                    if (found.isNotEmpty()) {
                        if (songsCache.size >= SONGS_CACHE_MAX) songsCache.remove(songsCache.keys.first())
                        songsCache[key] = found
                    }
                }
        }
    }

    override suspend fun fetchLink(link: ImportLink): AppResult<RemotePlaylist> =
        when (link) {
            is ImportLink.Apple -> apple?.fetch(link) ?: Outcome.Err(MvError.Unsupported)
            is ImportLink.Youtube -> youtube?.fetch(link) ?: Outcome.Err(MvError.Unsupported)
        }

    override suspend fun searchTop(query: String): AppResult<PlaybackMetadata> {
        youtubeSongs(query).firstOrNull()?.let { return Outcome.Ok(it) }
        val primary = api.searchTrackByTitle(query)
        if (primary is Outcome.Ok || deezer == null) return primary
        if ((primary as Outcome.Err).error == MvError.Cancelled) return primary
        val hit = (deezer.searchTracks(query, 1) as? Outcome.Ok)?.value?.firstOrNull()
        return if (hit != null) Outcome.Ok(hit.toMetadata()) else primary
    }

    override suspend fun trackByLink(url: String): AppResult<PlaybackMetadata> = api.trackByLink(url)

    override suspend fun fetchPlaylist(target: PlaylistUrlValidation.Valid): AppResult<RemotePlaylist> {
        val result = api.fetchPlaylist(target)
        if (result !is Outcome.Ok) return result
        var playlist = result.value
        // Sampul per lagu: nexadev dulu (cocok lewat ID lagu), Deezer hanya untuk sisa yang masih kosong.
        if (playlist.tracks.any { it.coverUrl.isNullOrBlank() }) {
            playlist = applyCovers(playlist, api.coversViaNexa(target))
        }
        if (oembed != null) {
            // oEmbed Spotify (cocok lewat ID lagu) dulu: pasti benar; Deezer (tebakan judul+artis) hanya untuk sisanya.
            val ids = playlist.tracks.filter { it.coverUrl.isNullOrBlank() }.mapNotNull { it.externalUrl?.let(::extractSpotifyTrackId) }
            if (ids.isNotEmpty()) playlist = applyCovers(playlist, oembed.trackCovers(ids))
        }
        return Outcome.Ok(if (deezer == null) playlist else fillMissingCovers(playlist, deezer))
    }

    override suspend fun related(query: String): List<PlaybackMetadata> {
        val viaYoutube = youtubeSongs(query)
        if (viaYoutube.isNotEmpty()) return viaYoutube
        val viaSpotify = api.searchRelatedTracks(query)
        if (viaSpotify.isNotEmpty() || deezer == null) return viaSpotify
        return (deezer.searchTracks(query, 10) as? Outcome.Ok)?.value.orEmpty().map { it.toMetadata() }
    }
}

private const val SONGS_CACHE_MAX = 20
private const val YOUTUBE_SEARCH_TIMEOUT_MS = 6_000L
private val SMALL_THUMBNAIL = Regex("=w\\d+-h\\d+")

private fun YoutubeHitDto.toMetadata(): PlaybackMetadata =
    PlaybackMetadata(
        title = title,
        artistText = artist,
        album = album,
        durationSeconds = durationSec?.toInt(),
        year = null,
        // Thumbnail hasil cari kecil (120 px); minta ukuran yang layak untuk sampul.
        coverUrl = cover.replace(SMALL_THUMBNAIL, "=w544-h544").ifBlank { null },
        // Tautan wajib ada: "Terkait" membuang lagu tanpa tautan.
        spotifyUrl = "$YOUTUBE_MUSIC_ORIGIN/watch?v=$id",
    )

private fun Track.toMetadata(): PlaybackMetadata =
    PlaybackMetadata(
        title = title,
        artistText = artistText,
        album = album,
        durationSeconds = durationSeconds,
        year = null,
        coverUrl = coverUrl,
        spotifyUrl = externalUrl,
    )

/**
 * Mengisi sampul lagu yang kosong dari [covers] (kunci = ID lagu Spotify). Sampul yang sudah ada tidak disentuh.
 * Sampul playlist ikut terisi dari lagu pertama yang punya sampul bila sebelumnya kosong.
 */
private fun applyCovers(
    playlist: RemotePlaylist,
    covers: Map<String, String>,
): RemotePlaylist {
    if (covers.isEmpty()) return playlist
    val tracks =
        playlist.tracks.map { track ->
            if (!track.coverUrl.isNullOrBlank()) {
                track
            } else {
                track.externalUrl
                    ?.let(::extractSpotifyTrackId)
                    ?.let(covers::get)
                    ?.let { track.copy(coverUrl = it) }
                    ?: track
            }
        }
    val cover = playlist.coverUrl?.takeIf { it.isNotBlank() } ?: tracks.firstNotNullOfOrNull { it.coverUrl }
    return playlist.copy(tracks = tracks, coverUrl = cover)
}

/** Paling banyak lagu tanpa sampul yang dicarikan sampulnya per playlist, dan berapa pencarian yang berjalan bersamaan. */
private const val COVER_FILL_MAX = 200
private const val COVER_FILL_PARALLEL = 5

/**
 * Sumber playlist Spotify (halaman embed / cadangan nexadev) sering tidak membawa sampul per lagu, jadi di Koleksi
 * semuanya jatuh ke sampul cadangan. Pencarian satuan punya sampul karena datang dari katalog Deezer; di sini lagu
 * yang sampulnya kosong dicarikan di Deezer dengan "artis judul". Hanya dipakai bila judul DAN artis hasilnya cocok
 * (jangan sampai salah gambar); yang tidak cocok/gagal dibiarkan kosong. Sampul playlist ikut terisi dari lagu
 * pertama yang ketemu bila sebelumnya kosong. Tidak pernah menggagalkan impor.
 */
private suspend fun fillMissingCovers(
    playlist: RemotePlaylist,
    deezer: DeezerApi,
): RemotePlaylist {
    val missing = playlist.tracks.withIndex().filter { it.value.coverUrl.isNullOrBlank() }.take(COVER_FILL_MAX)
    if (missing.isEmpty()) return playlist
    val gate = Semaphore(COVER_FILL_PARALLEL)
    val found: Map<Int, String> =
        coroutineScope {
            missing
                .map { (index, track) ->
                    async {
                        gate.withPermit {
                            val hit =
                                (deezer.searchTracks("${track.artistText} ${track.title}", 5) as? Outcome.Ok)
                                    ?.value
                                    ?.firstOrNull { !it.coverUrl.isNullOrBlank() && sameSong(track, it) }
                            hit?.coverUrl?.let { index to it }
                        }
                    }
                }.awaitAll()
                .filterNotNull()
                .toMap()
        }
    if (found.isEmpty()) return playlist
    val tracks = playlist.tracks.mapIndexed { i, t -> found[i]?.let { t.copy(coverUrl = it) } ?: t }
    val cover = playlist.coverUrl?.takeIf { it.isNotBlank() } ?: tracks.firstNotNullOfOrNull { it.coverUrl }
    return playlist.copy(tracks = tracks, coverUrl = cover)
}

private fun normalizeForMatch(text: String): String =
    text
        .lowercase()
        .replace(Regex("\\(.*?\\)|\\[.*?]"), " ")
        .replace(Regex("[^\\p{L}\\p{N}]+"), "")

private fun sameSong(
    wanted: Track,
    hit: Track,
): Boolean {
    val t1 = normalizeForMatch(wanted.title)
    val t2 = normalizeForMatch(hit.title)
    if (t1.isEmpty() || t2.isEmpty()) return false
    val titleOk = t1 == t2 || t1.contains(t2) || t2.contains(t1)
    val a1 = normalizeForMatch(wanted.artistText.substringBefore(','))
    val a2 = normalizeForMatch(hit.artistText)
    val artistOk = a1.isEmpty() || a2.isEmpty() || a2.contains(a1) || a1.contains(a2)
    return titleOk && artistOk
}
