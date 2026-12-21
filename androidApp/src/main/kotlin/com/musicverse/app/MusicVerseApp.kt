package com.musicverse.app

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
import com.musicverse.app.download.AndroidDownloadNotifier
import com.musicverse.app.download.DownloadWorkScheduler
import com.musicverse.app.local.AudioPermissionRequester
import com.musicverse.app.log.LogcatSink
import com.musicverse.app.playback.ActivityForegroundCallbacks
import com.musicverse.app.playback.PlaybackHost
import com.musicverse.app.ui.image.CustomCoverStore
import com.musicverse.shared.animatedcover.AnimatedCoverRepository
import com.musicverse.shared.animatedcover.AppleAnimatedCoverSource
import com.musicverse.shared.animatedcover.AppleTokenProvider
import com.musicverse.shared.animatedcover.DirectCanvas
import com.musicverse.shared.animatedcover.DirectCanvasFetcher
import com.musicverse.shared.animatedcover.MusicVideoFinder
import com.musicverse.shared.animatedcover.SpotifyCanvasSource
import com.musicverse.app.ui.image.OfflineCoverInterceptor
import com.musicverse.shared.cover.OfflineCoverStore
import com.musicverse.shared.sync.remote.CoverFallbackResolver
import com.musicverse.shared.sync.remote.DeezerCoverLookup
import com.musicverse.shared.sync.remote.ItunesCoverLookup
import com.musicverse.shared.core.dispatch.systemAppDispatchers
import com.musicverse.shared.core.id.IdGenerator
import com.musicverse.shared.core.id.TimeBasedIdGenerator
import com.musicverse.shared.core.log.Logger
import com.musicverse.shared.core.network.NetworkStatus
import com.musicverse.shared.core.network.androidNetworkStatus
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.time.systemClock
import com.musicverse.shared.share.prepareForShare
import com.musicverse.shared.data.remote.ApiEndpoints
import com.musicverse.shared.data.remote.ApiHttp
import com.musicverse.shared.data.remote.ArtistSongsApi
import com.musicverse.shared.data.remote.DeezerApi
import com.musicverse.shared.data.remote.ItunesApi
import com.musicverse.shared.data.remote.KyzzApi
import com.musicverse.shared.data.remote.LyricsApi
import com.musicverse.shared.data.remote.NexaApi
import com.musicverse.shared.data.remote.SearchSuggestionsApi
import com.musicverse.shared.data.remote.SpotifyDirectApi
import com.musicverse.shared.data.remote.SpotifySourceApi
import com.musicverse.shared.data.remote.WordLyricsApi
import com.musicverse.shared.data.remote.YoutubeApi
import com.musicverse.shared.data.remote.createApiHttpClient
import com.musicverse.shared.account.auth.SupabaseAccountAuth
import com.musicverse.shared.account.auth.AndroidAccountAuthSessionStore
import com.musicverse.shared.account.sync.AccountCloudSyncEngine
import com.musicverse.shared.search.FollowedArtistStore
import com.musicverse.shared.data.storage.BackupExporter
import com.musicverse.shared.data.storage.KeyValueStore
import com.musicverse.shared.data.storage.LegacyImportOutcome
import com.musicverse.shared.data.storage.LegacyImportWriter
import com.musicverse.shared.data.storage.SqlDownloadRepository
import com.musicverse.shared.data.storage.SqlKeyValueStore
import com.musicverse.shared.data.storage.SqlLibraryRepository
import com.musicverse.shared.data.storage.SqlPlayLogRepository
import com.musicverse.shared.data.storage.SqlPlayerSessionRepository
import com.musicverse.shared.data.storage.SqlUserPlaylistRepository
import com.musicverse.shared.data.storage.createMusicVerseDb
import com.musicverse.shared.data.storage.importLegacyDownloadData
import com.musicverse.shared.data.storage.readLegacyMirrorText
import com.musicverse.shared.data.storage.runBackupRestore
import com.musicverse.shared.data.storage.libraryHealth
import com.musicverse.shared.data.storage.runLegacyImport
import com.musicverse.shared.data.storage.runLegacyMerge
import com.musicverse.shared.db.MusicVerseDb
import com.musicverse.shared.domain.download.finish.AndroidAudioFiles
import com.musicverse.shared.domain.download.finish.AndroidAudioFinalizer
import com.musicverse.shared.domain.download.finish.AndroidCoverStore
import com.musicverse.shared.domain.download.finish.AndroidDownloadFiles
import com.musicverse.shared.domain.download.finish.DownloadFinisher
import com.musicverse.shared.domain.download.finish.MediaStorePublicCopy
import com.musicverse.shared.domain.download.local.AndroidLocalAudioPermission
import com.musicverse.shared.domain.download.index.DownloadIndexSync
import com.musicverse.shared.domain.download.local.LocalMusicLibrary
import com.musicverse.shared.domain.download.local.MediaStoreLocalAudioSource
import com.musicverse.shared.domain.download.local.localTextComparator
import com.musicverse.shared.domain.download.run.AndroidDownloadConditions
import com.musicverse.shared.domain.download.run.AndroidFileTransfer
import com.musicverse.shared.domain.download.run.DownloadJobRunner
import com.musicverse.shared.domain.download.run.DownloadLaunch
import com.musicverse.shared.domain.download.run.DownloadQueueController
import com.musicverse.shared.domain.download.run.DownloadSourceResolver
import com.musicverse.shared.domain.download.transfer.DownloadFolder
import com.musicverse.shared.domain.player.engine.AudioSourceResolver
import com.musicverse.shared.domain.repository.DownloadRepository
import com.musicverse.shared.domain.source.toWanted
import com.musicverse.shared.domain.repository.LibraryRepository
import com.musicverse.shared.domain.repository.PlayLogRepository
import com.musicverse.shared.data.source.ApplePodcastSourcePlugin
import com.musicverse.shared.data.source.DeezerSimilarTrackSource
import com.musicverse.shared.data.source.DeviceStoredAudio
import com.musicverse.shared.data.source.ItunesAliasProvider
import com.musicverse.shared.data.source.JioSaavnSourcePlugin
import com.musicverse.shared.data.source.KvManualPinLookup
import com.musicverse.shared.data.source.YoutubeSources
import com.musicverse.shared.data.source.youtubeSources
import com.musicverse.shared.domain.player.proxy.LocalStreamProxy
import com.musicverse.shared.home.DeezerHomeSource
import com.musicverse.shared.home.HomeCache
import com.musicverse.shared.home.HomeFeedService
import com.musicverse.shared.search.ArtistRecentStore
import com.musicverse.shared.search.ArtistSearchRunner
import com.musicverse.shared.search.BrowseDetailLoader
import com.musicverse.shared.search.BrowseHints
import com.musicverse.shared.search.DeezerArtistSearchSource
import com.musicverse.shared.search.HomeBrowseSource
import com.musicverse.shared.search.LastPlaylistStore
import com.musicverse.shared.search.SearchHistoryStore
import com.musicverse.shared.search.SearchRunner
import com.musicverse.shared.search.SpotifySearchSource
import com.musicverse.shared.domain.source.AndroidDownloadDiscarder
import com.musicverse.shared.domain.source.AndroidStoredFiles
import com.musicverse.shared.domain.source.DownloadAudioResolver
import com.musicverse.shared.domain.source.LoggerResolveObserver
import com.musicverse.shared.domain.source.Media3AudioProbe
import com.musicverse.shared.domain.source.ProxyUrlPreparer
import com.musicverse.shared.domain.source.SourceMatcher
import com.musicverse.shared.domain.source.StoredAudioLookup
import com.musicverse.shared.domain.source.TrackAudioResolver
import com.musicverse.shared.domain.repository.PlayerSessionRepository
import com.musicverse.shared.domain.repository.UserPlaylistRepository
import com.musicverse.app.sync.HiddenWebViewSpotifyRefresher
import com.musicverse.app.sync.SyncWorkScheduler
import com.musicverse.app.sync.AccountCloudSyncScheduler
import com.musicverse.app.ui.settings.AccountSyncModel
import com.musicverse.app.ui.settings.AccountAuthModel
import com.musicverse.shared.data.storage.SqlSyncLinkStore
import com.musicverse.shared.sync.AccountSessionStore
import com.musicverse.shared.sync.AndroidAccountSessionStore
import com.musicverse.shared.sync.AndroidPkceCrypto
import com.musicverse.shared.sync.AndroidSha1Hex
import com.musicverse.shared.sync.PlaylistLinkController
import com.musicverse.shared.sync.PlaylistSyncEngine
import com.musicverse.shared.sync.RemoteLibraryProvider
import com.musicverse.shared.sync.RepositorySyncLocalStore
import com.musicverse.shared.sync.SyncCoordinator
import com.musicverse.shared.sync.SyncLinkStore
import com.musicverse.shared.sync.SyncPrefsStore
import com.musicverse.shared.sync.SyncProvider
import com.musicverse.shared.sync.SyncStatusStore
import com.musicverse.shared.sync.remote.SpotifyAutoTokenSource
import com.musicverse.shared.sync.remote.SpotifyPkceTokenSource
import com.musicverse.shared.sync.remote.SpotifyPartnerLibraryProvider
import com.musicverse.shared.sync.remote.AppleMusicAuth
import com.musicverse.shared.sync.remote.AppleMusicLibraryProvider
import com.musicverse.shared.sync.remote.SpotifyRestLibraryProvider
import com.musicverse.shared.sync.remote.YoutubeMusicAuth
import com.musicverse.shared.sync.remote.YoutubeMusicLibraryProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Composition root manual (D7-4a): tanpa framework DI; dependensi dirakit di sini, dikirim lewat konstruktor. */
class MusicVerseApp : Application(), SingletonImageLoader.Factory, androidx.work.Configuration.Provider {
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
    val guestProfileStore: com.musicverse.app.ui.image.GuestProfileStore by lazy {
        com.musicverse.app.ui.image.GuestProfileStore(keyValueStore)
    }

    val onboardingRestore: com.musicverse.app.welcome.OnboardingRestore by lazy {
        com.musicverse.app.welcome.OnboardingRestore(this, appScope)
    }

    val guestUpgrade: com.musicverse.app.ui.image.GuestUpgrade by lazy {
        com.musicverse.app.ui.image.GuestUpgrade(this, appScope)
    }

    val profileAvatarStore: com.musicverse.app.ui.image.ProfileAvatarStore by lazy {
        com.musicverse.app.ui.image.ProfileAvatarStore(java.io.File(filesDir, "avatars"), keyValueStore)
    }

    /** Sinkron foto profil kustom ke Worker (B2, `/v1/avatar`). `BACKUP_API_URL` kosong = tidak aktif. */
    internal val profileAvatarCloud: com.musicverse.app.firebase.FirebaseAvatarCloud by lazy {
        com.musicverse.app.firebase.FirebaseAvatarCloud(
            client = com.musicverse.app.firebase.AvatarCloudClient(com.musicverse.app.BuildConfig.BACKUP_API_URL),
            auth = com.musicverse.app.firebase.MusicVerseFirebase.auth,
            firestore = com.musicverse.app.firebase.MusicVerseFirebase.firestore,
        )
    }

    val logger: Logger by lazy { Logger(tag = "MusicVerse", sink = LogcatSink()) }

    /** Fase 9.2: status jaringan perangkat (fail-open). Dipakai `waitForOnline` oleh fase pemakai. */
    val networkStatus: NetworkStatus by lazy { androidNetworkStatus(this) }

    // Fase 9: satu HttpClient dipakai bersama semua klien API; dibuat saat pertama dipakai, hidup selama proses.
    val apiEndpoints: ApiEndpoints by lazy { apiEndpointsFromBuildConfig() }
    val apiHttp: ApiHttp by lazy { ApiHttp(createApiHttpClient()) }
    /** Account Auth is separate from provider cookies and the Guest/Share Supabase project. */
    val accountAuthSessions by lazy { AndroidAccountAuthSessionStore(this) }
    val accountAuth: SupabaseAccountAuth by lazy {
        SupabaseAccountAuth(
            http = apiHttp,
            projectUrl = BuildConfig.SUPABASE_ACCOUNT_URL,
            publishableKey = BuildConfig.SUPABASE_ACCOUNT_KEY,
            sessions = accountAuthSessions,
            nowEpochSeconds = { systemClock().nowMs() / 1000L },
        )
    }
    /**
     * Sync akun (Playlist, artis diikuti, pengaturan) lewat FIRESTORE dan login Firebase (6.1.1). Sebelumnya terkunci ke
     * sesi Supabase email/password yang tidak dipakai login Google, sehingga tidak pernah jalan. Supabase tinggal untuk
     * Guest/Share; `accountAuth`/`SupabaseAccountSyncApi` dibiarkan ada (tidak dipakai di sini).
     */
    val accountCloudSync: AccountCloudSyncEngine by lazy {
        val fb = com.musicverse.app.firebase.MusicVerseFirebase
        AccountCloudSyncEngine(
            api =
                com.musicverse.shared.account.sync.FirestoreAccountSyncApi(
                    com.musicverse.app.firebase.FirestoreSyncDocStore(fb.firestore, fb.auth),
                ),
            playlists = userPlaylistRepository,
            followedArtists = FollowedArtistStore(keyValueStore),
            settingsStore = keyValueStore,
            userId = { fb.auth.currentUser?.uid },
            nowMs = { systemClock().nowMs() },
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
    val mochyLyricsApi: com.musicverse.shared.data.remote.MochyLyricsApi by lazy {
        com.musicverse.shared.data.remote.MochyLyricsApi(apiHttp)
    }

    // Sumber tambahan daftar Mochy: Unison dan QQ Music.
    val extraLyricsApi: com.musicverse.shared.data.remote.ExtraLyricsApi by lazy {
        com.musicverse.shared.data.remote.ExtraLyricsApi(apiHttp)
    }

    // Fase 23.5: pemuat lirik untuk layar lirik (LyricsLoader + sumber nyata).
    val lyricsHost: com.musicverse.app.playback.LyricsHost by lazy {
        com.musicverse.app.playback.LyricsHost(
            keyValueStore, systemClock(), lyricsApi, wordLyricsApi, youtubeApi, manualPins,
            translationEngine = com.musicverse.app.playback.GoogleEndpointLyricsTranslationEngine(this),
            offline = offlineLyrics,
            mochyApi = mochyLyricsApi,
            extraApi = extraLyricsApi,
            apiHttp = apiHttp,
            lrcRedApi = com.musicverse.shared.data.remote.LrcRedApi(apiHttp),
            embedded = com.musicverse.shared.domain.lyrics.embedded.MediaStoreEmbeddedLyricsSource(this),
        )
    }

    // Lirik unduhan: berkas `download/lyrics/<kunci>.json` di samping audio. Dibaca layar lirik (offline) dan ditulis
    // otomatis setelah lagu selesai diunduh.
    val downloadLyricsFiles: com.musicverse.shared.domain.download.run.DownloadLyricsFiles by lazy {
        com.musicverse.shared.domain.download.run.DownloadLyricsFiles(
            com.musicverse.shared.domain.download.run.AndroidTextFiles(downloadRoot),
        )
    }
    val offlineLyrics: com.musicverse.shared.domain.lyrics.OfflineLyricsStore by lazy {
        com.musicverse.shared.domain.download.run.FileOfflineLyrics(downloadLyricsFiles) { key ->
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
     * Bagikan tautan playlist: SATU pintu, dua database. Belum login = database TANPA AKUN (Supabase, kode `a...`);
     * sudah login Google = database AKUN (Firestore, kode `u...`, permanen dan dikelola dari perangkat mana pun).
     * Tombolnya sama; tautan lama dari mode mana pun tetap terbuka.
     */
    val shareService: com.musicverse.shared.share.ShareService by lazy {
        com.musicverse.shared.share.ShareService(
            anonymous =
                com.musicverse.shared.data.remote.SupabaseShareBackend(
                    apiHttp,
                    BuildConfig.SUPABASE_SHARE_URL,
                    BuildConfig.SUPABASE_SHARE_KEY,
                    com.musicverse.shared.share.ShareMode.Anonymous,
                ),
            // Login Google = tautan permanen di Firestore, terikat ke akun (dikelola dari perangkat mana pun).
            account =
                com.musicverse.app.firebase.FirestoreShareBackend(
                    com.musicverse.app.firebase.MusicVerseFirebase.firestore,
                    com.musicverse.app.firebase.MusicVerseFirebase.auth,
                    java.security.SecureRandom().asKotlinRandom(),
                ),
            isLoggedIn = { isFirebaseSignedIn() },
            receipts = com.musicverse.shared.share.ShareReceiptStore(keyValueStore),
            nowMs = { System.currentTimeMillis() },
        )
    }

    // Fase 10 (D10-1 SQLDelight): basis data, penyimpanan kunci-nilai, dan impor legacy sekali saat peluncuran.
    val database: MusicVerseDb by lazy { createMusicVerseDb(this) }
    val keyValueStore: KeyValueStore by lazy { SqlKeyValueStore(database, systemAppDispatchers()) }
    val legacyImportWriter: LegacyImportWriter by lazy { LegacyImportWriter(database, systemAppDispatchers()) }

    val idGenerator: IdGenerator by lazy { TimeBasedIdGenerator(systemClock()) }
    val userPlaylistRepository: UserPlaylistRepository by lazy {
        // Hapus playlist = data bagikannya di database ikut terhapus (lihat ShareService.removeForPlaylists).
        com.musicverse.shared.share.ShareCleanupPlaylists(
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
    val audioSourcePlugins: List<com.musicverse.shared.domain.source.SourcePlugin> by lazy {
        youtubeSourceSet.plugins + JioSaavnSourcePlugin(apiHttp)
    }
    // Satu instans (kunci Mutex-nya melindungi baca-tulis); dipakai matcher (baca) dan Cari manual (tulis).
    val manualPins: KvManualPinLookup by lazy { KvManualPinLookup(keyValueStore, systemClock()) }
    val learnedLinks: com.musicverse.shared.data.source.KvLearnedLinks by lazy {
        com.musicverse.shared.data.source.KvLearnedLinks(keyValueStore, systemClock())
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
    private val youtubeSimilarSource: com.musicverse.shared.data.source.YoutubeMusicSimilarTrackSource by lazy {
        com.musicverse.shared.data.source.YoutubeMusicSimilarTrackSource(
            com.musicverse.shared.sync.remote.YoutubeMusicLinkApi(apiHttp),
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
    val togetherModel: com.musicverse.app.together.TogetherModel by lazy {
        com.musicverse.app.together.TogetherModel(
            host = playbackHost,
            settings = keyValueStore,
            baseUrl = com.musicverse.app.BuildConfig.TOGETHER_API_URL,
            // Tahap F: profil akun yang masuk (nama tampil: displayName, lalu bagian depan email, sama dengan rememberAccountProfile).
            account = run {
                fun info(ui: com.musicverse.app.ui.settings.AccountAuthUi): com.musicverse.shared.together.TogetherAccountInfo? =
                    ui.session?.let { p ->
                        val name = p.displayName?.trim()?.takeIf { it.isNotEmpty() } ?: p.email?.substringBefore('@')?.takeIf { it.isNotBlank() }
                        name?.let { com.musicverse.shared.together.TogetherAccountInfo(it, p.photoUrl) }
                    }
                accountAuthModel.ui
                    .map { info(it) }
                    .stateIn(appScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, info(accountAuthModel.ui.value))
            },
            // ID token Firebase untuk `hello` (kedaluwarsa 1 jam; Firebase menyegarkan sendiri bila hampir habis, `force` = paksa baru).
            idToken = { force ->
                try {
                    com.musicverse.app.firebase.MusicVerseFirebase.auth.currentUser?.getIdToken(force)?.await()?.token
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
                val liked = com.musicverse.shared.domain.playlist.LIKED_ID
                val zone = java.util.TimeZone.getDefault()
                com.musicverse.shared.together.buildProfileSummary(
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
            com.musicverse.app.together.TogetherRequestNotifier(this, model).start(appScope)
            // Bunyi masuk/keluar anggota room (mirip Discord).
            com.musicverse.app.together.TogetherPresenceSounds(this, model).start(appScope)
        }
    }

    // SponsorBlock: lewati bagian non-musik/sponsor pada video YouTube di balik lagu. Bawaan mati (server pihak ketiga).
    @Volatile
    private var sponsorBlockOn = false

    private fun startSponsorBlock(host: PlaybackHost) {
        appScope.launch { sponsorBlockOn = com.musicverse.shared.sponsorblock.readSponsorBlock(keyValueStore.get(com.musicverse.shared.sponsorblock.SPONSORBLOCK_KEY)) }
        com.musicverse.shared.sponsorblock.SponsorBlockSkipper(
            scope = appScope,
            source = com.musicverse.shared.sponsorblock.SponsorBlockApi(apiHttp),
            enabled = { sponsorBlockOn },
            videoId = { host.snapshot.value.state.resolvedAudio?.handoff?.videoId },
            position = { host.livePositionSeconds() },
            duration = { host.state.durationSeconds },
            seek = { host.dispatch(com.musicverse.shared.domain.player.UserAction.Seek(it)) },
        ).start()
    }

    // Scrobbling (Last.fm + ListenBrainz): konfigurasi terbaru diisi `scrobbleSettingsModel`; layanan membacanya tiap kali.
    @Volatile
    private var scrobbleConfig = com.musicverse.shared.scrobble.ScrobbleConfig()

    val scrobbleService: com.musicverse.shared.scrobble.ScrobbleService by lazy {
        // Muat konfigurasi tersimpan walau layar Pengaturan tidak pernah dibuka sesi ini.
        appScope.launch { scrobbleConfig = com.musicverse.shared.scrobble.ScrobbleConfigStore(keyValueStore).load() }
        com.musicverse.shared.scrobble.ScrobbleService(
            scope = appScope,
            queue = com.musicverse.shared.scrobble.PendingScrobbleQueue(keyValueStore),
            config = { scrobbleConfig },
            clients = { com.musicverse.shared.scrobble.buildScrobbleClients(scrobbleConfig, apiHttp) },
            clock = systemClock(),
            monotonicMs = { android.os.SystemClock.elapsedRealtime() },
        )
    }

    val scrobbleSettingsModel: com.musicverse.app.ui.settings.ScrobbleSettingsModel by lazy {
        com.musicverse.app.ui.settings.ScrobbleSettingsModel(
            scope = appScope,
            store = com.musicverse.shared.scrobble.ScrobbleConfigStore(keyValueStore),
            http = apiHttp,
            onChanged = { scrobbleConfig = it },
        )
    }

    // Speed dial: sematan lagu dan tautan (playlist/Koleksi/artis/album) berbagi satu pintu = satu kunci + satu batas 27
    // (seperti Metrolist). Satu penyimpan per jenis dipakai Beranda dan tombol sematkan di layar lain.
    private val speedDialGate: com.musicverse.shared.home.SpeedDialGate by lazy { com.musicverse.shared.home.SpeedDialGate() }
    val speedDialPins: com.musicverse.shared.home.SpeedDialPins by lazy { com.musicverse.shared.home.SpeedDialPins(keyValueStore, speedDialGate) }
    val speedDialLinks: com.musicverse.shared.home.SpeedDialLinks by lazy { com.musicverse.shared.home.SpeedDialLinks(keyValueStore, speedDialGate) }

    // Sumber pencarian artis/album Deezer: dipakai Cari dan penyegaran judul/sampul tautan Speed dial.
    private val artistSearchSource: DeezerArtistSearchSource by lazy { DeezerArtistSearchSource(deezerApi, artistSongsApi) }
    val linkPins: com.musicverse.app.ui.LinkPinController by lazy { com.musicverse.app.ui.LinkPinController(speedDialLinks, appScope) }

    // Fase 21.4b: data Beranda (feed Deezer ber-cache + riwayat lokal). Pelari hidup di scope aplikasi (thread utama).
    val homeModel: com.musicverse.app.ui.home.HomeModel by lazy {
        val service = HomeFeedService(
            com.musicverse.shared.home.YtmHomeSource(
                DeezerHomeSource(deezerApi),
                com.musicverse.shared.sync.remote.YtmFeedApi(apiHttp),
                com.musicverse.shared.sync.remote.YoutubeMusicLinkApi(apiHttp),
            ),
            HomeCache(keyValueStore, systemClock(), kotlinx.coroutines.Dispatchers.Default),
        )
        com.musicverse.app.ui.home.HomeModel(
            scope = appScope,
            service = service,
            clock = systemClock(),
            logger = logger,
            library = libraryRepository,
            mine = userPlaylistRepository,
            playLog = playLogRepository,
            searchHistory = SearchHistoryStore(keyValueStore),
            listenSignals = com.musicverse.shared.home.ListenSignalStore(keyValueStore),
            // "Lagu mirip" cara Metrolist: radio YouTube Music dulu, radio artis Deezer sebagai cadangan.
            similar = youtubeSimilarSource,
            dislikes = com.musicverse.shared.domain.player.DislikedTracks(keyValueStore),
            playTimes = com.musicverse.shared.home.PlayTimeLog(keyValueStore),
            speedDial = speedDialPins,
            speedDialLinks = speedDialLinks,
            linkMetaSource = com.musicverse.shared.home.DeezerLinkMetaSource(service, artistSearchSource),
            quickCache = com.musicverse.shared.home.QuickPicksCache(keyValueStore),
            recCache = com.musicverse.shared.home.RecSectionsCache(keyValueStore, com.musicverse.shared.home.REC_CACHE_KEY),
            genreCache = com.musicverse.shared.home.RecSectionsCache(keyValueStore, com.musicverse.shared.home.GENRE_CACHE_KEY),
        )
    }

    // Artis yang diikuti (tombol Ikuti di halaman artis). Hidup di scope aplikasi (thread utama).
    val followedArtistsModel: com.musicverse.app.ui.search.FollowedArtistsModel by lazy {
        com.musicverse.app.ui.search.FollowedArtistsModel(
            scope = appScope,
            store = com.musicverse.shared.search.FollowedArtistStore(keyValueStore),
            seenStore = com.musicverse.shared.search.FollowSeenStore(keyValueStore),
            clock = systemClock(),
            logger = logger,
            onChanged = { appScope.launch { if (isFirebaseSignedIn()) accountCloudSyncScheduler.requestImmediate() } },
        )
    }

    // Fase 21.5b: tab Cari (pelari lagu/playlist, pelari artis, pemuat detail). Hidup di scope aplikasi (thread utama).
    val searchModel: com.musicverse.app.ui.search.SearchModel by lazy {
        val service = homeModel.service
        val hints = BrowseHints()
        val artistSource = artistSearchSource
        com.musicverse.app.ui.search.SearchModel(
            scope = appScope,
            catalogSearch = { q, kind -> (youtubeApi.searchCatalog(q, kind) as? com.musicverse.shared.core.result.Outcome.Ok)?.value.orEmpty() },
            search =
                SearchRunner(
                    appScope,
                    // Impor lewat tautan: Spotify (utama) + Apple Music + YouTube Music (tanpa login).
                    SpotifySearchSource(
                        spotifySourceApi,
                        deezerApi,
                        com.musicverse.shared.sync.remote.SpotifyOembedCovers(apiHttp),
                        apple = com.musicverse.shared.data.remote.AppleMusicLinkApi(apiHttp, appleTokens),
                        youtube = com.musicverse.shared.sync.remote.YoutubeMusicLinkApi(apiHttp),
                        youtubeSearch = youtubeApi,
                    ),
                    LastPlaylistStore(keyValueStore),
                    logger,
                ),
            artists = ArtistSearchRunner(appScope, artistSource, ArtistRecentStore(keyValueStore), systemClock(), logger),
            podcasts =
                com.musicverse.shared.search.PodcastSearchRunner(
                    appScope,
                    // Satu daftar: YouTube Music + Apple Podcasts saling melengkapi, tanpa data kembar.
                    com.musicverse.shared.search.MergedPodcastSearchSource(
                        com.musicverse.shared.search.YoutubePodcastSearchSource(youtubeApi),
                        itunesApi,
                    ),
                    manualPins,
                    systemClock(),
                    logger,
                    com.musicverse.shared.search.PodcastRecentStore(keyValueStore),
                ),
            follows = followedArtistsModel,
            detail = BrowseDetailLoader(HomeBrowseSource(service, artistSource), hints),
            hints = hints,
            service = service,
            library = libraryRepository,
            history = SearchHistoryStore(keyValueStore),
            podcastHistory = SearchHistoryStore(keyValueStore, com.musicverse.shared.search.PODCAST_SEARCH_HISTORY_KEY),
            mine = userPlaylistRepository,
            playLog = playLogRepository,
            nameOrder = localTextComparator(),
            suggestions = searchSuggestionsApi,
            prefs = com.musicverse.shared.library.PlaylistPrefsStore(keyValueStore),
            queue = {
                val p = playbackHost.snapshot.value.state
                com.musicverse.shared.domain.player.QueueSnapshot(p.queue, p.currentIndex, p.shuffleOrder)
            },
            dispatch = playbackHost::dispatch,
            enqueue = ::enqueueTrack,
            lyricIndex = lyricsHost.index,
            markAlbum = { id -> libraryModel.setAlbumQuiet(id, true) },
        )
    }

    // Fase 22.7: Pengaturan > Playlist (konfirmasi pindah lagu).
    val playlistSettingsModel: com.musicverse.app.ui.settings.PlaylistSettingsModel by lazy {
        com.musicverse.app.ui.settings.PlaylistSettingsModel(
            scope = appScope,
            store = com.musicverse.shared.library.PlaylistPrefsStore(keyValueStore),
        )
    }

    // Fase 24.8: Pengaturan > Cadangan (ekspor lewat `backupExporter`, pulihkan lewat `restoreBackup` = gabung).
    val backupModel: com.musicverse.app.ui.settings.BackupModel by lazy {
        com.musicverse.app.ui.settings.BackupModel(
            scope = appScope,
            build = backupExporter::build,
            restoreText = ::restoreBackup,
            cloud = cloudBackupGateway,
            loggedIn = accountLoggedIn,
            auto = autoBackup,
        )
    }

    /** Gerbang Worker cadangan (B2). Dipakai layar Cadangan dan cadangan otomatis. */
    val cloudBackupGateway: com.musicverse.app.ui.settings.CloudBackupGateway by lazy {
        com.musicverse.app.firebase.FirebaseCloudBackupGateway(
            client = com.musicverse.app.firebase.CloudBackupClient(com.musicverse.app.BuildConfig.BACKUP_API_URL),
            auth = com.musicverse.app.firebase.MusicVerseFirebase.auth,
            clock = systemClock(),
        )
    }

    /** Cadangan cloud otomatis harian/mingguan (6.1.1). */
    val autoBackup: com.musicverse.app.backup.AutoBackup by lazy { com.musicverse.app.backup.AutoBackup(this) }

    // Fase 24.7: Pengaturan > Unduhan. Nilai dan perubahan lewat `downloadController` (langsung berlaku + tersimpan).
    val downloadSettingsModel: com.musicverse.app.ui.settings.DownloadSettingsModel by lazy {
        com.musicverse.app.ui.settings.DownloadSettingsModel(scope = appScope, controller = downloadController)
    }

    // Fase 24.6: Pengaturan > Pemutaran. Nilai tersimpan dikirim langsung ke mesin (tanpa buka ulang aplikasi).
    val playbackSettingsModel: com.musicverse.app.ui.settings.PlaybackSettingsModel by lazy {
        com.musicverse.app.ui.settings.PlaybackSettingsModel(
            scope = appScope,
            store = keyValueStore,
            sink =
                com.musicverse.app.ui.settings.PlaybackSettingsSink(
                    autoResume = playbackHost::setAutoResumeEnabled,
                    radioAuto = playbackHost::setRadioAutoEnabled,
                    smartShuffle = playbackHost::setSmartShuffleEnabled,
                    skipSilence = { enabled -> appScope.launch { playbackHost.skipSilence.set(enabled) } },
                    sponsorBlock = { enabled -> sponsorBlockOn = enabled },
                ),
        )
    }

    // Pengaturan > Pemutaran > Tombol notifikasi (maks. 2). Dibaca juga oleh `PlaybackService`.
    val notificationExtrasModel: com.musicverse.app.ui.settings.NotificationExtrasModel by lazy {
        com.musicverse.app.ui.settings.NotificationExtrasModel(scope = appScope, store = keyValueStore)
    }

    // Pengaturan > Pemutaran > Lirik. Memakai pengaturan lirik milik `lyricsHost` (instans sama) supaya pemuat ikut diberi tahu.
    val lyricProviderModel: com.musicverse.app.ui.settings.LyricProviderModel by lazy {
        com.musicverse.app.ui.settings.LyricProviderModel(scope = appScope, settings = lyricsHost.settings)
    }

    // Fase 24.9: Pengaturan > Equalizer. Efek audio dipasang pada sesi audio pemutar; dipasang ulang tiap antrean/lagu berubah.
    val equalizerModel: com.musicverse.app.ui.settings.EqualizerModel by lazy {
        com.musicverse.app.ui.settings.EqualizerModel(
            scope = appScope,
            store = keyValueStore,
            engine = com.musicverse.app.playback.EqualizerEngine(),
            sessionId = { playbackHost.audioSessionId },
            changes = playbackHost.snapshot,
        )
    }

    // Fase 24.10: Pengaturan > Pembaruan (cek manual APK di GitHub Releases, unduh, pasang).
    val updateModel: com.musicverse.app.ui.settings.UpdateModel by lazy {
        com.musicverse.app.ui.settings.UpdateModel(
            scope = appScope,
            updater = com.musicverse.app.update.ApkUpdater(this),
        )
    }

    // Fase 24.11: Pengaturan > Tema. Penyimpanan SharedPreferences (kunci dan format sama dengan legacy).
    /** Penyimpanan tema (SharedPreferences `mv_theme`); satu instans dipakai ThemeStore dan Cadangan. */
    private val themePrefsStorage: com.musicverse.app.ui.settings.SharedPrefsThemeStorage by lazy {
        com.musicverse.app.ui.settings.SharedPrefsThemeStorage(this)
    }

    val themeModel: com.musicverse.app.ui.settings.ThemeModel by lazy {
        com.musicverse.app.ui.settings.ThemeModel(
            scope = appScope,
            store = com.musicverse.shared.theme.ThemeStore(themePrefsStorage),
            systemReducesMotion = { com.musicverse.app.ui.settings.systemReducesMotion(this) },
        )
    }

    // Pengaturan > Tema > Font: font kustom pilihan pengguna (TTF/OTF disalin ke filesDir/fonts/custom, pilihan di KV).
    val customFontModel: com.musicverse.app.ui.settings.CustomFontModel by lazy {
        com.musicverse.app.ui.settings.CustomFontModel(
            scope = appScope,
            manager =
                com.musicverse.shared.designsystem.CustomFontManager(
                    store = keyValueStore,
                    files = com.musicverse.app.designsystem.DirCustomFontFiles(com.musicverse.app.designsystem.customFontDir(this)),
                ),
            reader = com.musicverse.app.designsystem.UriFontReader(this),
            presets = com.musicverse.app.designsystem.AssetFontReader(this),
        )
    }

    // Fase 22.2: halaman Pustaka (Koleksi, Baru diputar, Playlist saya). Hidup di scope aplikasi.
    val libraryModel: com.musicverse.app.ui.library.LibraryModel by lazy {
        com.musicverse.app.ui.library.LibraryModel(
            scope = appScope,
            library = libraryRepository,
            mine = userPlaylistRepository,
            nameOrder = localTextComparator(),
            importHealth = importHealthState,
            podcasts = com.musicverse.shared.library.PodcastPlaylistStore(keyValueStore),
            albums = com.musicverse.shared.library.AlbumPlaylistStore(keyValueStore),
        )
    }

    /** Kondisi data Koleksi dari laporan impor/gabung/pulihkan di proses ini (bar "data rusak" di Pustaka). */
    private val importHealthState = kotlinx.coroutines.flow.MutableStateFlow(com.musicverse.shared.core.error.StorageHealth.Ok)

    private fun noteImportHealth(outcome: AppResult<LegacyImportOutcome>): AppResult<LegacyImportOutcome> {
        if (outcome is Outcome.Ok) {
            val h = outcome.value.libraryHealth()
            if (h != com.musicverse.shared.core.error.StorageHealth.Ok) importHealthState.value = h
        }
        return outcome
    }

    // Fase 22.x: halaman Riwayat (`/history`), dari log pemutaran lengkap.
    val historyModel: com.musicverse.app.ui.history.HistoryModel by lazy {
        com.musicverse.app.ui.history.HistoryModel(scope = appScope, playLog = playLogRepository)
    }

    // Halaman Rekap dengar (`/history/recap`), dari log pemutaran yang sama dengan Riwayat.
    val recapModel: com.musicverse.app.ui.recap.RecapModel by lazy {
        com.musicverse.app.ui.recap.RecapModel(playLog = playLogRepository, sleepLog = playbackHost.sleepLog)
    }

    // Fase 22.3: detail "Playlist saya" (`/my/<id>`).
    val myPlaylistModel: com.musicverse.app.ui.library.MyPlaylistModel by lazy {
        com.musicverse.app.ui.library.MyPlaylistModel(
            scope = appScope,
            mine = userPlaylistRepository,
            library = libraryRepository,
            downloads = downloadRepository,
            network = networkStatus,
            queue = {
                val p = playbackHost.snapshot.value.state
                com.musicverse.shared.domain.player.QueueSnapshot(p.queue, p.currentIndex, p.shuffleOrder)
            },
            dispatch = playbackHost::dispatch,
            enqueueAll = ::enqueueTracks,
            enqueue = ::enqueueTrack,
            updatePodcast = { id -> podcastAutoUpdater.updateOne(id) },
        )
    }

    // Fase 22.4: aksi sheet pilih-playlist (tambah, buat, salin/pindah); dipakai detail playlist, nanti Cari dan Unduhan.
    val playlistPickerModel: com.musicverse.app.ui.library.PlaylistPickerModel by lazy {
        com.musicverse.app.ui.library.PlaylistPickerModel(
            appScope,
            userPlaylistRepository,
            readPodcastIds = { com.musicverse.shared.library.PodcastPlaylistStore(keyValueStore).read() },
            markPodcast = { id -> libraryModel.setPodcastQuiet(id, true) },
            followPodcast = { id, show, eps -> podcastFollowStore.follow(id, show, eps) },
        )
    }

    // Fase 22.5: segarkan dari Spotify, cek ketersediaan, Cari manual.
    val playlistToolsModel: com.musicverse.app.ui.library.PlaylistToolsModel by lazy {
        val source = SpotifySearchSource(spotifySourceApi, deezerApi, com.musicverse.shared.sync.remote.SpotifyOembedCovers(apiHttp))
        com.musicverse.app.ui.library.PlaylistToolsModel(
            scope = appScope,
            refresher =
                com.musicverse.shared.library.PlaylistRefresher(
                    fetch = { source.fetchPlaylist(it) },
                    add = { id, tracks -> userPlaylistRepository.addTracks(id, tracks) },
                    fillCovers = { id, covers -> userPlaylistRepository.fillMissingCovers(id, covers) },
                ),
            checker =
                com.musicverse.shared.library.AvailabilityChecker(
                    com.musicverse.shared.library.MatcherAvailabilityProbe(sourceMatcher, storedAudio),
                    com.musicverse.shared.library.AvailabilityCache(systemClock()),
                ),
            searcher = com.musicverse.shared.library.ManualSearcher(audioSourcePlugins),
            pinner = com.musicverse.shared.library.ManualPinner(manualPins),
            forgetResolved = { sourceMatcher.cache.forget(it.toWanted()) },
            enqueueAll = ::enqueueTracks,
            loadTracks = { id -> userPlaylistRepository.playlists().first().firstOrNull { it.id == id }?.tracks.orEmpty() },
        )
    }

    // Fase 16.6: folder "Lokal" (MediaStore), salinan publik ke Music/MusicVerse, dan rekonsiliasi indeks unduhan.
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
    val localFolderModel: com.musicverse.app.ui.downloads.LocalFolderModel by lazy {
        com.musicverse.app.ui.downloads.LocalFolderModel(
            scope = appScope,
            library = localMusicLibrary,
            openSettings = { com.musicverse.app.local.openAppSettings(this) },
        )
    }
    val downloadEraser: com.musicverse.app.download.DownloadEraser by lazy {
        com.musicverse.app.download.DownloadEraser(
            repository = downloadRepository,
            discard = { downloadDiscarder.discard(it) },
            discardVideo = { key -> runCatching { offlineVideos.removeForKey(key) } },
        )
    }
    /** Alamat berkas sampul unduhan (`file://`), null bila tak punya sampul. Keberadaan berkas tidak dicek; pemuat gambar jatuh ke sampul cadangan. */
    fun downloadCoverUri(download: com.musicverse.shared.domain.download.Download): String? {
        val path = download.coverFileName?.let { com.musicverse.shared.domain.download.transfer.DownloadLayout.coverPath(it) } ?: return null
        val file = java.io.File(downloadRoot, path)
        // Berkas hilang = null, supaya tampilan jatuh ke sampul jaringan lagu (bukan gradien kosong).
        return if (file.isFile) android.net.Uri.fromFile(file).toString() else null
    }

    // Fase 24.2: perakit layar Unduhan (belum dipakai layar; rute `/downloads` masih placeholder sampai 24.5).
    val downloadsModel: com.musicverse.app.ui.downloads.DownloadsModel by lazy {
        com.musicverse.app.ui.downloads.DownloadsModel(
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
    /** Kemajuan persiapan pertama (font + peluncuran), dipantau [com.musicverse.app.welcome.WelcomeGate]. */
    /** Catatan keadaan app di folder HP (halaman terakhir + isi kolom); lihat `session/SessionSnapshotStore`. */
    val sessionSnapshot: com.musicverse.app.session.SessionSnapshotStore by lazy {
        com.musicverse.app.session.SessionSnapshotStore(
            this,
            runCatching {
                androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(packageManager.getPackageInfo(packageName, 0))
            }.getOrDefault(0L),
        )
    }

    val startup: com.musicverse.app.welcome.StartupProgress = com.musicverse.app.welcome.StartupProgress()

    /**
     * Pemasangan baru / habis pembaruan (dibaca SINKRON sekali per proses dari SharedPreferences, tanpa database).
     * true = splash tampil bersih dan semua kerjaan berat ditunda ke spinner sesudah splash ([startAppWork]).
     */
    val firstOpenForVersion: Boolean by lazy { com.musicverse.app.welcome.BootFlags.needsPreparation(this) }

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
            if (!com.musicverse.shared.domain.download.isHeldByConditions(settings, read.cellular, read.unplugged)) return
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
            lyrics = com.musicverse.shared.domain.download.run.FetchingDownloadLyrics(lyricsHost.fetcher, downloadLyricsFiles),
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
    private suspend fun restoreEpisodes(tracks: List<com.musicverse.shared.domain.track.Track>): List<com.musicverse.shared.domain.track.Track> {
        if (tracks.all { com.musicverse.shared.domain.playlist.isPodcastEpisodeTrack(it) }) return tracks
        val known = HashSet<String>(userPlaylistRepository.episodeIdentities())
        val podcastIds = com.musicverse.shared.library.PodcastPlaylistStore(keyValueStore).read()
        for (playlist in userPlaylistRepository.playlists().first()) {
            if (playlist.id in podcastIds) playlist.tracks.forEach { known += com.musicverse.shared.domain.playlist.trackIdentity(it) }
        }
        return com.musicverse.shared.domain.playlist.restorePodcastEpisodes(tracks, known)
    }

    /** Mengantre satu lagu (menu lagu "Unduh untuk offline"). Jawaban selain `Enqueued` = tidak didukung. */
    private suspend fun enqueueTrack(original: com.musicverse.shared.domain.track.Track): com.musicverse.shared.domain.download.EnqueueResult {
        val track = restoreEpisodes(listOf(original)).single()
        val key = com.musicverse.shared.domain.download.downloadKeyOf(track)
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
            return com.musicverse.shared.domain.download.EnqueueResult.Queued
        }
        val reply = downloadController.dispatch(com.musicverse.shared.domain.download.QueueAction.Enqueue(track))
        return (reply as? com.musicverse.shared.domain.download.QueueReply.Enqueued)?.result
            ?: com.musicverse.shared.domain.download.EnqueueResult.Unsupported
    }

    /** Mengantre banyak lagu ("Unduh semua", "Unduh yang baru"). Episode podcast: ditanya sekali untuk videonya. */
    private suspend fun enqueueTracks(original: List<com.musicverse.shared.domain.track.Track>): com.musicverse.shared.domain.download.BulkEnqueueResult {
        val tracks = restoreEpisodes(original)
        val downloaded = downloadRepository.downloadedKeys()
        userPlaylistRepository.markEpisodes(tracks.filter { podcastVideoIdOf(it) != null })
        val candidates =
            tracks.mapNotNull { t ->
                val id = podcastVideoIdOf(t) ?: return@mapNotNull null
                val key = com.musicverse.shared.domain.download.downloadKeyOf(t)
                if (key in downloaded || offlineVideos.has(id)) null else VideoCandidate(id, key, t.title)
            }.distinctBy { it.key }
        if (candidates.isNotEmpty()) offlineVideos.setWanted(askVideo(candidates))
        val reply = downloadController.dispatch(com.musicverse.shared.domain.download.QueueAction.EnqueueAll(tracks))
        return (reply as? com.musicverse.shared.domain.download.QueueReply.Bulk)?.result
            ?: com.musicverse.shared.domain.download.BulkEnqueueResult(unsupported = true)
    }

    /** Video episode podcast untuk offline: berkas + pilihan unduhnya (disimpan di folder unduhan aplikasi). */
    val offlineVideos: com.musicverse.app.download.OfflineVideoStore by lazy {
        com.musicverse.app.download.OfflineVideoStore(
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
    val videoOffer = kotlinx.coroutines.flow.MutableStateFlow<com.musicverse.app.download.VideoOffer?>(null)

    private class VideoCandidate(
        val videoId: String,
        val key: String,
        val title: String,
    )

    private fun podcastVideoIdOf(track: com.musicverse.shared.domain.track.Track): String? =
        track.id.value
            .takeIf { it.startsWith(com.musicverse.shared.search.PODCAST_TRACK_PREFIX) }
            ?.removePrefix(com.musicverse.shared.search.PODCAST_TRACK_PREFIX)
            // Episode yang hanya ada di Apple Podcasts tidak punya video YouTube.
            ?.takeUnless { it.startsWith(com.musicverse.shared.search.PODCAST_APPLE_ID_MARK) }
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
        videoOffer.value = com.musicverse.app.download.VideoOffer(offered.first().title, offered.size, answer)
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
                                    accountAuthSessions.read()?.userId?.let { profileAvatarStore.load(it) }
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
            DownloadWorkScheduler(this@MusicVerseApp, downloadController, downloadScope).start()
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
    val playlistLinkModel: com.musicverse.app.ui.library.PlaylistLinkModel by lazy {
        com.musicverse.app.ui.library.PlaylistLinkModel(appScope, playlistLinkController)
    }
    /** Sheet "Bagikan tautan" (menu playlist) dan layar impor `/p/<kode>`; keduanya memakai [shareService]. */
    val shareLinkModel: com.musicverse.app.ui.library.ShareLinkModel by lazy {
        com.musicverse.app.ui.library.ShareLinkModel(appScope, shareService)
    }
    val importShareModel: com.musicverse.app.ui.library.ImportShareModel by lazy {
        com.musicverse.app.ui.library.ImportShareModel(
            appScope,
            shareService,
            userPlaylistRepository,
            onSaved = { code -> pushRegistrar.setShareFollowed(code, true) },
        )
    }
    val remoteLibraryModel: com.musicverse.app.ui.library.RemoteLibraryModel by lazy {
        com.musicverse.app.ui.library.RemoteLibraryModel(
            appScope,
            com.musicverse.shared.sync.RemoteLibraryImporter(
                syncProviders,
                isSyncSignedIn,
                userPlaylistRepository,
                libraryRepository,
                embedCovers = com.musicverse.shared.sync.remote.SpotifyEmbedCovers(apiHttp),
                coverFallback = coverFallback,
                // Podcast Spotify -> episode YouTube Music / Apple Podcasts yang bisa diputar (audio + video).
                episodeResolver =
                    com.musicverse.shared.sync.PodcastEpisodeResolver(
                        com.musicverse.shared.search.MergedPodcastSearchSource(
                            com.musicverse.shared.search.YoutubePodcastSearchSource(youtubeApi),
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

    /** Pemantau suhu HP untuk peringatan "mungkin sedikit lag" ([com.musicverse.app.thermal.ThermalWarningBanner]). */
    val thermalMonitor: com.musicverse.app.thermal.ThermalMonitor by lazy { com.musicverse.app.thermal.ThermalMonitor(this) }

    /** Podcast yang diikuti (diperbarui otomatis): acara <-> playlist lokal, disimpan di `kv`. */
    val podcastFollowStore: com.musicverse.shared.library.PodcastFollowStore by lazy {
        com.musicverse.shared.library.PodcastFollowStore(keyValueStore)
    }

    /** Menaruh episode baru di paling atas playlist podcast yang diikuti. Dipanggil Worker, saat aplikasi dibuka, dan saat halaman Podcasts dibuka. */
    val podcastAutoUpdater: com.musicverse.shared.library.PodcastAutoUpdater by lazy {
        com.musicverse.shared.library.PodcastAutoUpdater(
            com.musicverse.shared.search.YoutubePodcastSearchSource(youtubeApi),
            userPlaylistRepository,
            podcastFollowStore,
        )
    }
    val podcastUpdateScheduler: com.musicverse.app.podcast.PodcastUpdateScheduler by lazy {
        com.musicverse.app.podcast.PodcastUpdateScheduler(this)
    }

    /** Cek pembaruan APK di latar belakang + notifikasi sistem bila ada rilis lebih baru (idempoten). */
    /** Push FCM: pendaftaran token + langganan topik (Supabase Guest/Share dan Firestore). Lihat push/PushRegistrar. */
    val pushRegistrar: com.musicverse.app.push.PushRegistrar by lazy { com.musicverse.app.push.PushRegistrar(this, appScope) }
    val pushSettingsModel: com.musicverse.app.ui.settings.PushSettingsModel by lazy { com.musicverse.app.ui.settings.PushSettingsModel(pushRegistrar) }

    val updateCheckScheduler: com.musicverse.app.update.UpdateCheckScheduler by lazy {
        com.musicverse.app.update.UpdateCheckScheduler(this)
    }

    /** Pengisi indeks lirik latar belakang (fitur baru): jalan saat HP mengisi daya. */
    val lyricIndexScheduler: com.musicverse.app.lyrics.LyricIndexScheduler by lazy { com.musicverse.app.lyrics.LyricIndexScheduler(this) }
    val accountCloudSyncScheduler: AccountCloudSyncScheduler by lazy { AccountCloudSyncScheduler(this) }

    /** Alur sesudah login: sync ke database (progres) lalu pemeriksaan cadangan cloud. */
    val loginSyncFlow: com.musicverse.app.sync.LoginSyncFlow by lazy { com.musicverse.app.sync.LoginSyncFlow(this, appScope) }
    /** Pemicu sync akun (6.1.1): ada pengguna Firebase yang masuk. Firebase memulihkan `currentUser` dari disk. */
    fun isFirebaseSignedIn(): Boolean = com.musicverse.app.firebase.MusicVerseFirebase.auth.currentUser != null
    /** true bila ada akun Google yang masuk (dipakai Cadangan cloud). */
    val accountLoggedIn: kotlinx.coroutines.flow.StateFlow<Boolean> by lazy {
        accountAuthModel.ui
            .map { it.session != null }
            .stateIn(appScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, accountAuthModel.ui.value.session != null)
    }
    val accountAuthModel: AccountAuthModel by lazy {
        AccountAuthModel(
            scope = appScope,
            auth = com.musicverse.app.firebase.MusicVerseFirebase.auth,
            firestore = com.musicverse.app.firebase.MusicVerseFirebase.firestore,
            appContext = this,
            onAccountDeleted = { uid -> appScope.launch { profileAvatarStore.remove(uid) } },
            eraseCloudData = com.musicverse.app.firebase.CloudDataEraser(com.musicverse.app.BuildConfig.BACKUP_API_URL)::erase,
            onBeforeDelete = { accountCloudSyncScheduler.stop(); autoBackup.apply(signedIn = false) },
            passkey = com.musicverse.app.firebase.PasskeyClient(com.musicverse.app.BuildConfig.BACKUP_API_URL),
        ).also { model ->
            // Foto profil dipanaskan ke cache begitu URL-nya diketahui (dan tiap kali berganti), sebelum halaman Akun dibuka.
            appScope.launch {
                model.ui
                    .map { it.session?.photoUrl }
                    .distinctUntilChanged()
                    .collect { com.musicverse.app.ui.image.prefetchProfileAvatar(this@MusicVerseApp, it) }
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
                themePrefsStorage.readMany(com.musicverse.shared.data.storage.BACKUP_THEME_KEYS) +
                    com.musicverse.app.ui.image.guestProfileBackupItems(guestProfileStore, profileAvatarStore)
            },
        )
    }

    /** Pulihkan dari teks cadangan: GABUNG tanpa duplikat (S31). Dipakai layar Cadangan (Fase 24.8). */
    suspend fun restoreBackup(text: String): AppResult<LegacyImportOutcome> =
        noteImportHealth(runBackupRestore(keyValueStore, legacyImportWriter, systemClock().nowMs(), text))
            .also { result ->
                // Tema ada di SharedPreferences: tulis dari cadangan lalu muat ulang model (berlaku langsung, tanpa buka ulang).
                if (result is com.musicverse.shared.core.result.Outcome.Ok) {
                    com.musicverse.app.ui.image.restoreGuestProfile(text, guestProfileStore, profileAvatarStore)
                    val theme = com.musicverse.shared.data.storage.backupThemeItems(text)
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
                withContext(systemAppDispatchers().io) { readLegacyMirrorText(this@MusicVerseApp) }
            },
        )

    /** Dipanggil pemilik alur peluncuran (belum ada pemanggil: UI/orkestrator = fase berikutnya). */
    suspend fun runLegacyImportOnce(): AppResult<LegacyImportOutcome> =
        noteImportHealth(
            runLegacyImport(keyValueStore, legacyImportWriter, systemClock().nowMs()) {
                withContext(systemAppDispatchers().io) { readLegacyMirrorText(this@MusicVerseApp) }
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
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("MusicVerse crash", text))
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
        com.musicverse.app.designsystem.MvPerf.init(this)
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
        // 6.1.1: sync dijaga status login FIREBASE (bukan sesi Supabase). Listener dipanggil sekali saat didaftarkan
        // (status awal) lalu tiap masuk/keluar: masuk = jadwal periodik + sync segera, keluar = hentikan jadwal.
        appScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            var lastUid: String? = null
            com.musicverse.app.firebase.MusicVerseFirebase.auth.addAuthStateListener { fa ->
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
                        if (keyValueStore.get(com.musicverse.app.welcome.WELCOME_DONE_KEY) == null) {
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
                        userPlaylistRepository.restoreEpisodeIds(com.musicverse.shared.library.PodcastPlaylistStore(keyValueStore).read())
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

    /** Dijalankan tiap aplikasi dibuka; bulan yang sudah diproses dilewati ([com.musicverse.shared.history.MonthlyDiscoveryRunner]). */
    private suspend fun runMonthlyDiscovery() {
        try {
            kotlinx.coroutines.delay(MONTHLY_DISCOVERY_DELAY_MS) // jangan berebut dengan peluncuran
            val enabled =
                com.musicverse.shared.data.storage
                    .StoredFlag(keyValueStore, com.musicverse.shared.data.storage.FeatureFlagKeys.DISCOVERY_AUTO, default = true)
                    .get()
            if (!enabled) return
            val log = playLogRepository.entries().first()
            val zone = java.util.TimeZone.getDefault()
            val monthName = java.text.SimpleDateFormat("MMMM yyyy", java.util.Locale.ENGLISH)
            com.musicverse.shared.history
                .MonthlyDiscoveryRunner(
                    store = keyValueStore,
                    saver = com.musicverse.shared.history.DiscoveryPlaylistSaver(userPlaylistRepository),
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
