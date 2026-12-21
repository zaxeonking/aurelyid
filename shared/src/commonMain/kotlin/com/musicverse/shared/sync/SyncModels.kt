package com.musicverse.shared.sync

import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.domain.playlist.BulkAddResult
import com.musicverse.shared.domain.track.Track

/** Layanan musik yang bisa ditautkan ke akun pengguna. [key] dipakai sebagai nilai tersimpan: JANGAN diubah. */
enum class SyncProvider(
    val key: String,
) {
    Spotify("spotify"),
    YoutubeMusic("ytmusic"),
    AppleMusic("applemusic"),
    ;

    companion object {
        fun fromKey(key: String): SyncProvider? = entries.firstOrNull { it.key == key }
    }
}

/**
 * Alasan satu lagu dilewati saat sinkron / impor. Urutan = urutan tampil di layar. JANGAN menyimpan [name] ke penyimpanan
 * tanpa memikirkan migrasi; nilai ini hanya untuk laporan sesaat.
 */
enum class SkipReason {
    /** Playlist tujuan sudah penuh (batas 1.000 lagu). */
    PlaylistFull,

    /** Pencarian di layanan GAGAL (jaringan/respons): dicoba lagi pada sinkron berikutnya. */
    SearchFailed,

    /** Pencarian berhasil tetapi tidak ada hasil sama sekali: dicoba lagi pada sinkron berikutnya. */
    NoSearchResult,

    /** Ada hasil pencarian, tetapi tidak ada yang cukup mirip (judul/artis/durasi): dicoba lagi pada sinkron berikutnya. */
    LowMatch,

    /** Dulu pernah ada di playlist ini (sinkron sebelumnya) lalu dihapus di sini, jadi tidak dimasukkan lagi. */
    RemovedHere,

    /** Dulu pernah ada di layanan lalu dihapus di sana, jadi tidak dikirim lagi. */
    RemovedThere,

    /** Lagu yang sama muncul lebih dari sekali dalam daftar (atau dua lagu cocok ke lagu layanan yang sama). */
    DuplicateInList,

    /** Sudah ada di playlist tujuan (judul/artis/ISRC sama). */
    AlreadyInPlaylist,

    /** Judul kosong, jadi tidak bisa dicocokkan. */
    NoTitle,

    /** Baris dari layanan yang tidak bisa dibaca (tanpa data lagu / tanpa ID); judulnya tidak diketahui. */
    Unreadable,
}

/** Lagu yang dilewati beserta [reason]-nya. [title]/[artist] kosong pada [SkipReason.Unreadable]. */
data class SkippedTrack(
    val title: String,
    val artist: String,
    val reason: SkipReason,
)

fun skippedOf(
    track: Track,
    reason: SkipReason,
): SkippedTrack = SkippedTrack(track.title.trim(), track.artistText.trim(), reason)

/** Rincian lewatan tambah-banyak -> [SkippedTrack] ([SkipReason.PlaylistFull] bila penuh, selain itu [SkipReason.AlreadyInPlaylist]). */
fun BulkAddResult.toSkippedTracks(): List<SkippedTrack> =
    items.map { skippedOf(it.track, if (it.overLimit) SkipReason.PlaylistFull else SkipReason.AlreadyInPlaylist) }

/** Kelompokkan per alasan, urut menurut [SkipReason]; alasan tanpa lagu tidak muncul. */
fun List<SkippedTrack>.groupedByReason(): List<Pair<SkipReason, List<SkippedTrack>>> =
    SkipReason.entries.mapNotNull { reason -> filter { it.reason == reason }.takeIf { it.isNotEmpty() }?.let { reason to it } }

/** Arah sinkron per playlist. Sinkron v1 hanya MENAMBAH; tidak pernah menghapus lagu di sisi mana pun. */
enum class SyncDirection {
    TwoWay,
    PullOnly,
    PushOnly,
}

data class RemotePlaylistRef(
    val id: String,
    val name: String,
    val trackCount: Int?,
    /** Sampul playlist dari layanan (http/https), null bila tidak ada. */
    val coverUrl: String? = null,
)

/** Lagu di sisi remote. [providerId] = ID lagu di layanan itu (ID lagu Spotify / `videoId` YouTube). */
data class RemoteTrack(
    val providerId: String,
    val track: Track,
)

/** Tautan satu playlist lokal ke satu playlist remote, plus "dasar" (ID lagu yang terlihat saat sinkron terakhir). */
data class SyncLink(
    val localId: String,
    val provider: SyncProvider,
    val remoteId: String,
    val remoteName: String,
    val direction: SyncDirection,
    val baseKeys: Set<String>,
    val lastSyncedAt: Long,
)

/** Kontrak satu layanan remote. Implementasi: `remote/SpotifyRestLibraryProvider`, `remote/YoutubeMusicLibraryProvider`. */
interface RemoteLibraryProvider {
    val provider: SyncProvider

    /**
     * Kode galat terakhir (mis. `http_429`, `network`, `not_json`) HANYA untuk diagnosis di layar; tanpa isi respons,
     * token, atau cookie. Null bila belum ada galat atau penyedia tidak mencatatnya.
     */
    val lastErrorDetail: String? get() = null

    suspend fun listPlaylists(): AppResult<List<RemotePlaylistRef>>

    /** True bila layanan punya tab Album di akun (Spotify, YouTube Music, Apple Music). */
    val supportsAlbums: Boolean get() = false

    /** Album tersimpan di akun; id = id album yang bisa dibuka lewat [playlistTracks]. Bawaan: kosong. */
    suspend fun listAlbums(): AppResult<List<RemotePlaylistRef>> = Outcome.Ok(emptyList())

    /** True bila layanan punya tab Artists di akun (YouTube Music dan Apple Music). */
    val supportsArtists: Boolean get() = false

    /** Artis yang diikuti; id = `browseId` artis (UC...), bisa dibuka lewat [playlistTracks]. Bawaan: kosong. */
    suspend fun listArtists(): AppResult<List<RemotePlaylistRef>> = Outcome.Ok(emptyList())

    /** True bila layanan punya tab Podcasts di akun (hanya YouTube Music). */
    val supportsPodcasts: Boolean get() = false

    /** Podcast yang disimpan; id = `browseId` acara (MPSP...), bisa dibuka lewat [playlistTracks]. Bawaan: kosong. */
    suspend fun listPodcasts(): AppResult<List<RemotePlaylistRef>> = Outcome.Ok(emptyList())

    /**
     * Jumlah baris yang TIDAK bisa dibaca (tanpa data lagu/ID) pada pembacaan [playlistTracks] terakhir, supaya sinkron
     * bisa melaporkan "dilewati: tidak terbaca". Bawaan 0 = penyedia tidak mencatat / tidak ada yang terbuang.
     */
    val lastDroppedRows: Int get() = 0

    suspend fun playlistTracks(playlistId: String): AppResult<List<RemoteTrack>>

    suspend fun createPlaylist(name: String): AppResult<RemotePlaylistRef>

    suspend fun addTracks(
        playlistId: String,
        providerIds: List<String>,
    ): AppResult<Unit>

    /** Kandidat lagu di layanan ini untuk lagu lokal [track] (dipakai bila ID layanan tidak diketahui). */
    suspend fun searchCandidates(track: Track): AppResult<List<RemoteTrack>>
}
