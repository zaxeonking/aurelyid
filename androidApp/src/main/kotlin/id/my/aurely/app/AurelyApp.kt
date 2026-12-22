package id.my.aurely.app

import id.my.aurely.shared.domain.download.downloadKeyOf
import android.app.Application
import kotlin.random.asKotlinRandom
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.sync.withPermit
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import okio.Path.Companion.toOkioPath
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import id.my.aurely.app.download.AndroidDownloadNotifier
import id.my.aurely.app.download.DownloadWorkScheduler
import id.my.aurely.app.local.AudioPermissionRequester
import id.my.aurely.app.log.LogcatSink
import id.my.aurely.app.playback.ActivityForegroundCallbacks
import id.my.aurely.app.playback.PlaybackHost
import id.my.aurely.app.ui.image.CustomCoverStore
import id.my.aurely.shared.animatedcover.AnimatedCoverRepository
import id.my.aurely.shared.animatedcover.AppleAnimatedCoverSource
import id.my.aurely.shared.animatedcover.AppleTokenProvider
import id.my.aurely.shared.animatedcover.DirectCanvas
import id.my.aurely.shared.animatedcover.DirectCanvasFetcher
import id.my.aurely.shared.animatedcover.MusicVideoFinder
import id.my.aurely.shared.animatedcover.SpotifyCanvasSource
import id.my.aurely.app.ui.image.OfflineCoverInterceptor
import id.my.aurely.shared.cover.OfflineCoverStore
import id.my.aurely.shared.sync.remote.CoverFallbackResolver
import id.my.aurely.shared.sync.remote.DeezerCoverLookup
import id.my.aurely.shared.sync.remote.ItunesCoverLookup
import id.my.aurely.shared.core.dispatch.systemAppDispatchers
import id.my.aurely.shared.core.id.IdGenerator
import id.my.aurely.shared.core.id.TimeBasedIdGenerator
import id.my.aurely.shared.core.log.Logger
import id.my.aurely.shared.core.network.NetworkStatus
import id.my.aurely.shared.core.network.androidNetworkStatus
import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.core.time.systemClock
import id.my.aurely.shared.share.prepareForShare
import id.my.aurely.shared.data.remote.ApiEndpoints
import id.my.aurely.shared.data.remote.ApiHttp
import id.my.aurely.shared.data.remote.ArtistSongsApi
import id.my.aurely.shared.data.remote.DeezerApi
import id.my.aurely.shared.data.remote.ItunesApi
import id.my.aurely.shared.data.remote.KyzzApi
import id.my.aurely.shared.data.remote.LyricsApi
import id.my.aurely.shared.data.remote.NexaApi
import id.my.aurely.shared.data.remote.SearchSuggestionsApi
import id.my.aurely.shared.data.remote.SpotifyDirectApi
import id.my.aurely.shared.data.remote.SpotifySourceApi
import id.my.aurely.shared.data.remote.WordLyricsApi
import id.my.aurely.shared.data.remote.YoutubeApi
import id.my.aurely.shared.data.remote.createApiHttpClient
import id.my.aurely.shared.account.sync.AccountCloudSyncEngine
import id.my.aurely.shared.search.FollowedArtistStore
import id.my.aurely.shared.data.storage.BackupExporter
import id.my.aurely.shared.data.storage.KeyValueStore
import id.my.aurely.shared.data.storage.LegacyImportOutcome
import id.my.aurely.shared.data.storage.LegacyImportWriter
import id.my.aurely.shared.data.storage.SqlDownloadRepository
import id.my.aurely.shared.data.storage.SqlKeyValueStore
import id.my.aurely.shared.data.storage.SqlLibraryRepository
import id.my.aurely.shared.data.storage.SqlPlayLogRepository
import id.my.aurely.shared.data.storage.SqlPlayerSessionRepository
import id.my.aurely.shared.data.storage.SqlUserPlaylistRepository
import id.my.aurely.shared.data.storage.createAurelyDb
import id.my.aurely.shared.data.storage.importLegacyDownloadData
import id.my.aurely.shared.data.storage.readLegacyMirrorText
import id.my.aurely.shared.data.storage.runBackupRestore
import id.my.aurely.shared.data.storage.libraryHealth
import id.my.aurely.shared.data.storage.runLegacyImport
import id.my.aurely.shared.data.storage.runLegacyMerge
import id.my.aurely.shared.db.AurelyDb
import id.my.aurely.shared.domain.download.finish.AndroidAudioFiles
import id.my.aurely.shared.domain.download.finish.AndroidAudioFinalizer
import id.my.aurely.shared.domain.download.finish.AndroidCoverStore
import id.my.aurely.shared.domain.download.finish.AndroidDownloadFiles
import id.my.aurely.shared.domain.download.finish.DownloadFinisher
import id.my.aurely.shared.domain.download.finish.MediaStorePublicCopy
import id.my.aurely.shared.domain.download.local.AndroidLocalAudioPermission
import id.my.aurely.shared.domain.download.index.DownloadIndexSync
import id.my.aurely.shared.domain.download.local.LocalMusicLibrary
import id.my.aurely.shared.domain.download.local.MediaStoreLocalAudioSource
import id.my.aurely.shared.domain.download.local.localTextComparator
import id.my.aurely.shared.domain.download.run.AndroidDownloadConditions
import id.my.aurely.shared.domain.download.run.AndroidFileTransfer
import id.my.aurely.shared.domain.download.run.DownloadJobRunner
import id.my.aurely.shared.domain.download.run.DownloadLaunch
import id.my.aurely.shared.domain.download.run.DownloadQueueController
import id.my.aurely.shared.domain.download.run.DownloadSourceResolver
import id.my.aurely.shared.domain.download.transfer.DownloadFolder
import id.my.aurely.shared.domain.player.engine.AudioSourceResolver
import id.my.aurely.shared.domain.repository.DownloadRepository
import id.my.aurely.shared.domain.source.toWanted
import id.my.aurely.shared.domain.repository.LibraryRepository
import id.my.aurely.shared.domain.repository.PlayLogRepository
import id.my.aurely.shared.data.source.ApplePodcastSourcePlugin
import id.my.aurely.shared.data.source.DeezerSimilarTrackSource
import id.my.aurely.shared.data.source.DeviceStoredAudio
import id.my.aurely.shared.data.source.ItunesAliasProvider
import id.my.aurely.shared.data.source.JioSaavnSourcePlugin
import id.my.aurely.shared.data.source.KvManualPinLookup
import id.my.aurely.shared.data.source.YoutubeSources
import id.my.aurely.shared.data.source.youtubeSources
import id.my.aurely.shared.domain.player.proxy.LocalStreamProxy
import id.my.aurely.shared.home.DeezerHomeSource
import id.my.aurely.shared.home.HomeCache
import id.my.aurely.shared.home.HomeFeedService
import id.my.aurely.shared.search.ArtistRecentStore
import id.my.aurely.shared.search.ArtistSearchRunner
import id.my.aurely.shared.search.BrowseDetailLoader
import id.my.aurely.shared.search.BrowseHints
import id.my.aurely.shared.search.DeezerArtistSearchSource
import id.my.aurely.shared.search.HomeBrowseSource
import id.my.aurely.shared.search.LastPlaylistStore
import id.my.aurely.shared.search.SearchHistoryStore
import id.my.aurely.shared.search.SearchRunner
import id.my.aurely.shared.search.SpotifySearchSource
import id.my.aurely.shared.domain.source.AndroidDownloadDiscarder
import id.my.aurely.shared.domain.source.AndroidStoredFiles
import id.my.aurely.shared.domain.source.DownloadAudioResolver
import id.my.aurely.shared.domain.source.LoggerResolveObserver
import id.my.aurely.shared.domain.source.Media3AudioProbe
import id.my.aurely.shared.domain.source.ProxyUrlPreparer
import id.my.aurely.shared.domain.source.SourceMatcher
import id.my.aurely.shared.domain.source.StoredAudioLookup
import id.my.aurely.shared.domain.source.TrackAudioResolver
import id.my.aurely.shared.domain.repository.PlayerSessionRepository
import id.my.aurely.shared.domain.repository.UserPlaylistRepository
import id.my.aurely.app.sync.HiddenWebViewSpotifyRefresher
import id.my.aurely.app.sync.SyncWorkScheduler
import id.my.aurely.app.sync.AccountCloudSyncScheduler
import id.my.aurely.app.ui.settings.AccountSyncModel
import id.my.aurely.app.ui.settings.AccountAuthModel
import id.my.aurely.shared.data.storage.SqlSyncLinkStore
import id.my.aurely.shared.sync.AccountSessionStore
import id.my.aurely.shared.sync.AndroidAccountSessionStore
import id.my.aurely.shared.sync.AndroidPkceCrypto
import id.my.aurely.shared.sync.AndroidSha1Hex
import id.my.aurely.shared.sync.PlaylistLinkController
import id.my.aurely.shared.sync.PlaylistSyncEngine
import id.my.aurely.shared.sync.RemoteLibraryProvider
import id.my.aurely.shared.sync.RepositorySyncLocalStore
import id.my.aurely.shared.sync.SyncCoordinator
import id.my.aurely.shared.sync.SyncLinkStore
import id.my.aurely.shared.sync.SyncPrefsStore
import id.my.aurely.shared.sync.SyncProvider
import id.my.aurely.shared.sync.SyncStatusStore
import id.my.aurely.shared.sync.remote.SpotifyAutoTokenSource
import id.my.aurely.shared.sync.remote.SpotifyPkceTokenSource
import id.my.aurely.shared.sync.remote.SpotifyPartnerLibraryProvider
import id.my.aurely.shared.sync.remote.AppleMusicAuth
import id.my.aurely.shared.sync.remote.AppleMusicLibraryProvider
import id.my.aurely.shared.sync.remote.SpotifyRestLibraryProvider
import id.my.aurely.shared.sync.remote.YoutubeMusicAuth
import id.my.aurely.shared.sync.remote.YoutubeMusicLibraryProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Composition root manual (D7-4a): tanpa framework DI; dependensi dirakit di sini, dikirim lewat konstruktor. */
class AurelyApp : Application(), SingletonImageLoader.Factory, androidx.work.Configuration.Provider {
    /**
     * Daftarkan fetcher jaringan Coil secara eksplisit. Tanpa ini Coil 3 mencarinya lewat ServiceLoader, yang bisa
     * terbuang oleh R8 di build "preview" sehingga sampul tidak pernah dimuat.
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader
            .Builder(context)
            // Cache eksplisit: gambar yang sudah pernah tampil tidak di-decode/diunduh ulang saat scroll balik.
            .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.25).build() }
            .diskCache { DiskCache.Builder().directory(java.io.File(cacheDir, "image_cache").toOkioPath()).maxSizeBytes(256L * 1024 * 1024).build() }
            .components {
                // Urutan penting: penyimpanan sampul offline (Auralys-style) lebih dulu, lalu pengambil jaringan biasa.
                add(OfflineCoverInterceptor(offlineCoverStore))
                add(OkHttpNetworkFetcherFactory())
                // GIF / WebP animasi (foto profil bergerak). API 28+ memakai ImageDecoder sistem; di bawahnya GifDecoder.
                if (android.os.Build.VERSION.SDK_INT >= 28) add(coil3.gif.AnimatedImageDecoder.Factory()) else add(coil3.gif.GifDecoder.Factory())
            }.build()

    /** Sampul offline (filesDir/covers, maks. 200 MB, LRU). Dibuat saat pertama dipakai. */
    val offlineCoverStore: OfflineCoverStore by lazy { OfflineCoverStore(java.io.File(filesDir, "covers")) }

    /** Sampul cadangan: iTunes lalu Deezer, dipasang ke UI lewat `LocalCoverFallback` di akar. */
    val coverFallback: CoverFallbackResolver by lazy {
        CoverFallbackResolver(listOf(ItunesCoverLookup(itunesApi), DeezerCoverLookup(deezerApi)))
    }

    /**
     * Sampul bergerak; hanya dipakai bila saklar Pemutaran menyala. Urutan: Canvas Spotify per lagu (klip tegak),
     * lalu `editorialVideo` album Apple Music (persegi).
     */
    /** Satu penyedia token Apple Music untuk sampul bergerak dan impor tautan Apple Music (token di-cache bersama). */
    val appleTokens: AppleTokenProvider by lazy { AppleTokenProvider(apiHttp, systemClock()) }

    val animatedCovers: AnimatedCoverRepository by lazy {
        AnimatedCoverRepository(
            sources = listOf(AppleAnimatedCoverSource(apiHttp, appleTokens)),
            clock = systemClock(),
            trace = { logger.info(it) },
            trackSources =
                listOf(
                    SpotifyCanvasSource(
                        apiHttp,
                        search = { q -> (spotifySourceApi.searchTrackByTitle(q) as? Outcome.Ok)?.value },
                        trace = { logger.info(it) },
                        direct =
                            DirectCanvasFetcher { id ->
                                when (val r = spotifyLibrary.trackCanvasUrl(id)) {
                                    is Outcome.Ok -> r.value?.let { DirectCanvas.Found(it) } ?: DirectCanvas.Missing
                                    is Outcome.Err -> DirectCanvas.Unavailable
                                }
                            },
                    ),
                    // Sengaja HANYA Canvas (Spotify) per lagu + sampul bergerak album (Apple, di `sources`), seperti Mochy.
                    // Klip video musik (Apple/YouTube) bukan canvas: video hanya lewat filter Video / mode Video.
                ),
        )
    }

    /** Pencari video klip resmi YouTube untuk mode Video lagu biasa (pil Audio | Video di pemutar penuh). */
    val musicVideoFinder: MusicVideoFinder by lazy {
        MusicVideoFinder(search = { q -> (youtubeApi.searchVideos(q) as? Outcome.Ok)?.value }, trace = { logger.info(it) })
    }

    /** Sampul kustom pilihan pengguna (playlist): berkas persegi di filesDir/covers_custom. */
    val customCoverStore: CustomCoverStore by lazy { CustomCoverStore(java.io.File(filesDir, "covers_custom")) }

    /** Foto profil kustom (termasuk GIF/WebP bergerak) per akun: berkas di filesDir/avatars, penunjuk di keyValueStore. */
    val guestProfileStore: id.my.aurely.app.ui.image.GuestProfileStore by lazy {
        id.my.aurely.app.ui.image.GuestProfileStore(keyValueStore)
    }

    val onboardingRestore: id.my.aurely.app.welcome.OnboardingRestore by lazy {
        id.my.aurely.app.welcome.OnboardingRestore(this, appScope)
    }

    val guestUpgrade: id.my.aurely.app.ui.image.GuestUpgrade by lazy {
        id.my.aurely.app.ui.image.GuestUpgrade(this, appScope)
    }

    val profileAvatarStore: id.my.aurely.app.ui.image.ProfileAvatarStore by lazy {
        id.my.aurely.app.ui.image.ProfileAvatarStore(java.io.File(filesDir, "avatars"), keyValueStore)
    }

    /** Sinkron foto profil kustom ke Worker (B2, `/v1/avatar`). `BACKUP_API_URL` kosong = tidak aktif. */
    internal val profileAvatarCloud: id.my.aurely.app.firebase.FirebaseAvatarCloud by lazy {
        id.my.aurely.app.firebase.FirebaseAvatarCloud(
            client = id.my.aurely.app.firebase.AvatarCloudClient(id.my.aurely.app.BuildConfig.BACKUP_API_URL),
            auth = id.my.aurely.app.firebase.AurelyFirebase.auth,
            firestore = id.my.aurely.app.firebase.AurelyFirebase.firestore,
        )
    }

    val logger: Logger by lazy { Logger(tag = "Aurely", sink = LogcatSink()) }

    /** Fase 9.2: status jaringan perangkat (fail-open). Dipakai `waitForOnline` oleh fase pemakai. */
    val networkStatus: NetworkStatus by lazy { androidNetworkStatus(this) }

    // Fase 9: satu HttpClient dipakai bersama semua klien API; dibuat saat pertama dipakai, hidup selama proses.
    val apiEndpoints: ApiEndpoints by lazy { apiEndpointsFromBuildConfig() }
    val apiHttp: ApiHttp by lazy { ApiHttp(createApiHttpClient()) }
    /**
     * Sync akun (Playlist, artis diikuti, pengaturan) lewat FIRESTORE dan login Firebase (6.1.1). Sebelumnya terkunci ke
     * sesi email/password lama yang tidak dipakai login Google, sehingga tidak pernah jalan.
     */
    val accountCloudSync: AccountCloudSyncEngine by lazy {
        val fb = id.my.aurely.app.firebase.AurelyFirebase
        AccountCloudSyncEngine(
            api =
                id.my.aurely.shared.account.sync.FirestoreAccountSyncApi(
                    id.my.aurely.app.firebase.FirestoreSyncDocStore(fb.firestore, fb.auth),
                ),
            playlists = userPlaylistRepository,
            followedArtists = FollowedArtistStore(keyValueStore),
            settingsStore = keyValueStore,
            userId = { fb.auth.currentUser?.uid },
            nowMs = { systemClock().nowMs() },
            playLogSync =
                id.my.aurely.shared.account.sync.PlayLogCloudSync(
                    docs = id.my.aurely.app.firebase.FirestoreSyncDocStore(fb.firestore, fb.auth),
                    playLog = playLogRepository,
                    store = keyValueStore,
                ),
            onMarksChanged = {
                libraryModel.reloadPodcasts()
                libraryModel.reloadAlbums()
                userPlaylistRepository.restoreEpisodeIds(
                    id.my.aurely.shared.library.PodcastPlaylistStore(keyValueStore).read(),
                )
            },
        )
    }
    val nexaApi: NexaApi by lazy { NexaApi(apiHttp, apiEndpoints) }

    // Fase 9.3: klien API publik (host = konstanta di kode, D9-4 a).
    val deezerApi: DeezerApi by lazy { DeezerApi(apiHttp) }
    val itunesApi: ItunesApi by lazy { ItunesApi(apiHttp) }
    val artistSongsApi: ArtistSongsApi by lazy { ArtistSongsApi(deezerApi, itunesApi) }

    // Fase 9.4: sumber lirik lama (LRCLIB, NetEase, lyrics.ovh); rekaman mentah, pemilihan lirik = Fase 17.
    val lyricsApi: LyricsApi by lazy { LyricsApi(apiHttp) }

    // Fase 9.5b: provider lirik per kata (LyricsPlus, BetterLyrics, Binimum); data mentah, orkestrasi = Fase 17.
    val wordLyricsApi: WordLyricsApi by lazy { WordLyricsApi(apiHttp) }

    // Provider lirik per kata dari daftar Mochy (SimpMusic, Kugou).
    val mochyLyricsApi: id.my.aurely.shared.data.remote.MochyLyricsApi by lazy {
        id.my.aurely.shared.data.remote.MochyLyricsApi(apiHttp)
    }

    // Sumber tambahan daftar Mochy: Unison dan QQ Music.
    val extraLyricsApi: id.my.aurely.shared.data.remote.ExtraLyricsApi by lazy {
        id.my.aurely.shared.data.remote.ExtraLyricsApi(apiHttp)
    }

    // Fase 23.5: pemuat lirik untuk layar lirik (LyricsLoader + sumber nyata).
    val lyricsHost: id.my.aurely.app.playback.LyricsHost by lazy {
        id.my.aurely.app.playback.LyricsHost(
            keyValueStore, systemClock(), lyricsApi, wordLyricsApi, youtubeApi, manualPins,
            translationEngine = id.my.aurely.app.playback.GoogleEndpointLyricsTranslationEngine(this),
            offline = offlineLyrics,
            mochyApi = mochyLyricsApi,
            extraApi = extraLyricsApi,
            apiHttp = apiHttp,
            lrcRedApi = id.my.aurely.shared.data.remote.LrcRedApi(apiHttp),
            embedded = id.my.aurely.shared.domain.lyrics.embedded.MediaStoreEmbeddedLyricsSource(this),
        )
    }

    // Lirik unduhan: berkas `download/lyrics/<kunci>.json` di samping audio. Dibaca layar lirik (offline) dan ditulis
    // otomatis setelah lagu selesai diunduh.
    val downloadLyricsFiles: id.my.aurely.shared.domain.download.run.DownloadLyricsFiles by lazy {
        id.my.aurely.shared.domain.download.run.DownloadLyricsFiles(
            id.my.aurely.shared.domain.download.run.AndroidTextFiles(downloadRoot),
        )
    }
    val offlineLyrics: id.my.aurely.shared.domain.lyrics.OfflineLyricsStore by lazy {
        id.my.aurely.shared.domain.download.run.FileOfflineLyrics(downloadLyricsFiles) { key ->
            key in downloadRepository.downloadedKeys()
        }
    }

    // Fase 9.5: Spotify langsung (token anonim, API resmi, embed; partner bila hash diisi) + cadangan nexadev.
    val spotifyDirectApi: SpotifyDirectApi by lazy { SpotifyDirectApi(apiHttp, systemClock(), apiEndpoints) }
    val spotifySourceApi: SpotifySourceApi by lazy { SpotifySourceApi(spotifyDirectApi, nexaApi) }

    // Fase 9.5c: YouTube Music/YouTube `youtubei` (pencarian, stream per klien, lirik) dan saran pencarian; data
    // mentah, rotasi klien/pencocokan = Fase 18. Kunci youtubei dari konfigurasi build (kosong = Unsupported).
    val youtubeApi: YoutubeApi by lazy { YoutubeApi(apiHttp, apiEndpoints) }
    val searchSuggestionsApi: SearchSuggestionsApi by lazy { SearchSuggestionsApi(apiHttp, apiEndpoints) }

    // Fase 9.5d: backend audio cadangan kyzz (default mati: KYZZ_BASE_URL kosong = Unsupported); data mentah.
    val kyzzApi: KyzzApi by lazy { KyzzApi(apiHttp, apiEndpoints) }

    /**
     * Bagikan tautan playlist: SATU pintu, dua database. Belum login = database TANPA AKUN (server Aurely, kode `a...`);
     * sudah login Google = database AKUN (Firestore, kode `u...`, permanen dan dikelola dari perangkat mana pun).
     * Tombolnya sama; tautan lama dari mode mana pun tetap terbuka.
     */
    val shareService: id.my.aurely.shared.share.ShareService by lazy {
        id.my.aurely.shared.share.ShareService(
            anonymous =
                id.my.aurely.shared.data.remote.AurelyShareBackend(
                    apiHttp,
                    BuildConfig.TOGETHER_API_URL,
                    id.my.aurely.shared.share.ShareMode.Anonymous,
                ),
            // Login Google = tautan permanen di Firestore, terikat ke akun (dikelola dari perangkat mana pun).
            account =
                id.my.aurely.app.firebase.FirestoreShareBackend(
                    id.my.aurely.app.firebase.AurelyFirebase.firestore,
                    id.my.aurely.app.firebase.AurelyFirebase.auth,
                    java.security.SecureRandom().asKotlinRandom(),
                ),
            isLoggedIn = { isFirebaseSignedIn() },
            receipts = id.my.aurely.shared.share.ShareReceiptStore(keyValueStore),
            nowMs = { System.currentTimeMillis() },
        )
    }

    // Fase 10 (D10-1 SQLDelight): basis data, penyimpanan kunci-nilai, dan impor legacy sekali saat peluncuran.
    val database: AurelyDb by lazy { createAurelyDb(this) }
    val keyValueStore: KeyValueStore by lazy { SqlKeyValueStore(database, systemAppDispatchers()) }
    val legacyImportWriter: LegacyImportWriter by lazy { LegacyImportWriter(database, systemAppDispatchers()) }

    val idGenerator: IdGenerator by lazy { TimeBasedIdGenerator(systemClock()) }
    val userPlaylistRepository: UserPlaylistRepository by lazy {
        // Hapus playlist = data bagikannya di database ikut terhapus (lihat ShareService.removeForPlaylists).
        id.my.aurely.shared.share.ShareCleanupPlaylists(
            SqlUserPlaylistRepository(database, systemAppDispatchers(), systemClock(), idGenerator, appScope),
        ) { ids -> appScope.launch { shareService.removeForPlaylists(ids) } }
    }
    val libraryRepository: LibraryRepository by lazy {
        SqlLibraryRepository(database, systemAppDispatchers(), systemClock())
    }
    val playLogRepository: PlayLogRepository by lazy { SqlPlayLogRepository(database, systemAppDispatchers()) }

    val playerSessionRepository: PlayerSessionRepository by lazy {
        SqlPlayerSessionRepository(database, systemAppDispatchers(), systemClock())
    }
    // Fase 18.5: resolver nyata. Satu proxy lokal dipakai bersama mesin pemutar dan pembaca durasi.
    val streamProxy: LocalStreamProxy by lazy { LocalStreamProxy(networkStatus) }
    val youtubeSourceSet: YoutubeSources by lazy { youtubeSources(youtubeApi, keyValueStore, systemClock()) }
    /** Semua provider audio yang bisa dipakai otomatis maupun dipilih manual. */
    val audioSourcePlugins: List<id.my.aurely.shared.domain.source.SourcePlugin> by lazy {
        youtubeSourceSet.plugins + JioSaavnSourcePlugin(apiHttp)
    }
    // Satu instans (kunci Mutex-nya melindungi baca-tulis); dipakai matcher (baca) dan Cari manual (tulis).
    val manualPins: KvManualPinLookup by lazy { KvManualPinLookup(keyValueStore, systemClock()) }
    val learnedLinks: id.my.aurely.shared.data.source.KvLearnedLinks by lazy {
        id.my.aurely.shared.data.source.KvLearnedLinks(keyValueStore, systemClock())
    }
    val sourceMatcher: SourceMatcher by lazy {
        SourceMatcher(
            // Urutan: YouTube Music, YouTube, JioSaavn; Apple Podcasts hanya untuk episode podcast.
            plugins = audioSourcePlugins + ApplePodcastSourcePlugin(itunesApi),
            probe = Media3AudioProbe(this),
            clock = systemClock(),
            preparer = ProxyUrlPreparer(streamProxy),
            aliasProvider = ItunesAliasProvider(itunesApi),
            pins = manualPins,
            observer = LoggerResolveObserver(logger),
            links = learnedLinks,
        )
    }
    private val downloadDiscarder by lazy { AndroidDownloadDiscarder(requireNotNull(getExternalFilesDir(null))) }
    val storedAudio: StoredAudioLookup by lazy {
        DeviceStoredAudio(
            downloads = downloadRepository,
            files = AndroidStoredFiles(requireNotNull(getExternalFilesDir(null))),
            findLocal = { localMusicLibrary.findTrack(it) },
            discardFiles = { downloadDiscarder.discard(it) },
        )
    }

    // Fase 12.5 (D12-5): satu perakit playback per proses. Dibuat malas pada akses pertama (thread utama: UI atau
    // layanan).
    val audioSourceResolver: AudioSourceResolver by lazy { TrackAudioResolver(sourceMatcher, storedAudio) }
    private val youtubeSimilarSource: id.my.aurely.shared.data.source.YoutubeMusicSimilarTrackSource by lazy {
        id.my.aurely.shared.data.source.YoutubeMusicSimilarTrackSource(
            id.my.aurely.shared.sync.remote.YoutubeMusicLinkApi(apiHttp),
            fallback = DeezerSimilarTrackSource(deezerApi),
        )
    }
    val playbackHost: PlaybackHost by lazy {
        PlaybackHost(
            context = this,
            resolver = audioSourceResolver,
            sessions = playerSessionRepository,
            library = libraryRepository,
            playLog = playLogRepository,
            networkStatus = networkStatus,
            streamProxy = streamProxy,
            // Radio pemutar memakai sumber yang sama dengan Beranda (radio YouTube Music, cadangan Deezer).
            similarSource = youtubeSimilarSource,
            onSourceRejected = { youtubeSourceSet.session.markClientRejected(it.handoff?.userAgent) },
            settings = keyValueStore,
            clock = systemClock(),
            logger = logger,
            episodeIdentities = { userPlaylistRepository.episodeIdentities() },
        ).also { host ->
            scrobbleService.start({ host.state.durationSeconds?.toInt() }) { host.snapshot.value }
            startSponsorBlock(host)
        }
    }

    // Listen Together (tahap C): satu per proses, thread utama. `TOGETHER_API_URL` kosong = fitur tidak aktif (status Failed "unconfigured").
    val togetherModel: id.my.aurely.app.together.TogetherModel by lazy {
        id.my.aurely.app.together.TogetherModel(
            host = playbackHost,
            settings = keyValueStore,
            baseUrl = id.my.aurely.app.BuildConfig.TOGETHER_API_URL,
            // Tahap F: profil akun yang masuk (nama tampil: displayName, lalu bagian depan email, sama dengan rememberAccountProfile).
            account = run {
                fun info(ui: id.my.aurely.app.ui.settings.AccountAuthUi): id.my.aurely.shared.together.TogetherAccountInfo? =
                    ui.session?.let { p ->
                        val name = p.displayName?.trim()?.takeIf { it.isNotEmpty() } ?: p.email?.substringBefore('@')?.takeIf { it.isNotBlank() }
                        name?.let { id.my.aurely.shared.together.TogetherAccountInfo(it, p.photoUrl) }
                    }
                accountAuthModel.ui
                    .map { info(it) }
                    .stateIn(appScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, info(accountAuthModel.ui.value))
            },
            // ID token Firebase untuk `hello` (kedaluwarsa 1 jam; Firebase menyegarkan sendiri bila hampir habis, `force` = paksa baru).
            idToken = { force ->
                try {
                    id.my.aurely.app.firebase.AurelyFirebase.auth.currentUser?.getIdToken(force)?.await()?.token
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            },
            // Kartu profil di chat publik: ringkasan dengar 30 hari dari riwayat putar perangkat ini (hanya angka + lagu/artis teratas).
            profileSource = { displayName ->
                val log = playLogRepository.entries().first()
                val lists = userPlaylistRepository.playlistsShared.first()
                val liked = id.my.aurely.shared.domain.playlist.LIKED_ID
                val zone = java.util.TimeZone.getDefault()
                id.my.aurely.shared.together.buildProfileSummary(
                    log,
                    displayName,
                    System.currentTimeMillis(),
                    librarySongs = lists.flatMap { it.tracks }.distinctBy { it.id }.size,
                    libraryPlaylists = lists.count { it.id != liked },
                    libraryLikes = lists.firstOrNull { it.id == liked }?.tracks?.size ?: 0,
                ) { t -> zone.getOffset(t).toLong() }
            },
            // Volume media perangkat (STREAM_MUSIC) untuk fitur bagikan / ikuti volume host. Tamu hanya mengubahnya bila pengguna menyalakan opsinya.
            systemVolume = {
                val am = getSystemService(android.content.Context.AUDIO_SERVICE) as? android.media.AudioManager
                val max = am?.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC) ?: 0
                if (am == null || max <= 0) null else am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) * 100 / max
            },
            setSystemVolume = { percent ->
                val am = getSystemService(android.content.Context.AUDIO_SERVICE) as? android.media.AudioManager
                val max = am?.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC) ?: 0
                if (am != null && max > 0) {
                    try {
                        // Dibulatkan ke langkah terdekat; panel volume sistem ditampilkan supaya perubahan terlihat.
                        val step = (percent.coerceIn(0, 100) * max + 50) / 100
                        am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, step, android.media.AudioManager.FLAG_SHOW_UI)
                    } catch (_: SecurityException) {
                        // Mode jangan ganggu / kebijakan perangkat menolak: abaikan.
                    }
                }
            },
        ).also { model ->
            // Permintaan masuk + saran lagu untuk host tampil juga sebagai notifikasi (Terima/Tolak dari notifikasi).
            id.my.aurely.app.together.TogetherRequestNotifier(this, model).start(appScope)
            // Bunyi masuk/keluar anggota room (mirip Discord).
            id.my.aurely.app.together.TogetherPresenceSounds(this, model).start(appScope)
        }
    }

    // SponsorBlock: lewati bagian non-musik/sponsor pada video YouTube di balik lagu. Bawaan mati (server pihak ketiga).
    @Volatile
    private var sponsorBlockOn = false

    private fun startSponsorBlock(host: PlaybackHost) {
        appScope.launch { sponsorBlockOn = id.my.aurely.shared.sponsorblock.readSponsorBlock(keyValueStore.get(id.my.aurely.shared.sponsorblock.SPONSORBLOCK_KEY)) }
        id.my.aurely.shared.sponsorblock.SponsorBlockSkipper(
            scope = appScope,
            source = id.my.aurely.shared.sponsorblock.SponsorBlockApi(apiHttp),
            enabled = { sponsorBlockOn },
            videoId = { host.snapshot.value.state.resolvedAudio?.handoff?.videoId },
            position = { host.livePositionSeconds() },
            duration = { host.state.durationSeconds },
            seek = { host.dispatch(id.my.aurely.shared.domain.player.UserAction.Seek(it)) },
        ).start()
    }

    // Scrobbling (Last.fm + ListenBrainz): konfigurasi terbaru diisi `scrobbleSettingsModel`; layanan membacanya tiap kali.
    @Volatile
    private var scrobbleConfig = id.my.aurely.shared.scrobble.ScrobbleConfig()

    val scrobbleService: id.my.aurely.shared.scrobble.ScrobbleService by lazy {
        // Muat konfigurasi tersimpan walau layar Pengaturan tidak pernah dibuka sesi ini.
        appScope.launch { scrobbleConfig = id.my.aurely.shared.scrobble.ScrobbleConfigStore(keyValueStore).load() }
        id.my.aurely.shared.scrobble.ScrobbleService(
            scope = appScope,
            queue = id.my.aurely.shared.scrobble.PendingScrobbleQueue(keyValueStore),
            config = { scrobbleConfig },
            clients = { id.my.aurely.shared.scrobble.buildScrobbleClients(scrobbleConfig, apiHttp) },
            clock = systemClock(),
            monotonicMs = { android.os.SystemClock.elapsedRealtime() },
        )
    }

    val scrobbleSettingsModel: id.my.aurely.app.ui.settings.ScrobbleSettingsModel by lazy {
        id.my.aurely.app.ui.settings.ScrobbleSettingsModel(
            scope = appScope,
            store = id.my.aurely.shared.scrobble.ScrobbleConfigStore(keyValueStore),
            http = apiHttp,
            onChanged = { scrobbleConfig = it },
        )
    }

    // Speed dial: sematan lagu dan tautan (playlist/Koleksi/artis/album) berbagi satu pintu = satu kunci + satu batas 27
    // (seperti Metrolist). Satu penyimpan per jenis dipakai Beranda dan tombol sematkan di layar lain.
    private val speedDialGate: id.my.aurely.shared.home.SpeedDialGate by lazy { id.my.aurely.shared.home.SpeedDialGate() }
    val speedDialPins: id.my.aurely.shared.home.SpeedDialPins by lazy { id.my.aurely.shared.home.SpeedDialPins(keyValueStore, speedDialGate) }
    val speedDialLinks: id.my.aurely.shared.home.SpeedDialLinks by lazy { id.my.aurely.shared.home.SpeedDialLinks(keyValueStore, speedDialGate) }

    // Sumber pencarian artis/album Deezer: dipakai Cari dan penyegaran judul/sampul tautan Speed dial.
    private val artistSearchSource: DeezerArtistSearchSource by lazy { DeezerArtistSearchSource(deezerApi, artistSongsApi) }
    val linkPins: id.my.aurely.app.ui.LinkPinController by lazy { id.my.aurely.app.ui.LinkPinController(speedDialLinks, appScope) }

    // Fase 21.4b: data Beranda (feed Deezer ber-cache + riwayat lokal). Pelari hidup di scope aplikasi (thread utama).
    val homeModel: id.my.aurely.app.ui.home.HomeModel by lazy {
        val service = HomeFeedService(
            id.my.aurely.shared.home.YtmHomeSource(
                DeezerHomeSource(deezerApi),
                id.my.aurely.shared.sync.remote.YtmFeedApi(apiHttp),
                id.my.aurely.shared.sync.remote.YoutubeMusicLinkApi(apiHttp),
            ),
            HomeCache(keyValueStore, systemClock(), kotlinx.coroutines.Dispatchers.Default),
        )
        id.my.aurely.app.ui.home.HomeModel(
            scope = appScope,
            service = service,
            clock = systemClock(),
            logger = logger,
            library = libraryRepository,
            mine = userPlaylistRepository,
            playLog = playLogRepository,
            searchHistory = SearchHistoryStore(keyValueStore),
            listenSignals = id.my.aurely.shared.home.ListenSignalStore(keyValueStore),
            // "Lagu mirip" cara Metrolist: radio YouTube Music dulu, radio artis Deezer sebagai cadangan.
            similar = youtubeSimilarSource,
            dislikes = id.my.aurely.shared.domain.player.DislikedTracks(keyValueStore),
            playTimes = id.my.aurely.shared.home.PlayTimeLog(keyValueStore),
            speedDial = speedDialPins,
            speedDialLinks = speedDialLinks,
            linkMetaSource = id.my.aurely.shared.home.DeezerLinkMetaSource(service, artistSearchSource),
            quickCache = id.my.aurely.shared.home.QuickPicksCache(keyValueStore),
            recCache = id.my.aurely.shared.home.RecSectionsCache(keyValueStore, id.my.aurely.shared.home.REC_CACHE_KEY),
            genreCache = id.my.aurely.shared.home.RecSectionsCache(keyValueStore, id.my.aurely.shared.home.GENRE_CACHE_KEY),
        )
    }

    // Artis yang diikuti (tombol Ikuti di halaman artis). Hidup di scope aplikasi (thread utama).
    val followedArtistsModel: id.my.aurely.app.ui.search.FollowedArtistsModel by lazy {
        id.my.aurely.app.ui.search.FollowedArtistsModel(
            scope = appScope,
            store = id.my.aurely.shared.search.FollowedArtistStore(keyValueStore),
            seenStore = id.my.aurely.shared.search.FollowSeenStore(keyValueStore),
            clock = systemClock(),
            logger = logger,
            onChanged = { appScope.launch { if (isFirebaseSignedIn()) accountCloudSyncScheduler.requestImmediate() } },
        )
    }

    // Fase 21.5b: tab Cari (pelari lagu/playlist, pelari artis, pemuat detail). Hidup di scope aplikasi (thread utama).
    val searchModel: id.my.aurely.app.ui.search.SearchModel by lazy {
        val service = homeModel.service
        val hints = BrowseHints()
        val artistSource = artistSearchSource
        id.my.aurely.app.ui.search.SearchModel(
            scope = appScope,
            catalogSearch = { q, kind -> (youtubeApi.searchCatalog(q, kind) as? id.my.aurely.shared.core.result.Outcome.Ok)?.value.orEmpty() },
            search =
                SearchRunner(
                    appScope,
                    // Impor lewat tautan: Spotify (utama) + Apple Music + YouTube Music (tanpa login).
                    SpotifySearchSource(
                        spotifySourceApi,
                        deezerApi,
                        id.my.aurely.shared.sync.remote.SpotifyOembedCovers(apiHttp),
                        apple = id.my.aurely.shared.data.remote.AppleMusicLinkApi(apiHttp, appleTokens),
                        youtube = id.my.aurely.shared.sync.remote.YoutubeMusicLinkApi(apiHttp),
                        youtubeSearch = youtubeApi,
                    ),
                    LastPlaylistStore(keyValueStore),
                    logger,
                ),
            artists = ArtistSearchRunner(appScope, artistSource, ArtistRecentStore(keyValueStore), systemClock(), logger),
            podcasts =
                id.my.aurely.shared.search.PodcastSearchRunner(
                    appScope,
                    // Satu daftar: YouTube Music + Apple Podcasts saling melengkapi, tanpa data kembar.
                    id.my.aurely.shared.search.MergedPodcastSearchSource(
                        id.my.aurely.shared.search.YoutubePodcastSearchSource(youtubeApi),
                        itunesApi,
                    ),
                    manualPins,
                    systemClock(),
                    logger,
                    id.my.aurely.shared.search.PodcastRecentStore(keyValueStore),
                ),
            follows = followedArtistsModel,
            detail = BrowseDetailLoader(HomeBrowseSource(service, artistSource), hints),
            hints = hints,
            service = service,
            library = libraryRepository,
            history = SearchHistoryStore(keyValueStore),
            podcastHistory = SearchHistoryStore(keyValueStore, id.my.aurely.shared.search.PODCAST_SEARCH_HISTORY_KEY),
            mine = userPlaylistRepository,
            playLog = playLogRepository,
            nameOrder = localTextComparator(),
            suggestions = searchSuggestionsApi,
            prefs = id.my.aurely.shared.library.PlaylistPrefsStore(keyValueStore),
            queue = {
                val p = playbackHost.snapshot.value.state
                id.my.aurely.shared.domain.player.QueueSnapshot(p.queue, p.currentIndex, p.shuffleOrder)
            },
            dispatch = playbackHost::dispatch,
            enqueue = ::enqueueTrack,
            lyricIndex = lyricsHost.index,
            markAlbum = { id -> libraryModel.setAlbumQuiet(id, true) },
        )
    }

    // Fase 22.7: Pengaturan > Playlist (konfirmasi pindah lagu).
    val playlistSettingsModel: id.my.aurely.app.ui.settings.PlaylistSettingsModel by lazy {
        id.my.aurely.app.ui.settings.PlaylistSettingsModel(
            scope = appScope,
            store = id.my.aurely.shared.library.PlaylistPrefsStore(keyValueStore),
        )
    }

    // Fase 24.8: Pengaturan > Cadangan (ekspor lewat `backupExporter`, pulihkan lewat `restoreBackup` = gabung).
    val backupModel: id.my.aurely.app.ui.settings.BackupModel by lazy {
        id.my.aurely.app.ui.settings.BackupModel(
            scope = appScope,
            build = backupExporter::build,
            restoreText = ::restoreBackup,
            cloud = cloudBackupGateway,
            loggedIn = accountLoggedIn,
            auto = autoBackup,
        )
    }

    /** Gerbang Worker cadangan (B2). Dipakai layar Cadangan dan cadangan otomatis. */
    val cloudBackupGateway: id.my.aurely.app.ui.settings.CloudBackupGateway by lazy {
        id.my.aurely.app.firebase.FirebaseCloudBackupGateway(
            client = id.my.aurely.app.firebase.CloudBackupClient(id.my.aurely.app.BuildConfig.BACKUP_API_URL),
            auth = id.my.aurely.app.firebase.AurelyFirebase.auth,
            clock = systemClock(),
        )
    }

    /** Cadangan cloud otomatis harian/mingguan (6.1.1). */
    val autoBackup: id.my.aurely.app.backup.AutoBackup by lazy { id.my.aurely.app.backup.AutoBackup(this) }

    // Fase 24.7: Pengaturan > Unduhan. Nilai dan perubahan lewat `downloadController` (langsung berlaku + tersimpan).
    val downloadSettingsModel: id.my.aurely.app.ui.settings.DownloadSettingsModel by lazy {
        id.my.aurely.app.ui.settings.DownloadSettingsModel(scope = appScope, controller = downloadController)
    }

    // Fase 24.6: Pengaturan > Pemutaran. Nilai tersimpan dikirim langsung ke mesin (tanpa buka ulang aplikasi).
    val playbackSettingsModel: id.my.aurely.app.ui.settings.PlaybackSettingsModel by lazy {
        id.my.aurely.app.ui.settings.PlaybackSettingsModel(
            scope = appScope,
            store = keyValueStore,
            sink =
                id.my.aurely.app.ui.settings.PlaybackSettingsSink(
                    autoResume = playbackHost::setAutoResumeEnabled,
                    radioAuto = playbackHost::setRadioAutoEnabled,
                    smartShuffle = playbackHost::setSmartShuffleEnabled,
                    skipSilence = { enabled -> appScope.launch { playbackHost.skipSilence.set(enabled) } },
                    sponsorBlock = { enabled -> sponsorBlockOn = enabled },
                ),
        )
    }

    // Pengaturan > Pemutaran > Tombol notifikasi (maks. 2). Dibaca juga oleh `PlaybackService`.
    val notificationExtrasModel: id.my.aurely.app.ui.settings.NotificationExtrasModel by lazy {
        id.my.aurely.app.ui.settings.NotificationExtrasModel(scope = appScope, store = keyValueStore)
    }

    // Pengaturan > Pemutaran > Lirik. Memakai pengaturan lirik milik `lyricsHost` (instans sama) supaya pemuat ikut diberi tahu.
    val lyricProviderModel: id.my.aurely.app.ui.settings.LyricProviderModel by lazy {
        id.my.aurely.app.ui.settings.LyricProviderModel(scope = appScope, settings = lyricsHost.settings)
    }

    // Fase 24.9: Pengaturan > Equalizer. Efek audio dipasang pada sesi audio pemutar; dipasang ulang tiap antrean/lagu berubah.
    val equalizerModel: id.my.aurely.app.ui.settings.EqualizerModel by lazy {
        id.my.aurely.app.ui.settings.EqualizerModel(
            scope = appScope,
            store = keyValueStore,
            engine = id.my.aurely.app.playback.EqualizerEngine(),
            sessionId = { playbackHost.audioSessionId },
            changes = playbackHost.snapshot,
        )
    }

    // Fase 24.10: Pengaturan > Pembaruan (cek manual APK di GitHub Releases, unduh, pasang).
    val updateModel: id.my.aurely.app.ui.settings.UpdateModel by lazy {
        id.my.aurely.app.ui.settings.UpdateModel(
            scope = appScope,
            updater = id.my.aurely.app.update.ApkUpdater(this),
        )
    }

    // Fase 24.11: Pengaturan > Tema. Penyimpanan SharedPreferences (kunci dan format sama dengan legacy).
    /** Penyimpanan tema (SharedPreferences `mv_theme`); satu instans dipakai ThemeStore dan Cadangan. */
    private val themePrefsStorage: id.my.aurely.app.ui.settings.SharedPrefsThemeStorage by lazy {
        id.my.aurely.app.ui.settings.SharedPrefsThemeStorage(this)
    }

    val themeModel: id.my.aurely.app.ui.settings.ThemeModel by lazy {
        id.my.aurely.app.ui.settings.ThemeModel(
            scope = appScope,
            store = id.my.aurely.shared.theme.ThemeStore(themePrefsStorage),
            systemReducesMotion = { id.my.aurely.app.ui.settings.systemReducesMotion(this) },
        )
    }

    // Pengaturan > Tema > Font: font kustom pilihan pengguna (TTF/OTF disalin ke filesDir/fonts/custom, pilihan di KV).
    val customFontModel: id.my.aurely.app.ui.settings.CustomFontModel by lazy {
        id.my.aurely.app.ui.settings.CustomFontModel(
            scope = appScope,
            manager =
                id.my.aurely.shared.designsystem.CustomFontManager(
                    store = keyValueStore,
                    files = id.my.aurely.app.designsystem.DirCustomFontFiles(id.my.aurely.app.designsystem.customFontDir(this)),
                ),
            reader = id.my.aurely.app.designsystem.UriFontReader(this),
            presets = id.my.aurely.app.designsystem.AssetFontReader(this),
        )
    }

    // Fase 22.2: halaman Pustaka (Koleksi, Baru diputar, Playlist saya). Hidup di scope aplikasi.
    val libraryModel: id.my.aurely.app.ui.library.LibraryModel by lazy {
        id.my.aurely.app.ui.library.LibraryModel(
            scope = appScope,
            library = libraryRepository,
            mine = userPlaylistRepository,
            nameOrder = localTextComparator(),
            importHealth = importHealthState,
            podcasts = id.my.aurely.shared.library.PodcastPlaylistStore(keyValueStore),
            albums = id.my.aurely.shared.library.AlbumPlaylistStore(keyValueStore),
            onMarksChanged = { appScope.launch { if (isFirebaseSignedIn()) accountCloudSyncScheduler.requestImmediate() } },
        )
    }

    /** Kondisi data Koleksi dari laporan impor/gabung/pulihkan di proses ini (bar "data rusak" di Pustaka). */
    private val importHealthState = kotlinx.coroutines.flow.MutableStateFlow(id.my.aurely.shared.core.error.StorageHealth.Ok)

    private fun noteImportHealth(outcome: AppResult<LegacyImportOutcome>): AppResult<LegacyImportOutcome> {
        if (outcome is Outcome.Ok) {
            val h = outcome.value.libraryHealth()
            if (h != id.my.aurely.shared.core.error.StorageHealth.Ok) importHealthState.value = h
        }
        return outcome
    }

    // Fase 22.x: halaman Riwayat (`/history`), dari log pemutaran lengkap.
    val historyModel: id.my.aurely.app.ui.history.HistoryModel by lazy {
        id.my.aurely.app.ui.history.HistoryModel(scope = appScope, playLog = playLogRepository)
    }

    // Halaman Rekap dengar (`/history/recap`), dari log pemutaran yang sama dengan Riwayat.
    val recapModel: id.my.aurely.app.ui.recap.RecapModel by lazy {
        id.my.aurely.app.ui.recap.RecapModel(playLog = playLogRepository, sleepLog = playbackHost.sleepLog)
    }

    // Fase 22.3: detail "Playlist saya" (`/my/<id>`).
    val myPlaylistModel: id.my.aurely.app.ui.library.MyPlaylistModel by lazy {
        id.my.aurely.app.ui.library.MyPlaylistModel(
            scope = appScope,
            mine = userPlaylistRepository,
            library = libraryRepository,
            downloads = downloadRepository,
            network = networkStatus,
            queue = {
                val p = playbackHost.snapshot.value.state
                id.my.aurely.shared.domain.player.QueueSnapshot(p.queue, p.currentIndex, p.shuffleOrder)
            },
            dispatch = playbackHost::dispatch,
            enqueueAll = ::enqueueTracks,
            enqueue = ::enqueueTrack,
            updatePodcast = { id -> podcastAutoUpdater.updateOne(id) },
        )
    }

    // Fase 22.4: aksi sheet pilih-playlist (tambah, buat, salin/pindah); dipakai detail playlist, nanti Cari dan Unduhan.
    val playlistPickerModel: id.my.aurely.app.ui.library.PlaylistPickerModel by lazy {
        id.my.aurely.app.ui.library.PlaylistPickerModel(
            appScope,
            userPlaylistRepository,
            readPodcastIds = { id.my.aurely.shared.library.PodcastPlaylistStore(keyValueStore).read() },
            markPodcast = { id -> libraryModel.setPodcastQuiet(id, true) },
            followPodcast = { id, show, eps -> podcastFollowStore.follow(id, show, eps) },
        )
    }

    // Fase 22.5: segarkan dari Spotify, cek ketersediaan, Cari manual.
    val playlistToolsModel: id.my.aurely.app.ui.library.PlaylistToolsModel by lazy {
        val source = SpotifySearchSource(spotifySourceApi, deezerApi, id.my.aurely.shared.sync.remote.SpotifyOembedCovers(apiHttp))
        id.my.aurely.app.ui.library.PlaylistToolsModel(
            scope = appScope,
            refresher =
                id.my.aurely.shared.library.PlaylistRefresher(
                    fetch = { source.fetchPlaylist(it) },
                    add = { id, tracks -> userPlaylistRepository.addTracks(id, tracks) },
                    fillCovers = { id, covers -> userPlaylistRepository.fillMissingCovers(id, covers) },
                ),
            checker =
                id.my.aurely.shared.library.AvailabilityChecker(
                    id.my.aurely.shared.library.MatcherAvailabilityProbe(sourceMatcher, storedAudio),
                    id.my.aurely.shared.library.AvailabilityCache(systemClock()),
                ),
            searcher = id.my.aurely.shared.library.ManualSearcher(audioSourcePlugins),
            pinner = id.my.aurely.shared.library.ManualPinner(manualPins),
            forgetResolved = { sourceMatcher.cache.forget(it.toWanted()) },
            enqueueAll = ::enqueueTracks,
            loadTracks = { id -> userPlaylistRepository.playlists().first().firstOrNull { it.id == id }?.tracks.orEmpty() },
        )
    }

    // Fase 16.6: folder "Lokal" (MediaStore), salinan publik ke Music/Aurely, dan rekonsiliasi indeks unduhan.
    // `DownloadRepository` belum dirakit di sini (pemasangan = 16.7), jadi `DownloadIndexSync` belum punya pemanggil.
    val audioPermissionRequester: AudioPermissionRequester by lazy { AudioPermissionRequester() }
    private val appScope: CoroutineScope by lazy { CoroutineScope(SupervisorJob() + systemAppDispatchers().main) }
    val localAudioPermission: AndroidLocalAudioPermission by lazy {
        AndroidLocalAudioPermission(this) { audioPermissionRequester.request(it) }
    }
    val localMusicLibrary: LocalMusicLibrary by lazy {
        LocalMusicLibrary(
            permission = localAudioPermission,
            source = MediaStoreLocalAudioSource(this, localAudioPermission),
            store = keyValueStore,
            clock = systemClock(),
            scope = appScope,
            textOrder = localTextComparator(),
        )
    }
    // Fase 24.4: penghubung folder Lokal di layar Unduhan + penghapus unduhan (menu tahan-lama baris).
    val localFolderModel: id.my.aurely.app.ui.downloads.LocalFolderModel by lazy {
        id.my.aurely.app.ui.downloads.LocalFolderModel(
            scope = appScope,
            library = localMusicLibrary,
            openSettings = { id.my.aurely.app.local.openAppSettings(this) },
        )
    }
    val downloadEraser: id.my.aurely.app.download.DownloadEraser by lazy {
        id.my.aurely.app.download.DownloadEraser(
            repository = downloadRepository,
            discard = { downloadDiscarder.discard(it) },
            discardVideo = { key -> runCatching { offlineVideos.removeForKey(key) } },
        )
    }
    /** Alamat berkas sampul unduhan (`file://`), null bila tak punya sampul. Keberadaan berkas tidak dicek; pemuat gambar jatuh ke sampul cadangan. */
    fun downloadCoverUri(download: id.my.aurely.shared.domain.download.Download): String? {
        val path = download.coverFileName?.let { id.my.aurely.shared.domain.download.transfer.DownloadLayout.coverPath(it) } ?: return null
        val file = java.io.File(downloadRoot, path)
        // Berkas hilang = null, supaya tampilan jatuh ke sampul jaringan lagu (bukan gradien kosong).
        return if (file.isFile) android.net.Uri.fromFile(file).toString() else null
    }

    // Fase 24.2: perakit layar Unduhan (belum dipakai layar; rute `/downloads` masih placeholder sampai 24.5).
    val downloadsModel: id.my.aurely.app.ui.downloads.DownloadsModel by lazy {
        id.my.aurely.app.ui.downloads.DownloadsModel(
            scope = appScope,
            downloads = downloadRepository,
            playlists = userPlaylistRepository,
            controller = downloadController,
            podcastIds = libraryModel.podcastIds,
            // Antrean menyimpan kunci unduhan selesai di memori: setelah hapus berhasil, segarkan supaya lagu yang sama
            // bisa diunduh lagi (tanpa ini enqueue menjawab "Already" sampai aplikasi dimulai ulang).
            erase = { keys ->
                downloadEraser.erase(keys).also { count ->
                    if (count != null) downloadController.refreshDownloadedKeys()
                }
            },
        )
    }
    val publicCopy: MediaStorePublicCopy by lazy {
        MediaStorePublicCopy(this, requireNotNull(getExternalFilesDir(null)))
    }
    val downloadFiles: AndroidDownloadFiles by lazy { AndroidDownloadFiles(requireNotNull(getExternalFilesDir(null))) }

    // Fase 16.7: antrean unduhan: repositori + `DownloadQueueController` + penjaga foreground (WorkManager).
    // Penyelesai sumber = `DownloadAudioResolver` (18.5): mode ketat, URL asli + User-Agent.
    val downloadRepository: DownloadRepository by lazy { SqlDownloadRepository(database, systemAppDispatchers()) }
    /** Kemajuan persiapan pertama (font + peluncuran), dipantau [id.my.aurely.app.welcome.WelcomeGate]. */
    /** Catatan keadaan app di folder HP (halaman terakhir + isi kolom); lihat `session/SessionSnapshotStore`. */
    val sessionSnapshot: id.my.aurely.app.session.SessionSnapshotStore by lazy {
        id.my.aurely.app.session.SessionSnapshotStore(
            this,
            runCatching {
                androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(packageManager.getPackageInfo(packageName, 0))
            }.getOrDefault(0L),
        )
    }

    val startup: id.my.aurely.app.welcome.StartupProgress = id.my.aurely.app.welcome.StartupProgress()

    /**
     * Pemasangan baru / habis pembaruan (dibaca SINKRON sekali per proses dari SharedPreferences, tanpa database).
     * true = splash tampil bersih dan semua kerjaan berat ditunda ke spinner sesudah splash ([startAppWork]).
     */
    val firstOpenForVersion: Boolean by lazy { id.my.aurely.app.welcome.BootFlags.needsPreparation(this) }

    val downloadScope: CoroutineScope by lazy { CoroutineScope(SupervisorJob() + systemAppDispatchers().default) }
    val downloadNotifier: AndroidDownloadNotifier by lazy { AndroidDownloadNotifier(this) }
    val downloadResolver: DownloadSourceResolver by lazy { DownloadAudioResolver(sourceMatcher) }
    private val downloadRoot by lazy { requireNotNull(getExternalFilesDir(null)) }
    private val downloadConditionsReader by lazy { AndroidDownloadConditions(this) }

    /**
     * Menahan unduhan (audio maupun video podcast) selama syarat "Hanya Wi-Fi" / "Hanya saat dicas" tidak terpenuhi, dicek
     * ulang tiap 3 dtk. Dulu syarat hanya dicek saat lagu berikutnya akan dimulai, sehingga unduhan yang sedang jalan, sambungan
     * ulang setelah putus, video podcast, dan "video saja" tetap jalan di data seluler. Unduhan "Unduh sekarang" (dipaksa)
     * sengaja melewati syarat, sama seperti aturan antrean.
     */
    private suspend fun awaitDownloadConditions() {
        while (true) {
            val state = downloadController.state.value
            val settings = state.settings
            if ((!settings.wifiOnly && !settings.chargingOnly) || state.current?.forced == true) return
            val read = runCatching { downloadConditionsReader.read() }.getOrNull() ?: return
            if (!id.my.aurely.shared.domain.download.isHeldByConditions(settings, read.cellular, read.unplugged)) return
            kotlinx.coroutines.delay(3_000L)
        }
    }
    val downloadController: DownloadQueueController by lazy {
        val finisher =
            DownloadFinisher(
                AndroidAudioFiles(downloadRoot),
                AndroidCoverStore(downloadRoot),
                AndroidAudioFinalizer(downloadRoot, publicCopy),
            )
        val fileTransfer = AndroidFileTransfer(DownloadFolder(downloadRoot), networkStatus, systemClock(), gate = ::awaitDownloadConditions)
        val runner =
            DownloadJobRunner(
                resolver = downloadResolver,
                transfer = fileTransfer,
                finish = finisher::finish,
                save = downloadRepository::saveDownload,
                network = networkStatus,
                clock = systemClock(),
                video = offlineVideos,
            )
        DownloadQueueController(
            repository = downloadRepository,
            executor = runner,
            conditions = AndroidDownloadConditions(this),
            notifier = downloadNotifier,
            // `MainActivity` sudah meminta POST_NOTIFICATIONS saat peluncuran (D12-10); tidak ada dialog kedua.
            permission = { },
            lyrics = id.my.aurely.shared.domain.download.run.FetchingDownloadLyrics(lyricsHost.fetcher, downloadLyricsFiles),
            clock = systemClock(),
            scope = downloadScope,
            publicCopy = publicCopy,
            logger = logger,
            discardPartial = fileTransfer::deletePart,
        )
    }
    /**
     * Episode di playlist kehilangan id `ytpod:` (playlist memberi id baru `<acak>-track`). Tanpa id itu unduhan dari playlist
     * podcast diperlakukan sebagai LAGU: tidak ada pertanyaan video, dan berkas ditolak setelah 100% lalu diunduh ulang terus.
     * Di sini id dipulihkan dari tautan, hanya untuk episode yang dikenal (dicatat saat disimpan/diunduh, atau berada di
     * playlist yang ditandai podcast / Liked Podcasts), supaya lagu YouTube biasa tidak ikut salah dikenali.
     */
    private suspend fun restoreEpisodes(tracks: List<id.my.aurely.shared.domain.track.Track>): List<id.my.aurely.shared.domain.track.Track> {
        if (tracks.all { id.my.aurely.shared.domain.playlist.isPodcastEpisodeTrack(it) }) return tracks
        val known = HashSet<String>(userPlaylistRepository.episodeIdentities())
        val podcastIds = id.my.aurely.shared.library.PodcastPlaylistStore(keyValueStore).read()
        for (playlist in userPlaylistRepository.playlists().first()) {
            if (playlist.id in podcastIds) playlist.tracks.forEach { known += id.my.aurely.shared.domain.playlist.trackIdentity(it) }
        }
        return id.my.aurely.shared.domain.playlist.restorePodcastEpisodes(tracks, known)
    }

    /** Mengantre satu lagu (menu lagu "Unduh untuk offline"). Jawaban selain `Enqueued` = tidak didukung. */
    private suspend fun enqueueTrack(original: id.my.aurely.shared.domain.track.Track): id.my.aurely.shared.domain.download.EnqueueResult {
        val track = restoreEpisodes(listOf(original)).single()
        val key = id.my.aurely.shared.domain.download.downloadKeyOf(track)
        val videoId = podcastVideoIdOf(track)
        // Catat episode SEBELUM id-nya berganti jadi kunci unduhan, supaya hatinya tetap ke Liked Podcasts.
        if (videoId != null) userPlaylistRepository.markEpisodes(listOf(track))
        var alone = false
        if (videoId != null && !offlineVideos.has(videoId)) {
            // Episode podcast: tanya dulu (hanya bila videonya ada), SEBELUM diantre supaya video ikut dalam pekerjaan yang sama.
            val chosen = askVideo(listOf(VideoCandidate(videoId, key, track.title)))
            if (chosen.isNotEmpty()) {
                if (key in downloadRepository.downloadedKeys()) alone = true else offlineVideos.setWanted(chosen)
            }
        }
        if (alone) {
            // Audio sudah terunduh: hanya videonya yang diunduh.
            offlineVideos.downloadAlone(videoId!!, key)
            return id.my.aurely.shared.domain.download.EnqueueResult.Queued
        }
        val reply = downloadController.dispatch(id.my.aurely.shared.domain.download.QueueAction.Enqueue(track))
        return (reply as? id.my.aurely.shared.domain.download.QueueReply.Enqueued)?.result
            ?: id.my.aurely.shared.domain.download.EnqueueResult.Unsupported
    }

    /** Mengantre banyak lagu ("Unduh semua", "Unduh yang baru"). Episode podcast: ditanya sekali untuk videonya. */
    private suspend fun enqueueTracks(original: List<id.my.aurely.shared.domain.track.Track>): id.my.aurely.shared.domain.download.BulkEnqueueResult {
        val tracks = restoreEpisodes(original)
        val downloaded = downloadRepository.downloadedKeys()
        userPlaylistRepository.markEpisodes(tracks.filter { podcastVideoIdOf(it) != null })
        val candidates =
            tracks.mapNotNull { t ->
                val id = podcastVideoIdOf(t) ?: return@mapNotNull null
                val key = downloadKeyOf(t)
                if (key in downloaded || offlineVideos.has(id)) null else VideoCandidate(id, key, t.title)
            }.distinctBy { it.key }
        if (candidates.isNotEmpty()) offlineVideos.setWanted(askVideo(candidates))
        val reply = downloadController.dispatch(id.my.aurely.shared.domain.download.QueueAction.EnqueueAll(tracks))
        return (reply as? id.my.aurely.shared.domain.download.QueueReply.Bulk)?.result
            ?: id.my.aurely.shared.domain.download.BulkEnqueueResult(unsupported = true)
    }

    /** Video episode podcast untuk offline: berkas + pilihan unduhnya (disimpan di folder unduhan aplikasi). */
    val offlineVideos: id.my.aurely.app.download.OfflineVideoStore by lazy {
        id.my.aurely.app.download.OfflineVideoStore(
            dir = java.io.File(downloadRoot, "offline-video"),
            scope = downloadScope,
            awaitAllowed = ::awaitDownloadConditions,
            fetchStream = { youtubeSourceSet.session.videoStream(it) },
            notify = { ok ->
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    android.widget.Toast
                        .makeText(this, getString(if (ok) R.string.video_offline_done else R.string.video_offline_failed), android.widget.Toast.LENGTH_SHORT)
                        .show()
                }
            },
        )
    }

    /** Tawaran "unduh videonya juga"; null = tidak ada. Dibaca AppRoot untuk menampilkan dialog. */
    val videoOffer = kotlinx.coroutines.flow.MutableStateFlow<id.my.aurely.app.download.VideoOffer?>(null)

    private class VideoCandidate(
        val videoId: String,
        val key: String,
        val title: String,
    )

    private fun podcastVideoIdOf(track: id.my.aurely.shared.domain.track.Track): String? =
        track.id.value
            .takeIf { it.startsWith(id.my.aurely.shared.search.PODCAST_TRACK_PREFIX) }
            ?.removePrefix(id.my.aurely.shared.search.PODCAST_TRACK_PREFIX)
            // Episode yang hanya ada di Apple Podcasts tidak punya video YouTube.
            ?.takeUnless { it.startsWith(id.my.aurely.shared.search.PODCAST_APPLE_ID_MARK) }
            ?.ifBlank { null }

    /**
     * Memeriksa episode mana yang punya video, menampilkan dialog bila ada, dan mengembalikan kunci unduhan yang
     * videonya dipilih (kosong = audio saja). Episode yang terbukti tanpa video tidak ditawari; yang belum sempat
     * diperiksa (batas 12 dtk) tetap ditawari, dan bila ternyata tanpa video, pekerjaan unduh melanjutkan audio saja.
     */
    private suspend fun askVideo(items: List<VideoCandidate>): Set<String> {
        val checked = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
        kotlinx.coroutines.withTimeoutOrNull(12_000L) {
            val gate = kotlinx.coroutines.sync.Semaphore(6)
            kotlinx.coroutines.coroutineScope {
                items.map { item ->
                    async {
                        gate.withPermit {
                            checked[item.videoId] =
                                try {
                                    youtubeSourceSet.session.videoStream(item.videoId) != null
                                } catch (e: kotlinx.coroutines.CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    false
                                }
                        }
                    }
                }.awaitAll()
            }
        }
        val offered = items.filter { checked[it.videoId] != false }
        if (offered.isEmpty()) return emptySet()
        // Tawaran lama yang belum dijawab dianggap "audio saja".
        videoOffer.value?.answer?.complete(false)
        val answer = kotlinx.coroutines.CompletableDeferred<Boolean>()
        videoOffer.value = id.my.aurely.app.download.VideoOffer(offered.first().title, offered.size, answer)
        val yes =
            try {
                answer.await()
            } finally {
                if (videoOffer.value?.answer === answer) videoOffer.value = null
            }
        return if (yes) offered.map { it.key }.toSet() else emptySet()
    }

    private val downloadLaunch: DownloadLaunch by lazy {
        DownloadLaunch(
            legacyImport = { runLegacyImportOnce() is Outcome.Ok },
            downloadImport = { importLegacyDownloadData(keyValueStore, downloadRepository) is Outcome.Ok },
            sync = DownloadIndexSync(downloadRepository, downloadFiles, systemClock()),
            controller = downloadController,
        )
    }

    /**
     * "Memuat konfigurasi": baca semua yang dibutuhkan layar pertama ke memori (database dibuat, playlist, koleksi,
     * riwayat, sesi akun + foto profil) di thread latar. Layar "Menyiapkan" (pemasangan baru / habis pembaruan) menunggu
     * ini. Tiap bagian terpisah dan aman gagal; batas waktu [CONFIG_LOAD_MAX_MS] supaya offline/lambat tidak menahan.
     */
    private fun startConfigurationLoad() {
        appScope.launch {
            val counts = java.util.concurrent.ConcurrentHashMap<String, Long>()
            try {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    kotlinx.coroutines.withTimeoutOrNull(CONFIG_LOAD_MAX_MS) {
                        kotlinx.coroutines.coroutineScope {
                            // Catatan halaman terakhir dibaca dari folder HP ke memori SEBELUM layar pertama dibentuk.
                            launch { runCatching { sessionSnapshot.preload() } }
                            launch { runCatching { counts["playlists"] = userPlaylistRepository.playlists().first().size.toLong() } }
                            launch { runCatching { counts["saved"] = libraryRepository.savedPlaylists().first().size.toLong() } }
                            launch { runCatching { counts["recent"] = libraryRepository.recent().first().size.toLong() } }
                            launch {
                                runCatching {
                                    id.my.aurely.app.firebase.AurelyFirebase.auth.currentUser?.uid?.let { profileAvatarStore.load(it) }
                                }
                            }
                        }
                    }
                }
            } finally {
                // Catat ke folder HP apa yang sudah dimuat (versi + waktu + jumlah) sebelum layar Menyiapkan lanjut.
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { sessionSnapshot.writePrepared(counts.toMap()) }
                startup.configSettled()
            }
        }
        // Autosave berkala selama proses hidup (termasuk saat musik jalan di latar belakang): hanya menulis bila ada perubahan.
        appScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            while (true) {
                kotlinx.coroutines.delay(SESSION_AUTOSAVE_MS)
                sessionSnapshot.flushNow()
            }
        }
    }

    /** Urutan peluncuran D16-13; jurnal metadata menyusul di latar belakang. Dipanggil sekali dari [onCreate]. */
    private fun startDownloads() {
        downloadScope.launch {
            try {
                downloadLaunch.run()
                // Video offline yang audionya sudah dihapus ikut dibuang.
                runCatching { offlineVideos.prune(downloadRepository.downloadedKeys()) }
            } finally {
                // Layar "Menyiapkan" (pemasangan baru) menunggu ini; gagal pun tidak boleh menahannya.
                startup.launchSettled()
            }
            DownloadWorkScheduler(this@AurelyApp, downloadController, downloadScope).start()
            downloadLaunch.backfillInBackground()
        }
    }

    // Akun & sinkron: login Spotify (PKCE resmi, Client ID milik pengguna) / YouTube Music (cookie WebView, tidak
    // resmi), "Sinkron sekarang", dan sinkron periodik (WorkManager). Sesi terenkripsi Keystore, bukan di SQLDelight.
    val accountSessions: AccountSessionStore by lazy { AndroidAccountSessionStore(this) }
    val syncLinkStore: SyncLinkStore by lazy { SqlSyncLinkStore(database, systemAppDispatchers()) }
    val syncPrefsStore: SyncPrefsStore by lazy { SyncPrefsStore(keyValueStore) }
    val syncStatusStore: SyncStatusStore by lazy { SyncStatusStore(keyValueStore) }
    private val spotifyTokens: SpotifyPkceTokenSource by lazy {
        SpotifyPkceTokenSource(apiHttp, accountSessions, keyValueStore, systemClock())
    }
    // Jalur resmi (PKCE) ATAU sesi web (token ditangkap dari web player); lihat SpotifyWebToken.kt. Token web yang habis
    // disegarkan diam-diam lewat WebView tersembunyi (tidak resmi, beberapa detik); cookie mati = "Masuk lagi".
    private val spotifyWebRefresher: HiddenWebViewSpotifyRefresher by lazy { HiddenWebViewSpotifyRefresher(this) }
    private val spotifyAutoTokens: SpotifyAutoTokenSource by lazy {
        SpotifyAutoTokenSource(spotifyTokens, accountSessions, systemClock(), spotifyWebRefresher)
    }
    private val syncEngine: PlaylistSyncEngine by lazy {
        PlaylistSyncEngine(RepositorySyncLocalStore(userPlaylistRepository), syncLinkStore, systemClock())
    }
    // Pustaka Spotify = API partner (jalur web player: libraryV3/fetchPlaylist/profileAttributes) dengan REST resmi
    // sebagai cadangan dan untuk menulis/mencari. Lihat SpotifyPartnerLibraryProvider.
    private val spotifyLibrary: SpotifyPartnerLibraryProvider by lazy {
        SpotifyPartnerLibraryProvider(apiHttp, spotifyAutoTokens, systemClock(), SpotifyRestLibraryProvider(apiHttp, spotifyAutoTokens))
    }
    private val youtubeLibrary: YoutubeMusicLibraryProvider by lazy {
        YoutubeMusicLibraryProvider(apiHttp, accountSessions, systemClock(), AndroidSha1Hex())
    }
    // Apple Music: token pengembang pemutar web (appleTokens) + cookie `media-user-token` pengguna. Aturan batas/anti-kembar
    // sama dengan layanan lain karena lewat RemoteLibraryImporter / PlaylistSyncEngine yang sama.
    private val appleLibrary: AppleMusicLibraryProvider by lazy {
        AppleMusicLibraryProvider(apiHttp, accountSessions, appleTokens)
    }
    private val syncProviders: Map<SyncProvider, RemoteLibraryProvider> by lazy {
        mapOf(
            SyncProvider.Spotify to spotifyLibrary,
            SyncProvider.YoutubeMusic to youtubeLibrary,
            SyncProvider.AppleMusic to appleLibrary,
        )
    }
    private val isSyncSignedIn: suspend (SyncProvider) -> Boolean = { p ->
        val stored = accountSessions.cookie(p)
        stored != null &&
            when (p) {
                SyncProvider.YoutubeMusic -> YoutubeMusicAuth.isLoggedIn(stored)
                SyncProvider.AppleMusic -> AppleMusicAuth.isLoggedIn(stored)
                // Token web yang habis tetap "masuk": sumber token menyegarkannya diam-diam; cookie mati muncul sebagai
                // galat sesi saat sinkron (lalu ditandai "Masuk lagi"), bukan di sini.
                SyncProvider.Spotify -> true
            }
    }
    val syncCoordinator: SyncCoordinator by lazy {
        SyncCoordinator(
            links = syncLinkStore,
            providers = syncProviders,
            isSignedIn = isSyncSignedIn,
            syncLink = syncEngine::sync,
            clock = systemClock(),
        )
    }
    // Menu playlist Pustaka > "Tautkan ke Spotify/YouTube Music". Berbagi kunci dengan syncCoordinator.
    val playlistLinkController: PlaylistLinkController by lazy {
        PlaylistLinkController(syncEngine, syncLinkStore, syncProviders, isSyncSignedIn, syncCoordinator)
    }
    val playlistLinkModel: id.my.aurely.app.ui.library.PlaylistLinkModel by lazy {
        id.my.aurely.app.ui.library.PlaylistLinkModel(appScope, playlistLinkController)
    }
    /** Sheet "Bagikan tautan" (menu playlist) dan layar impor `/p/<kode>`; keduanya memakai [shareService]. */
    val shareLinkModel: id.my.aurely.app.ui.library.ShareLinkModel by lazy {
        id.my.aurely.app.ui.library.ShareLinkModel(appScope, shareService)
    }
    val importShareModel: id.my.aurely.app.ui.library.ImportShareModel by lazy {
        id.my.aurely.app.ui.library.ImportShareModel(
            appScope,
            shareService,
            userPlaylistRepository,
            onSaved = { code -> pushRegistrar.setShareFollowed(code, true) },
        )
    }
    val remoteLibraryModel: id.my.aurely.app.ui.library.RemoteLibraryModel by lazy {
        id.my.aurely.app.ui.library.RemoteLibraryModel(
            appScope,
            id.my.aurely.shared.sync.RemoteLibraryImporter(
                syncProviders,
                isSyncSignedIn,
                userPlaylistRepository,
                libraryRepository,
                embedCovers = id.my.aurely.shared.sync.remote.SpotifyEmbedCovers(apiHttp),
                coverFallback = coverFallback,
                // Podcast Spotify -> episode YouTube Music / Apple Podcasts yang bisa diputar (audio + video).
                episodeResolver =
                    id.my.aurely.shared.sync.PodcastEpisodeResolver(
                        id.my.aurely.shared.search.MergedPodcastSearchSource(
                            id.my.aurely.shared.search.YoutubePodcastSearchSource(youtubeApi),
                            itunesApi,
                        ),
                    ),
            ),
            followArtists = followedArtistsModel::mergeRemote,
            followedArtists = { followedArtistsModel.list.value },
            markPodcast = { id -> libraryModel.setPodcastQuiet(id, true) },
            markAlbum = { id -> libraryModel.setAlbumQuiet(id, true) },
        )
    }
    val syncScheduler: SyncWorkScheduler by lazy { SyncWorkScheduler(this) }

    /** Pemantau suhu HP untuk peringatan "mungkin sedikit lag" ([id.my.aurely.app.thermal.ThermalWarningBanner]). */
    val thermalMonitor: id.my.aurely.app.thermal.ThermalMonitor by lazy { id.my.aurely.app.thermal.ThermalMonitor(this) }

    /** Podcast yang diikuti (diperbarui otomatis): acara <-> playlist lokal, disimpan di `kv`. */
    val podcastFollowStore: id.my.aurely.shared.library.PodcastFollowStore by lazy {
        id.my.aurely.shared.library.PodcastFollowStore(keyValueStore)
    }

    /** Menaruh episode baru di paling atas playlist podcast yang diikuti. Dipanggil Worker, saat aplikasi dibuka, dan saat halaman Podcasts dibuka. */
    val podcastAutoUpdater: id.my.aurely.shared.library.PodcastAutoUpdater by lazy {
        id.my.aurely.shared.library.PodcastAutoUpdater(
            id.my.aurely.shared.search.YoutubePodcastSearchSource(youtubeApi),
            userPlaylistRepository,
            podcastFollowStore,
        )
    }
    val podcastUpdateScheduler: id.my.aurely.app.podcast.PodcastUpdateScheduler by lazy {
        id.my.aurely.app.podcast.PodcastUpdateScheduler(this)
    }

    /** Cek pembaruan APK di latar belakang + notifikasi sistem bila ada rilis lebih baru (idempoten). */
    /** Push FCM: pendaftaran token + langganan topik (bagikan tautan di VPS dan Firestore). Lihat push/PushRegistrar. */
    val pushRegistrar: id.my.aurely.app.push.PushRegistrar by lazy { id.my.aurely.app.push.PushRegistrar(this, appScope) }
    val pushSettingsModel: id.my.aurely.app.ui.settings.PushSettingsModel by lazy { id.my.aurely.app.ui.settings.PushSettingsModel(pushRegistrar) }

    val updateCheckScheduler: id.my.aurely.app.update.UpdateCheckScheduler by lazy {
        id.my.aurely.app.update.UpdateCheckScheduler(this)
    }

    /** Pengisi indeks lirik latar belakang (fitur baru): jalan saat HP mengisi daya. */
    val lyricIndexScheduler: id.my.aurely.app.lyrics.LyricIndexScheduler by lazy { id.my.aurely.app.lyrics.LyricIndexScheduler(this) }
    val accountCloudSyncScheduler: AccountCloudSyncScheduler by lazy { AccountCloudSyncScheduler(this) }

    /** Alur sesudah login: sync ke database (progres) lalu pemeriksaan cadangan cloud. */
    val loginSyncFlow: id.my.aurely.app.sync.LoginSyncFlow by lazy { id.my.aurely.app.sync.LoginSyncFlow(this, appScope) }
    /** Pemicu sync akun (6.1.1): ada pengguna Firebase yang masuk. Firebase memulihkan `currentUser` dari disk. */
    fun isFirebaseSignedIn(): Boolean = id.my.aurely.app.firebase.AurelyFirebase.auth.currentUser != null
    /** true bila ada akun Google yang masuk (dipakai Cadangan cloud). */
    val accountLoggedIn: kotlinx.coroutines.flow.StateFlow<Boolean> by lazy {
        accountAuthModel.ui
            .map { it.session != null }
            .stateIn(appScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, accountAuthModel.ui.value.session != null)
    }
    val accountAuthModel: AccountAuthModel by lazy {
        AccountAuthModel(
            scope = appScope,
            auth = id.my.aurely.app.firebase.AurelyFirebase.auth,
            firestore = id.my.aurely.app.firebase.AurelyFirebase.firestore,
            appContext = this,
            onAccountDeleted = { uid -> appScope.launch { profileAvatarStore.remove(uid) } },
            eraseCloudData = id.my.aurely.app.firebase.CloudDataEraser(id.my.aurely.app.BuildConfig.BACKUP_API_URL)::erase,
            onBeforeDelete = { accountCloudSyncScheduler.stop(); autoBackup.apply(signedIn = false) },
            passkey = id.my.aurely.app.firebase.PasskeyClient(id.my.aurely.app.BuildConfig.BACKUP_API_URL),
        ).also { model ->
            // Foto profil dipanaskan ke cache begitu URL-nya diketahui (dan tiap kali berganti), sebelum halaman Akun dibuka.
            appScope.launch {
                model.ui
                    .map { it.session?.photoUrl }
                    .distinctUntilChanged()
                    .collect { id.my.aurely.app.ui.image.prefetchProfileAvatar(this@AurelyApp, it) }
            }
        }
    }

    val accountSyncModel: AccountSyncModel by lazy {
        AccountSyncModel(
            scope = appScope,
            sessions = accountSessions,
            settings = keyValueStore,
            prefsStore = syncPrefsStore,
            status = syncStatusStore,
            links = syncLinkStore,
            coordinator = syncCoordinator,
            spotifyTokens = spotifyTokens,
            pkce = AndroidPkceCrypto(),
            applySchedule = syncScheduler::apply,
            nowMs = { systemClock().nowMs() },
            profileSource = spotifyLibrary,
            ytmProfileSource = youtubeLibrary,
            appleProfileSource = appleLibrary,
        )
    }


    val backupExporter: BackupExporter by lazy {
        BackupExporter(
            libraryRepository,
            userPlaylistRepository,
            playLogRepository,
            keyValueStore,
            systemClock(),
            // Tema + tersimpan + kurangi gerakan + ikon ikut tema hidup di SharedPreferences, bukan `kv`.
            extraItems = {
                themePrefsStorage.readMany(id.my.aurely.shared.data.storage.BACKUP_THEME_KEYS) +
                    id.my.aurely.app.ui.image.guestProfileBackupItems(guestProfileStore, profileAvatarStore)
            },
        )
    }

    /** Pulihkan dari teks cadangan: GABUNG tanpa duplikat (S31). Dipakai layar Cadangan (Fase 24.8). */
    suspend fun restoreBackup(text: String): AppResult<LegacyImportOutcome> =
        noteImportHealth(runBackupRestore(keyValueStore, legacyImportWriter, systemClock().nowMs(), text))
            .also { result ->
                // Tema ada di SharedPreferences: tulis dari cadangan lalu muat ulang model (berlaku langsung, tanpa buka ulang).
                if (result is id.my.aurely.shared.core.result.Outcome.Ok) {
                    id.my.aurely.app.ui.image.restoreGuestProfile(text, guestProfileStore, profileAvatarStore)
                    val theme = id.my.aurely.shared.data.storage.backupThemeItems(text)
                    if (theme.isNotEmpty()) {
                        themePrefsStorage.writeMany(theme)
                        withContext(kotlinx.coroutines.Dispatchers.Main.immediate) { themeModel.reload() }
                    }
                }
            }
            .also { followedArtistsModel.reload() } // pemulihan menggabung daftar artis langsung ke kv
            .also { libraryModel.reloadPodcasts() } // ... dan tanda podcast
            .also { libraryModel.reloadAlbums() } // ... dan tanda album

    /** Impor ulang manual: GABUNG tanpa duplikat (D10-5). Belum ada pemanggil (tombol Pengaturan = fase UI). */
    suspend fun mergeLegacyImport(): AppResult<LegacyImportOutcome> =
        noteImportHealth(
            runLegacyMerge(keyValueStore, legacyImportWriter, systemClock().nowMs()) {
                withContext(systemAppDispatchers().io) { readLegacyMirrorText(this@AurelyApp) }
            },
        )

    /** Dipanggil pemilik alur peluncuran (belum ada pemanggil: UI/orkestrator = fase berikutnya). */
    suspend fun runLegacyImportOnce(): AppResult<LegacyImportOutcome> =
        noteImportHealth(
            runLegacyImport(keyValueStore, legacyImportWriter, systemClock().nowMs()) {
                withContext(systemAppDispatchers().io) { readLegacyMirrorText(this@AurelyApp) }
            },
        )

    /**
     * Crash terakhir (ditulis oleh [RedactingCrashHandler]) disalin ke papan klip saat aplikasi dibuka lagi, supaya bisa
     * ditempel ke chat tanpa kabel/adb. Dihapus sesudah disalin.
     */
    private fun deliverLastCrashReport() {
        val file = java.io.File(filesDir, CRASH_REPORT_FILE)
        if (!file.isFile) return
        CrashNotifier.cancel(this)
        runCatching {
            val text = file.readText()
            val clipboard = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Aurely crash", text))
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                android.widget.Toast.makeText(this, getString(R.string.crash_copied), android.widget.Toast.LENGTH_LONG).show()
            }
        }
        runCatching { file.delete() }
    }

    /**
     * WorkManager diinisialisasi saat PERTAMA dipakai (initializer otomatis dimatikan di manifest), bukan saat proses
     * dimulai: pembuatan database WorkManager tidak lagi menahan frame pertama / animasi splash, terutama pemasangan baru.
     */
    override val workManagerConfiguration: androidx.work.Configuration
        get() = androidx.work.Configuration.Builder().build()

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) sessionSnapshot.flushNow()
    }

    override fun onCreate() {
        super.onCreate()
        id.my.aurely.app.designsystem.MvPerf.init(this)
        pushRegistrar.start()
        // Menu tahan-lama ikon aplikasi (Library, Search).
        AppShortcuts.publish(this)
        // Langganan rilis artis mengikuti daftar "Ikuti": tunggu daftar termuat, lalu samakan tiap berubah (jeda 2 dtk agar impor banyak artis satu kali jalan).
        appScope.launch {
            followedArtistsModel.awaitLoaded()
            followedArtistsModel.list.collectLatest { list ->
                kotlinx.coroutines.delay(2_000L)
                pushRegistrar.syncArtistTopics(list.map { it.artist.name })
            }
        }
        // Fase 12.6: latar depan/belakang untuk mesin playback (menyimpan sesi saat ke latar belakang).
        registerActivityLifecycleCallbacks(ActivityForegroundCallbacks({ playbackHost }, onStopped = { sessionSnapshot.flushNow() }))
        Thread.setDefaultUncaughtExceptionHandler(
            RedactingCrashHandler(
                logger,
                Thread.getDefaultUncaughtExceptionHandler(),
                onCrash = { report ->
                    java.io.File(filesDir, CRASH_REPORT_FILE).writeText(report)
                    CrashNotifier.post(this)
                },
            ),
        )
        deliverLastCrashReport()
        if (firstOpenForVersion) {
            // Pemasangan baru / habis pembaruan: database baru dibuat/dimigrasi, data lama diimpor, unduhan direkonsiliasi.
            // Semua itu dulu berjalan BERSAMAAN dengan animasi splash -> patah-patah. Sekarang ditunda sampai splash hilang
            // (spinner persiapan yang menunggunya). Batas waktu: proses tanpa layar (dihidupkan notifikasi/tombol media)
            // tidak pernah melihat splash, jadi tidak boleh menunggu selamanya.
            appScope.launch {
                kotlinx.coroutines.withTimeoutOrNull(SPLASH_WAIT_MAX_MS) { startup.splashDone.first { it } }
                startAppWork()
            }
        } else {
            startAppWork()
        }
    }

    /** Kerjaan peluncuran (unduhan, konfigurasi, akun, sinkron, jadwal). Dipanggil sekali dari [onCreate]. */
    private fun startAppWork() {
        startDownloads()
        startConfigurationLoad()
        // start() menyentuh WorkManager: kerjakan di thread latar supaya tidak menahan thread utama.
        // 6.1.1: sync dijaga status login FIREBASE (bukan sesi lama). Listener dipanggil sekali saat didaftarkan
        // (status awal) lalu tiap masuk/keluar: masuk = jadwal periodik + sync segera, keluar = hentikan jadwal.
        appScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            var lastUid: String? = null
            id.my.aurely.app.firebase.AurelyFirebase.auth.addAuthStateListener { fa ->
                val uid = fa.currentUser?.uid
                if (uid == lastUid) return@addAuthStateListener
                lastUid = uid
                appScope.launch(kotlinx.coroutines.Dispatchers.Default) {
                    // Daftar tautan bagikan akun ditarik ulang tiap status login berubah (HP baru / ganti akun menemukan tautan lama).
                    shareService.onAccountChanged()
                    if (uid != null) {
                        launch { runCatching { shareService.pullOwned() } }
                        accountCloudSyncScheduler.startPeriodic()
                    } else {
                        accountCloudSyncScheduler.stop()
                        loginSyncFlow.cancel()
                    }
                    // Cadangan otomatis ikut status login (masuk = pasang jadwal sesuai pilihan, keluar = batalkan).
                    autoBackup.apply(signedIn = uid != null)
                    if (uid != null) {
                        // Ditahan selama onboarding: alur ini membuat cadangan bila belum ada, sehingga layar
                        // Welcome Back bisa menemukan cadangan yang baru saja dibuatnya sendiri.
                        if (keyValueStore.get(id.my.aurely.app.welcome.WELCOME_DONE_KEY) == null) {
                            startup.onboardingDone.first { it }
                        }
                        // Login baru (akun belum diperiksa di HP ini) = alur dengan popup progres + cek cadangan;
                        // selain itu cukup sync latar seperti biasa.
                        if (fa.currentUser?.uid == uid && !loginSyncFlow.startIfNeeded(uid)) {
                            accountCloudSyncScheduler.requestImmediate()
                        }
                    }
                }
            }
        }
        // Playlist changes enqueue an additive cloud sync after a short debounce. The first emission is only a snapshot.
        appScope.launch {
            userPlaylistRepository.playlistsShared.drop(1).distinctUntilChanged().debounce(2_500).collect {
                if (isFirebaseSignedIn()) accountCloudSyncScheduler.requestImmediate()
            }
        }
        // Kerjaan latar yang TIDAK dibutuhkan untuk frame pertama ditunda sampai splash selesai dan dijalankan di thread
        // latar (bukan thread utama): sebelumnya semuanya berebut CPU/thread utama persis saat animasi splash dan transisi
        // masuk berjalan, itulah penyebab patah-patah di pembukaan pertama.
        appScope.launch {
            kotlinx.coroutines.delay(DEFERRED_STARTUP_MS)
            // Pemasangan baru / habis pembaruan: layar Menyiapkan + pemanasan bisa masih berjalan di titik ini. Tunggu sampai
            // aplikasi terlihat dan tenang (batas waktu supaya proses tanpa layar, mis. dihidupkan notifikasi, tak menunggu selamanya).
            kotlinx.coroutines.withTimeoutOrNull(REVEAL_WAIT_MAX_MS) { startup.revealed.first { it } }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                // Like lama episode podcast di Liked Songs dipindah ke Liked Podcasts (idempoten; tidak berbuat apa-apa bila sudah rapi).
                launch { runCatching { userPlaylistRepository.moveLikedEpisodes() } }
                // Episode di playlist podcast lama kehilangan id `ytpod:` (id acak): pulihkan dari tautannya supaya sumbernya ketemu.
                launch {
                    runCatching {
                        userPlaylistRepository.restoreEpisodeIds(id.my.aurely.shared.library.PodcastPlaylistStore(keyValueStore).read())
                    }
                }
                // Jadwal sinkron periodik dipasang ulang tiap peluncuran (idempoten): selamat dari pembaruan aplikasi/pulihkan cadangan.
                launch { runCatching { syncScheduler.apply(syncPrefsStore.read()) } }
                // Podcast yang diikuti: jadwal cek episode baru (idempoten) + satu cek langsung tiap aplikasi dibuka.
                runCatching { podcastUpdateScheduler.apply() }
                // Notifikasi pembaruan aplikasi: jadwal cek latar belakang (idempoten).
                runCatching { updateCheckScheduler.apply() }
                launch { runCatching { podcastAutoUpdater.updateAll() } }
                // Indeks lirik (Disukai, unduhan, playlist) diisi di latar belakang saat mengisi daya (idempoten; saklar di Pengaturan).
                runCatching { lyricIndexScheduler.apply() }
            }
        }
        // Awal bulan: penemuan bulan lalu jadi playlist "Baru kutemukan" (idempoten; saklar di Pengaturan).
        appScope.launch { runMonthlyDiscovery() }
        // Sinkronkan tautan bagikan dari perubahan playlist, meski sheet Bagikan sedang ditutup.
        // Debounce menggabungkan perubahan beruntun (mis. memilih banyak lagu sekaligus) menjadi satu pembaruan.
        appScope.launch {
            kotlinx.coroutines.delay(SHARE_SWEEP_DELAY_MS)
            val lastSynced = mutableMapOf<String, String>()
            var previousIds: Set<String>? = null
            userPlaylistRepository.playlistsShared
                .debounce(700)
                .collect { playlists ->
                    val ids = playlists.map { it.id }.toSet()
                    if (previousIds != ids) {
                        // Playlist dihapus saat offline/pemulihan cadangan: cabut tautan yatim.
                        shareService.sweepOrphans(ids)
                        previousIds = ids
                    }
                    for (playlist in playlists) {
                        val record = shareService.recordFor(playlist.id) ?: continue
                        // Tautan yang baru ditarik dari akun (dibuat di HP lain) jangan disentuh dulu: playlist di sini bisa
                        // belum lengkap disinkronkan. Diurus otomatis setelah pengguna membuka sheet Bagikan-nya.
                        if (record.pulled) continue
                        val prepared = prepareForShare(playlist.name, playlist.tracks)
                        if (prepared == null) {
                            // Jangan biarkan tautan menampilkan isi lama saat tidak ada lagu yang bisa dibagikan.
                            shareService.revoke(record.code)
                            lastSynced.remove(playlist.id)
                            continue
                        }
                        val snapshot = prepared.playlist.toString()
                        if (lastSynced[playlist.id] == snapshot) continue
                        when (shareService.update(record.code, prepared.playlist)) {
                            is Outcome.Ok -> lastSynced[playlist.id] = snapshot
                            is Outcome.Err -> Unit // coba lagi pada perubahan berikutnya atau peluncuran aplikasi berikutnya
                        }
                    }
                }
        }
    }

    /** Dijalankan tiap aplikasi dibuka; bulan yang sudah diproses dilewati ([id.my.aurely.shared.history.MonthlyDiscoveryRunner]). */
    private suspend fun runMonthlyDiscovery() {
        try {
            kotlinx.coroutines.delay(MONTHLY_DISCOVERY_DELAY_MS) // jangan berebut dengan peluncuran
            val enabled =
                id.my.aurely.shared.data.storage
                    .StoredFlag(keyValueStore, id.my.aurely.shared.data.storage.FeatureFlagKeys.DISCOVERY_AUTO, default = true)
                    .get()
            if (!enabled) return
            val log = playLogRepository.entries().first()
            val zone = java.util.TimeZone.getDefault()
            val monthName = java.text.SimpleDateFormat("MMMM yyyy", java.util.Locale.ENGLISH)
            id.my.aurely.shared.history
                .MonthlyDiscoveryRunner(
                    store = keyValueStore,
                    saver = id.my.aurely.shared.history.DiscoveryPlaylistSaver(userPlaylistRepository),
                    // Nama sama dengan tombol "Simpan jadi playlist" di Rekap, jadi tak pernah ada playlist kembar.
                    nameFor = { year, month ->
                        val label = monthName.format(java.util.GregorianCalendar(year, month - 1, 1).time).replaceFirstChar { it.uppercase() }
                        getString(R.string.recap_discover_playlist_name, label)
                    },
                ).run(log, System.currentTimeMillis()) { t -> zone.getOffset(t).toLong() }
        } catch (c: kotlinx.coroutines.CancellationException) {
            throw c
        } catch (_: Exception) {
            // Gagal = dicoba lagi saat aplikasi dibuka berikutnya.
        }
    }

    private companion object {
        /** Splash min. 3,4 dtk + transisi masuk 0,86 dtk; kerjaan latar baru mulai sesudahnya. */
        const val DEFERRED_STARTUP_MS = 4_500L

        /** Pemasangan baru / habis pembaruan: paling lama kerjaan peluncuran menunggu splash hilang (3,4 + 0,86 dtk + cadangan). */
        const val SPLASH_WAIT_MAX_MS = 10_000L

        /** Paling lama menunggu "Memuat konfigurasi" sebelum layar pembuka lanjut juga. */
        const val CONFIG_LOAD_MAX_MS = 8_000L

        /** Jeda autosave catatan sesi di latar belakang. */
        const val SESSION_AUTOSAVE_MS = 15_000L

        /** Paling lama kerjaan latar yang ditunda menunggu layar pembuka selesai (Selamat Datang bisa dibaca lama). */
        const val REVEAL_WAIT_MAX_MS = 20_000L
        const val MONTHLY_DISCOVERY_DELAY_MS = 15_000L
        const val SHARE_SWEEP_DELAY_MS = 20_000L
        const val CRASH_REPORT_FILE = "last-crash.txt"
    }
}
