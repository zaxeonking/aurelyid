package com.musicverse.app.ui.library

import com.musicverse.shared.domain.catalog.Artist
import com.musicverse.shared.search.FollowMerge
import com.musicverse.shared.sync.LinkResult
import com.musicverse.shared.sync.RemoteImportResult
import com.musicverse.shared.sync.RemoteLibraryImporter
import com.musicverse.shared.sync.RemotePlaylistRef
import com.musicverse.shared.sync.RemoteTrack
import com.musicverse.shared.sync.SkippedTrack
import com.musicverse.shared.sync.SyncProvider
import com.musicverse.shared.sync.remote.firstTrackCover
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Status muat satu daftar dari layanan remote. */
sealed interface RemoteLoad<out T> {
    data object Loading : RemoteLoad<Nothing>

    data class Ready<out T>(val value: T) : RemoteLoad<T>

    data object NeedsLogin : RemoteLoad<Nothing>

    data object Network : RemoteLoad<Nothing>

    data object Failed : RemoteLoad<Nothing>
}

/** Tab daftar akun: Playlists; Albums, Artists, Podcasts: Spotify dan YouTube Music. */
enum class RemoteTab { Playlists, Albums, Artists, Podcasts }

/** Playlist remote yang sedang dibuka (dilihat isinya). */
data class RemoteOpen(
    val ref: RemotePlaylistRef,
    val tracks: RemoteLoad<List<RemoteTrack>> = RemoteLoad.Loading,
    val inLibrary: Boolean = false,
    val adding: Boolean = false,
    /** Dibuka dari tab Artis: tombol "Tambah ke Pustaka" = memilih playlist (bukan membuat playlist baru) + tombol Ikuti. */
    val isArtist: Boolean = false,
    /** Dibuka dari tab Album: "Tambah ke Pustaka" menawarkan pilihan masuk ke playlist atau simpan langsung. */
    val isAlbum: Boolean = false,
    /** Waktu (ms epoch) sinkron/tambah terakhir yang BERHASIL pada sesi ini; null = belum ada di sesi ini. */
    val syncedAtMs: Long? = null,
    /** Sinkron/tambah terakhir gagal (jaringan, login, atau galat lain): UI menandai "perlu diperiksa". */
    val syncFailed: Boolean = false,
)

/** Pesan satu kali; teksnya = string resource di UI. */
sealed interface RemoteLibraryMessage {
    data class Added(val added: Int, val skipped: Int, val skippedTracks: List<SkippedTrack> = emptyList()) : RemoteLibraryMessage

    /** Sinkron ulang; [added] = 0 berarti sudah yang terbaru. */
    data class Synced(val added: Int, val skippedTracks: List<SkippedTrack> = emptyList()) : RemoteLibraryMessage

    /** Artis akun digabung ke "Ikuti artis" MusicVerse: [added] baru, [skipped] sudah ada / pernah diimpor. */
    data class ArtistsFollowed(val added: Int, val skipped: Int) : RemoteLibraryMessage

    data object AlreadyInLibrary : RemoteLibraryMessage

    data object LibraryFull : RemoteLibraryMessage

    data object NeedsLogin : RemoteLibraryMessage

    data object Network : RemoteLibraryMessage

    data object Failed : RemoteLibraryMessage
}

data class RemoteLibraryUi(
    val provider: SyncProvider? = null,
    val playlists: RemoteLoad<List<RemotePlaylistRef>> = RemoteLoad.Loading,
    /** Layanan ini punya tab Album. */
    val hasAlbums: Boolean = false,
    val tab: RemoteTab = RemoteTab.Playlists,
    val albums: RemoteLoad<List<RemotePlaylistRef>> = RemoteLoad.Loading,
    val hasArtists: Boolean = false,
    val artists: RemoteLoad<List<RemotePlaylistRef>> = RemoteLoad.Loading,
    val hasPodcasts: Boolean = false,
    val podcasts: RemoteLoad<List<RemotePlaylistRef>> = RemoteLoad.Loading,
    val open: RemoteOpen? = null,
    /** Id playlist/album/podcast akun yang sudah tersimpan di MusicVerse (tanda "Sudah ada di MusicVerse" di daftar). */
    val saved: Set<String> = emptySet(),
    val message: RemoteLibraryMessage? = null,
    /** Kode galat terakhir penyedia (mis. `http_429`) untuk diagnosis; tampil kecil di bawah pesan gagal. */
    val failDetail: String? = null,
    /** Tab Artis: "Ikuti semua artis" sedang berjalan (tombol menampilkan titik memuat). */
    val followingAll: Boolean = false,
)

/**
 * Status halaman Pustaka > Spotify / YouTube Music. Logikanya ada di [RemoteLibraryImporter] (shared); kelas ini
 * hanya menyimpan status layar. Menambah ke Pustaka hanya bisa dari DALAM playlist yang sudah dibuka (dan dilihat
 * isinya) lewat tombol yang ditekan pengguna; tidak dari daftar dan tidak otomatis saat dibuka.
 */
class RemoteLibraryModel(
    private val scope: CoroutineScope,
    private val importer: RemoteLibraryImporter,
    /** Menggabung artis akun ke daftar "Ikuti artis" MusicVerse (anti-dobel; hanya menambah). */
    private val followArtists: suspend (List<Artist>) -> FollowMerge = { FollowMerge(emptyList(), emptySet(), 0, 0) },
    /** Playlist baru dari tab Podcasts ditandai podcast (tampil di halaman Podcasts, bukan daftar Playlist). Argumen = id playlist lokal. */
    private val markPodcast: suspend (String) -> Unit = {},
    /** Playlist baru dari tab Album ditandai album (tampil di halaman Album, bukan daftar Playlist). Argumen = id playlist lokal. */
    private val markAlbum: suspend (String) -> Unit = {},
    /** Artis yang sudah diikuti di MusicVerse (untuk tanda "Sudah diikuti" di tab Artis). */
    private val followedArtists: () -> List<com.musicverse.shared.search.FollowedArtist> = { emptyList() },
) {
    private val state = MutableStateFlow(RemoteLibraryUi())
    val ui: StateFlow<RemoteLibraryUi> = state

    private var listJob: Job? = null
    private var countsJob: Job? = null
    private var tracksJob: Job? = null
    private var albumsJob: Job? = null
    private var artistsJob: Job? = null
    private var podcastsJob: Job? = null

    /** Dipanggil saat halaman layanan [provider] dibuka (atau dibuka lagi setelah login). */
    fun show(provider: SyncProvider) {
        if (state.value.provider != provider) {
            countsJob?.cancel()
            tracksJob?.cancel()
            albumsJob?.cancel()
            artistsJob?.cancel()
            podcastsJob?.cancel()
            state.value =
                RemoteLibraryUi(
                    provider = provider,
                    hasAlbums = importer.supportsAlbums(provider),
                    hasArtists = importer.supportsArtists(provider),
                    hasPodcasts = importer.supportsPodcasts(provider),
                )
        }
        loadList()
    }

    fun loadList() {
        val provider = state.value.provider ?: return
        listJob?.cancel()
        countsJob?.cancel()
        state.update { it.copy(playlists = RemoteLoad.Loading) }
        listJob =
            scope.launch {
                val load =
                    when (val r = importer.list(provider)) {
                        is LinkResult.Ok -> RemoteLoad.Ready(r.value)
                        LinkResult.NeedsLogin -> RemoteLoad.NeedsLogin
                        LinkResult.Network -> RemoteLoad.Network
                        else -> RemoteLoad.Failed
                    }
                val detail = if (load == RemoteLoad.Failed) importer.lastError(provider) else null
                state.update { if (it.provider == provider) it.copy(playlists = load, failDetail = detail) else it }
                if (load is RemoteLoad.Ready) fillCounts(provider, load.value)
                refreshSaved()
            }
    }

    /**
     * Isi jumlah lagu kartu playlist yang belum punya (satu per satu, paling banyak [MAX_COUNT_LOOKUPS]; berhenti
     * setelah dua gagal beruntun supaya tidak menghujani layanan yang sedang membatasi). Tidak menahan daftar.
     */
    private fun fillCounts(
        provider: SyncProvider,
        refs: List<RemotePlaylistRef>,
    ) {
        val todo = refs.filter { importer.canCount(provider, it) }.take(MAX_COUNT_LOOKUPS)
        if (todo.isEmpty()) return
        countsJob?.cancel()
        countsJob =
            scope.launch {
                var failures = 0
                for (ref in todo) {
                    val n = importer.trackCount(provider, ref)
                    if (n == null) {
                        if (++failures >= 2) break
                        continue
                    }
                    failures = 0
                    state.update { s ->
                        val ready = s.playlists as? RemoteLoad.Ready
                        if (s.provider != provider || ready == null) {
                            s
                        } else {
                            s.copy(playlists = RemoteLoad.Ready(ready.value.map { if (it.id == ref.id) it.copy(trackCount = n) else it }))
                        }
                    }
                }
            }
    }

    fun selectTab(tab: RemoteTab) {
        state.update { it.copy(tab = tab) }
        if (tab == RemoteTab.Albums && state.value.albums !is RemoteLoad.Ready) loadAlbums()
        if (tab == RemoteTab.Artists && state.value.artists !is RemoteLoad.Ready) loadArtists()
        if (tab == RemoteTab.Podcasts && state.value.podcasts !is RemoteLoad.Ready) loadPodcasts()
    }

    fun loadArtists() {
        val provider = state.value.provider ?: return
        artistsJob?.cancel()
        state.update { it.copy(artists = RemoteLoad.Loading) }
        artistsJob =
            scope.launch {
                val load = importer.listArtists(provider).toLoad()
                val detail = if (load == RemoteLoad.Failed) importer.lastError(provider) else null
                state.update { if (it.provider == provider) it.copy(artists = load, failDetail = detail) else it }
                refreshSaved()
            }
    }

    /** Tab Artis: ikuti semua artis akun di MusicVerse. Tidak menghapus apa pun di layanan maupun di MusicVerse. */
    fun followAllArtists() {
        val provider = state.value.provider ?: return
        if (state.value.followingAll) return
        state.update { it.copy(followingAll = true) }
        scope.launch {
            val message =
                when (val r = importer.followableArtists(provider)) {
                    is LinkResult.Ok -> followArtists(r.value).let { RemoteLibraryMessage.ArtistsFollowed(it.added, it.skipped) }
                    LinkResult.NeedsLogin -> RemoteLibraryMessage.NeedsLogin
                    LinkResult.Network -> RemoteLibraryMessage.Network
                    else -> RemoteLibraryMessage.Failed
                }
            state.update { if (it.provider == provider) it.copy(message = message, followingAll = false) else it.copy(followingAll = false) }
            refreshSaved()
        }
    }

    fun loadPodcasts() {
        val provider = state.value.provider ?: return
        podcastsJob?.cancel()
        state.update { it.copy(podcasts = RemoteLoad.Loading) }
        podcastsJob =
            scope.launch {
                val load = importer.listPodcasts(provider).toLoad()
                val detail = if (load == RemoteLoad.Failed) importer.lastError(provider) else null
                state.update { if (it.provider == provider) it.copy(podcasts = load, failDetail = detail) else it }
                refreshSaved()
            }
    }

    /** Hitung ulang tanda "sudah tersimpan di MusicVerse" untuk semua daftar yang sudah termuat (baca penyimpanan, tanpa jaringan). */
    private fun refreshSaved() {
        val s = state.value
        val provider = s.provider ?: return
        val refs = listOf(s.playlists, s.albums, s.podcasts).flatMap { (it as? RemoteLoad.Ready)?.value.orEmpty() }
        val artistRefs = (s.artists as? RemoteLoad.Ready)?.value.orEmpty()
        if (refs.isEmpty() && artistRefs.isEmpty()) return
        scope.launch {
            val ids = if (refs.isEmpty()) emptySet() else importer.savedRefIds(provider, refs)
            // Artis: sudah diikuti bila id sumber sama atau namanya sama (aturan yang sama dengan penggabungan "Ikuti semua").
            val following = followedArtists()
            val followedIds = following.mapTo(HashSet()) { it.artist.id }
            val followedNames = following.mapTo(HashSet()) { com.musicverse.shared.search.artistNameKey(it.artist.name) }
            val artistIds =
                artistRefs
                    .filter { ref ->
                        val a = importer.followableArtist(provider, ref)
                        a.id in followedIds || com.musicverse.shared.search.artistNameKey(a.name).let { it.isNotEmpty() && it in followedNames }
                    }.mapTo(HashSet()) { it.id }
            state.update { if (it.provider == provider) it.copy(saved = ids + artistIds) else it }
        }
    }

    private fun LinkResult<List<RemotePlaylistRef>>.toLoad(): RemoteLoad<List<RemotePlaylistRef>> =
        when (this) {
            is LinkResult.Ok -> RemoteLoad.Ready(value)
            LinkResult.NeedsLogin -> RemoteLoad.NeedsLogin
            LinkResult.Network -> RemoteLoad.Network
            else -> RemoteLoad.Failed
        }

    fun loadAlbums() {
        val provider = state.value.provider ?: return
        albumsJob?.cancel()
        state.update { it.copy(albums = RemoteLoad.Loading) }
        albumsJob =
            scope.launch {
                val load =
                    when (val r = importer.listAlbums(provider)) {
                        is LinkResult.Ok -> RemoteLoad.Ready(r.value)
                        LinkResult.NeedsLogin -> RemoteLoad.NeedsLogin
                        LinkResult.Network -> RemoteLoad.Network
                        else -> RemoteLoad.Failed
                    }
                val detail = if (load == RemoteLoad.Failed) importer.lastError(provider) else null
                state.update { if (it.provider == provider) it.copy(albums = load, failDetail = detail) else it }
                refreshSaved()
            }
    }

    fun open(ref: RemotePlaylistRef) {
        val provider = state.value.provider ?: return
        tracksJob?.cancel()
        val isArtist = state.value.tab == RemoteTab.Artists
        val isAlbum = state.value.tab == RemoteTab.Albums
        state.update { it.copy(open = RemoteOpen(ref, isArtist = isArtist, isAlbum = isAlbum), message = null) }
        tracksJob =
            scope.launch {
                // Artis bukan playlist: tidak ada "sudah ada di Pustaka / sinkron ulang"; menambah = memilih playlist tujuan.
                val inLibrary = !isArtist && importer.isInLibrary(provider, ref)
                val load =
                    when (val r = importer.tracks(provider, ref)) {
                        is LinkResult.Ok -> RemoteLoad.Ready(r.value)
                        LinkResult.NeedsLogin -> RemoteLoad.NeedsLogin
                        LinkResult.Network -> RemoteLoad.Network
                        else -> RemoteLoad.Failed
                    }
                val detail = if (load == RemoteLoad.Failed) importer.lastError(provider) else null
                // Playlist tanpa sampul (mosaik): pakai sampul lagu pertama yang punya sampul.
                val shownCover = (load as? RemoteLoad.Ready)?.value?.let { firstTrackCover(it) }
                state.update { s ->
                    if (s.open?.ref?.id == ref.id) {
                        val shownRef = if (ref.coverUrl.isNullOrBlank() && shownCover != null) ref.copy(coverUrl = shownCover) else s.open.ref
                        s.copy(open = s.open.copy(ref = shownRef, tracks = load, inLibrary = inLibrary), failDetail = detail)
                    } else {
                        s
                    }
                }
                // Membuka playlist/artis/album TIDAK pernah menambahkannya ke Pustaka. Menambah hanya lewat tombol
                // "Tambah ke Pustaka" / "Sinkron ulang" yang ditekan pengguna sendiri.
            }
    }

    fun retryOpen() {
        state.value.open?.ref?.let(::open)
    }

    fun close() {
        tracksJob?.cancel()
        state.update { it.copy(open = null) }
    }

    /**
     * Tambah yang sedang dibuka ke Pustaka sebagai playlist sendiri ("simpan langsung"), atau sinkron ulang bila sudah ada.
     * Artis dan album juga memakai ini untuk pilihan "Simpan langsung" (nama playlist = nama artis/album). Hanya jalan
     * bila isinya sudah termuat.
     */
    fun addToLibrary() {
        val provider = state.value.provider ?: return
        val open = state.value.open ?: return
        val tracks = (open.tracks as? RemoteLoad.Ready)?.value ?: return
        if (open.adding) return
        val fromPodcastTab = state.value.tab == RemoteTab.Podcasts
        val fromAlbumTab = open.isAlbum
        state.update { it.copy(open = open.copy(adding = true)) }
        scope.launch {
            val result =
                if (open.inLibrary) importer.syncExisting(provider, open.ref, tracks) else importer.addToLibrary(provider, open.ref, tracks)
            // Hanya yang BARU dibuat dari tab Podcasts yang ditandai; sinkron ulang tidak menandai lagi (pengguna bisa saja memindahkannya kembali).
            if (fromPodcastTab && result is RemoteImportResult.Added) markPodcast(result.localId)
            // Album yang BARU disimpan masuk ke bagian Album (bukan Playlist); menyinkron ulang tidak menandai lagi.
            if (fromAlbumTab && result is RemoteImportResult.Added) markAlbum(result.localId)
            val message =
                when (result) {
                    is RemoteImportResult.Added -> RemoteLibraryMessage.Added(result.added, result.skipped, result.skippedTracks)
                    is RemoteImportResult.Synced -> RemoteLibraryMessage.Synced(result.added, result.skippedTracks)
                    RemoteImportResult.AlreadyInLibrary -> RemoteLibraryMessage.AlreadyInLibrary
                    RemoteImportResult.LibraryFull -> RemoteLibraryMessage.LibraryFull
                    RemoteImportResult.NeedsLogin -> RemoteLibraryMessage.NeedsLogin
                    RemoteImportResult.Network -> RemoteLibraryMessage.Network
                    RemoteImportResult.Failed -> RemoteLibraryMessage.Failed
                }
            val inLibrary =
                result is RemoteImportResult.Added || result is RemoteImportResult.Synced || result == RemoteImportResult.AlreadyInLibrary
            state.update { s ->
                if (s.open?.ref?.id == open.ref.id) {
                    val ok = result is RemoteImportResult.Added || result is RemoteImportResult.Synced
                    val bad =
                        result == RemoteImportResult.Network || result == RemoteImportResult.Failed || result == RemoteImportResult.NeedsLogin
                    s.copy(
                        open =
                            s.open.copy(
                                adding = false,
                                inLibrary = inLibrary || s.open.inLibrary,
                                syncedAtMs = if (ok) System.currentTimeMillis() else s.open.syncedAtMs,
                                syncFailed = bad,
                            ),
                        message = message,
                    )
                } else {
                    s.copy(message = message)
                }
            }
            refreshSaved()
        }
    }

    /** [ref] sebagai [Artist] untuk tombol Ikuti (id sama dengan "Ikuti semua artis"); null bila layanan belum dipilih. */
    fun followTarget(ref: RemotePlaylistRef): Artist? = state.value.provider?.let { importer.followableArtist(it, ref) }

    fun consumeMessage() = state.update { it.copy(message = null) }

    private companion object {
        const val MAX_COUNT_LOOKUPS = 20
    }
}
