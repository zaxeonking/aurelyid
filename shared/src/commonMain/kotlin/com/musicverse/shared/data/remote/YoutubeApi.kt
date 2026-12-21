package com.musicverse.shared.data.remote

import com.musicverse.shared.search.CatalogItem
import com.musicverse.shared.search.CatalogKind
import com.musicverse.shared.data.dto.parseYoutubeCatalog
import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.result.flatMap
import com.musicverse.shared.core.result.map
import com.musicverse.shared.data.dto.YoutubeHitDto
import com.musicverse.shared.data.dto.YoutubeLyricsTextDto
import com.musicverse.shared.data.dto.YoutubePodcastEpisodeDto
import com.musicverse.shared.data.dto.YoutubePodcastEpisodeHitDto
import com.musicverse.shared.data.dto.YoutubePodcastShowDto
import com.musicverse.shared.data.dto.YoutubeStreamDto
import com.musicverse.shared.data.dto.parseJsonText
import com.musicverse.shared.data.dto.parseYoutubeLyricsBrowseId
import com.musicverse.shared.data.dto.parseYoutubeMusicHits
import com.musicverse.shared.data.dto.parseYoutubePlainLyrics
import com.musicverse.shared.data.dto.parseYoutubePodcastEpisodeHits
import com.musicverse.shared.data.dto.parseYoutubePodcastEpisodes
import com.musicverse.shared.data.dto.parseYoutubeContinuationToken
import com.musicverse.shared.data.dto.parseYoutubePodcastShows
import com.musicverse.shared.data.dto.YoutubeVideoStreamDto
import com.musicverse.shared.data.dto.parseYoutubePlayerStreams
import com.musicverse.shared.data.dto.parseYoutubePlayerVideoStreams
import com.musicverse.shared.data.dto.parseYoutubeTimedLyricsToLrc
import com.musicverse.shared.data.dto.parseYoutubeVideoHits
import com.musicverse.shared.data.dto.parseYoutubeVisitorData
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** Host publik YouTube (kelas B, D9-1 b): konstanta di kode (D9-4 a). KUNCI-nya tidak: lihat [ApiEndpoints]. */
internal const val YOUTUBE_MUSIC_ORIGIN = "https://music.youtube.com"
internal const val YOUTUBE_ORIGIN = "https://www.youtube.com"

/**
 * Batas waktu bawaan satu permintaan. Legacy `defaultPluginTimeoutMs()` = 16/10/8 dtk menurut kualitas jaringan
 * (`getNetworkTier`: poor/medium/good) dan tingkat awal "medium" = 10 dtk. Klien menerima `timeoutMs` per panggilan;
 * pemilihan menurut kualitas jaringan = orkestrator (Fase 18).
 */
const val YOUTUBE_DEFAULT_TIMEOUT_MS = 10_000L

/** Batas waktu SATU permintaan lirik YouTube Music (legacy `BUDGET_MS`); anggaran total 7 dtk = Fase 17. */
const val YOUTUBE_LYRICS_TIMEOUT_MS = 7_000L

private const val WEB_REMIX_VERSION = "1.20260222.01.00"
private const val WEB_VERSION = "2.20260222.01.00"
private const val WEB_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
        "Chrome/129.0.0.0 Safari/537.36"

/** Filter "Songs" YouTube Music dan "Videos" YouTube (sudah dikodekan, persis legacy). */
/** Halaman paling banyak per acara (halaman pertama + lanjutan). */
private const val MAX_PODCAST_PAGES = 40

private const val SONGS_PARAMS = "EgWKAQIIAWoMEA4QChADEAQQCRAF"
private const val VIDEOS_PARAMS = "EgIQAQ%3D%3D"

/** Filter "Podcasts" YouTube Music (sama dengan `SearchFilter.PODCAST` di Metrolist). */
private const val PODCASTS_PARAMS = "EgWKAQJQAWoKEAkQChAFEAMQBA%3D%3D"

/** Filter "Episodes" YouTube Music (sama dengan `SearchFilter.EPISODE` di Metrolist). */
private const val PODCAST_EPISODES_PARAMS = "EgWKAQJIAWoKEAkQChAFEAMQBA%3D%3D"

private const val PLAYER_URL = "$YOUTUBE_ORIGIN/youtubei/v1/player?prettyPrint=false"
private const val VISITOR_URL = "$YOUTUBE_ORIGIN/sw.js_data"
private const val VISITOR_USER_AGENT = "com.google.android.youtube/20.10.38 (Linux; U; ANDROID 11)"

private const val ANDROID_MUSIC_VERSION = "7.21.50"
private const val ANDROID_MUSIC_USER_AGENT =
    "com.google.android.apps.youtube.music/$ANDROID_MUSIC_VERSION (Linux; U; Android 11) gzip"

private val JSON_ACCEPT = mapOf("Accept" to "application/json")

private fun webRemixContext(): JsonObject =
    buildJsonObject {
        putJsonObject("client") {
            put("clientName", "WEB_REMIX")
            put("clientVersion", WEB_REMIX_VERSION)
            put("hl", "en")
            put("gl", "US")
        }
    }

private val YTM_WEB_HEADERS = mapOf("Origin" to YOUTUBE_MUSIC_ORIGIN, "User-Agent" to WEB_USER_AGENT)

/**
 * Klien HTTP `youtubei` (YouTube Music dan YouTube): pencarian lagu/video, pengambilan stream per klien, `visitorData`,
 * dan lirik tab YouTube Music. Padanan `plugins/ytmusic.ts`, `plugins/ytvideo.ts`, dan bagian jaringan
 * `plugins/ytLyrics.ts`. Mengembalikan data MENTAH ([YoutubeHitDto], [YoutubeStreamDto], teks LRC/biasa); SELURUH
 * keputusan di atasnya = Fase 17/18: pemilihan hit/pencocokan, rotasi klien (`getStreams`), memori klien ditolak
 * (`markClientRejected`), cache `visitorData`, pilihan manual (`getManualPin`), anggaran lirik 7 dtk, `parseLrc`.
 *
 * Aturan galat (N1, `ApiHttp`): jaringan/waktu habis = `Network`, non-2xx = `BadResponse("http_<n>")`, badan bukan
 * JSON = `BadResponse("not_json")`, status player selain OK = `BadResponse("player_<STATUS>")`. Kunci kosong =
 * `Unsupported` tanpa permintaan. Kunci hanya ada di URL permintaan; tidak pernah masuk galat atau log.
 */
/** Batas waktu uji URL video ([YoutubeApi.probeStatus]). */
private const val PROBE_TIMEOUT_MS = 6_000L

class YoutubeApi(
    private val http: ApiHttp,
    private val endpoints: ApiEndpoints,
    private val defaultTimeoutMs: Long = YOUTUBE_DEFAULT_TIMEOUT_MS,
) {
    /**
     * Pencarian filter "Songs" YouTube Music (WEB_REMIX); paling banyak 8 hit. Judul kosong TIDAK dijaga di sini
     * (legacy juga tidak; pemanggil yang menjaga).
     */
    suspend fun searchSongs(
        query: String,
        timeoutMs: Long = defaultTimeoutMs,
    ): AppResult<List<YoutubeHitDto>> {
        val key = endpoints.youtubeMusicKey() ?: return Outcome.Err(MvError.Unsupported)
        val body =
            buildJsonObject {
                put("context", webRemixContext())
                put("query", query)
                put("params", SONGS_PARAMS)
            }
        val url = "$YOUTUBE_MUSIC_ORIGIN/youtubei/v1/search?key=$key&prettyPrint=false"
        return http
            .postJson(url, body.toString(), timeoutMs, YTM_WEB_HEADERS)
            .flatMap { parseJsonText(it) }
            .map { parseYoutubeMusicHits(it) }
    }

    /** Pencarian filter Video/Album/Artis untuk tab Cari. */
    suspend fun searchCatalog(query: String, kind: CatalogKind): AppResult<List<CatalogItem>> {
        val key = endpoints.youtubeMusicKey() ?: return Outcome.Err(MvError.Unsupported)
        val body =
            buildJsonObject {
                put("context", webRemixContext())
                put("query", query)
                put("params", kind.params)
            }
        val url = "$YOUTUBE_MUSIC_ORIGIN/youtubei/v1/search?key=$key&prettyPrint=false"
        return http
            .postJson(url, body.toString(), defaultTimeoutMs, YTM_WEB_HEADERS)
            .flatMap { parseJsonText(it) }
            .map { parseYoutubeCatalog(it, kind) }
    }

    /** Pencarian filter "Podcasts" YouTube Music (WEB_REMIX): daftar acara podcast (browseId `MPSP...`). */
    suspend fun searchPodcasts(
        query: String,
        timeoutMs: Long = defaultTimeoutMs,
    ): AppResult<List<YoutubePodcastShowDto>> {
        val key = endpoints.youtubeMusicKey() ?: return Outcome.Err(MvError.Unsupported)
        val body =
            buildJsonObject {
                put("context", webRemixContext())
                put("query", query)
                put("params", PODCASTS_PARAMS)
            }
        val url = "$YOUTUBE_MUSIC_ORIGIN/youtubei/v1/search?key=$key&prettyPrint=false"
        return http
            .postJson(url, body.toString(), timeoutMs, YTM_WEB_HEADERS)
            .flatMap { parseJsonText(it) }
            .map { parseYoutubePodcastShows(it) }
    }

    /** Pencarian filter "Episodes" YouTube Music (WEB_REMIX): episode podcast yang cocok, bisa langsung diputar. */
    suspend fun searchPodcastEpisodes(
        query: String,
        timeoutMs: Long = defaultTimeoutMs,
    ): AppResult<List<YoutubePodcastEpisodeHitDto>> {
        val key = endpoints.youtubeMusicKey() ?: return Outcome.Err(MvError.Unsupported)
        val body =
            buildJsonObject {
                put("context", webRemixContext())
                put("query", query)
                put("params", PODCAST_EPISODES_PARAMS)
            }
        val url = "$YOUTUBE_MUSIC_ORIGIN/youtubei/v1/search?key=$key&prettyPrint=false"
        return http
            .postJson(url, body.toString(), timeoutMs, YTM_WEB_HEADERS)
            .flatMap { parseJsonText(it) }
            .map { parseYoutubePodcastEpisodeHits(it) }
    }

    /**
     * Halaman acara podcast (`browse` WEB_REMIX, tanpa login): episode terbaru di depan. Halaman pertama hanya memuat
     * sekitar 20 episode, jadi halaman berikutnya diambil lewat token lanjutan ([MAX_PODCAST_PAGES] halaman paling
     * banyak). Galat di halaman lanjutan tidak menggagalkan: episode yang sudah terkumpul tetap dikembalikan.
     */
    suspend fun podcastEpisodes(
        browseId: String,
        timeoutMs: Long = defaultTimeoutMs,
    ): AppResult<List<YoutubePodcastEpisodeDto>> {
        val key = endpoints.youtubeMusicKey() ?: return Outcome.Err(MvError.Unsupported)
        val url = "$YOUTUBE_MUSIC_ORIGIN/youtubei/v1/browse?key=$key&prettyPrint=false"
        val first =
            buildJsonObject {
                put("context", webRemixContext())
                put("browseId", browseId)
            }
        var page: JsonElement? =
            when (val r = http.postJson(url, first.toString(), timeoutMs, YTM_WEB_HEADERS).flatMap { parseJsonText(it) }) {
                is Outcome.Ok -> r.value
                is Outcome.Err -> return r
            }
        val all = LinkedHashMap<String, YoutubePodcastEpisodeDto>()
        for (e in parseYoutubePodcastEpisodes(page)) all.putIfAbsent(e.videoId, e)
        var pages = 1
        while (pages++ < MAX_PODCAST_PAGES) {
            val token = parseYoutubeContinuationToken(page) ?: break
            val body = buildJsonObject { put("context", webRemixContext()) }
            val next =
                when (val r =
                    http
                        .postJson("$url&ctoken=$token&continuation=$token&type=next", body.toString(), timeoutMs, YTM_WEB_HEADERS)
                        .flatMap { parseJsonText(it) }) {
                    is Outcome.Ok -> r.value
                    is Outcome.Err -> break
                }
            val before = all.size
            for (e in parseYoutubePodcastEpisodes(next)) all.putIfAbsent(e.videoId, e)
            if (all.size == before) break // halaman tanpa episode baru: berhenti (cegah putaran token yang sama)
            page = next
        }
        return Outcome.Ok(all.values.toList())
    }

    /** Pencarian filter "Videos" YouTube (klien WEB); cadangan bila YouTube Music tidak punya lagunya. Maks. 8 hit. */
    suspend fun searchVideos(
        query: String,
        timeoutMs: Long = defaultTimeoutMs,
    ): AppResult<List<YoutubeHitDto>> {
        val key = endpoints.youtubeMusicKey() ?: return Outcome.Err(MvError.Unsupported)
        val body =
            buildJsonObject {
                putJsonObject("context") {
                    putJsonObject("client") {
                        put("clientName", "WEB")
                        put("clientVersion", WEB_VERSION)
                        put("hl", "en")
                        put("gl", "US")
                    }
                }
                put("query", query)
                put("params", VIDEOS_PARAMS)
            }
        val headers =
            mapOf("User-Agent" to WEB_USER_AGENT, "Origin" to YOUTUBE_ORIGIN, "Referer" to "$YOUTUBE_ORIGIN/")
        return http
            .postJson("$YOUTUBE_ORIGIN/youtubei/v1/search?alt=json&key=$key", body.toString(), timeoutMs, headers)
            .flatMap { parseJsonText(it) }
            .map { parseYoutubeVideoHits(it) }
    }

    /**
     * SATU percobaan `player` dengan [client] (padanan `playerStreams`). [visitorData] (bila tidak kosong) dikirim di
     * badan dan `X-Goog-Visitor-Id`. Hasil: stream audio berurutan (MP4/AAC dahulu, bitrate turun). `Ok(kosong)` =
     * tidak ada stream audio langsung: orkestrator beralih ke klien berikutnya, seperti legacy. Tidak butuh kunci.
     */
    suspend fun playerStreams(
        client: YoutubePlayerClient,
        videoId: String,
        visitorData: String?,
        timeoutMs: Long = defaultTimeoutMs,
    ): AppResult<List<YoutubeStreamDto>> =
        playerResponse(client, videoId, visitorData, timeoutMs)
            .flatMap { parseYoutubePlayerStreams(it, client.userAgent) }

    /**
     * Uji cepat apakah server video (googlevideo) mau melayani [url] untuk klien ber-[userAgent]: GET `Range: bytes=0-1`.
     * Hasil: kode HTTP (200/206 = boleh, 401/403/410 = ditolak) atau null bila tak bisa bertanya (jaringan). Hanya dua byte
     * yang diunduh. URL/header tidak pernah masuk log.
     */
    suspend fun probeStatus(
        url: String,
        userAgent: String,
        timeoutMs: Long = PROBE_TIMEOUT_MS,
    ): Int? =
        when (val r = http.getBytes(url, timeoutMs, mapOf("User-Agent" to userAgent, "Accept" to "*/*", "Range" to "bytes=0-1"))) {
            is Outcome.Ok -> 200
            is Outcome.Err -> (r.error as? MvError.BadResponse)?.detail?.removePrefix("http_")?.toIntOrNull()
        }

    /** Seperti [playerStreams] tetapi stream VIDEO (`video/mp4`) untuk mode Video pemutar (diputar tanpa suara). */
    suspend fun playerVideoStreams(
        client: YoutubePlayerClient,
        videoId: String,
        visitorData: String?,
        timeoutMs: Long = defaultTimeoutMs,
    ): AppResult<List<YoutubeVideoStreamDto>> =
        playerResponse(client, videoId, visitorData, timeoutMs)
            .flatMap { parseYoutubePlayerVideoStreams(it, client.userAgent) }

    internal suspend fun playerResponse(
        client: YoutubePlayerClient,
        videoId: String,
        visitorData: String?,
        timeoutMs: Long = defaultTimeoutMs,
    ): AppResult<kotlinx.serialization.json.JsonElement> {
        val visitor = visitorData?.takeIf { it.isNotEmpty() }
        val body =
            buildJsonObject {
                putJsonObject("context") {
                    putJsonObject("client") {
                        put("clientName", client.name)
                        put("clientVersion", client.version)
                        put("userAgent", client.userAgent)
                        put("hl", "en")
                        put("gl", "US")
                        put("utcOffsetMinutes", 0)
                        for ((name, value) in client.context) put(name, value)
                        if (visitor != null) put("visitorData", visitor)
                    }
                }
                put("videoId", videoId)
                putJsonObject("playbackContext") {
                    putJsonObject("contentPlaybackContext") { put("html5Preference", "HTML5_PREF_WANTS") }
                }
                put("contentCheckOk", true)
                put("racyCheckOk", true)
            }
        val headers =
            buildMap {
                put("User-Agent", client.userAgent)
                put("X-YouTube-Client-Name", client.id)
                put("X-YouTube-Client-Version", client.version)
                if (visitor != null) put("X-Goog-Visitor-Id", visitor)
            }
        return http
            .postJson(PLAYER_URL, body.toString(), timeoutMs, headers)
            .flatMap { parseJsonText(it) }
    }

    /**
     * Padanan `fetchVisitor`: `visitorData` anonim dari `sw.js_data`. `Ok(null)` bila badan tidak terbaca (legacy
     * menelan semuanya: tanpa `visitorData` masih bisa dicoba); galat jaringan/HTTP dikembalikan, orkestrator boleh
     * mengabaikannya. Penyimpanan di antara sesi (legacy `localStorage`) = Fase 18.
     */
    suspend fun visitorData(timeoutMs: Long = defaultTimeoutMs): AppResult<String?> =
        http
            .getText(
                VISITOR_URL,
                timeoutMs,
                mapOf("Accept" to "application/json", "User-Agent" to VISITOR_USER_AGENT),
            ).map { parseYoutubeVisitorData(it) }

    /**
     * Langkah 2 lirik (`next`): `browseId` tab lirik (`MPLYt...`) untuk [videoId]. `Ok(null)` = lagu ini tidak punya
     * lirik di YouTube Music. Batas waktu [YOUTUBE_LYRICS_TIMEOUT_MS].
     */
    suspend fun lyricsBrowseId(
        videoId: String,
        timeoutMs: Long = YOUTUBE_LYRICS_TIMEOUT_MS,
    ): AppResult<String?> {
        val key = endpoints.youtubeMusicKey() ?: return Outcome.Err(MvError.Unsupported)
        val body =
            buildJsonObject {
                put("context", webRemixContext())
                put("videoId", videoId)
                put("isAudioOnly", true)
            }
        val url = "$YOUTUBE_MUSIC_ORIGIN/youtubei/v1/next?key=$key&prettyPrint=false"
        return http
            .postJson(url, body.toString(), timeoutMs, YTM_WEB_HEADERS)
            .flatMap { parseJsonText(it) }
            .map { parseYoutubeLyricsBrowseId(it) }
    }

    /**
     * Langkah 3 lirik: `browse` klien ANDROID_MUSIC (bertanda waktu -> teks LRC) dan klien web (lirik biasa) diminta
     * BERSAMAAN (aturan `allSettled` legacy). Satu yang gagal = bagiannya `null`; KEDUANYA gagal = galat permintaan
     * bertanda waktu (legacy: `null`, tanpa galat; orkestrator boleh memperlakukannya sama). Keduanya `null` pada
     * hasil sukses = tidak ada lirik. Pemilihan bertanda waktu lebih dahulu = pemanggil.
     */
    suspend fun lyricsText(
        browseId: String,
        timeoutMs: Long = YOUTUBE_LYRICS_TIMEOUT_MS,
    ): AppResult<YoutubeLyricsTextDto> {
        val key = endpoints.youtubeMusicKey() ?: return Outcome.Err(MvError.Unsupported)
        val url = "$YOUTUBE_MUSIC_ORIGIN/youtubei/v1/browse?key=$key&prettyPrint=false"
        val timedBody =
            buildJsonObject {
                putJsonObject("context") {
                    putJsonObject("client") {
                        put("clientName", "ANDROID_MUSIC")
                        put("clientVersion", ANDROID_MUSIC_VERSION)
                        put("hl", "en")
                        put("gl", "US")
                        put("osName", "Android")
                        put("osVersion", "11")
                    }
                }
                put("browseId", browseId)
            }
        val timedHeaders =
            mapOf(
                "User-Agent" to ANDROID_MUSIC_USER_AGENT,
                "X-YouTube-Client-Name" to "21",
                "X-YouTube-Client-Version" to ANDROID_MUSIC_VERSION,
            )
        val plainBody =
            buildJsonObject {
                put("context", webRemixContext())
                put("browseId", browseId)
            }
        val (timed, plain) =
            coroutineScope {
                val timedCall = async { http.postJson(url, timedBody.toString(), timeoutMs, timedHeaders) }
                val plainCall = async { http.postJson(url, plainBody.toString(), timeoutMs, YTM_WEB_HEADERS) }
                timedCall.await() to plainCall.await()
            }
        if (timed is Outcome.Err && plain is Outcome.Err) return timed
        val synced = (timed as? Outcome.Ok)?.let { parsedOrNull(it.value, ::parseYoutubeTimedLyricsToLrc) }
        val plainText = (plain as? Outcome.Ok)?.let { parsedOrNull(it.value, ::parseYoutubePlainLyrics) }
        return Outcome.Ok(YoutubeLyricsTextDto(synced = synced, plain = plainText))
    }

    private fun parsedOrNull(
        text: String,
        parse: (JsonElement?) -> String?,
    ): String? =
        when (val json = parseJsonText(text)) {
            is Outcome.Ok -> parse(json.value)
            is Outcome.Err -> null
        }
}
