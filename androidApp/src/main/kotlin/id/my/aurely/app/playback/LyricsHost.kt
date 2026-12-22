package id.my.aurely.app.playback

import id.my.aurely.shared.core.result.getOrNull
import id.my.aurely.shared.core.network.AssumeOnline
import id.my.aurely.shared.core.time.Clock
import id.my.aurely.shared.data.remote.LyricsApi
import id.my.aurely.shared.data.remote.LyricsApiRecordSource
import id.my.aurely.shared.data.remote.TrackIsrcResolver
import id.my.aurely.shared.data.remote.WordLyricsApi
import id.my.aurely.shared.data.remote.WordLyricsApiRemote
import id.my.aurely.shared.data.remote.YoutubeApi
import id.my.aurely.shared.data.remote.YoutubeMusicLyricsSource
import id.my.aurely.shared.data.storage.KeyValueStore
import id.my.aurely.shared.data.storage.KvLyricSettings
import id.my.aurely.shared.domain.lyrics.LyricSourceId
import id.my.aurely.shared.domain.lyrics.LyricsFetcher
import id.my.aurely.shared.domain.lyrics.LyricsLoader
import id.my.aurely.shared.domain.lyrics.LyricsState
import id.my.aurely.shared.domain.lyrics.NoOfflineLyrics
import id.my.aurely.shared.domain.lyrics.OfflineLyricsStore
import id.my.aurely.shared.domain.source.ManualPinLookup
import id.my.aurely.shared.domain.track.Track
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import id.my.aurely.shared.domain.lyrics.LyricLine
import id.my.aurely.shared.domain.lyrics.LyricsResult

/**
 * Pemuat lirik untuk layar (Fase 23.5): menyambung `LyricsLoader` (17) ke sumber nyata. Lirik YouTube Music lewat
 * [YoutubeMusicLyricsSource] (pencarian video + pin manual + tab lirik); gagal = "tidak ada", prioritas turun.
 * Lirik offline unduhan = [offline] (berkas `download/lyrics/<kunci>.json`); cache persisten masih kosong.
 */
data class LyricsTranslationProgress(val active: Boolean = false, val completed: Int = 0, val total: Int = 0)

class LyricsHost(
    store: KeyValueStore,
    clock: Clock,
    lyricsApi: LyricsApi,
    wordApi: WordLyricsApi,
    youtubeApi: YoutubeApi,
    pins: ManualPinLookup,
    private val translationEngine: id.my.aurely.shared.domain.lyrics.modules.LyricsTranslationEngine,
    offline: OfflineLyricsStore = NoOfflineLyrics,
    /** Provider lirik per kata dari daftar Mochy (SimpMusic, Kugou); `null` = dimatikan. */
    mochyApi: id.my.aurely.shared.data.remote.MochyLyricsApi? = null,
    extraApi: id.my.aurely.shared.data.remote.ExtraLyricsApi? = null,
    apiHttp: id.my.aurely.shared.data.remote.ApiHttp,
    lrcRedApi: id.my.aurely.shared.data.remote.LrcRedApi? = null,
    /** Lirik dari tag berkas lagu lokal (ID3, FLAC, Ogg, M4A); bawaan mati. */
    embedded: id.my.aurely.shared.domain.lyrics.embedded.EmbeddedLyricsSource =
        id.my.aurely.shared.domain.lyrics.embedded.NoEmbeddedLyrics,
) {
    val settings = KvLyricSettings(store, clock)
    private val _translatedLines = MutableStateFlow<Map<String, List<LyricLine>>>(emptyMap())
    val translatedLines: StateFlow<Map<String, List<LyricLine>>> = _translatedLines.asStateFlow()
    private val _translationProgress = MutableStateFlow(LyricsTranslationProgress())
    val translationProgress: StateFlow<LyricsTranslationProgress> = _translationProgress.asStateFlow()
    private var activeTranslationJob: Job? = null

    /** Terjemahan berjalan di lingkup milik host, jadi tetap lanjut setelah sheet terjemahan ditutup. */
    private val translationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _translationError = MutableStateFlow<String?>(null)

    /** Alasan terjemahan terakhir gagal (null = tidak ada galat). */
    val translationError: StateFlow<String?> = _translationError.asStateFlow()
    private val translatedSignatures = HashMap<String, String>()

    /** Pilihan (bahasa, mode, mesin) yang menghasilkan terjemahan lagu ini; null bila belum diterjemahkan. */
    fun translatedSignature(track: Track): String? = synchronized(translatedSignatures) { translatedSignatures[track.id.value] }

    /** Meluncurkan terjemahan di latar; yang sedang berjalan dibatalkan lebih dulu. Galat masuk ke [translationError]. */
    fun startTranslation(
        track: Track,
        sourceLanguage: String,
        targetLanguage: String,
        mode: String,
        config: LyricsTranslationConfig,
    ) {
        activeTranslationJob?.cancel()
        _translationError.value = null
        translationScope.launch {
            try {
                val ok = translate(track, sourceLanguage, targetLanguage, mode, config)
                if (!ok) _translationError.value = "no new result. Check the lyrics or your connection."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _translationError.value = error.message ?: "unknown error"
            }
        }
    }

    /** Fetches/uses persistent cached output or generates the selected mode for timed lyrics. */
    suspend fun translate(
        track: Track,
        sourceLanguage: String = "auto",
        targetLanguage: String = "id",
        mode: String = "meaning",
        config: LyricsTranslationConfig = LyricsTranslationConfig(engine = ENGINE_GOOGLE),
    ): Boolean {
        val self = currentCoroutineContext()[Job]
        activeTranslationJob = self
        _translationProgress.value = LyricsTranslationProgress(active = true)
        try {
            val loaded = state(track).first { it is LyricsState.Ready || it is LyricsState.Error }
            val synced = (loaded as? LyricsState.Ready)?.result as? LyricsResult.Synced ?: return false
            val engine = translationEngine as? GoogleEndpointLyricsTranslationEngine
            val translated = if (engine != null) {
                engine.translateLines(synced.lines, targetLanguage, sourceLanguage, mode, config) { done, total ->
                    _translationProgress.value = LyricsTranslationProgress(true, done, total)
                }
            } else if (mode == "meaning") {
                synced.lines.map { line ->
                    val value = if (line.translation.isNullOrBlank()) translationEngine.translate(line.text, targetLanguage) else line.translation
                    line.copy(translation = value ?: line.translation)
                }
            } else synced.lines
            val changed = translated.indices.any { index -> translated[index].translation != synced.lines[index].translation }
            if (changed) {
                synchronized(translatedSignatures) {
                    translatedSignatures[track.id.value] = translationSignature(sourceLanguage, targetLanguage, mode, config)
                }
                _translatedLines.value = _translatedLines.value + (track.id.value to translated)
            }
            return changed
        } catch (cancelled: CancellationException) {
            throw cancelled
        } finally {
            // Hanya pekerjaan yang masih terdaftar yang mereset status, supaya terjemahan baru tidak tertimpa yang lama.
            if (activeTranslationJob === self) {
                activeTranslationJob = null
                _translationProgress.value = LyricsTranslationProgress()
            }
        }
    }

    /** Stop only the translation coroutine. Automatic lyric romanization and its visibility preference are independent and untouched. */
    fun cancelTranslation() {
        activeTranslationJob?.cancel()
        activeTranslationJob = null
        _translationProgress.value = LyricsTranslationProgress()
    }

    /** Menghapus cache terjemahan yang disimpan oleh mesin Google di perangkat. */
    fun clearTranslationCache() {
        (translationEngine as? GoogleEndpointLyricsTranslationEngine)?.clearCache()
    }

    /** Menyembunyikan hasil terjemahan lagu aktif tanpa menghapus cache. */
    fun hideTranslation(track: Track) {
        _translatedLines.value = _translatedLines.value - track.id.value
        synchronized(translatedSignatures) { translatedSignatures.remove(track.id.value) }
        _translationError.value = null
    }

    companion object {
        /** Sidik pilihan terjemahan; berubah bila bahasa, mode, atau mesin berubah. */
        fun translationSignature(source: String, target: String, mode: String, config: LyricsTranslationConfig): String =
            "$source|$target|$mode|${config.cacheSalt}|${config.usesAi}"
    }
    /** Dipakai juga oleh unduhan (lirik disimpan bersama lagu). */
    val fetcher =
        LyricsFetcher(
            records = LyricsApiRecordSource(lyricsApi),
            yt = YoutubeMusicLyricsSource(youtubeApi, pins),
            word =
                WordLyricsApiRemote(
                    wordApi,
                    mochyApi,
                    extraApi,
                    lrcRedApi,
                    id.my.aurely.shared.data.remote.YoutubeCaptionsApi(youtubeApi, apiHttp),
                ),
            isrc = TrackIsrcResolver(),
            settings = settings,
        )
    /** Indeks pencarian lirik (fitur baru): diisi tiap lirik yang tampil/diprefetch. */
    val index = id.my.aurely.shared.domain.lyrics.LyricSearchIndex(store)
    val loader = LyricsLoader(fetcher, settings, AssumeOnline, clock, offline = offline, index = index, embedded = embedded)
    private val retries = MutableSharedFlow<Unit>(extraBufferCapacity = 4)

    fun state(track: Track?): Flow<LyricsState> = loader.state(track, enabled = true, retry = retries)

    fun retry() {
        retries.tryEmit(Unit)
    }

    suspend fun pin(track: Track): LyricSourceId? = settings.sourcePin(track)

    /** Coba satu sumber tanpa mengubah pilihan tersimpan (badge di menu Sumber lirik); null = gagal. */
    suspend fun check(
        track: Track,
        source: LyricSourceId,
    ): id.my.aurely.shared.domain.lyrics.LyricsResult? =
        fetcher
            .fetchLyrics(track, id.my.aurely.shared.domain.lyrics.LyricSourceSelection.Only(source))
            .getOrNull()

    /** Menu Sumber lirik: sumber baru dicari ulang (salinan offline dilewati sekali). */
    suspend fun choose(
        track: Track,
        source: LyricSourceId?,
    ) {
        if (pin(track) == source) return
        loader.markSourceChange(track)
        settings.setSourcePin(track, source)
    }
}
