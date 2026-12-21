package com.musicverse.shared.sync

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.error.StorageError
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.domain.catalog.Artist
import com.musicverse.shared.domain.playlist.LIKED_ID as MY_LIKED_ID
import com.musicverse.shared.domain.playlist.isBuiltInPlaylistId
import com.musicverse.shared.domain.playlist.UserPlaylist
import com.musicverse.shared.domain.repository.LibraryRepository
import com.musicverse.shared.domain.repository.UserPlaylistRepository
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.library.isSamePlaylist
import com.musicverse.shared.library.playlistNameKey
import com.musicverse.shared.search.remoteArtistId
import com.musicverse.shared.sync.remote.CoverFallbackResolver
import com.musicverse.shared.sync.remote.LIKED_ID as SPOTIFY_LIKED_ID
import com.musicverse.shared.sync.remote.SpotifyEmbedCovers
import com.musicverse.shared.sync.remote.fillTrackCovers
import com.musicverse.shared.sync.remote.isSpotifyArtistId
import com.musicverse.shared.sync.remote.spotifyRawId
import com.musicverse.shared.sync.remote.isSpotifyPlaylistId
import com.musicverse.shared.sync.remote.tidyCoverUrl
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Hasil menambah satu playlist remote ke Pustaka. */
sealed interface RemoteImportResult {
    /**
     * [added] = lagu yang masuk, [skipped] = lagu yang dilewati (kembar / melewati batas). [skippedTracks] = rincian per
     * lagu beserta alasannya ([SkipReason.AlreadyInPlaylist] atau [SkipReason.PlaylistFull]); bisa kosong walau [skipped] > 0
     * bila penyimpanan tidak mencatat rinciannya.
     */
    data class Added(
        val localId: String,
        val added: Int,
        val skipped: Int,
        val skippedTracks: List<SkippedTrack> = emptyList(),
    ) : RemoteImportResult

    /**
     * Sinkron ulang playlist yang sudah ada di Pustaka: [added] = lagu baru yang masuk (0 = sudah yang terbaru).
     * [skippedTracks] = lagu yang dilewati beserta alasannya; "sudah ada" adalah keadaan normal pada sinkron ulang.
     */
    data class Synced(
        val localId: String,
        val added: Int,
        val skippedTracks: List<SkippedTrack> = emptyList(),
    ) : RemoteImportResult

    /** Playlist ini sudah ada di Pustaka: tidak dibuat dua kali. */
    data object AlreadyInLibrary : RemoteImportResult

    /** Pustaka sudah penuh (batas jumlah playlist). */
    data object LibraryFull : RemoteImportResult

    data object NeedsLogin : RemoteImportResult

    data object Network : RemoteImportResult

    data object Failed : RemoteImportResult
}

/**
 * Halaman Pustaka > Spotify / YouTube Music: melihat daftar playlist di akun, melihat isinya, lalu MENAMBAHKAN satu
 * playlist utuh ke Pustaka sebagai playlist lokal baru. Hanya membaca dari layanan remote (tidak menulis apa pun ke
 * sana) dan tidak membuat tautan sinkron.
 *
 * Aturan:
 * - belum masuk = [LinkResult.NeedsLogin] / [RemoteImportResult.NeedsLogin] tanpa panggilan jaringan;
 * - playlist yang sudah ada di Pustaka TIDAK dibuat dua kali; yang ditawarkan adalah [syncExisting] (hanya menambah
 *   lagu baru). Spotify dikenali lewat `sourceId` playlist buatan (= ID playlist Spotify, sama seperti playlist hasil
 *   tempel tautan, jadi \"Segarkan dari Spotify\" tetap bekerja) ATAU lewat Koleksi (playlist hasil tempel tautan yang
 *   belum jadi buatan, id sama). YouTube Music tidak punya `sourceId` yang aman dipakai di sana, jadi dikenali lewat nama.
 */
class RemoteLibraryImporter(
    private val providers: Map<SyncProvider, RemoteLibraryProvider>,
    private val isSignedIn: suspend (SyncProvider) -> Boolean,
    private val playlists: UserPlaylistRepository,
    private val library: LibraryRepository,
    /** Cadangan sampul dari halaman embed Spotify (tidak resmi); null = nonaktif. */
    private val embedCovers: SpotifyEmbedCovers? = null,
    /** Cadangan sampul judul + artis (iTunes/Deezer); null = nonaktif. */
    private val coverFallback: CoverFallbackResolver? = null,
    /** Episode podcast Spotify -> episode yang bisa diputar (YouTube Music / Apple Podcasts); null = disimpan apa adanya. */
    private val episodeResolver: PodcastEpisodeResolver? = null,
) {
    private suspend fun playable(tracks: List<RemoteTrack>): List<Track> =
        tracks.map { it.track }.let { list -> episodeResolver?.resolveAll(list) ?: list }

    suspend fun signedIn(provider: SyncProvider): Boolean = isSignedIn(provider)

    /** Kode galat terakhir penyedia (diagnosis layar). */
    fun lastError(provider: SyncProvider): String? = providers[provider]?.lastErrorDetail

    suspend fun list(provider: SyncProvider): LinkResult<List<RemotePlaylistRef>> {
        val remote = providers[provider] ?: return LinkResult.Failed
        if (!isSignedIn(provider)) return LinkResult.NeedsLogin
        val result = remote.listPlaylists().toLink()
        return if (result is LinkResult.Ok) LinkResult.Ok(enrichListCovers(provider, result.value)) else result
    }

    /** "Tambah otomatis saat dibuka" berlaku untuk playlist biasa; "Liked Songs" Spotify tidak pernah ditambah otomatis. */
    fun canAutoAdd(
        provider: SyncProvider,
        ref: RemotePlaylistRef,
    ): Boolean = !isSpotifyLiked(provider, ref) && !(provider == SyncProvider.Spotify && isSpotifyArtistId(ref.id))

    /** Jumlah lagu perlu dicari lewat [trackCount]? Tidak untuk "Liked Songs" Spotify (bisa ribuan; terlalu berat). */
    fun canCount(
        provider: SyncProvider,
        ref: RemotePlaylistRef,
    ): Boolean =
        ref.trackCount == null &&
            // Spotify: hanya playlist biasa yang dihitung dengan membuka isinya; "Liked Songs" terlalu besar, artis = lagu teratas.
            !(provider == SyncProvider.Spotify && (ref.id == SPOTIFY_LIKED_ID || !isSpotifyPlaylistId(ref.id)))

    /** Jumlah lagu playlist [ref] (membuka isinya); null bila gagal / belum masuk. Dipakai mengisi daftar yang belum memuat jumlah. */
    suspend fun trackCount(
        provider: SyncProvider,
        ref: RemotePlaylistRef,
    ): Int? {
        val remote = providers[provider] ?: return null
        if (!isSignedIn(provider)) return null
        return (remote.playlistTracks(ref.id) as? Outcome.Ok)?.value?.size
    }

    /** True bila layanan punya tab Album (Spotify, YouTube Music). */
    fun supportsAlbums(provider: SyncProvider): Boolean = providers[provider]?.supportsAlbums == true

    suspend fun listAlbums(provider: SyncProvider): LinkResult<List<RemotePlaylistRef>> {
        val remote = providers[provider] ?: return LinkResult.Failed
        if (!isSignedIn(provider)) return LinkResult.NeedsLogin
        return remote.listAlbums().toLink()
    }

    fun supportsArtists(provider: SyncProvider): Boolean = providers[provider]?.supportsArtists == true

    fun supportsPodcasts(provider: SyncProvider): Boolean = providers[provider]?.supportsPodcasts == true

    suspend fun listArtists(provider: SyncProvider): LinkResult<List<RemotePlaylistRef>> {
        val remote = providers[provider] ?: return LinkResult.Failed
        if (!isSignedIn(provider)) return LinkResult.NeedsLogin
        return remote.listArtists().toLink()
    }

    /**
     * Artis yang diikuti di akun, dalam bentuk [Artist] siap digabung ke daftar "Ikuti artis" MusicVerse
     * ([com.musicverse.shared.search.mergeRemoteFollows]). id = `remoteArtistId(kunci layanan, id asli)` ("spotify:...",
     * "ytmusic:UC..."), sengaja tidak pernah sama dengan id Deezer lokal. Hanya membaca dari layanan.
     */
    suspend fun followableArtists(provider: SyncProvider): LinkResult<List<Artist>> =
        when (val r = listArtists(provider)) {
            is LinkResult.Ok ->
                LinkResult.Ok(
                    r.value
                        .filter { it.name.isNotBlank() }
                        .map { ref -> followableArtist(provider, ref) },
                )
            LinkResult.NeedsLogin -> LinkResult.NeedsLogin
            LinkResult.Network -> LinkResult.Network
            LinkResult.Cancelled -> LinkResult.Cancelled
            else -> LinkResult.Failed
        }

    /** [ref] (artis di akun) sebagai [Artist] untuk daftar "Ikuti artis"; id sama dengan yang dipakai [followableArtists] (anti-dobel). */
    fun followableArtist(
        provider: SyncProvider,
        ref: RemotePlaylistRef,
    ): Artist = Artist(remoteArtistId(provider.key, spotifyRawId(ref.id)), ref.name, ref.coverUrl, 0L)

    suspend fun listPodcasts(provider: SyncProvider): LinkResult<List<RemotePlaylistRef>> {
        val remote = providers[provider] ?: return LinkResult.Failed
        if (!isSignedIn(provider)) return LinkResult.NeedsLogin
        return remote.listPodcasts().toLink()
    }

    suspend fun tracks(
        provider: SyncProvider,
        ref: RemotePlaylistRef,
    ): LinkResult<List<RemoteTrack>> {
        val remote = providers[provider] ?: return LinkResult.Failed
        if (!isSignedIn(provider)) return LinkResult.NeedsLogin
        val result = remote.playlistTracks(ref.id).toLink()
        return if (result is LinkResult.Ok && provider == SyncProvider.Spotify) {
            LinkResult.Ok(enrichTrackCovers(ref, result.value))
        } else {
            result
        }
    }

    /** Isi sampul lagu yang kosong (embed, lalu iTunes/Deezer). Tidak pernah gagal: hasil terburuk = daftar asli. */
    private suspend fun enrichTrackCovers(
        ref: RemotePlaylistRef,
        tracks: List<RemoteTrack>,
    ): List<RemoteTrack> {
        if (tracks.none { it.track.coverUrl.isNullOrBlank() }) return tracks
        val embed = if (ref.id != SPOTIFY_LIKED_ID && isSpotifyPlaylistId(ref.id)) embedCovers?.playlist(ref.id) else null
        return fillTrackCovers(tracks, embed, coverFallback)
    }

    /** Sampul playlist yang kosong (mis. playlist mosaik) dicoba dari halaman embed; maks. [MAX_LIST_ENRICH] per daftar. */
    private suspend fun enrichListCovers(
        provider: SyncProvider,
        refs: List<RemotePlaylistRef>,
    ): List<RemotePlaylistRef> {
        val embed = embedCovers
        if (provider != SyncProvider.Spotify || embed == null) return refs
        val need = refs.filter { it.coverUrl.isNullOrBlank() && it.id != SPOTIFY_LIKED_ID }.take(MAX_LIST_ENRICH)
        if (need.isEmpty()) return refs
        val gate = Semaphore(4)
        val found =
            coroutineScope {
                need.map { r -> async { gate.withPermit { r.id to embed.playlist(r.id)?.playlistCover } } }.awaitAll()
            }.toMap()
        return refs.map { r ->
            val cover = found[r.id]?.takeIf { it.isNotBlank() }
            if (cover == null) r else r.copy(coverUrl = tidyCoverUrl(cover))
        }
    }

    /** True bila [ref] sudah ada di Pustaka (buatan atau Koleksi): tombolnya jadi \"Sinkron ulang\". */
    suspend fun isInLibrary(
        provider: SyncProvider,
        ref: RemotePlaylistRef,
    ): Boolean =
        !isSpotifyLiked(provider, ref) &&
            (existing(provider, ref) != null || sameNameMine(ref) != null || inCollection(provider, ref))

    /**
     * Id [RemotePlaylistRef] di [refs] yang sudah tersimpan di MusicVerse (Playlist saya, termasuk album/podcast yang
     * disimpan, atau Koleksi): sumbernya sama (ID Spotify) ATAU namanya sama dengan playlist yang ada. Satu kali baca
     * penyimpanan untuk seluruh daftar, tanpa panggilan jaringan; dipakai untuk tanda "Sudah ada di MusicVerse".
     */
    suspend fun savedRefIds(
        provider: SyncProvider,
        refs: List<RemotePlaylistRef>,
    ): Set<String> {
        val mine = playlists.playlists().first().filter { !isBuiltInPlaylistId(it.id) }
        val saved = library.savedPlaylists().first()
        val sources = mine.mapNotNullTo(HashSet()) { it.sourceId } + saved.map { it.playlist.id }
        val names = mine.mapTo(HashSet()) { playlistNameKey(it.name) } + saved.map { playlistNameKey(it.playlist.title) }
        val out = HashSet<String>()
        for (ref in refs) {
            if (isSpotifyLiked(provider, ref)) continue
            val sid = sourceIdFor(provider, ref)
            if ((sid != null && sid in sources) || playlistNameKey(ref.name) in names) out += ref.id
        }
        return out
    }

    private suspend fun sameNameMine(ref: RemotePlaylistRef): UserPlaylist? =
        playlists.playlists().first().firstOrNull { !isBuiltInPlaylistId(it.id) && playlistNameKey(it.name) == playlistNameKey(ref.name) }

    suspend fun addToLibrary(
        provider: SyncProvider,
        ref: RemotePlaylistRef,
        tracks: List<RemoteTrack>,
    ): RemoteImportResult {
        if (!isSignedIn(provider)) return RemoteImportResult.NeedsLogin
        if (isSpotifyLiked(provider, ref)) {
            // "Liked Songs" Spotify masuk ke Lagu Disukai bawaan MusicVerse (bukan playlist baru); lagu kembar dilewati.
            return when (val r = playlists.addTracks(MY_LIKED_ID, tracks.map { it.track })) {
                is Outcome.Ok -> RemoteImportResult.Added(MY_LIKED_ID, r.value.added, r.value.skipped, r.value.toSkippedTracks())
                is Outcome.Err -> RemoteImportResult.Failed
            }
        }
        if (existing(provider, ref) != null) return RemoteImportResult.AlreadyInLibrary
        // Sudah ada playlist BERNAMA SAMA di Playlist saya (dari backup, tautan, layanan satunya, atau buatan sendiri):
        // lagunya digabung ke playlist itu (yang sudah ada dilewati), tidak dibuat playlist kembar.
        val sameName = sameNameMine(ref)
        if (sameName != null) {
            return when (val r = playlists.addTracks(sameName.id, playable(tracks))) {
                is Outcome.Ok -> RemoteImportResult.Synced(sameName.id, r.value.added, r.value.toSkippedTracks())
                is Outcome.Err -> RemoteImportResult.Failed
            }
        }
        // Kembar dengan playlist di Koleksi (hasil tempel tautan yang belum jadi buatan): tolak.
        if (twinInCollection(ref, tracks.map { it.track })) return RemoteImportResult.AlreadyInLibrary
        val sourceId = sourceIdFor(provider, ref)
        val created =
            when (val r = playlists.create(ref.name, sourceId)) {
                is Outcome.Ok -> r.value
                is Outcome.Err ->
                    return if (r.error == MvError.Storage(StorageError.Limit)) RemoteImportResult.LibraryFull else RemoteImportResult.Failed
            }
        return when (val r = playlists.addTracks(created.id, playable(tracks))) {
            is Outcome.Ok -> RemoteImportResult.Added(created.id, r.value.added, r.value.skipped, r.value.toSkippedTracks())
            is Outcome.Err -> RemoteImportResult.Failed
        }
    }

    /**
     * Sinkron ulang: tambah lagu yang belum ada ke playlist lokal yang sudah ada (tidak pernah menghapus). Playlist yang
     * baru ada di Koleksi dijadikan playlist buatan dulu (sama seperti tombol \"Tambah/Perbarui playlist\" di Cari).
     */
    suspend fun syncExisting(
        provider: SyncProvider,
        ref: RemotePlaylistRef,
        tracks: List<RemoteTrack>,
    ): RemoteImportResult {
        if (!isSignedIn(provider)) return RemoteImportResult.NeedsLogin
        if (isSpotifyLiked(provider, ref)) return addToLibrary(provider, ref, tracks)
        val target =
            existing(provider, ref)
                ?: sameNameMine(ref)
                ?: if (inCollection(provider, ref)) {
                    when (val r = playlists.create(ref.name, ref.id)) {
                        is Outcome.Ok -> r.value
                        is Outcome.Err ->
                            return if (r.error == MvError.Storage(StorageError.Limit)) RemoteImportResult.LibraryFull else RemoteImportResult.Failed
                    }
                } else {
                    return RemoteImportResult.Failed
                }
        return when (val r = playlists.addTracks(target.id, playable(tracks))) {
            is Outcome.Ok -> RemoteImportResult.Synced(target.id, r.value.added, r.value.toSkippedTracks())
            is Outcome.Err -> RemoteImportResult.Failed
        }
    }

    private fun isSpotifyLiked(
        provider: SyncProvider,
        ref: RemotePlaylistRef,
    ): Boolean = provider == SyncProvider.Spotify && ref.id == SPOTIFY_LIKED_ID

    /**
     * `sourceId` playlist buatan = ID playlist Spotify (dipakai "Segarkan dari Spotify"). Album/artis/podcast BUKAN playlist
     * Spotify, jadi tidak diberi `sourceId` dan dikenali lewat nama, seperti YouTube Music.
     */
    private fun sourceIdFor(
        provider: SyncProvider,
        ref: RemotePlaylistRef,
    ): String? = if (provider == SyncProvider.Spotify && isSpotifyPlaylistId(ref.id)) ref.id else null

    private suspend fun existing(
        provider: SyncProvider,
        ref: RemotePlaylistRef,
    ): UserPlaylist? {
        val key = sourceIdFor(provider, ref)
        return playlists.playlists().first().firstOrNull {
            if (isBuiltInPlaylistId(it.id)) return@firstOrNull false
            if (key != null) it.sourceId == key else it.sourceId == null && it.name == ref.name
        }
    }

    private suspend fun twinInCollection(
        ref: RemotePlaylistRef,
        tracks: List<Track>,
    ): Boolean = library.savedPlaylists().first().any { isSamePlaylist(it.playlist.title, it.playlist.tracks, ref.name, tracks) }

    private suspend fun inCollection(
        provider: SyncProvider,
        ref: RemotePlaylistRef,
    ): Boolean =
        provider == SyncProvider.Spotify && isSpotifyPlaylistId(ref.id) && library.savedPlaylists().first().any { it.playlist.id == ref.id }
}

private const val MAX_LIST_ENRICH = 12

private fun <T> com.musicverse.shared.core.result.AppResult<T>.toLink(): LinkResult<T> =
    when (this) {
        is Outcome.Ok -> LinkResult.Ok(value)
        is Outcome.Err ->
            when {
                error.isAuthFailure() -> LinkResult.NeedsLogin
                error is MvError.Network -> LinkResult.Network
                error == MvError.Cancelled -> LinkResult.Cancelled
                else -> LinkResult.Failed
            }
    }
