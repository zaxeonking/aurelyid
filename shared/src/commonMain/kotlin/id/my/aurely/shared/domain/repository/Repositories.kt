package id.my.aurely.shared.domain.repository

import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.domain.download.Download
import id.my.aurely.shared.domain.download.DownloadSettings
import id.my.aurely.shared.domain.download.SavedDownloadQueue
import id.my.aurely.shared.domain.history.PlayLogEntry
import id.my.aurely.shared.domain.history.RecentPlay
import id.my.aurely.shared.domain.library.LibraryPrefs
import id.my.aurely.shared.domain.player.PlayerPrefs
import id.my.aurely.shared.domain.player.SavedSession
import id.my.aurely.shared.domain.playlist.BulkAddResult
import id.my.aurely.shared.domain.playlist.RemotePlaylist
import id.my.aurely.shared.domain.playlist.SavedPlaylist
import id.my.aurely.shared.domain.playlist.TransferMode
import id.my.aurely.shared.domain.playlist.TransferResult
import id.my.aurely.shared.domain.playlist.UserPlaylist
import id.my.aurely.shared.domain.playlist.isPodcastEpisodeTrack
import id.my.aurely.shared.domain.track.Track
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import id.my.aurely.shared.domain.playlist.UserPlaylistSummary
import id.my.aurely.shared.domain.playlist.toSummary

/**
 * Koleksi dan "Baru diputar" (`05` §6, legacy `libraryStorage.ts`). Penyimpanan = SQLDelight (`SqlLibraryRepository`).
 * Menyimpang dari sketsa `05`: `remove`/`addRecent` mengembalikan [AppResult] (penulisan bisa gagal), bukan `Unit`.
 */
interface LibraryRepository {
    /** Terbaru disimpan di atas (`savedAt` menurun, seri = urutan simpan). */
    fun savedPlaylists(): Flow<List<SavedPlaylist>>

    /**
     * Menyimpan atau memperbarui playlist di Koleksi (`upsertSavedPlaylist`, `libraryStorage.ts`). Playlist harus lolos
     * [id.my.aurely.shared.domain.playlist.normalizeForCollection] (tautan playlist Spotify valid dengan id sama;
     * hasil pencarian ditolak), kalau tidak `Storage(Invalid)` (legacy membedakan `single` dan `invalid`; di sini
     * keduanya `Invalid`). Id yang sama diganti di tempat dan `savedAt` = sekarang; id baru ditambah di depan,
     * `Storage(Limit)` bila sudah 30 (legacy tidak membuang yang lama diam-diam).
     */
    suspend fun upsert(playlist: RemotePlaylist): AppResult<SavedPlaylist>

    suspend fun remove(ids: List<String>): AppResult<Unit>

    /** Terbaru di atas, satu per lagu ("lagu sama" = `recentKey`), maks. 20. */
    fun recent(): Flow<List<RecentPlay>>

    /**
     * Pemutaran ulang memindahkan lagu ke atas (bukan menggandakan). Putar ulang dari riwayat (tanpa playlist asal)
     * mewarisi playlist asal entri sebelumnya; judul playlist hanya dicatat bila id ada (`addRecentPlay`).
     */
    suspend fun addRecent(
        track: Track,
        sourcePlaylistId: String?,
        sourcePlaylistTitle: String?,
    ): AppResult<Unit>

    /** Mengosongkan "Baru diputar" saja (legacy `clearRecent`); log pemutaran untuk Riwayat tidak disentuh. */
    suspend fun clearRecent(): AppResult<Unit>

    /** Preferensi tampilan Koleksi; default grid + recent bila belum ada/rusak. */
    suspend fun prefs(): LibraryPrefs

    suspend fun setPrefs(prefs: LibraryPrefs): AppResult<Unit>
}

/** Log pemutaran lengkap untuk Riwayat/statistik (maks. 1.500; yang lebih lama dibuang saat menulis). */
interface PlayLogRepository {
    /** Terbaru di atas. */
    fun entries(): Flow<List<PlayLogEntry>>

    suspend fun record(entry: PlayLogEntry): AppResult<Unit>

    /** Banyak entri sekaligus (sync akun memulihkan log dari cloud); bawaan = [record] satu per satu. */
    suspend fun recordAll(entries: List<PlayLogEntry>): AppResult<Unit> {
        for (e in entries) {
            when (val r = record(e)) {
                is Outcome.Err -> return r
                is Outcome.Ok -> Unit
            }
        }
        return Outcome.Ok(Unit)
    }

    /** "Hapus dari riwayat" (legacy `removePlayLogEntry`): membuang pemutaran dengan waktu + lagu yang sama. */
    suspend fun remove(entry: PlayLogEntry): AppResult<Unit>

    /** "Hapus seluruh riwayat" (legacy `clearPlayLog`). "Baru diputar" di Pustaka tidak disentuh. */
    suspend fun clear(): AppResult<Unit>
}

/**
 * "Playlist saya" (`05` §6, legacy `myPlaylistStorage.ts`). Galat domain = `MvError.Storage(StorageError)`
 * (sketsa `05` memakai `StorageError` langsung; dibungkus karena penulisan juga bisa gagal). Aturan per operasi ada di
 * KDoc fungsi murni `domain/playlist/UserPlaylistOps.kt`. Semua operasi tulis = satu transaksi.
 */
interface UserPlaylistRepository {
    /**
     * "Lagu Disukai" selalu pertama (`ensureLiked`, dibuat virtual bila belum tersimpan), lalu urutan simpan
     * (yang baru dibuat/dipulihkan di depan). Penyematan dan urutan tampil lain = urusan UI.
     */
    fun playlists(): Flow<List<UserPlaylist>>

    /**
     * Versi [playlists] untuk pengumpul UI yang banyak: satu query dipakai bersama (bukan satu per pengumpul).
     * Pembaca sekali-jalan (`first()`) tetap memakai [playlists] supaya selalu segar setelah menulis.
     */
    val playlistsShared: Flow<List<UserPlaylist>> get() = playlists()

    /** Ringkasan (id, nama, jumlah lagu, sampul) tanpa memuat lagu; urutan sama dengan [playlists]. Bersama antar pengumpul. */
    val playlistSummaries: Flow<List<UserPlaylistSummary>> get() = playlistsShared.map { list -> list.map { it.toSummary() } }

    /** Identitas (`trackIdentity`) semua lagu di Lagu Disukai + Podcast Disukai: untuk tanda hati tanpa memuat playlist lain. */
    val likedIdentities: Flow<Set<String>>
        get() =
            playlistsShared.map { list ->
                list
                    .filter { id.my.aurely.shared.domain.playlist.isLikedPlaylistId(it.id) }
                    .flatMap { it.tracks }
                    .mapTo(HashSet()) { id.my.aurely.shared.domain.playlist.trackIdentity(it) }
            }

    /** Satu playlist (dengan lagunya) tanpa memuat yang lain: untuk halaman detail. Null = tidak ada. */
    fun playlist(id: String): Flow<UserPlaylist?> = playlistsShared.map { list -> list.firstOrNull { it.id == id } }

    /** Lagu satu playlist, dimuat hanya saat dibutuhkan (kosong bila tidak ada). */
    suspend fun playlistTracks(id: String): List<Track> = playlists().first().firstOrNull { it.id == id }?.tracks.orEmpty()

    /** Nama dirapikan (`cleanPlaylistName`); kosong = `Invalid`; sudah 100 playlist = `Limit`. */
    suspend fun create(
        name: String,
        sourceId: String? = null,
    ): AppResult<UserPlaylist>

    /** "Lagu Disukai" = `Protected`. */
    suspend fun rename(
        id: String,
        name: String,
    ): AppResult<UserPlaylist>

    /** Tidak mengubah `updatedAt`. "Lagu Disukai" = `Protected`. */
    suspend fun setPinned(
        id: String,
        pinned: Boolean,
    ): AppResult<UserPlaylist>

    /**
     * Hapus banyak. "Lagu Disukai" dan id yang tidak ada dilewati; nilai = playlist yang benar-benar terhapus
     * (lengkap dengan lagu, untuk Urungkan). Tidak ada yang terhapus = `Missing` (atau `Protected` bila semua id
     * "Lagu Disukai").
     */
    suspend fun delete(ids: List<String>): AppResult<List<UserPlaylist>>

    /** Urungkan hapus: ID, isi, sematan, dan waktu sama seperti semula; di depan. Id sudah ada = tak berubah. */
    suspend fun restore(playlist: UserPlaylist): AppResult<UserPlaylist>

    /** Suka/batal suka; nilai `true` bila sekarang disukai. Lagu baru ditaruh paling atas. */
    suspend fun toggleLike(track: Track): AppResult<Boolean>

    /**
     * Identitas ([id.my.aurely.shared.domain.playlist.trackIdentity]) semua episode podcast yang diketahui, termasuk
     * yang id-nya sudah berganti jadi kunci unduhan. Dipakai layar Unduhan untuk menaruh episode di bagian Podcast.
     */
    suspend fun episodeIdentities(): Set<String> = emptySet()

    /** True bila hati pada [track] akan (atau tadi) mendarat di "Liked Podcasts"; untuk teks notifikasi. */
    suspend fun isPodcastLike(track: Track): Boolean = isPodcastEpisodeTrack(track)

    /**
     * Catat bahwa [tracks] yang berid `ytpod:` adalah episode podcast, sebelum id-nya berganti (mis. diantre unduh).
     * Dengan begitu hati pada episode terunduh tetap ke "Liked Podcasts". Yang bukan `ytpod:` diabaikan.
     */
    suspend fun markEpisodes(tracks: List<Track>): AppResult<Unit> = Outcome.Ok(Unit)

    /**
     * Pindahkan like lama: episode podcast yang dulu masuk "Liked Songs" dipindah ke "Liked Podcasts" (urutan terjaga,
     * duplikat dibuang). Nilai = jumlah yang dipindah. Aman dipanggil berulang.
     */
    suspend fun moveLikedEpisodes(): AppResult<Int> = Outcome.Ok(0)

    /**
     * Pulihkan id `ytpod:` episode di playlist podcast [podcastPlaylistIds] (playlist lama menyimpan id acak `...-track`,
     * sehingga sumber episode tak ketemu saat diputar). Id diturunkan dari tautan episode. Aman dipanggil berulang.
     * Nilai = jumlah episode yang dipulihkan.
     */
    suspend fun restoreEpisodeIds(podcastPlaylistIds: Set<String>): AppResult<Int> = Outcome.Ok(0)

    /** Tambah satu salinan di akhir. Lagu sama = `Duplicate`; penuh = `Limit`. */
    suspend fun addTrack(
        id: String,
        track: Track,
    ): AppResult<Unit>

    suspend fun addTracks(
        id: String,
        tracks: List<Track>,
    ): AppResult<BulkAddResult>

    /**
     * Isi sampul lagu di playlist [id] yang sampulnya masih kosong. [covers] = identitas lagu (`trackIdentity`) ->
     * URL sampul. Lagu yang sudah punya sampul tidak diubah; waktu ubah playlist tidak digeser. Mengembalikan
     * jumlah lagu yang terisi. Bawaan = tidak melakukan apa-apa (implementasi basis data menimpanya).
     */
    suspend fun fillMissingCovers(
        id: String,
        covers: Map<String, String>,
    ): AppResult<Int> = Outcome.Ok(0)

    /** [trackIds] = ID lagu di playlist (bukan ID Spotify). Nilai = jumlah terhapus; tidak ada = `Missing`. */
    suspend fun removeTracks(
        id: String,
        trackIds: List<String>,
    ): AppResult<Int>

    /** Indeks 0-based; di luar rentang = `Invalid`. */
    suspend fun moveTrack(
        id: String,
        from: Int,
        to: Int,
    ): AppResult<Unit>

    /** [trackIds] null = semua lagu di playlist asal. */
    suspend fun transfer(
        fromId: String,
        toId: String,
        trackIds: List<String>?,
        mode: TransferMode,
    ): AppResult<TransferResult>
}

/**
 * Sesi pemutar (`playerSession.ts`) dan preferensi pemutar (`useAudioPlayerController.ts`). Dua bagian terpisah seperti
 * legacy: antrean (besar, jarang ditulis) dan posisi (kecil, sering ditulis). Pemanggil menentukan KAPAN menyimpan
 * (interval 5 dtk dll. = Fase 12); kelas ini hanya menyimpan dan memvalidasi.
 */
interface PlayerSessionRepository {
    /**
     * Menyimpan antrean + indeks lagu aktif + urutan acak. Antrean > 500 dipangkas menjadi jendela di sekitar lagu
     * aktif dan urutan acak dibuang (`windowForSave`). Antrean kosong atau indeks di luar antrean = `Storage(Invalid)`
     * dan tidak ada yang ditulis (legacy menulis lalu menolak saat membaca).
     */
    suspend fun save(
        queue: List<Track>,
        index: Int,
        shuffleOrder: List<Int>?,
    ): AppResult<Unit>

    /** Posisi (detik, dibulatkan ke bawah, minimal 0) untuk lagu [trackId]; mencatat waktu tulis. */
    suspend fun savePosition(
        trackId: String,
        seconds: Double,
    ): AppResult<Unit>

    /**
     * Sesi tersimpan, atau null bila kosong/tidak konsisten: indeks di luar antrean atau antrean kosong menolak
     * SELURUH sesi. ID lagu ganda dibolehkan (entri terpisah, D15-1). Urutan acak hanya dipakai bila permutasi sah; posisi hanya bila cocok dengan lagu
     * aktif dan > 0.
     */
    suspend fun load(): SavedSession?

    /** Epoch ms posisi terakhir ditulis; 0 bila tidak ada/tidak diketahui. */
    suspend fun savedPositionAt(): Long

    suspend fun clear(): AppResult<Unit>

    /** Default bila belum ada atau nilainya asing (`loadPrefs`). */
    suspend fun prefs(): PlayerPrefs

    suspend fun setPrefs(prefs: PlayerPrefs): AppResult<Unit>
}

/**
 * Penyimpanan unduhan (`05` §3.8, legacy `offline.ts` + `downloads.ts`): indeks lagu yang sudah diunduh, antrean +
 * daftar gagal, dan setelan. Hanya MENYIMPAN; aturan antrean = `DownloadQueueMachine`, berkas di disk = adaptor
 * Android (16.4). Menyimpang dari sketsa `05` (`enqueue` di repositori): menambah ke antrean adalah
 * `QueueAction.Enqueue` pada mesin, repositori hanya menerima hasilnya lewat [saveQueue]. Semua tulis = satu transaksi.
 */
interface DownloadRepository {
    /** Urutan simpan (yang lebih dulu di depan); urutan tampil = urusan UI. Kunci ganda dari impor dipertahankan. */
    fun downloads(): Flow<List<Download>>

    /** Kunci unduhan selesai (tanpa duplikat); bahan `QueueSystemEvent.DownloadedKeysChanged`. */
    suspend fun downloadedKeys(): Set<String>

    /**
     * Mencatat satu unduhan selesai. Kunci yang sama diganti di tempat (kunci ganda lain dibuang); kunci baru ditambah
     * di akhir. Unduhan yang tidak lolos `isStorableDownload` (`data/storage/DownloadStoreRules.kt`) =
     * `Storage(Invalid)` dan tidak ada yang ditulis (nama berkas dari data rusak tidak boleh masuk).
     */
    suspend fun saveDownload(download: Download): AppResult<Unit>

    /**
     * Membuang unduhan berkunci [keys]. Nilai = entri yang benar-benar terhapus (termasuk kunci ganda) supaya adaptor
     * bisa menghapus berkasnya; kunci yang tidak ada dilewati, bukan galat.
     */
    suspend fun removeDownloads(keys: Set<String>): AppResult<List<Download>>

    /**
     * Mengganti SELURUH indeks (hasil rekonsiliasi dengan isi folder, 16.4). Entri yang tidak lolos
     * `isStorableDownload` dibuang diam-diam; urutan masukan dipertahankan.
     */
    suspend fun replaceDownloads(downloads: List<Download>): AppResult<Unit>

    /**
     * Menambah yang belum ada (kunci belum tersimpan, lolos validasi, kunci pertama menang di dalam [downloads]).
     * Nilai = jumlah yang ditambah. Dipakai impor data legacy; idempoten.
     */
    suspend fun addMissingDownloads(downloads: List<Download>): AppResult<Int>

    /** Antrean + gagal tersimpan; kosong bila belum ada. Pemulihan (`restoreDownloadQueue`) = urusan pemanggil. */
    suspend fun loadQueue(): SavedDownloadQueue

    /** Menimpa antrean dan daftar gagal; keduanya kosong = hapus (padanan menghapus kunci `download-queue:v1`). */
    suspend fun saveQueue(saved: SavedDownloadQueue): AppResult<Unit>

    /** Bawaan ([DownloadSettings]) bila belum ada. Nilai kualitas asing = bawaan. */
    suspend fun settings(): DownloadSettings

    suspend fun setSettings(settings: DownloadSettings): AppResult<Unit>
}
