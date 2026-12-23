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
import id.my.aurely.app.account.backupBeforeLogout
import id.my.aurely.app.account.logoutWarning
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AurelyApp : Application(), SingletonImageLoader.Factory, androidx.work.Configuration.Provider {
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader
            .Builder(context)
            .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.25).build() }
            .diskCache { DiskCache.Builder().directory(java.io.File(cacheDir, "image_cache").toOkioPath()).maxSizeBytes(256L * 1024 * 1024).build() }
            .components {
                add(OfflineCoverInterceptor(offlineCoverStore))
                add(OkHttpNetworkFetcherFactory())
                if (android.os.Build.VERSION.SDK_INT >= 28) add(coil3.gif.AnimatedImageDecoder.Factory()) else add(coil3.gif.GifDecoder.Factory())
            }.build()

    val offlineCoverStore: OfflineCoverStore by lazy { OfflineCoverStore(java.io.File(filesDir, "covers")) }

    val coverFallback: CoverFallbackResolver by lazy {
        CoverFallbackResolver(listOf(ItunesCoverLookup(itunesApi), DeezerCoverLookup(deezerApi)))
    }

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
                ),
        )
    }

    val musicVideoFinder: MusicVideoFinder by lazy {
        MusicVideoFinder(search = { q -> (youtubeApi.searchVideos(q) as? Outcome.Ok)?.value }, trace = { logger.info(it) })
    }

    val customCoverStore: CustomCoverStore by lazy { CustomCoverStore(java.io.File(filesDir, "covers_custom")) }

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

    internal val profileAvatarCloud: id.my.aurely.app.firebase.FirebaseAvatarCloud by lazy {
        id.my.aurely.app.firebase.FirebaseAvatarCloud(
            client = id.my.aurely.app.firebase.AvatarCloudClient(id.my.aurely.app.BuildConfig.BACKUP_API_URL),
            auth = id.my.aurely.app.firebase.AurelyFirebase.auth,
            firestore = id.my.aurely.app.firebase.AurelyFirebase.firestore,
        )
    }

    val logger: Logger by lazy { Logger(tag = "Aurely", sink = LogcatSink()) }

    val networkStatus: NetworkStatus by lazy { androidNetworkStatus(this) }

    val apiEndpoints: ApiEndpoints by lazy { apiEndpointsFromBuildConfig() }
    val apiHttp: ApiHttp by lazy { ApiHttp(createApiHttpClient()) }
    private val playTimeLog by lazy { id.my.aurely.shared.home.PlayTimeLog(keyValueStore) }

    val accountCloudSync: AccountCloudSyncEngine by lazy {
        val fb = id.my.aurely.app.firebase.AurelyFirebase
        AccountCloudSyncEngine(
            api =
                id.my.aurely.shared.account.sync.FirestoreAccountSyncApi(
                    id.my.aurely.shared.account.sync.ChunkedSyncDocStore(id.my.aurely.app.firebase.FirestoreSyncDocStore(fb.firestore, fb.auth)),
                ),
            playlists = userPlaylistRepository,
            followedArtists = FollowedArtistStore(keyValueStore),
            settingsStore = keyValueStore,
            userId = { fb.auth.currentUser?.uid?.takeIf { dataOwner.allows(it) } },
            nowMs = { systemClock().nowMs() },
            playLogSync =
                id.my.aurely.shared.account.sync.PlayLogCloudSync(
                    docs = id.my.aurely.shared.account.sync.ChunkedSyncDocStore(id.my.aurely.app.firebase.FirestoreSyncDocStore(fb.firestore, fb.auth)),
                    playLog = playLogRepository,
                    store = keyValueStore,
                ),
            historyExtrasSync =
                id.my.aurely.shared.account.sync.HistoryExtrasCloudSync(
                    docs = id.my.aurely.shared.account.sync.ChunkedSyncDocStore(id.my.aurely.app.firebase.FirestoreSyncDocStore(fb.firestore, fb.auth)),
                    library = libraryRepository,
                    sleepLog = id.my.aurely.shared.domain.player.sleep.SleepLog(keyValueStore),
                    playTimes = playTimeLog,
                    nowMs = { systemClock().nowMs() },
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

    val deezerApi: DeezerApi by lazy { DeezerApi(apiHttp) }
    val itunesApi: ItunesApi by lazy { ItunesApi(apiHttp) }
    val artistSongsApi: ArtistSongsApi by lazy { ArtistSongsApi(deezerApi, itunesApi) }

    val lyricsApi: LyricsApi by lazy { LyricsApi(apiHttp) }

    val wordLyricsApi: WordLyricsApi by lazy { WordLyricsApi(apiHttp) }

    val mochyLyricsApi: id.my.aurely.shared.data.remote.MochyLyricsApi by lazy {
        id.my.aurely.shared.data.remote.MochyLyricsApi(apiHttp)
    }

    val extraLyricsApi: id.my.aurely.shared.data.remote.ExtraLyricsApi by lazy {
        id.my.aurely.shared.data.remote.ExtraLyricsApi(apiHttp)
    }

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

    val spotifyDirectApi: SpotifyDirectApi by lazy { SpotifyDirectApi(apiHttp, systemClock(), apiEndpoints) }
    val spotifySourceApi: SpotifySourceApi by lazy { SpotifySourceApi(spotifyDirectApi, nexaApi) }

    val youtubeApi: YoutubeApi by lazy { YoutubeApi(apiHttp, apiEndpoints) }
    val searchSuggestionsApi: SearchSuggestionsApi by lazy { SearchSuggestionsApi(apiHttp, apiEndpoints) }

    val kyzzApi: KyzzApi by lazy { KyzzApi(apiHttp, apiEndpoints) }

    val shareService: id.my.aurely.shared.share.ShareService by lazy {
        id.my.aurely.shared.share.ShareService(
            anonymous =
                id.my.aurely.shared.data.remote.AurelyShareBackend(
                    apiHttp,
                    BuildConfig.TOGETHER_API_URL,
                    id.my.aurely.shared.share.ShareMode.Anonymous,
                ),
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

    val database: AurelyDb by lazy { createAurelyDb(this) }
    val dataOwner by lazy { id.my.aurely.app.account.DataOwner(this) }
    val keyValueStore: KeyValueStore by lazy { SqlKeyValueStore(database, systemAppDispatchers()) }
    val legacyImportWriter: LegacyImportWriter by lazy { LegacyImportWriter(database, systemAppDispatchers()) }

    val idGenerator: IdGenerator by lazy { TimeBasedIdGenerator(systemClock()) }
    val userPlaylistRepository: UserPlaylistRepository by lazy {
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
    val streamProxy: LocalStreamProxy by lazy { LocalStreamProxy(networkStatus) }
    val youtubeSourceSet: YoutubeSources by lazy { youtubeSources(youtubeApi, keyValueStore, systemClock()) }
    val audioSourcePlugins: List<id.my.aurely.shared.domain.source.SourcePlugin> by lazy {
        youtubeSourceSet.plugins + JioSaavnSourcePlugin(apiHttp)
    }
    val manualPins: KvManualPinLookup by lazy { KvManualPinLookup(keyValueStore, systemClock()) }
    val learnedLinks: id.my.aurely.shared.data.source.KvLearnedLinks by lazy {
        id.my.aurely.shared.data.source.KvLearnedLinks(keyValueStore, systemClock())
    }
    val sourceMatcher: SourceMatcher by lazy {
        SourceMatcher(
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

    val togetherModel: id.my.aurely.app.together.TogetherModel by lazy {
        id.my.aurely.app.together.TogetherModel(
            host = playbackHost,
            settings = keyValueStore,
            baseUrl = id.my.aurely.app.BuildConfig.TOGETHER_API_URL,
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
            idToken = { force ->
                try {
                    id.my.aurely.app.firebase.AurelyFirebase.auth.currentUser?.getIdToken(force)?.await()?.token
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            },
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
                        val step = (percent.coerceIn(0, 100) * max + 50) / 100
                        am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, step, android.media.AudioManager.FLAG_SHOW_UI)
                    } catch (_: SecurityException) {
                    }
                }
            },
        ).also { model ->
            id.my.aurely.app.together.TogetherRequestNotifier(this, model).start(appScope)
            id.my.aurely.app.together.TogetherPresenceSounds(this, model).start(appScope)
        }
    }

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

    @Volatile
    private var scrobbleConfig = id.my.aurely.shared.scrobble.ScrobbleConfig()

    val scrobbleService: id.my.aurely.shared.scrobble.ScrobbleService by lazy {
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

    private val speedDialGate: id.my.aurely.shared.home.SpeedDialGate by lazy { id.my.aurely.shared.home.SpeedDialGate() }
    val speedDialPins: id.my.aurely.shared.home.SpeedDialPins by lazy { id.my.aurely.shared.home.SpeedDialPins(keyValueStore, speedDialGate) }
    val speedDialLinks: id.my.aurely.shared.home.SpeedDialLinks by lazy { id.my.aurely.shared.home.SpeedDialLinks(keyValueStore, speedDialGate) }

    private val artistSearchSource: DeezerArtistSearchSource by lazy { DeezerArtistSearchSource(deezerApi, artistSongsApi) }
    val linkPins: id.my.aurely.app.ui.LinkPinController by lazy { id.my.aurely.app.ui.LinkPinController(speedDialLinks, appScope) }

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
            similar = youtubeSimilarSource,
            dislikes = id.my.aurely.shared.domain.player.DislikedTracks(keyValueStore),
            playTimes = playTimeLog,
            speedDial = speedDialPins,
            speedDialLinks = speedDialLinks,
            linkMetaSource = id.my.aurely.shared.home.DeezerLinkMetaSource(service, artistSearchSource),
            quickCache = id.my.aurely.shared.home.QuickPicksCache(keyValueStore),
            recCache = id.my.aurely.shared.home.RecSectionsCache(keyValueStore, id.my.aurely.shared.home.REC_CACHE_KEY),
            genreCache = id.my.aurely.shared.home.RecSectionsCache(keyValueStore, id.my.aurely.shared.home.GENRE_CACHE_KEY),
        )
    }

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

    val playlistSettingsModel: id.my.aurely.app.ui.settings.PlaylistSettingsModel by lazy {
        id.my.aurely.app.ui.settings.PlaylistSettingsModel(
            scope = appScope,
            store = id.my.aurely.shared.library.PlaylistPrefsStore(keyValueStore),
        )
    }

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

    val cloudBackupGateway: id.my.aurely.app.ui.settings.CloudBackupGateway by lazy {
        id.my.aurely.app.firebase.FirebaseCloudBackupGateway(
            client = id.my.aurely.app.firebase.CloudBackupClient(id.my.aurely.app.BuildConfig.BACKUP_API_URL),
            auth = id.my.aurely.app.firebase.AurelyFirebase.auth,
            clock = systemClock(),
        )
    }

    val autoBackup: id.my.aurely.app.backup.AutoBackup by lazy { id.my.aurely.app.backup.AutoBackup(this) }

    val downloadSettingsModel: id.my.aurely.app.ui.settings.DownloadSettingsModel by lazy {
        id.my.aurely.app.ui.settings.DownloadSettingsModel(scope = appScope, controller = downloadController)
    }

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

    val notificationExtrasModel: id.my.aurely.app.ui.settings.NotificationExtrasModel by lazy {
        id.my.aurely.app.ui.settings.NotificationExtrasModel(scope = appScope, store = keyValueStore)
    }

    val lyricProviderModel: id.my.aurely.app.ui.settings.LyricProviderModel by lazy {
        id.my.aurely.app.ui.settings.LyricProviderModel(scope = appScope, settings = lyricsHost.settings)
    }

    val equalizerModel: id.my.aurely.app.ui.settings.EqualizerModel by lazy {
        id.my.aurely.app.ui.settings.EqualizerModel(
            scope = appScope,
            store = keyValueStore,
            engine = id.my.aurely.app.playback.EqualizerEngine(),
            sessionId = { playbackHost.audioSessionId },
            changes = playbackHost.snapshot,
        )
    }

    val updateModel: id.my.aurely.app.ui.settings.UpdateModel by lazy {
        id.my.aurely.app.ui.settings.UpdateModel(
            scope = appScope,
            updater = id.my.aurely.app.update.ApkUpdater(this),
        )
    }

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

    private val importHealthState = kotlinx.coroutines.flow.MutableStateFlow(id.my.aurely.shared.core.error.StorageHealth.Ok)

    private fun noteImportHealth(outcome: AppResult<LegacyImportOutcome>): AppResult<LegacyImportOutcome> {
        if (outcome is Outcome.Ok) {
            val h = outcome.value.libraryHealth()
            if (h != id.my.aurely.shared.core.error.StorageHealth.Ok) importHealthState.value = h
        }
        return outcome
    }

    val historyModel: id.my.aurely.app.ui.history.HistoryModel by lazy {
        id.my.aurely.app.ui.history.HistoryModel(scope = appScope, playLog = playLogRepository)
    }

    val recapModel: id.my.aurely.app.ui.recap.RecapModel by lazy {
        id.my.aurely.app.ui.recap.RecapModel(playLog = playLogRepository, sleepLog = playbackHost.sleepLog)
    }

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

    val playlistPickerModel: id.my.aurely.app.ui.library.PlaylistPickerModel by lazy {
        id.my.aurely.app.ui.library.PlaylistPickerModel(
            appScope,
            userPlaylistRepository,
            readPodcastIds = { id.my.aurely.shared.library.PodcastPlaylistStore(keyValueStore).read() },
            markPodcast = { id -> libraryModel.setPodcastQuiet(id, true) },
            followPodcast = { id, show, eps -> podcastFollowStore.follow(id, show, eps) },
        )
    }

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
    fun downloadCoverUri(download: id.my.aurely.shared.domain.download.Download): String? {
        val path = download.coverFileName?.let { id.my.aurely.shared.domain.download.transfer.DownloadLayout.coverPath(it) } ?: return null
        val file = java.io.File(downloadRoot, path)
        return if (file.isFile) android.net.Uri.fromFile(file).toString() else null
    }

    val downloadsModel: id.my.aurely.app.ui.downloads.DownloadsModel by lazy {
        id.my.aurely.app.ui.downloads.DownloadsModel(
            scope = appScope,
            downloads = downloadRepository,
            playlists = userPlaylistRepository,
            controller = downloadController,
            podcastIds = libraryModel.podcastIds,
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

    val downloadRepository: DownloadRepository by lazy { SqlDownloadRepository(database, systemAppDispatchers()) }
    val sessionSnapshot: id.my.aurely.app.session.SessionSnapshotStore by lazy {
        id.my.aurely.app.session.SessionSnapshotStore(
            this,
            runCatching {
                androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(packageManager.getPackageInfo(packageName, 0))
            }.getOrDefault(0L),
        )
    }

    val startup: id.my.aurely.app.welcome.StartupProgress = id.my.aurely.app.welcome.StartupProgress()

    val firstOpenForVersion: Boolean by lazy { id.my.aurely.app.welcome.BootFlags.needsPreparation(this) }

    val downloadScope: CoroutineScope by lazy { CoroutineScope(SupervisorJob() + systemAppDispatchers().default) }
    val downloadNotifier: AndroidDownloadNotifier by lazy { AndroidDownloadNotifier(this) }
    val downloadResolver: DownloadSourceResolver by lazy { DownloadAudioResolver(sourceMatcher) }
    private val downloadRoot by lazy { requireNotNull(getExternalFilesDir(null)) }
    private val downloadConditionsReader by lazy { AndroidDownloadConditions(this) }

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
            permission = { },
            lyrics = id.my.aurely.shared.domain.download.run.FetchingDownloadLyrics(lyricsHost.fetcher, downloadLyricsFiles),
            clock = systemClock(),
            scope = downloadScope,
            publicCopy = publicCopy,
            logger = logger,
            discardPartial = fileTransfer::deletePart,
        )
    }
    private suspend fun restoreEpisodes(tracks: List<id.my.aurely.shared.domain.track.Track>): List<id.my.aurely.shared.domain.track.Track> {
        if (tracks.all { id.my.aurely.shared.domain.playlist.isPodcastEpisodeTrack(it) }) return tracks
        val known = HashSet<String>(userPlaylistRepository.episodeIdentities())
        val podcastIds = id.my.aurely.shared.library.PodcastPlaylistStore(keyValueStore).read()
        for (playlist in userPlaylistRepository.playlists().first()) {
            if (playlist.id in podcastIds) playlist.tracks.forEach { known += id.my.aurely.shared.domain.playlist.trackIdentity(it) }
        }
        return id.my.aurely.shared.domain.playlist.restorePodcastEpisodes(tracks, known)
    }

    private suspend fun enqueueTrack(original: id.my.aurely.shared.domain.track.Track): id.my.aurely.shared.domain.download.EnqueueResult {
        val track = restoreEpisodes(listOf(original)).single()
        val key = id.my.aurely.shared.domain.download.downloadKeyOf(track)
        val videoId = podcastVideoIdOf(track)
        if (videoId != null) userPlaylistRepository.markEpisodes(listOf(track))
        var alone = false
        if (videoId != null && !offlineVideos.has(videoId)) {
            val chosen = askVideo(listOf(VideoCandidate(videoId, key, track.title)))
            if (chosen.isNotEmpty()) {
                if (key in downloadRepository.downloadedKeys()) alone = true else offlineVideos.setWanted(chosen)
            }
        }
        if (alone) {
            offlineVideos.downloadAlone(videoId!!, key)
            return id.my.aurely.shared.domain.download.EnqueueResult.Queued
        }
        val reply = downloadController.dispatch(id.my.aurely.shared.domain.download.QueueAction.Enqueue(track))
        return (reply as? id.my.aurely.shared.domain.download.QueueReply.Enqueued)?.result
            ?: id.my.aurely.shared.domain.download.EnqueueResult.Unsupported
    }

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
            ?.takeUnless { it.startsWith(id.my.aurely.shared.search.PODCAST_APPLE_ID_MARK) }
            ?.ifBlank { null }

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

    private fun startConfigurationLoad() {
        appScope.launch {
            val counts = java.util.concurrent.ConcurrentHashMap<String, Long>()
            try {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    kotlinx.coroutines.withTimeoutOrNull(CONFIG_LOAD_MAX_MS) {
                        kotlinx.coroutines.coroutineScope {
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
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { sessionSnapshot.writePrepared(counts.toMap()) }
                startup.configSettled()
            }
        }
        appScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            while (true) {
                kotlinx.coroutines.delay(SESSION_AUTOSAVE_MS)
                sessionSnapshot.flushNow()
            }
        }
    }

    private fun startDownloads() {
        downloadScope.launch {
            try {
                downloadLaunch.run()
                runCatching { offlineVideos.prune(downloadRepository.downloadedKeys()) }
            } finally {
                startup.launchSettled()
            }
            DownloadWorkScheduler(this@AurelyApp, downloadController, downloadScope).start()
            downloadLaunch.backfillInBackground()
        }
    }

    val accountSessions: AccountSessionStore by lazy { AndroidAccountSessionStore(this) }
    val syncLinkStore: SyncLinkStore by lazy { SqlSyncLinkStore(database, systemAppDispatchers()) }
    val syncPrefsStore: SyncPrefsStore by lazy { SyncPrefsStore(keyValueStore) }
    val syncStatusStore: SyncStatusStore by lazy { SyncStatusStore(keyValueStore) }
    private val spotifyTokens: SpotifyPkceTokenSource by lazy {
        SpotifyPkceTokenSource(apiHttp, accountSessions, keyValueStore, systemClock())
    }
    private val spotifyWebRefresher: HiddenWebViewSpotifyRefresher by lazy { HiddenWebViewSpotifyRefresher(this) }
    private val spotifyAutoTokens: SpotifyAutoTokenSource by lazy {
        SpotifyAutoTokenSource(spotifyTokens, accountSessions, systemClock(), spotifyWebRefresher)
    }
    private val syncEngine: PlaylistSyncEngine by lazy {
        PlaylistSyncEngine(RepositorySyncLocalStore(userPlaylistRepository), syncLinkStore, systemClock())
    }
    private val spotifyLibrary: SpotifyPartnerLibraryProvider by lazy {
        SpotifyPartnerLibraryProvider(apiHttp, spotifyAutoTokens, systemClock(), SpotifyRestLibraryProvider(apiHttp, spotifyAutoTokens))
    }
    private val youtubeLibrary: YoutubeMusicLibraryProvider by lazy {
        YoutubeMusicLibraryProvider(apiHttp, accountSessions, systemClock(), AndroidSha1Hex())
    }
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
    val playlistLinkController: PlaylistLinkController by lazy {
        PlaylistLinkController(syncEngine, syncLinkStore, syncProviders, isSyncSignedIn, syncCoordinator)
    }
    val playlistLinkModel: id.my.aurely.app.ui.library.PlaylistLinkModel by lazy {
        id.my.aurely.app.ui.library.PlaylistLinkModel(appScope, playlistLinkController)
    }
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

    val thermalMonitor: id.my.aurely.app.thermal.ThermalMonitor by lazy { id.my.aurely.app.thermal.ThermalMonitor(this) }

    val podcastFollowStore: id.my.aurely.shared.library.PodcastFollowStore by lazy {
        id.my.aurely.shared.library.PodcastFollowStore(keyValueStore)
    }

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

    val pushRegistrar: id.my.aurely.app.push.PushRegistrar by lazy { id.my.aurely.app.push.PushRegistrar(this, appScope) }
    val pushSettingsModel: id.my.aurely.app.ui.settings.PushSettingsModel by lazy { id.my.aurely.app.ui.settings.PushSettingsModel(pushRegistrar) }

    val updateCheckScheduler: id.my.aurely.app.update.UpdateCheckScheduler by lazy {
        id.my.aurely.app.update.UpdateCheckScheduler(this)
    }

    val lyricIndexScheduler: id.my.aurely.app.lyrics.LyricIndexScheduler by lazy { id.my.aurely.app.lyrics.LyricIndexScheduler(this) }
    val accountCloudSyncScheduler: AccountCloudSyncScheduler by lazy { AccountCloudSyncScheduler(this) }

    val loginSyncFlow: id.my.aurely.app.sync.LoginSyncFlow by lazy { id.my.aurely.app.sync.LoginSyncFlow(this, appScope) }
    fun isFirebaseSignedIn(): Boolean = id.my.aurely.app.firebase.AurelyFirebase.auth.currentUser != null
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
            onBeforeDelete = { accountCloudSyncScheduler.stop(); autoBackup.apply(signedIn = false); dataOwner.release() },
            logoutWarning = { logoutWarning() },
            backupBeforeLogout = { backupBeforeLogout() },
            onLoggedOut = {
                dataOwner.markLogoutWipe()
                appScope.launch(kotlinx.coroutines.Dispatchers.Main) {
                    // Beri waktu Firebase menyimpan status keluar sebelum proses dimatikan.
                    kotlinx.coroutines.delay(1_500L)
                    dataOwner.restartForWipe()
                }
            },
            passkey = id.my.aurely.app.firebase.PasskeyClient(id.my.aurely.app.BuildConfig.BACKUP_API_URL),
        ).also { model ->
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
            extraItems = {
                themePrefsStorage.readMany(id.my.aurely.shared.data.storage.BACKUP_THEME_KEYS) +
                    id.my.aurely.app.ui.image.guestProfileBackupItems(guestProfileStore, profileAvatarStore)
            },
        )
    }

    suspend fun restoreBackup(text: String): AppResult<LegacyImportOutcome> =
        noteImportHealth(runBackupRestore(keyValueStore, legacyImportWriter, systemClock().nowMs(), text))
            .also { result ->
                if (result is id.my.aurely.shared.core.result.Outcome.Ok) {
                    id.my.aurely.app.ui.image.restoreGuestProfile(text, guestProfileStore, profileAvatarStore)
                    val theme = id.my.aurely.shared.data.storage.backupThemeItems(text)
                    if (theme.isNotEmpty()) {
                        themePrefsStorage.writeMany(theme)
                        withContext(kotlinx.coroutines.Dispatchers.Main.immediate) { themeModel.reload() }
                    }
                }
            }
            .also { followedArtistsModel.reload() }
            .also { libraryModel.reloadPodcasts() }
            .also { libraryModel.reloadAlbums() }

    suspend fun mergeLegacyImport(): AppResult<LegacyImportOutcome> =
        noteImportHealth(
            runLegacyMerge(keyValueStore, legacyImportWriter, systemClock().nowMs()) {
                withContext(systemAppDispatchers().io) { readLegacyMirrorText(this@AurelyApp) }
            },
        )

    suspend fun runLegacyImportOnce(): AppResult<LegacyImportOutcome> =
        noteImportHealth(
            runLegacyImport(keyValueStore, legacyImportWriter, systemClock().nowMs()) {
                withContext(systemAppDispatchers().io) { readLegacyMirrorText(this@AurelyApp) }
            },
        )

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

    override val workManagerConfiguration: androidx.work.Configuration
        get() = androidx.work.Configuration.Builder().build()

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) sessionSnapshot.flushNow()
    }

    override fun onCreate() {
        super.onCreate()
        dataOwner.wipeIfPending()
        id.my.aurely.app.designsystem.MvPerf.init(this)
        pushRegistrar.start()
        AppShortcuts.publish(this)
        appScope.launch {
            followedArtistsModel.awaitLoaded()
            followedArtistsModel.list.collectLatest { list ->
                kotlinx.coroutines.delay(2_000L)
                pushRegistrar.syncArtistTopics(list.map { it.artist.name })
            }
        }
        id.my.aurely.app.friends.Presence.register(this)
        registerActivityLifecycleCallbacks(ActivityForegroundCallbacks({ playbackHost }, onStopped = { sessionSnapshot.flushNow() }))
        Thread.setDefaultUncaughtExceptionHandler(
            RedactingCrashHandler(
                logger,
                Thread.getDefaultUncaughtExceptionHandler(),
                onCrash = { report ->
                    if (AlertPrefs.crashReport(this)) {
                        java.io.File(filesDir, CRASH_REPORT_FILE).writeText(report)
                        CrashNotifier.post(this)
                    }
                },
            ),
        )
        deliverLastCrashReport()
        if (firstOpenForVersion) {
            appScope.launch {
                kotlinx.coroutines.withTimeoutOrNull(SPLASH_WAIT_MAX_MS) { startup.splashDone.first { it } }
                startAppWork()
            }
        } else {
            startAppWork()
        }
    }

    private fun startAppWork() {
        startDownloads()
        startConfigurationLoad()
        appScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            var lastUid: String? = null
            id.my.aurely.app.firebase.AurelyFirebase.auth.addAuthStateListener { fa ->
                val uid = fa.currentUser?.uid
                if (uid == lastUid) return@addAuthStateListener
                lastUid = uid
                appScope.launch(kotlinx.coroutines.Dispatchers.Default) {
                    if (uid != null && dataOwner.claim(uid)) {
                        // Tunggu proses login selesai menulis profil sebelum app dimulai ulang.
                        kotlinx.coroutines.withTimeoutOrNull(15_000L) {
                            kotlinx.coroutines.delay(500L)
                            accountAuthModel.ui.first { !it.busy }
                        }
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { dataOwner.restartForWipe() }
                        return@launch
                    }
                    shareService.onAccountChanged()
                    if (uid != null) {
                        launch { runCatching { shareService.pullOwned() } }
                        accountCloudSyncScheduler.startPeriodic()
                    } else {
                        accountCloudSyncScheduler.stop()
                        loginSyncFlow.cancel()
                    }
                    autoBackup.apply(signedIn = uid != null)
                    if (uid != null) {
                        if (keyValueStore.get(id.my.aurely.app.welcome.WELCOME_DONE_KEY) == null) {
                            startup.onboardingDone.first { it }
                        }
                        if (fa.currentUser?.uid == uid && !loginSyncFlow.startIfNeeded(uid)) {
                            accountCloudSyncScheduler.requestImmediate()
                        }
                    }
                }
            }
        }
        appScope.launch {
            userPlaylistRepository.playlistsShared.drop(1).distinctUntilChanged().debounce(2_500).collect {
                if (isFirebaseSignedIn()) accountCloudSyncScheduler.requestImmediate()
            }
        }
        appScope.launch {
            kotlinx.coroutines.delay(DEFERRED_STARTUP_MS)
            kotlinx.coroutines.withTimeoutOrNull(REVEAL_WAIT_MAX_MS) { startup.revealed.first { it } }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                launch { runCatching { userPlaylistRepository.moveLikedEpisodes() } }
                launch {
                    runCatching {
                        userPlaylistRepository.restoreEpisodeIds(id.my.aurely.shared.library.PodcastPlaylistStore(keyValueStore).read())
                    }
                }
                launch { runCatching { syncScheduler.apply(syncPrefsStore.read()) } }
                runCatching { podcastUpdateScheduler.apply() }
                runCatching { updateCheckScheduler.apply() }
                launch { runCatching { podcastAutoUpdater.updateAll() } }
                runCatching { lyricIndexScheduler.apply() }
            }
        }
        appScope.launch { runMonthlyDiscovery() }
        appScope.launch {
            kotlinx.coroutines.delay(SHARE_SWEEP_DELAY_MS)
            val lastSynced = mutableMapOf<String, String>()
            var previousIds: Set<String>? = null
            userPlaylistRepository.playlistsShared
                .debounce(700)
                .collect { playlists ->
                    val ids = playlists.map { it.id }.toSet()
                    if (previousIds != ids) {
                        shareService.sweepOrphans(ids)
                        previousIds = ids
                    }
                    for (playlist in playlists) {
                        val record = shareService.recordFor(playlist.id) ?: continue
                        if (record.pulled) continue
                        val prepared = prepareForShare(playlist.name, playlist.tracks)
                        if (prepared == null) {
                            shareService.revoke(record.code)
                            lastSynced.remove(playlist.id)
                            continue
                        }
                        val snapshot = prepared.playlist.toString()
                        if (lastSynced[playlist.id] == snapshot) continue
                        when (shareService.update(record.code, prepared.playlist)) {
                            is Outcome.Ok -> lastSynced[playlist.id] = snapshot
                            is Outcome.Err -> Unit
                        }
                    }
                }
        }
    }

    private suspend fun runMonthlyDiscovery() {
        try {
            kotlinx.coroutines.delay(MONTHLY_DISCOVERY_DELAY_MS)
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
                    nameFor = { year, month ->
                        val label = monthName.format(java.util.GregorianCalendar(year, month - 1, 1).time).replaceFirstChar { it.uppercase() }
                        getString(R.string.recap_discover_playlist_name, label)
                    },
                ).run(log, System.currentTimeMillis()) { t -> zone.getOffset(t).toLong() }
        } catch (c: kotlinx.coroutines.CancellationException) {
            throw c
        } catch (_: Exception) {
        }
    }

    private companion object {
        const val DEFERRED_STARTUP_MS = 4_500L

        const val SPLASH_WAIT_MAX_MS = 10_000L

        const val CONFIG_LOAD_MAX_MS = 8_000L

        const val SESSION_AUTOSAVE_MS = 15_000L

        const val REVEAL_WAIT_MAX_MS = 20_000L
        const val MONTHLY_DISCOVERY_DELAY_MS = 15_000L
        const val SHARE_SWEEP_DELAY_MS = 20_000L
        const val CRASH_REPORT_FILE = "last-crash.txt"
    }
}
