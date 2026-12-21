package com.musicverse.app.ui.search

import com.musicverse.shared.domain.catalog.Artist
import com.musicverse.shared.domain.catalog.Genre
import com.musicverse.shared.home.ArtistOpen
import com.musicverse.shared.domain.history.RecentPlay
import com.musicverse.shared.domain.playlist.SavedPlaylist
import com.musicverse.shared.domain.history.PlayLogEntry
import com.musicverse.shared.domain.playlist.UserPlaylist
import com.musicverse.shared.domain.repository.LibraryRepository
import com.musicverse.shared.domain.repository.PlayLogRepository
import com.musicverse.shared.domain.repository.UserPlaylistRepository
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.home.HomeFeedService
import com.musicverse.shared.home.Mood
import com.musicverse.shared.search.ArtistSearchRunner
import com.musicverse.shared.search.PodcastSearchRunner
import com.musicverse.shared.search.BrowseDetailLoader
import com.musicverse.shared.search.BrowseHints
import com.musicverse.shared.search.SearchHistoryStore
import com.musicverse.shared.search.SearchRunner
import com.musicverse.shared.search.classifyImportInput
import com.musicverse.shared.search.ImportInput
import com.musicverse.shared.search.SearchMode
import com.musicverse.shared.search.SubmitPlan
import com.musicverse.shared.search.planSubmit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Perakit data tab Cari untuk UI: satu per proses (dibuat malas di `MusicVerseApp`). Pelari ([search], [artists])
 * hidup di scope aplikasi sehingga hasil bertahan saat berpindah tab (legacy: konteks + modul tingkat atas).
 * [start] memulihkan playlist terakhir dan riwayat artis sekali per proses.
 */
class SearchModel(
    private val scope: CoroutineScope,
    val search: SearchRunner,
    val artists: ArtistSearchRunner,
    /** Pil Podcast: pencarian acara + episode (logika filter Podcasts YouTube Music, seperti Metrolist). */
    val podcasts: PodcastSearchRunner,
    /** Artis yang diikuti (tombol Ikuti + daftar \"Diikuti\" di mode Artis). */
    val follows: FollowedArtistsModel,
    val detail: BrowseDetailLoader,
    val hints: BrowseHints,
    private val service: HomeFeedService,
    private val library: LibraryRepository,
    private val history: SearchHistoryStore,
    /** Riwayat pencarian mode Podcast (terpisah dari riwayat lagu). */
    private val podcastHistory: SearchHistoryStore,
    private val mine: UserPlaylistRepository,
    playLog: PlayLogRepository,
    /** Pembanding nama bahasa Indonesia (ICU) untuk "Artis & Album". */
    val nameOrder: Comparator<String>,
    private val suggestions: com.musicverse.shared.data.remote.SearchSuggestionsApi,
    /** Preferensi Playlist (tambah otomatis, PAR-SRCH-08). */
    private val prefs: com.musicverse.shared.library.PlaylistPrefsStore,
    /** Antrean pemutar saat ini (untuk memperkirakan hasil "tambah ke antrean" bagi pesan). */
    private val queue: () -> com.musicverse.shared.domain.player.QueueSnapshot,
    private val dispatch: (com.musicverse.shared.domain.player.PlayerEvent) -> Unit,
    /** Masukkan satu lagu ke pengunduh (`QueueAction.Enqueue`). */
    private val enqueue: suspend (Track) -> com.musicverse.shared.domain.download.EnqueueResult,
    /** Indeks lirik untuk "Dari lirik" (fitur baru); null = fitur mati. */
    private val lyricIndex: com.musicverse.shared.domain.lyrics.LyricSearchIndex? = null,
    private val catalogSearch: suspend (String, com.musicverse.shared.search.CatalogKind) -> List<com.musicverse.shared.search.CatalogItem> = { _, _ -> emptyList() },
    /** Tandai playlist buatan [id] sebagai Album (tab Album di Artis & Album, tidak tampil di daftar Playlist). */
    private val markAlbum: suspend (String) -> Unit = {},
) {
    private val catalogCache = HashMap<Pair<String, com.musicverse.shared.search.CatalogKind>, List<com.musicverse.shared.search.CatalogItem>>()

    /** Hasil Video/Album/Artis per kata kunci; yang kosong/gagal tidak disimpan supaya bisa dicoba lagi. */
    suspend fun catalog(query: String, kind: com.musicverse.shared.search.CatalogKind): List<com.musicverse.shared.search.CatalogItem> =
        catalogCache[query to kind] ?: catalogSearch(query, kind).also { if (it.isNotEmpty()) catalogCache[query to kind] = it }

    /** Lagu yang liriknya memuat [query]; kosong bila fitur mati atau kueri terlalu pendek. */
    suspend fun searchLyrics(query: String): List<com.musicverse.shared.domain.lyrics.LyricHit> = lyricIndex?.search(query, limit = 8).orEmpty()

    private var started = false

    fun start() {
        if (started) return
        started = true
        search.restoreLast()
        artists.loadRecent()
        podcasts.loadRecent()
        follows.start()
    }

    /** Koleksi + riwayat putar: bahan "Semua lagu" (bersama playlist aktif). */
    val saved: Flow<List<SavedPlaylist>> get() = library.savedPlaylists()
    val recent: Flow<List<RecentPlay>> get() = library.recent()
    val minePlaylists: Flow<List<UserPlaylist>> = mine.playlistsShared

    /** Untuk layar Cari: ringkasan + himpunan lagu disukai, tanpa memuat isi semua playlist. */
    val mineSummaries: Flow<List<com.musicverse.shared.domain.playlist.UserPlaylistSummary>> = mine.playlistSummaries
    val likedKeys: Flow<Set<String>> = mine.likedIdentities
    val playLogEntries: Flow<List<PlayLogEntry>> = playLog.entries()

    /** Genre Deezer (ber-cache); null = offline/gagal dan bagian Genre tidak tampil. */
    suspend fun genres(): List<Genre>? = service.browseGenres()

    /** Undian "Kejutkan aku": sama dengan Beranda (tema/genre acak + 2-4 lagu riwayat); null = gagal. */
    suspend fun surpriseMix(): com.musicverse.shared.home.SurpriseMix? =
        com.musicverse.shared.home.buildSurpriseMix(
            random = kotlin.random.Random.Default,
            genres = service.browseGenres().orEmpty(),
            moodTracks = { service.moodTracks(it) },
            genreTracks = { service.genreTracks(it) },
            played = playLogEntries.first().map { it.track },
        )

    /** Lagu satu suasana untuk "Kejutkan aku"; null/kosong = gagal. */
    suspend fun moodTracks(mood: Mood): List<Track>? = service.moodTracks(mood.query)

    /** Saran live berlatensi rendah dari YouTube Music; gagal/offline = daftar kosong. */
    suspend fun suggestFast(text: String): List<String> = suggestions.suggestPrimary(text, limit = 6)

    /** Saran lengkap (YouTube Music, iTunes, MusicBrainz); selalu daftar, gagal = kosong. */
    suspend fun suggest(text: String): List<String> = suggestions.suggest(text, limit = 6)

    /**
     * "Tambah ke playlist" / "Perbarui playlist" (PAR-SRCH-07): satu playlist Spotify = satu playlist di Playlist saya
     * (lewat `sourceId`). Mengembalikan pesan untuk ditampilkan.
     */
    suspend fun addAsPlaylist(playlist: com.musicverse.shared.domain.playlist.RemotePlaylist) =
        when (val r = com.musicverse.shared.library.saveSourcePlaylist(mine, playlist.id, playlist.title, playlist.tracks)) {
            is com.musicverse.shared.core.result.Outcome.Ok -> com.musicverse.shared.library.sourceSaveNotice(r.value)
            is com.musicverse.shared.core.result.Outcome.Err -> com.musicverse.shared.library.noticeForError(r.error)
        }

    /**
     * "Tambah ke playlist" di halaman album/playlist katalog (Cari/Jelajah): memakai [saveSourcePlaylist] dengan
     * `sourceId` berawalan `detail:` (bukan ID Spotify, jadi "Segarkan dari Spotify" mengabaikannya). Satu album = satu
     * playlist; menekan lagi hanya menambah lagu baru.
     */
    suspend fun addDetailAsPlaylist(
        id: String,
        title: String,
        tracks: List<Track>,
        /**
         * True = simpan sebagai Album (tab Album). Hanya playlist yang BARU dibuat yang ditandai: playlist lama bernama
         * sama (milik pengguna) tidak dipindahkan, dan album yang sudah dikembalikan ke Playlist tidak ditandai ulang.
         */
        asAlbum: Boolean = false,
    ) = when (val r = com.musicverse.shared.library.saveSourcePlaylist(mine, "detail:$id", title, tracks)) {
        is com.musicverse.shared.core.result.Outcome.Ok -> {
            if (asAlbum && !r.value.existed) markAlbum(r.value.playlist.id)
            com.musicverse.shared.library.sourceSaveNotice(r.value, album = asAlbum)
        }
        is com.musicverse.shared.core.result.Outcome.Err -> com.musicverse.shared.library.noticeForError(r.error)
    }

    /**
     * Ketuk ✓ pada playlist dari tautan: hapus playlist di Playlist saya yang berasal dari [sourceId] (satu sumber = satu
     * playlist). Hasil = pesan toast; null bila tidak ada playlist dari sumber itu.
     */
    suspend fun removeSourcePlaylist(
        sourceId: String,
        summaries: List<com.musicverse.shared.domain.playlist.UserPlaylistSummary>,
    ): com.musicverse.shared.library.LibraryNotice? {
        val target = summaries.firstOrNull { it.sourceId == sourceId } ?: return null
        return when (val r = mine.delete(listOf(target.id))) {
            is com.musicverse.shared.core.result.Outcome.Ok -> com.musicverse.shared.library.deletedNotice(r.value.map { it.name }.ifEmpty { listOf(target.name) })
            is com.musicverse.shared.core.result.Outcome.Err -> com.musicverse.shared.library.noticeForError(r.error)
        }
    }

    /**
     * "Tambah ke antrean" untuk hasil cari judul/tautan lagu (PAR-SRCH-09): boleh dicampur ke antrean berjalan
     * (`fromSearch = true`); tautan playlist tidak pernah sampai sini (`SearchState.canMixIntoQueue`).
     */
    fun addToQueue(
        track: Track,
        position: com.musicverse.shared.domain.player.QueuePosition = com.musicverse.shared.domain.player.QueuePosition.End,
    ): com.musicverse.shared.library.LibraryNotice {
        // Lagu yang sedang diputar tidak pernah ditambahkan lagi (hindari duplikasi di antrean).
        if (com.musicverse.shared.library.isCurrentTrack(queue(), track)) {
            return com.musicverse.shared.library.LibraryNotice.QueueResult(com.musicverse.shared.domain.player.QueueAddResult.Current)
        }
        val result = com.musicverse.shared.library.previewQueueAdd(queue(), track, position, fromSearch = true)
        dispatch(com.musicverse.shared.domain.player.UserAction.AddToQueue(track, position, fromSearch = true))
        return com.musicverse.shared.library.LibraryNotice.QueueResult(result)
    }

    /** True bila [track] sedang diputar (geser kanan / "Tambah ke antrean" disembunyikan untuknya). */
    fun isCurrent(track: Track): Boolean = com.musicverse.shared.library.isCurrentTrack(queue(), track)

    /** Menu lagu "Unduh untuk offline"; pesan hasil dikirim lewat [onNotice] setelah antrean menjawab. */
    fun downloadTrack(
        track: Track,
        onNotice: (com.musicverse.shared.library.LibraryNotice) -> Unit,
    ) {
        scope.launch { onNotice(com.musicverse.shared.library.LibraryNotice.TrackDownload(enqueue(track))) }
    }

    /** Keadaan antrean saat menu lagu dibuka. */
    fun menuContext(): com.musicverse.shared.library.MenuQueueContext {
        val snapshot = queue()
        return com.musicverse.shared.library.MenuQueueContext(snapshot, snapshot.index?.let { snapshot.queue.getOrNull(it) })
    }

    /**
     * Tombol ✓ di kartu hasil ditekan lagi: keluarkan [track] dari playlist yang memuatnya (yang terbaru diubah, lihat
     * `removalTarget`). Hasil = pesan toast; null bila tidak ada yang bisa dikeluarkan.
     */
    suspend fun removeFromPlaylist(
        track: Track,
    ): com.musicverse.shared.library.LibraryNotice? {
        // Isi playlist dimuat sekali saat aksi hapus, bukan dipegang layar terus-menerus.
        val target = com.musicverse.shared.library.removalTarget(mine.playlists().first(), track) ?: return null
        return when (val r = mine.removeTracks(target.playlistId, listOf(target.entryId))) {
            is com.musicverse.shared.core.result.Outcome.Ok -> com.musicverse.shared.library.tracksRemovedNotice(1)
            is com.musicverse.shared.core.result.Outcome.Err -> com.musicverse.shared.library.noticeForError(r.error)
        }
    }

    /** Geser kiri: suka / batal suka (Lagu Disukai); hasilnya pesan untuk toast. */
    suspend fun toggleLike(track: Track): com.musicverse.shared.library.LibraryNotice {
        val podcast = mine.isPodcastLike(track)
        return when (val r = mine.toggleLike(track)) {
            is com.musicverse.shared.core.result.Outcome.Ok -> com.musicverse.shared.library.LibraryNotice.LikeChanged(r.value, podcast)
            is com.musicverse.shared.core.result.Outcome.Err -> com.musicverse.shared.library.noticeForError(r.error)
        }
    }

    /** "Muat ulang" (legacy `loadPlaylist(playlist.url)`): mengulang permintaan yang sama. */
    fun reload(url: String) {
        search.submit(url)
    }

    /** Pencarian terakhir (chip di bawah kolom saat kolom kosong). */
    suspend fun readHistory(): List<String> = history.read()

    suspend fun clearHistory() {
        history.clear()
    }

    private fun remember(query: String) {
        scope.launch { history.record(query) }
    }

    /** Pencarian podcast terakhir (chip di bawah kolom saat kolom kosong di mode Podcast). */
    suspend fun readPodcastHistory(): List<String> = podcastHistory.read()

    suspend fun clearPodcastHistory() {
        podcastHistory.clear()
    }

    private fun rememberPodcast(query: String) {
        scope.launch { podcastHistory.record(query) }
    }

    /**
     * Kirim isi kolom cari menurut [planSubmit] (legacy `handleSubmit`). Pesan kolom kosong = tugas tampilan: yang
     * dikembalikan [SubmitPlan.Empty]. Judul lagu yang dicari ikut dicatat ke riwayat cari (bahan rekomendasi Beranda); pencarian artis tidak dicatat.
     */
    fun submit(
        text: String,
        mode: SearchMode,
    ): SubmitPlan {
        val plan = planSubmit(text, mode)
        when (plan) {
            is SubmitPlan.Empty -> Unit
            is SubmitPlan.SearchArtist -> {
                // Pencarian artis TIDAK dicatat: "Pencarian terakhir" hanya untuk lagu.
                artists.search(plan.query)
            }
            is SubmitPlan.SearchPodcast -> {
                // Dicatat ke riwayat Podcast sendiri (bukan riwayat lagu, jadi tidak memengaruhi rekomendasi Beranda).
                rememberPodcast(plan.query)
                podcasts.search(plan.query)
            }
            is SubmitPlan.Load -> {
                (classifyImportInput(text) as? ImportInput.Search)?.let { remember(it.query) }
                if (plan.switchToTrack) artists.setMode(SearchMode.Track)
                search.submit(text)
            }
        }
        return plan
    }

    /** Pencarian lagu saat mengetik: tidak dicatat ke riwayat (riwayat hanya untuk yang dikirim sendiri). */
    fun liveSearch(query: String) {
        search.submit(query)
    }

    /** Ketuk chip riwayat: isi kolom dan langsung cari menurut mode aktif. */
    fun pickRecent(
        text: String,
        mode: SearchMode,
    ) {
        if (mode == SearchMode.Podcast) {
            rememberPodcast(text)
            podcasts.search(text)
        } else if (mode == SearchMode.Artist) {
            artists.search(text)
        } else {
            remember(text)
            search.submit(text)
        }
    }

    private var fromFeed = false
    private var focusPending = false

    /** Minta kolom cari fokus sekali saat layar Cari berikutnya tampil (legacy `location.state.focus`, D21-16). */
    fun requestFocus() {
        focusPending = true
    }

    /** Tidak fokus bila Cari dibuka untuk menampilkan artis dari Beranda (keyboard tak boleh menutupi halaman artis). */
    fun consumeFocusRequest(): Boolean = (focusPending && !fromFeed).also { focusPending = false }

    /** True sekali bila halaman artis yang dibuka lewat Beranda/jelajah sudah ditutup (legacy `consumeFeedReturn`). */
    fun consumeFeedReturn(): Boolean = fromFeed.also { fromFeed = false }

    /** Buka halaman artis dari Beranda/detail/`ArtistMatches` (legacy `openArtistFromFeed`: `open(hit, true)`). */
    fun openArtist(artist: Artist) {
        fromFeed = true
        artists.setMode(SearchMode.Artist)
        artists.open(artist, fromRecent = true)
    }

    /** Buka artis dari daftar "diikuti": id Deezer = langsung ke profilnya; hasil sinkron Spotify/YTM = cari lewat nama. */
    fun openFollowed(artist: Artist) {
        open(if (com.musicverse.shared.search.isRemoteArtistId(artist.id)) ArtistOpen.ByName(artist.name) else ArtistOpen.Profile(artist))
    }

    fun open(target: ArtistOpen) {
        when (target) {
            is ArtistOpen.Profile -> openArtist(target.artist)
            is ArtistOpen.Podcast -> {
                // Podcast favorit dari Beranda: cari acaranya lalu langsung buka daftar episodenya.
                artists.setMode(SearchMode.Podcast)
                podcasts.openByName(target.name)
            }
            is ArtistOpen.ByName -> {
                // Legacy `searchArtistFromFeed`: cari lewat nama; hasilnya daftar artis di mode Artis.
                fromFeed = true
                artists.setMode(SearchMode.Artist)
                artists.search(target.name)
            }
        }
    }

    /** Artis yang cocok dengan kata saring (ber-cache), untuk blok "Artis" di Semua lagu. Gagal = kosong. */
    suspend fun artistMatches(text: String): List<Artist> = artists.cachedSearch(text).take(3)

    /** Muat playlist Koleksi lewat tautannya di mode Lagu (legacy `loadPlaylist(url)` dari kartu Beranda). */
    fun loadSaved(url: String) {
        artists.setMode(SearchMode.Track)
        search.submit(url)
    }

    /**
     * Buka playlist Koleksi di Cari TANPA jaringan (legacy `PlaylistsSection.handleOpen`: `restoreActivePlaylist` +
     * `searchResults.set(true)`). Playlist yang sudah aktif dibiarkan, tetapi hasilnya tetap dibuka.
     */
    fun openSaved(playlist: com.musicverse.shared.domain.playlist.RemotePlaylist) {
        artists.setMode(SearchMode.Track)
        search.restore(playlist)
    }

    /** Kolom dikosongkan: batalkan permintaan dan hapus hasil (legacy `handleReset`). */
    fun reset() {
        search.clear()
        artists.clear()
        podcasts.clear()
    }

    /** Putar video dari hasil Cari: pasang video itu sebagai sumber audionya dulu, baru diputar. */
    fun playVideo(
        track: Track,
        videoId: String,
        play: (List<Track>, Int) -> Unit,
    ) {
        scope.launch {
            podcasts.pinVideo(track, videoId)
            play(listOf(track), 0)
        }
    }

    /**
     * Putar episode podcast: video episode yang diketuk (dan beberapa berikutnya di antrean) dipasang sebagai pilihan
     * manual dulu, supaya pemutar memakai video itu persis; baru kemudian diputar lewat [play].
     */
    fun playEpisodes(
        tracks: List<Track>,
        index: Int,
        play: (List<Track>, Int) -> Unit,
    ) {
        scope.launch {
            podcasts.pinEpisodes(tracks.drop(index).take(EPISODE_PIN_AHEAD))
            play(tracks, index)
        }
    }
}

/** Episode di depan episode yang diketuk yang ikut dipasang (antrean memutar berurutan). */
private const val EPISODE_PIN_AHEAD = 8
