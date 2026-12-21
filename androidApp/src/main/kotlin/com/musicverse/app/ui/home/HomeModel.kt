package com.musicverse.app.ui.home

import com.musicverse.shared.core.log.Logger
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.domain.history.RecentPlay
import com.musicverse.shared.domain.player.DislikedTracks
import com.musicverse.shared.domain.player.SimilarTrackSource
import com.musicverse.shared.domain.repository.LibraryRepository
import com.musicverse.shared.domain.repository.PlayLogRepository
import com.musicverse.shared.domain.repository.UserPlaylistRepository
import com.musicverse.shared.home.HomeFeedRunner
import com.musicverse.shared.home.HomeFeedService
import com.musicverse.shared.home.HomeInputs
import com.musicverse.shared.home.HomeShelfStore
import com.musicverse.shared.home.ListenSignalStore
import com.musicverse.shared.home.ListenSignals
import com.musicverse.shared.home.PlayTimeLog
import com.musicverse.shared.home.QuickPicksCache
import com.musicverse.shared.domain.playlist.LIKED_ID
import com.musicverse.shared.domain.playlist.SavedPlaylist
import com.musicverse.shared.domain.playlist.UserPlaylist
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.home.LinkKind
import com.musicverse.shared.home.LinkMeta
import com.musicverse.shared.home.LinkMetaSource
import com.musicverse.shared.home.LocalLinkData
import com.musicverse.shared.home.PinnedLink
import com.musicverse.shared.home.SpeedDialLinkRefresher
import com.musicverse.shared.home.SpeedDialLinks
import com.musicverse.shared.home.SpeedDialPins
import com.musicverse.shared.home.pickSurpriseSeed
import com.musicverse.shared.search.SearchHistoryStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Perakit data Beranda untuk UI: satu per proses (dibuat malas di `MusicVerseApp`). [start] mengambil bahan lokal
 * (log putar dan riwayat cari SATU KALI seperti legacy `useMemo([])`, D21-10) lalu menjalankan [runner], dan tetap
 * berjalan mengikuti perubahan perpustakaan untuk "Playlist favorit"; dipanggil tiap Beranda masuk komposisi, murah
 * karena jaringan lewat cache TTL.
 */
/** Isi Beranda yang sudah selesai dimuat dianggap segar selama ini; kembali dari halaman lain tidak memuat ulang (ms). */
private const val HOME_FRESH_MS = 10 * 60_000L

/** Selang pembaruan senyap Speed dial / Quick picks di belakang layar (ms). */
private const val HOME_BACKGROUND_REFRESH_MS = 2 * 60_000L

class HomeModel(
    private val scope: CoroutineScope,
    val service: HomeFeedService,
    private val clock: Clock,
    logger: Logger,
    private val library: LibraryRepository,
    private val mine: UserPlaylistRepository,
    private val playLog: PlayLogRepository,
    private val searchHistory: SearchHistoryStore,
    private val listenSignals: ListenSignalStore? = null,
    similar: SimilarTrackSource? = null,
    private val dislikes: DislikedTracks? = null,
    private val playTimes: PlayTimeLog? = null,
    /** Sematan Speed dial; null = Speed dial tidak dipasang. */
    val speedDial: SpeedDialPins? = null,
    val speedDialLinks: SpeedDialLinks? = null,
    quickCache: QuickPicksCache? = null,
    recCache: com.musicverse.shared.home.RecSectionsCache? = null,
    genreCache: com.musicverse.shared.home.RecSectionsCache? = null,
    /** Sumber judul/sampul terbaru artis/album/playlist Deezer untuk tautan Speed dial; null = hanya data lokal. */
    linkMetaSource: LinkMetaSource? = null,
) {
    private val linkRefresher = speedDialLinks?.let { SpeedDialLinkRefresher(it, linkMetaSource) }
    private var remoteLinkRefreshRunning = false

    /**
     * Satu thread latar khusus feed: balasan jaringan (JSON besar YouTube Music/Deezer) diurai di thread pemanggil,
     * jadi pelari TIDAK boleh hidup di thread utama. Semua panggilan ke [runner] lewat thread ini.
     */
    private val feedThread = Dispatchers.Default.limitedParallelism(1)
    private val feedScope = CoroutineScope(scope.coroutineContext + feedThread)

    val runner = HomeFeedRunner(feedScope, service, clock, logger, similar = similar, quickCache = quickCache, sectionRadio = similar, recCache = recCache, genreCache = genreCache)
    val shelves = HomeShelfStore(scope, service, logger)

    /** Isi lengkap terakhir yang tampil; dipakai selagi memuat ulang supaya Beranda tidak kosong lagi. */
    var shown: com.musicverse.shared.home.HomeFeed? = null

    /** "Baru diputar" untuk blok "Terakhir diputar" (hidup: ikut berubah saat lagu baru diputar). */
    val recent: Flow<List<RecentPlay>> get() = library.recent()

    /** Beranda ditinggalkan: batalkan pemuatan yang berjalan. */
    fun stop() {
        feedScope.launch { runner.stop() }
    }

    suspend fun start() {
        speedDial?.restore()
        speedDialLinks?.restore()
        ensureTicker()
        if (runner.isFresh(HOME_FRESH_MS)) {
            // Kembali dari halaman lain dalam waktu singkat: isi Beranda (termasuk Speed dial) tetap, tidak dikosongkan
            // dan dihitung ulang.
            refreshRemoteLinks(mine.playlists().first(), library.savedPlaylists().first())
        } else {
            val inputs = readInputs()
            // Deretan kurasi dimuat sendiri-sendiri saat masuk layar, bukan serentak.
            withContext(feedThread) { runner.start(inputs) }
            refreshRemoteLinks(inputs.mine, inputs.saved)
        }
        // Playlist favorit ikut berubah selama Beranda terbuka (legacy `useFavoritePlaylists` reaktif). Berhenti
        // saat efek komposisi pemanggil dibatalkan.
        combine(library.recent(), library.savedPlaylists(), mine.playlistsShared) { r, s, m -> Triple(r, s, m) }
            // Perubahan beruntun (mis. memilih banyak lagu) cukup diproses yang terbaru.
            .conflate()
            .collect { (r, s, m) ->
                // Susun data tautan di thread feed juga (memindai semua playlist), bukan di thread pemanggil.
                val links = withContext(feedThread) {
                    runner.updateLibrary(r, s, m)
                    localLinkData(m, s)
                }
                // Ganti nama / sampul Playlist saya dan Koleksi langsung terbawa ke tautan yang tersemat.
                linkRefresher?.refreshLocal(links)
            }
    }

    /** Di thread latar: menguraikan JSON sinyal dan lama dengar tidak boleh menahan frame. */
    private suspend fun readInputs() =
        withContext(Dispatchers.Default) { HomeInputs(
            recent = library.recent().first(),
            saved = library.savedPlaylists().first(),
            mine = mine.playlists().first(),
            playLog = playLog.entries().first(),
            searchHistory = searchHistory.read(),
            signals = listenSignals?.read() ?: ListenSignals.EMPTY,
            blockedKeys = dislikes?.keySet().orEmpty(),
            playTimes = playTimes?.read().orEmpty(),
            episodeIdentities = runCatching { mine.episodeIdentities() }.getOrDefault(emptySet()),
        ) }

    private var ticker: Job? = null

    /**
     * Pengecekan berkala di belakang layar (scope aplikasi, jalan terus walau Beranda ditinggalkan): tiap
     * [HOME_BACKGROUND_REFRESH_MS] Speed dial / Quick picks dicek ulang secara senyap ([HomeFeedRunner.refreshQuiet]).
     * Satu pengecek saja; mulai pada [start] pertama.
     */
    private fun ensureTicker() {
        if (ticker?.isActive == true) return
        ticker =
            scope.launch {
                while (true) {
                    delay(HOME_BACKGROUND_REFRESH_MS)
                    try {
                        if (runner.current.ready) {
                            val inputs = readInputs()
                            withContext(feedThread) { runner.refreshQuiet(inputs) }
                        }
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                        // Gagal sekali = coba lagi pada putaran berikutnya.
                    }
                }
            }
    }

    /**
     * Segarkan judul + sampul tautan tersemat: data perangkat (tanpa jaringan) dulu, lalu artis/album/playlist Deezer
     * (paling sering 24 jam sekali per tautan). Jalan di scope aplikasi, jadi tetap selesai walau Beranda ditinggalkan;
     * hanya satu jalan pada satu waktu.
     */
    private fun refreshRemoteLinks(
        m: List<UserPlaylist>,
        s: List<SavedPlaylist>,
    ) {
        val refresher = linkRefresher ?: return
        if (remoteLinkRefreshRunning) return
        remoteLinkRefreshRunning = true
        scope.launch {
            try {
                refresher.refreshLocal(localLinkData(m, s))
                refresher.refreshRemote(clock.nowMs())
            } finally {
                remoteLinkRefreshRunning = false
            }
        }
    }

    private fun localLinkData(
        m: List<UserPlaylist>,
        s: List<SavedPlaylist>,
    ) = LocalLinkData(
        mine = m.filter { it.id != LIKED_ID }.associate { it.id to LinkMeta(title = it.name, coverUrl = com.musicverse.app.ui.image.firstCoverOf(it.tracks)) },
        saved = s.associate { it.playlist.id to LinkMeta(title = it.playlist.title, subtitle = it.playlist.author, coverUrl = it.playlist.coverUrl) },
    )

    /** Undian "Kejutan": tema/genre acak + 2-4 lagu dari riwayat ([buildSurpriseMix]); null = gagal dimuat. */
    suspend fun surpriseMix(): com.musicverse.shared.home.SurpriseMix? {
        val played = withContext(Dispatchers.Default) { playLog.entries().first().map { it.track } }
        return com.musicverse.shared.home.buildSurpriseMix(
            random = kotlin.random.Random.Default,
            genres = service.browseGenres().orEmpty(),
            moodTracks = { service.moodTracks(it) },
            genreTracks = { service.genreTracks(it) },
            played = played,
            blockedKeys = dislikes?.keySet().orEmpty(),
        )
    }

    /** Playlist Koleksi menurut id (dari data perangkat); null bila sudah dihapus dari Koleksi. */
    suspend fun savedPlaylist(id: String) = library.savedPlaylists().first().firstOrNull { it.playlist.id == id }?.playlist

    /**
     * Bibit radio untuk "Kejutan" yang jatuh pada sebuah tautan (cara Metrolist: playlist -> satu lagu acak -> radio).
     * Playlist saya dan Koleksi dibaca dari perangkat, playlist Deezer dimuat (ber-cache). Null = tidak ada bibit (artis,
     * album, atau playlist kosong/gagal dimuat): pemanggil membuka tautannya, sama seperti Metrolist.
     */
    suspend fun surpriseSeed(link: PinnedLink): Track? {
        val tracks: List<Track>? =
            when (link.kind) {
                LinkKind.Mine -> mine.playlists().first().firstOrNull { it.id == link.id }?.tracks
                LinkKind.Saved -> library.savedPlaylists().first().firstOrNull { it.playlist.id == link.id }?.playlist?.tracks
                LinkKind.Playlist -> service.playlistDetail(link.id)?.tracks
                LinkKind.Artist, LinkKind.Album -> null
            }
        return tracks?.let { pickSurpriseSeed(it) }
    }
}
