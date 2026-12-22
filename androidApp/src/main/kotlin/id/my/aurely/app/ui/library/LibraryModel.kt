package id.my.aurely.app.ui.library

import id.my.aurely.shared.library.albumIdsWith
import id.my.aurely.shared.core.error.StorageHealth
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.domain.history.RecentPlay
import id.my.aurely.shared.domain.library.LibraryPrefs
import id.my.aurely.shared.domain.playlist.SavedPlaylist
import id.my.aurely.shared.domain.playlist.UserPlaylist
import id.my.aurely.shared.domain.repository.LibraryRepository
import id.my.aurely.shared.domain.repository.UserPlaylistRepository
import id.my.aurely.shared.library.LibraryNotice
import id.my.aurely.shared.library.RestoreResult
import id.my.aurely.shared.library.deletedNotice
import id.my.aurely.shared.library.mergeStorageHealth
import id.my.aurely.shared.library.PodcastPlaylistStore
import id.my.aurely.shared.library.noticeForError
import id.my.aurely.shared.library.podcastIdsWith
import id.my.aurely.shared.library.restoreDeleted
import id.my.aurely.shared.library.restoreNotice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Perakit data Pustaka (Fase 22.2): Koleksi, Baru diputar, Playlist saya, preferensi tampilan, dan pesan + Urungkan.
 * Satu per proses (dibuat malas di `AurelyApp`); aturan murni ada di `shared/library`.
 */
class LibraryModel(
    private val scope: CoroutineScope,
    private val library: LibraryRepository,
    private val mine: UserPlaylistRepository,
    /** Pembanding nama bahasa Indonesia (ICU). */
    val nameOrder: Comparator<String>,
    /** Kondisi data Koleksi dari laporan impor (pemilik: `AurelyApp`); dilipat ke [health] saat [start]. */
    private val importHealth: Flow<StorageHealth> = emptyFlow(),
    /** Tanda "podcast" pada playlist buatan (kv): podcast tampil di halaman Podcasts, bukan di daftar Playlist. */
    private val podcasts: PodcastPlaylistStore,
    /** Tanda "album" pada playlist buatan (kv): album tampil di halaman Album, bukan di daftar Playlist. */
    private val albums: id.my.aurely.shared.library.AlbumPlaylistStore,
    /** Tanda podcast/album diubah pengguna: minta sync akun. */
    private val onMarksChanged: () -> Unit = {},
) {
    val saved: Flow<List<SavedPlaylist>> get() = library.savedPlaylists()
    val recent: Flow<List<RecentPlay>> get() = library.recent()
    val minePlaylists: Flow<List<UserPlaylist>> get() = mine.playlistsShared

    /** Pustaka cukup ringkasan; isi lagu dimuat saat menu kartu dibuka. */
    val mineSummaries: Flow<List<id.my.aurely.shared.domain.playlist.UserPlaylistSummary>> get() = mine.playlistSummaries

    suspend fun playlistTracks(id: String): List<id.my.aurely.shared.domain.track.Track> = mine.playlistTracks(id)

    private val prefsState = MutableStateFlow(LibraryPrefs())
    val prefs: StateFlow<LibraryPrefs> = prefsState

    private val podcastIdsState = MutableStateFlow<Set<String>>(emptySet())

    /** Id playlist buatan yang ditandai podcast (dimuat di [start]; diubah lewat [setPodcast]). */
    val podcastIds: StateFlow<Set<String>> = podcastIdsState

    private val podcastLock = Mutex()

    /** Baca ulang tanda podcast dari penyimpanan (mis. setelah Pulihkan cadangan). */
    fun reloadPodcasts() {
        scope.launch { podcastLock.withLock { podcastIdsState.value = podcasts.read() } }
    }

    private suspend fun writePodcast(
        id: String,
        podcast: Boolean,
    ) {
        podcastLock.withLock {
            val next = podcastIdsWith(podcasts.read(), id, podcast)
            podcasts.write(next)
            podcastIdsState.value = next
            onMarksChanged()
        }
    }

    /** Tandai/lepas tanda podcast tanpa pesan (dipakai impor dari tab Podcasts akun). */
    suspend fun setPodcastQuiet(
        id: String,
        podcast: Boolean,
    ) = writePodcast(id, podcast)

    /**
     * Pindahkan playlist [id] ke halaman Podcasts ([podcast] = true) atau kembalikan ke daftar Playlist. Satu pesan bernama
     * ([name]); tidak ada "Urungkan" karena pindah balik tinggal satu ketukan di menu kartu.
     */
    fun setPodcast(
        id: String,
        name: String,
        podcast: Boolean,
    ) {
        scope.launch {
            writePodcast(id, podcast)
            post(LibraryNotice.PodcastMoved(name, podcast))
        }
    }

    private val albumIdsState = MutableStateFlow<Set<String>>(emptySet())

    /** Id playlist buatan yang ditandai album (dimuat di [start]; diubah lewat [setAlbum] / [setAlbumQuiet]). */
    val albumIds: StateFlow<Set<String>> = albumIdsState

    private val albumLock = Mutex()

    /** Baca ulang tanda album dari penyimpanan (mis. setelah Pulihkan cadangan). */
    fun reloadAlbums() {
        scope.launch { albumLock.withLock { albumIdsState.value = albums.read() } }
    }

    private suspend fun writeAlbum(
        id: String,
        album: Boolean,
    ) {
        albumLock.withLock {
            val next = albumIdsWith(albums.read(), id, album)
            albums.write(next)
            albumIdsState.value = next
            onMarksChanged()
        }
    }

    /** Tandai/lepas tanda album tanpa pesan (dipakai simpan album dari akun Spotify/YouTube Music). */
    suspend fun setAlbumQuiet(
        id: String,
        album: Boolean,
    ) = writeAlbum(id, album)

    /** Pindahkan playlist [id] ke halaman Album ([album] = true) atau kembalikan ke daftar Playlist. */
    fun setAlbum(
        id: String,
        album: Boolean,
    ) {
        scope.launch { writeAlbum(id, album) }
    }

    private val healthState = MutableStateFlow(StorageHealth.Ok)

    /**
     * Kondisi penyimpanan untuk bar "data rusak diabaikan" (legacy `health`). Hanya [StorageHealth.Recovered] yang punya
     * bar di Android; `Unavailable` (localStorage diblokir) tidak ada padanannya di SQLite. Pengisinya = laporan impor
     * legacy (`libraryHealthOf`: kunci Koleksi/Baru diputar Recovered atau Corrupt) lewat [importHealth]. Hanya berlaku di
     * proses yang menjalankan impor/gabung (penanda impor mencegah laporan di peluncuran berikutnya).
     */
    val health: StateFlow<StorageHealth> = healthState

    /** Gabungkan kondisi baru ke [health] (tidak pernah membaik sendiri, seperti `mergeHealth` legacy). */
    fun reportHealth(h: StorageHealth) {
        healthState.value = mergeStorageHealth(healthState.value, h)
    }

    /** "Hapus riwayat" (legacy `clearRecent`): hanya Baru diputar, tanpa pesan; galat jadi pesan. */
    fun clearRecent() {
        scope.launch {
            when (val r = library.clearRecent()) {
                is Outcome.Err -> post(noticeForError(r.error))
                is Outcome.Ok -> Unit
            }
        }
    }

    private val notices = NoticeCenter()
    val notice: StateFlow<PostedNotice?> get() = notices.notice

    private var started = false

    fun start() {
        if (started) return
        started = true
        scope.launch { prefsState.value = library.prefs() }
        reloadPodcasts()
        reloadAlbums()
        scope.launch { importHealth.collect { reportHealth(it) } }
    }

    fun setPrefs(prefs: LibraryPrefs) {
        prefsState.value = prefs
        scope.launch { library.setPrefs(prefs) }
    }

    fun dismissNotice() = notices.dismiss()

    private fun post(
        notice: LibraryNotice,
        undoAction: (suspend () -> LibraryNotice)? = null,
    ) = notices.post(notice, undoAction)

    /** Hapus dari Koleksi (PAR-LIB-04): satu = pesan bernama tanpa Urungkan; banyak = jumlah + Urungkan. */
    fun removeSaved(items: List<SavedPlaylist>) {
        if (items.isEmpty()) return
        scope.launch {
            when (val r = library.remove(items.map { it.playlist.id })) {
                is Outcome.Err -> post(noticeForError(r.error))
                is Outcome.Ok ->
                    if (items.size == 1) {
                        post(LibraryNotice.RemovedFromCollection(items[0].playlist.title))
                    } else {
                        val names = items.map { it.playlist.title }
                        post(LibraryNotice.PlaylistsDeleted(items.size)) {
                            restoreNotice(names, restoreDeleted(items) { library.upsert(it.playlist) })
                        }
                    }
            }
        }
    }

    /** Hapus Playlist saya (PAR-MYPL-07); Lagu Disukai dilewati oleh repositori. */
    fun deleteMine(ids: List<String>) {
        if (ids.isEmpty()) return
        scope.launch {
            when (val r = mine.delete(ids)) {
                is Outcome.Err -> post(noticeForError(r.error))
                is Outcome.Ok -> {
                    val deleted = r.value
                    val names = deleted.map { it.name }
                    // Playlist hasil "Unduh semua": kartu Spotify-nya ikut dilepas dari Koleksi (sama dengan hapus satuan).
                    val sourceIds = deleted.mapNotNull { it.sourceId }
                    if (sourceIds.isNotEmpty()) library.remove(sourceIds)
                    post(deletedNotice(names)) {
                        val result: RestoreResult = restoreDeleted(deleted) { mine.restore(it) }
                        restoreNotice(names, result)
                    }
                }
            }
        }
    }

    /**
     * Hapus campuran dari daftar Playlist gabungan (legacy `handleDeleteSelected`): satu penulisan per jenis, SATU
     * pesan + Urungkan. Galat menghapus Playlist saya menghentikan semuanya (Koleksi tidak disentuh). Playlist hasil
     * "Unduh semua" ikut melepas kartu Spotify-nya; Urungkan mengembalikan yang dipilih langsung, bukan kartu itu.
     */
    fun deleteEntries(
        savedItems: List<SavedPlaylist>,
        mineIds: List<String>,
    ) {
        if (savedItems.isEmpty() && mineIds.isEmpty()) return
        scope.launch {
            var deletedMine = emptyList<UserPlaylist>()
            if (mineIds.isNotEmpty()) {
                when (val r = mine.delete(mineIds)) {
                    is Outcome.Err -> {
                        post(noticeForError(r.error))
                        return@launch
                    }
                    is Outcome.Ok -> deletedMine = r.value
                }
            }
            val sourceIds = deletedMine.mapNotNull { it.sourceId }
            val savedIds = savedItems.map { it.playlist.id } + sourceIds
            if (savedIds.isNotEmpty()) library.remove(savedIds)
            val names = deletedMine.map { it.name } + savedItems.map { it.playlist.title }
            post(deletedNotice(names)) {
                val a = restoreDeleted(deletedMine) { mine.restore(it) }
                val b = restoreDeleted(savedItems) { library.upsert(it.playlist) }
                restoreNotice(names, a + b)
            }
        }
    }

    /**
     * Ganti nama (menu kartu). [onResult] null = berhasil (pesan "Nama playlist diganti" dipasang di bar halaman),
     * selain itu pesan galat untuk ditampilkan di dalam sheet (sheet menutupi bar, jadi galat tidak dipasang di bar).
     */
    fun rename(
        id: String,
        name: String,
        onResult: (LibraryNotice?) -> Unit,
    ) {
        scope.launch {
            when (val r = mine.rename(id, name)) {
                is Outcome.Ok -> {
                    post(LibraryNotice.Renamed(r.value.name))
                    onResult(null)
                }
                is Outcome.Err -> onResult(noticeForError(r.error))
            }
        }
    }

    fun setPinned(
        id: String,
        pinned: Boolean,
    ) {
        scope.launch {
            when (val r = mine.setPinned(id, pinned)) {
                is Outcome.Ok -> post(LibraryNotice.PinChanged(pinned))
                is Outcome.Err -> post(noticeForError(r.error))
            }
        }
    }

    /** Pesan dari sheet (salin/pindah semua lagu) yang tampil di bar halaman ini. */
    fun notify(notice: LibraryNotice) = notices.post(notice)

    /** Tombol "Urungkan" pada pesan yang sedang tampil. */
    fun undoLast() {
        val action = notices.takeUndo() ?: return
        scope.launch { post(action()) }
    }

    /** Buat playlist (PAR-MYPL-01); galat jadi pesan, berhasil = [onCreated] dengan id. */
    fun create(
        name: String,
        onCreated: (String) -> Unit = {},
    ) {
        scope.launch {
            when (val r = mine.create(name)) {
                is Outcome.Err -> post(noticeForError(r.error))
                is Outcome.Ok -> onCreated(r.value.id)
            }
        }
    }
}
