package com.musicverse.shared.search

import com.musicverse.shared.core.coroutines.launchGuarded
import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.log.Logger
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.result.map
import com.musicverse.shared.core.text.normalizeSearchText
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.data.dto.YoutubePodcastEpisodeHitDto
import com.musicverse.shared.data.remote.YoutubeApi
import com.musicverse.shared.data.storage.KeyValueStore
import com.musicverse.shared.domain.source.ManualPick
import com.musicverse.shared.domain.source.SourceHit
import com.musicverse.shared.domain.source.toWanted
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import com.musicverse.shared.library.ManualPinStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Satu acara podcast hasil cari. [id] = browseId YouTube Music (`MPSP...`). */
data class PodcastShow(
    val id: String,
    val title: String,
    val author: String,
    val coverUrl: String?,
)

enum class PodcastPhase { Idle, Searching, List, Loading, Episodes, Error }

/**
 * Status pil Podcast di Jelajah: kata kunci -> daftar acara -> episode satu acara. [episodeHits] = episode yang
 * judulnya cocok dengan kata kunci (bagian "Episode" di bawah daftar acara); terpisah dari [phase], jadi
 * gagal/kosong tidak mengganggu daftar acara.
 */
data class PodcastSearchState(
    val submitted: String = "",
    val phase: PodcastPhase = PodcastPhase.Idle,
    val shows: List<PodcastShow> = emptyList(),
    val episodeHits: List<Track> = emptyList(),
    val selected: PodcastShow? = null,
    val episodes: List<Track> = emptyList(),
    /** Acara yang terakhir dibuka (terbaru di depan, maks. [MAX_RECENT_PODCASTS]); tampil di keadaan awal seperti "Terakhir dibuka" artis. */
    val recent: List<PodcastShow> = emptyList(),
)

/** Batas tunggu daftar acara sebelum [PodcastSearchRunner.openByName] menyerah (daftar hasil tetap tampil). */
private const val OPEN_BY_NAME_WAIT_MS = 8_000L

/** Paling banyak acara di "Terakhir dibuka". */
const val MAX_RECENT_PODCASTS = 8

/** [show] ke depan daftar [recent] (tanpa kembar menurut id), dipotong [MAX_RECENT_PODCASTS]. */
fun recentPodcastsWith(
    show: PodcastShow,
    recent: List<PodcastShow>,
): List<PodcastShow> = (listOf(show) + recent.filter { it.id != show.id }).take(MAX_RECENT_PODCASTS)

/** Kunci penyimpanan "Terakhir dibuka" podcast: `[{id,title,author,cover}]`, maks. [MAX_RECENT_PODCASTS]. */
const val PODCAST_RECENT_KEY = "mv:podcastRecent:v1"

class PodcastRecentStore(
    private val store: KeyValueStore,
) {
    suspend fun read(): List<PodcastShow> = parse(store.get(PODCAST_RECENT_KEY))

    suspend fun write(list: List<PodcastShow>) {
        val json =
            buildJsonArray {
                list.forEach { p ->
                    add(
                        buildJsonObject {
                            put("id", p.id)
                            put("title", p.title)
                            put("author", p.author)
                            put("cover", p.coverUrl ?: "")
                        },
                    )
                }
            }
        store.set(PODCAST_RECENT_KEY, json.toString())
    }

    companion object {
        /** Bukan array = kosong; elemen tanpa `id`/`title` teks dilewati; `author`/`cover` bukan teks = kosong. */
        fun parse(raw: String?): List<PodcastShow> {
            if (raw == null) return emptyList()
            val array =
                try {
                    Json.parseToJsonElement(raw) as? JsonArray
                } catch (_: Exception) {
                    null
                } ?: return emptyList()
            val out = ArrayList<PodcastShow>()
            for (item in array) {
                val o = item as? JsonObject ?: continue
                val id = (o["id"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: continue
                val title = (o["title"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: continue
                val author = (o["author"] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
                val cover = (o["cover"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.ifEmpty { null }
                out += PodcastShow(id, title, author, cover)
                if (out.size >= MAX_RECENT_PODCASTS) break
            }
            return out
        }
    }
}

/** Awalan id lagu untuk episode podcast; sisanya = id video YouTube. */
const val PODCAST_TRACK_PREFIX = "ytpod:"

/**
 * Penanda episode yang hanya ada di Apple Podcasts: id lagu `ytpod:apple.<id>`. Tetap berawalan [PODCAST_TRACK_PREFIX]
 * supaya semua tempat yang mengenali episode podcast tidak berubah, tetapi BUKAN id video YouTube.
 */
const val PODCAST_APPLE_ID_MARK = "apple."

/** Id video YouTube episode; null bila bukan episode podcast atau episode itu hanya ada di Apple ([PODCAST_APPLE_ID_MARK]). */
fun Track.podcastVideoId(): String? =
    id.value
        .takeIf { it.startsWith(PODCAST_TRACK_PREFIX) }
        ?.removePrefix(PODCAST_TRACK_PREFIX)
        ?.takeUnless { it.startsWith(PODCAST_APPLE_ID_MARK) }

/** Paling banyak episode hasil cari yang ditampilkan di bawah daftar acara. */
const val PODCAST_EPISODE_HIT_LIMIT = 10

/**
 * Urutan hasil acara yang mengutamakan kecocokan: (1) judul acara mengandung kata kunci, (2) nama pembuat
 * ([PodcastShow.author]) mengandung kata kunci, (3) sisanya. Stabil: urutan YouTube dipertahankan di dalam tiap
 * kelompok. Pencocokan lewat [normalizeSearchText] (huruf kecil, aksen diabaikan) + "mengandung"; kata kunci
 * kosong = urutan tidak diubah.
 */
fun rankPodcastShows(
    query: String,
    shows: List<PodcastShow>,
): List<PodcastShow> {
    val needle = normalizeSearchText(query)
    if (needle.isEmpty()) return shows
    val byTitle = mutableListOf<PodcastShow>()
    val byAuthor = mutableListOf<PodcastShow>()
    val rest = mutableListOf<PodcastShow>()
    for (show in shows) {
        when {
            normalizeSearchText(show.title).contains(needle) -> byTitle += show
            normalizeSearchText(show.author).contains(needle) -> byAuthor += show
            else -> rest += show
        }
    }
    return byTitle + byAuthor + rest
}

/** Episode hasil cari menjadi lagu `ytpod:<videoId>`; nama acara (bisa kosong) dipakai sebagai artis/album. */
internal fun YoutubePodcastEpisodeHitDto.toTrack(): Track =
    Track(
        id = TrackId("$PODCAST_TRACK_PREFIX$videoId"),
        title = title,
        artistText = showName,
        album = showName,
        durationSeconds = durationSec?.toInt(),
        coverUrl = cover.ifEmpty { null },
        externalUrl = "https://music.youtube.com/watch?v=$videoId",
        isrc = null,
    )

/** Permintaan jaringan pil Podcast. Antarmuka kecil supaya pelari bisa dites tanpa jaringan. */
interface PodcastSearchSource {
    suspend fun searchShows(query: String): AppResult<List<PodcastShow>>

    /** Episode yang judulnya cocok dengan [query] (filter "Episodes"); id lagu = `ytpod:<videoId>`. */
    suspend fun searchEpisodes(query: String): AppResult<List<Track>>

    suspend fun episodes(show: PodcastShow): AppResult<List<Track>>
}

/** Sumber produksi: filter "Podcasts" YouTube Music (logika yang sama dengan Metrolist). */
class YoutubePodcastSearchSource(
    private val api: YoutubeApi,
) : PodcastSearchSource {
    override suspend fun searchShows(query: String): AppResult<List<PodcastShow>> =
        api.searchPodcasts(query).map { hits ->
            hits.map { PodcastShow(it.browseId, it.title, it.author, it.cover.ifEmpty { null }) }
        }

    override suspend fun searchEpisodes(query: String): AppResult<List<Track>> =
        api.searchPodcastEpisodes(query).map { hits -> hits.map { it.toTrack() } }

    override suspend fun episodes(show: PodcastShow): AppResult<List<Track>> =
        api.podcastEpisodes(show.id).map { eps ->
            eps.map { e ->
                Track(
                    id = TrackId("$PODCAST_TRACK_PREFIX${e.videoId}"),
                    title = e.title,
                    artistText = show.title,
                    album = show.title,
                    durationSeconds = e.durationSec?.toInt(),
                    coverUrl = e.cover.ifEmpty { null } ?: show.coverUrl,
                    externalUrl = "https://music.youtube.com/watch?v=${e.videoId}",
                    isrc = null,
                )
            }
        }
}

/**
 * Pelari pil Podcast, pola sama dengan [ArtistSearchRunner]: pembatalan = `Job.cancel` + penghitung generasi,
 * cache 30 menit. Daftar acara dan episode hasil cari diminta TERPISAH: episode gagal/kosong tidak menggagalkan
 * acara. [pins] dipakai supaya episode yang diketuk memutar VIDEO-nya persis (bukan hasil tebakan judul).
 */
class PodcastSearchRunner(
    private val scope: CoroutineScope,
    private val source: PodcastSearchSource,
    private val pins: ManualPinStore,
    clock: Clock,
    private val logger: Logger,
    /** Penyimpanan "Terakhir dibuka"; null = tidak disimpan (tes). */
    private val recentStore: PodcastRecentStore? = null,
) {
    private val mutable = MutableStateFlow(PodcastSearchState())
    private val recentLock = Mutex()
    val state: StateFlow<PodcastSearchState> = mutable.asStateFlow()

    private val showsCache = TtlCache<List<PodcastShow>>(clock)
    private val episodesCache = TtlCache<List<Track>>(clock)
    private val hitsCache = TtlCache<List<Track>>(clock)
    private var searchJob: Job? = null
    private var hitsJob: Job? = null
    private var episodesJob: Job? = null
    private var searchGen = 0
    private var episodesGen = 0

    fun search(query: String) {
        episodesGen++
        episodesJob?.cancel()
        episodesJob = null
        searchGen++
        searchJob?.cancel()
        hitsJob?.cancel()
        hitsJob = null
        val key = normalizeSearchText(query)
        val cached = showsCache.get(key)
        val cachedHits = hitsCache.get(key)
        mutable.update {
            it.copy(
                submitted = query,
                phase = if (cached != null) PodcastPhase.List else PodcastPhase.Searching,
                shows = cached.orEmpty(),
                episodeHits = cachedHits.orEmpty(),
                selected = null,
                episodes = emptyList(),
            )
        }
        val gen = searchGen
        if (cachedHits == null) searchEpisodeHits(query, key, gen)
        if (cached != null) return
        searchJob =
            scope.launchGuarded(logger, onError = { if (gen == searchGen) fail() }) {
                when (val r = source.searchShows(query)) {
                    is Outcome.Ok -> {
                        if (gen != searchGen) return@launchGuarded
                        // Urut dulu (judul -> pembuat -> sisanya), baru disimpan: cache pun sudah berurutan.
                        val ranked = rankPodcastShows(query, r.value)
                        if (ranked.isNotEmpty()) showsCache.put(key, ranked)
                        mutable.update { it.copy(shows = ranked, phase = PodcastPhase.List) }
                    }
                    is Outcome.Err -> if (gen == searchGen && r.error != MvError.Cancelled) fail()
                }
            }
    }

    /**
     * Beranda: ketuk podcast favorit. Cari acara bernama [name], lalu langsung buka yang judulnya sama (atau pembuatnya
     * sama, atau judulnya memuat nama itu). Tanpa kecocokan = daftar hasil cari biasa untuk nama itu.
     */
    fun openByName(name: String) {
        search(name)
        val key = normalizeSearchText(name)
        if (key.isEmpty()) return
        scope.launchGuarded(logger) {
            val ready =
                withTimeoutOrNull(OPEN_BY_NAME_WAIT_MS) {
                    state.first { it.submitted == name && (it.phase == PodcastPhase.List || it.phase == PodcastPhase.Error) }
                } ?: return@launchGuarded
            if (ready.phase != PodcastPhase.List || ready.selected != null) return@launchGuarded
            val show =
                ready.shows.firstOrNull { normalizeSearchText(it.title) == key }
                    ?: ready.shows.firstOrNull { normalizeSearchText(it.author) == key }
                    ?: ready.shows.firstOrNull { normalizeSearchText(it.title).contains(key) }
                    ?: return@launchGuarded
            // Pengguna sudah pindah (cari lain / buka acara lain) selama menunggu: jangan timpa.
            if (mutable.value.submitted == name && mutable.value.selected == null) open(show)
        }
    }

    /**
     * Episode yang judulnya cocok dengan kata kunci. Permintaan terpisah dari daftar acara: galat/pengecualian
     * hanya dicatat (daftar acara tetap tampil), dan hanya hasil sukses yang masuk cache (kosong pun, supaya tidak
     * diminta ulang).
     */
    private fun searchEpisodeHits(
        query: String,
        key: String,
        gen: Int,
    ) {
        hitsJob =
            scope.launchGuarded(logger) {
                when (val r = source.searchEpisodes(query)) {
                    is Outcome.Ok -> {
                        if (gen != searchGen) return@launchGuarded
                        val hits = r.value.take(PODCAST_EPISODE_HIT_LIMIT)
                        hitsCache.put(key, hits)
                        mutable.update { it.copy(episodeHits = hits) }
                    }
                    is Outcome.Err -> if (r.error != MvError.Cancelled) logger.warn("Podcast episode search failed")
                }
            }
    }

    /** Muat "Terakhir dibuka" dari penyimpanan (sekali saat layar Cari dibuka). Tidak menimpa bila sudah ada yang dibuka sesi ini. */
    fun loadRecent() {
        val store = recentStore ?: return
        scope.launchGuarded(logger) {
            val saved = store.read()
            mutable.update { if (it.recent.isEmpty()) it.copy(recent = saved) else it }
        }
    }

    fun clearRecent() {
        mutable.update { it.copy(recent = emptyList()) }
        persistRecent()
    }

    private fun persistRecent() {
        val store = recentStore ?: return
        scope.launchGuarded(logger) { recentLock.withLock { store.write(mutable.value.recent) } }
    }

    fun open(show: PodcastShow) {
        episodesGen++
        episodesJob?.cancel()
        val cached = episodesCache.get(show.id)
        mutable.update {
            it.copy(
                recent = recentPodcastsWith(show, it.recent),
                selected = show,
                episodes = cached.orEmpty(),
                phase = if (cached != null) PodcastPhase.Episodes else PodcastPhase.Loading,
            )
        }
        persistRecent()
        if (cached != null) return
        val gen = episodesGen
        episodesJob =
            scope.launchGuarded(logger, onError = { if (gen == episodesGen) fail() }) {
                when (val r = source.episodes(show)) {
                    is Outcome.Ok -> {
                        if (gen != episodesGen) return@launchGuarded
                        if (r.value.isNotEmpty()) episodesCache.put(show.id, r.value)
                        mutable.update { it.copy(episodes = r.value, phase = PodcastPhase.Episodes) }
                    }
                    is Outcome.Err -> if (gen == episodesGen && r.error != MvError.Cancelled) fail()
                }
            }
    }

    private fun fail() = mutable.update { it.copy(phase = PodcastPhase.Error) }

    /** Kembali dari episode ke daftar acara (atau kosong bila belum ada kata kunci). */
    fun back() {
        episodesGen++
        episodesJob?.cancel()
        episodesJob = null
        mutable.update {
            it.copy(
                selected = null,
                episodes = emptyList(),
                phase = if (it.submitted.isNotEmpty()) PodcastPhase.List else PodcastPhase.Idle,
            )
        }
    }

    fun retry() {
        val s = mutable.value
        val selected = s.selected
        if (selected != null) open(selected) else if (s.submitted.isNotEmpty()) search(s.submitted)
    }

    fun clear() {
        searchGen++
        episodesGen++
        searchJob?.cancel()
        hitsJob?.cancel()
        episodesJob?.cancel()
        searchJob = null
        hitsJob = null
        episodesJob = null
        // "Terakhir dibuka" tetap ada (bukan bagian dari pencarian yang dibersihkan).
        mutable.update { PodcastSearchState(recent = it.recent) }
    }

    /**
     * Pasang pilihan manual (judul+acara -> video episode) sebelum diputar, supaya pemutar memakai video episode itu
     * dan tidak mencari ulang lewat judul. Gagal menyimpan = diabaikan (pemutar jatuh ke pencarian biasa).
     */
    /** Video yang diketuk di hasil Cari: audionya harus dari video itu persis (bukan tebakan judul). Gagal = diabaikan. */
    suspend fun pinVideo(
        track: Track,
        videoId: String,
    ) {
        val hit = SourceHit(videoId, track.title, track.artistText, track.album, track.durationSeconds?.toDouble(), track.coverUrl.orEmpty())
        try {
            pins.pin(track.toWanted(), ManualPick("ytvideo", "YouTube", hit))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn("Video pin failed")
        }
    }

    suspend fun pinEpisodes(tracks: List<Track>) {
        for (t in tracks) {
            // Episode YouTube: pin ke video-nya. Episode khusus Apple (`ytpod:apple.<id>`): pin ke id Apple-nya, supaya
            // audio diambil LANGSUNG lewat id (bukan tebakan judul yang gagal bila judul/durasi beda dari YouTube Music).
            val videoId = t.podcastVideoId()
            val appleId = t.id.value.removePrefix(PODCAST_TRACK_PREFIX).takeIf { it.startsWith(PODCAST_APPLE_ID_MARK) }?.removePrefix(PODCAST_APPLE_ID_MARK)
            val pick =
                when {
                    videoId != null ->
                        ManualPick("ytmusic", "YouTube Music", SourceHit(videoId, t.title, t.artistText, t.album, t.durationSeconds?.toDouble(), t.coverUrl.orEmpty()))
                    !appleId.isNullOrBlank() ->
                        ManualPick("applepodcast", "Apple Podcasts", SourceHit(appleId, t.title, t.artistText, t.album, t.durationSeconds?.toDouble(), t.coverUrl.orEmpty()))
                    else -> continue
                }
            try {
                pins.pin(t.toWanted(), pick)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.warn("Podcast episode pin failed")
            }
        }
    }
}
