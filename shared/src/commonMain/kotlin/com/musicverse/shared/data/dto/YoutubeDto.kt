package com.musicverse.shared.data.dto

import com.musicverse.shared.search.CatalogItem
import com.musicverse.shared.search.CatalogKind
import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.text.collapseJsWhitespace
import com.musicverse.shared.core.text.trimJs
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlin.math.floor
import kotlin.math.max

/**
 * Satu hasil pencarian YouTube Music / YouTube (padanan `PluginTrackHit` di `plugins/types.ts`). BELUM `Track`:
 * pencocokan hit ke lagu pengguna = Fase 18.
 *
 * @property durationSec detik; `null` bila teks durasi tidak terbaca. Hit YouTube biasa tanpa durasi dibuang
 *   (siaran langsung), hit YouTube Music tanpa durasi tetap ada.
 * @property album `""` untuk hasil YouTube biasa.
 * @property cover URL gambar TERBESAR yang ditawarkan; `""` bila tidak ada.
 */
data class YoutubeHitDto(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationSec: Long?,
    val cover: String,
    /**
     * Jenis versi dari YouTube Music (`MUSIC_VIDEO_TYPE_ATV` = rekaman lagu resmi, `OMV` = video klip, `UGC` = unggahan
     * pengguna); null bila sumber tidak memberi tahu (mis. pencarian video biasa).
     */
    val videoType: String? = null,
)

/**
 * Satu stream audio dari `youtubei/v1/player` (padanan `StreamSource`). URL-nya SEMENTARA dan bisa dipakai
 * mengunduh: [toString] sengaja tidak memuatnya (tidak bocor lewat log atau pesan tes).
 *
 * @property bitrate bit/detik; 0 bila tidak diketahui.
 * @property userAgent `User-Agent` klien pemanggil yang diminta server video (legacy: `headers['User-Agent']`).
 * @property expiresAtMs epoch ms dari parameter `expire` di URL; `null` bila tidak ada atau tidak terbaca.
 * @property loudnessDb dB relatif acuan (positif = lebih keras); `null` bila tidak diketahui.
 */
data class YoutubeStreamDto(
    val url: String,
    val bitrate: Long,
    val mime: String,
    val userAgent: String,
    val expiresAtMs: Long?,
    val loudnessDb: Double?,
) {
    override fun toString(): String =
        "YoutubeStreamDto(bitrate=$bitrate, mime=$mime, expiresAtMs=$expiresAtMs, loudnessDb=$loudnessDb)"
}

/**
 * Satu stream VIDEO dari `youtubei/v1/player` untuk mode Video pemutar (sampul jadi video). Dipakai pemutar video
 * terpisah yang DIBISUKAN (suara tetap dari mesin audio), jadi video-saja (adaptive) maupun gabungan (muxed) sama-sama
 * boleh. [toString] sengaja tidak memuat URL.
 */
data class YoutubeVideoStreamDto(
    val url: String,
    val width: Int,
    val height: Int,
    val mime: String,
    val userAgent: String,
    val expiresAtMs: Long?,
    /**
     * Resolusi LEBIH KECIL dari video yang sama (tinggi menurun, satu per tinggi), tanpa [lowerSteps] sendiri. Dipakai
     * penurunan kualitas otomatis pemutar video (dekoder tak kuat / sering menyangga). Kosong = tak ada yang lebih kecil
     * (mis. berkas offline). Bawaan kosong, jadi pemanggil dan tes lama tetap valid.
     */
    val lowerSteps: List<YoutubeVideoStreamDto> = emptyList(),
) {
    override fun toString(): String = "YoutubeVideoStreamDto(${width}x$height, mime=$mime, expiresAtMs=$expiresAtMs)"
}

/** Resolusi terkecil yang masih layak dituju penurunan kualitas otomatis; gambar lebih kecil tak sepadan ditampilkan. */
const val VIDEO_STEP_DOWN_MIN_HEIGHT = 360

/**
 * Salinan stream ini dengan [YoutubeVideoStreamDto.lowerSteps] terisi dari [all] (hasil [parseYoutubePlayerVideoStreams]):
 * hanya yang lebih pendek dari ini dan tidak di bawah [VIDEO_STEP_DOWN_MIN_HEIGHT], tertinggi dahulu, satu per tinggi
 * (avc1 didahulukan pada tinggi sama).
 */
fun YoutubeVideoStreamDto.withLowerSteps(all: List<YoutubeVideoStreamDto>): YoutubeVideoStreamDto {
    val lower =
        all
            .filter { it.height < height && it.height >= VIDEO_STEP_DOWN_MIN_HEIGHT }
            .sortedWith(compareByDescending<YoutubeVideoStreamDto> { it.height }.thenByDescending { it.mime.contains("avc1") })
            .distinctBy { it.height }
            .map { it.copy(lowerSteps = emptyList()) }
    return copy(lowerSteps = lower)
}

/**
 * Lirik dari tab lirik YouTube Music (padanan `YtMusicLyrics` tanpa metadata video). [synced] = teks LRC
 * `[mm:ss.xx]baris` (sudah dibentuk `parseTimedLyricsToLrc`, BELUM diparse menjadi baris: itu Fase 17);
 * [plain] = lirik biasa. Keduanya `null` = tidak ada lirik.
 */
data class YoutubeLyricsTextDto(
    val synced: String?,
    val plain: String?,
)

/** Kode galat stabil untuk [MvError.BadResponse.detail] klien YouTube (tanpa pesan server, M3). */
object YoutubeParseError {
    /** Awalan; sisanya status `playabilityStatus.status` (mis. `player_LOGIN_REQUIRED`) atau `player_unknown`. */
    const val PLAYER_PREFIX = "player_"
    const val PLAYER_UNKNOWN = "player_unknown"
}

private fun JsonElement?.path(vararg keys: String): JsonElement? {
    var node: JsonElement? = this
    for (key in keys) node = node.asObjectOrNull()?.get(key)
    return node
}

/** Padanan `a ?? b` JS: dipakai hanya bila `null`/`undefined`, string kosong dan nilai salah tipe TETAP menang. */
private fun JsonElement?.orElse(other: () -> JsonElement?): JsonElement? =
    if (this == null || this is JsonNull) other() else this

private fun JsonElement?.at(index: Int): JsonElement? = (this as? JsonArray)?.getOrNull(index)

/**
 * Padanan `Number(x)` JS untuk nilai JSON: tidak ada = NaN (`undefined`), `null` = 0, angka apa adanya,
 * boolean 1/0, string = `Number(string)` (kosong = 0; desimal/eksponen/`Infinity` dikenali, heksadesimal TIDAK),
 * objek/array = NaN (di JS array kecil bisa jadi angka; tidak terjadi pada respons YouTube **[I]**).
 */
internal fun JsonElement?.jsNumber(): Double {
    if (this == null) return Double.NaN
    if (this is JsonNull) return 0.0
    val primitive = this as? JsonPrimitive ?: return Double.NaN
    if (!primitive.isString) {
        primitive.booleanOrNull?.let { return if (it) 1.0 else 0.0 }
        return primitive.content.toDoubleOrNull() ?: Double.NaN
    }
    val text = primitive.content.trimJs()
    return when {
        text.isEmpty() -> 0.0
        text == "Infinity" || text == "+Infinity" -> Double.POSITIVE_INFINITY
        text == "-Infinity" -> Double.NEGATIVE_INFINITY
        NUMBER_TEXT.matches(text) -> text.toDoubleOrNull() ?: Double.NaN
        else -> Double.NaN
    }
}

private val NUMBER_TEXT = Regex("[+-]?(\\d+\\.?\\d*|\\.\\d+)([eE][+-]?\\d+)?")

private fun Double.isFiniteNumber(): Boolean = !isNaN() && !isInfinite()

private val CLOCK = Regex("(?:(\\d+):)?(\\d{1,2}):(\\d{2})")

/** Padanan `parseClock`: `m:ss`, `mm:ss`, atau `h:mm:ss` (setelah `trim()`); selain itu `null`. */
internal fun parseClockSeconds(text: String): Long? {
    val match = CLOCK.matchEntire(text.trimJs()) ?: return null
    val hoursText = match.groupValues[1]
    val hours = if (hoursText.isEmpty()) 0L else hoursText.toLongOrNull() ?: return null
    val minutes = match.groupValues[2].toLong()
    val seconds = match.groupValues[3].toLong()
    return hours * 3600 + minutes * 60 + seconds
}

/** Padanan `collectItems`/`collectVideos`: cari [key] di mana pun; yang "truthy" diambil dan TIDAK ditelusuri lagi. */
private fun collectRenderers(
    node: JsonElement?,
    key: String,
    out: MutableList<JsonElement>,
) {
    when (node) {
        is JsonArray -> for (child in node) collectRenderers(child, key, out)
        is JsonObject -> {
            val renderer = node[key]
            if (renderer != null && renderer.isJsTruthy()) {
                out.add(renderer)
            } else {
                for (child in node.values) collectRenderers(child, key, out)
            }
        }
        else -> Unit
    }
}

private const val MAX_HITS = 8

/** Teks semua `runs[].text` digabung (legacy `joinRuns`); `text` bukan string/angka dihitung kosong. */
private fun joinRuns(runs: JsonElement?): String =
    (runs as? JsonArray).orEmpty().joinToString("") { run -> run.asObjectOrNull()?.get("text").idTextOrNull() ?: "" }

private fun lastThumbnailUrl(thumbnails: JsonElement?): String =
    ((thumbnails as? JsonArray)?.lastOrNull()).asObjectOrNull()?.get("url").stringOrNull() ?: ""

private fun musicHit(renderer: JsonElement): YoutubeHitDto? {
    val r = renderer.asObjectOrNull() ?: return null
    val id =
        r.path("playlistItemData", "videoId").orElse {
            r.path(
                "overlay",
                "musicItemThumbnailOverlayRenderer",
                "content",
                "musicPlayButtonRenderer",
                "playNavigationEndpoint",
                "watchEndpoint",
                "videoId",
            )
        }.stringOrNull()
    if (id.isNullOrEmpty()) return null
    val columns = r["flexColumns"]
    val title =
        joinRuns(columns.at(0).path("musicResponsiveListItemFlexColumnRenderer", "text", "runs")).trimJs()
    if (title.isEmpty()) return null
    val segments =
        joinRuns(columns.at(1).path("musicResponsiveListItemFlexColumnRenderer", "text", "runs"))
            .split(" • ")
            .map { it.trimJs() }
            .filter { it.isNotEmpty() }
            .toMutableList()
    val durationSec = segments.lastOrNull()?.let { parseClockSeconds(it) }
    if (durationSec != null) segments.removeAt(segments.lastIndex)
    if (segments.firstOrNull() == "Song" || segments.firstOrNull() == "Video") segments.removeAt(0)
    val videoType =
        r.path(
            "overlay",
            "musicItemThumbnailOverlayRenderer",
            "content",
            "musicPlayButtonRenderer",
            "playNavigationEndpoint",
            "watchEndpoint",
            "watchEndpointMusicSupportedConfigs",
            "watchEndpointMusicConfig",
            "musicVideoType",
        ).stringOrNull()?.takeIf { it.isNotEmpty() }
    return YoutubeHitDto(
        id = id,
        title = title,
        artist = segments.getOrNull(0) ?: "",
        album = segments.getOrNull(1) ?: "",
        durationSec = durationSec,
        cover = lastThumbnailUrl(r.path("thumbnail", "musicThumbnailRenderer", "thumbnail", "thumbnails")),
        videoType = videoType,
    )
}

/**
 * Padanan `search` + `toHit` di `plugins/ytmusic.ts` (filter "Songs", WEB_REMIX). Bentuk JSON YouTube berubah-ubah,
 * jadi `musicResponsiveListItemRenderer` dicari di mana pun dan dibaca defensif. Hit tanpa `videoId` string tak
 * kosong atau tanpa judul dibuang; paling banyak 8. Awalan "Song"/"Video" pada baris kedua dibuang; segmen
 * terakhir yang berbentuk jam dibaca sebagai durasi.
 */
fun parseYoutubeMusicHits(body: JsonElement?): List<YoutubeHitDto> {
    val renderers = mutableListOf<JsonElement>()
    collectRenderers(body, "musicResponsiveListItemRenderer", renderers)
    return renderers.mapNotNull { musicHit(it) }.take(MAX_HITS)
}

/** Padanan `textOf` di `ytvideo.ts`: `simpleText` string, atau `runs` digabung; selain itu `""`. */
private fun textOf(node: JsonElement?): String {
    val obj = node.asObjectOrNull() ?: return ""
    obj["simpleText"].stringOrNull()?.let { return it }
    val runs = obj["runs"] as? JsonArray ?: return ""
    return runs.joinToString("") { run -> run.asObjectOrNull()?.get("text").idTextOrNull() ?: "" }
}

private const val JS_SPACE =
    "[\\t\\n\\u000B\\u000C\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF]"
private val TOPIC_SUFFIX = Regex("$JS_SPACE+-$JS_SPACE+Topic\\z", RegexOption.IGNORE_CASE)
private val VEVO_SUFFIX = Regex("VEVO\\z", RegexOption.IGNORE_CASE)

/** Padanan `cleanChannel`: buang akhiran " - Topic" lalu "VEVO" (tak peka huruf), lalu `trim()`. */
private fun cleanChannel(name: String): String =
    name.replace(TOPIC_SUFFIX, "").replace(VEVO_SUFFIX, "").trimJs()

private fun videoHit(renderer: JsonElement): YoutubeHitDto? {
    val r = renderer.asObjectOrNull() ?: return null
    val id = r["videoId"].stringOrNull()
    if (id.isNullOrEmpty()) return null
    val title = textOf(r["title"]).trimJs()
    if (title.isEmpty()) return null
    // Siaran langsung / premiere tanpa durasi bukan lagu.
    val durationSec = parseClockSeconds(textOf(r["lengthText"])) ?: return null
    val owner = textOf(r["ownerText"]).ifEmpty { textOf(r["shortBylineText"]) }
    return YoutubeHitDto(
        id = id,
        title = title,
        artist = cleanChannel(owner),
        album = "",
        durationSec = durationSec,
        cover = lastThumbnailUrl(r.path("thumbnail", "thumbnails")),
    )
}

/**
 * Padanan `search` + `toHit` di `plugins/ytvideo.ts` (filter "Videos", klien WEB). `videoRenderer` dicari di mana
 * pun; hit tanpa `videoId`, judul, atau durasi terbaca dibuang; paling banyak 8. Nama kanal dibersihkan dari
 * " - Topic" dan "VEVO".
 */
fun parseYoutubeVideoHits(body: JsonElement?): List<YoutubeHitDto> {
    val renderers = mutableListOf<JsonElement>()
    collectRenderers(body, "videoRenderer", renderers)
    return renderers.mapNotNull { videoHit(it) }.take(MAX_HITS)
}

private fun expireOf(url: String): Long? {
    if (!URL_WITH_SCHEME.containsMatchIn(url)) return null
    val query = url.substringBefore('#').substringAfter('?', "")
    if (query.isEmpty()) return null
    val raw =
        query.split('&').firstNotNullOfOrNull { pair ->
            if (pair.substringBefore('=') == "expire") pair.substringAfter('=', "") else null
        } ?: return null
    if (!DIGITS.matches(raw)) return null
    val seconds = raw.toDoubleOrNull() ?: return null
    return if (seconds > 0.0 && seconds.isFiniteNumber()) (seconds * 1000).toLong() else null
}

private val URL_WITH_SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*://")
private val DIGITS = Regex("[0-9]+")

/**
 * Padanan `playerStreams` (setelah respons diterima) di `plugins/ytmusic.ts`.
 *
 * - `playabilityStatus.status` selain `"OK"` (juga bila hilang) = `BadResponse("player_<STATUS>")`; teks `reason`
 *   dari server sengaja dibuang (bisa memuat data akun/wilayah). Status yang bukan huruf besar/garis bawah
 *   (maks. 40) menjadi `player_unknown`.
 * - Hanya format `audio/...` dengan `url` langsung (tanpa `signatureCipher`); `adaptiveFormats` dahulu, lalu `formats`.
 * - Urutan: MP4/AAC dahulu (seek paling andal), lalu bitrate tertinggi; yang sama tetap berurutan (sort stabil).
 * - `loudnessDb`: `playerConfig.audioConfig.loudnessDb` bila berhingga, kalau tidak `loudnessDb` format itu.
 *
 * Daftar kosong dengan status OK dikembalikan apa adanya (`Ok(emptyList())`): legacy menganggapnya gagal dan
 * beralih ke klien berikutnya; keputusan itu milik orkestrator (Fase 18).
 */
fun parseYoutubePlayerStreams(
    body: JsonElement?,
    userAgent: String,
): Outcome<List<YoutubeStreamDto>, MvError.BadResponse> {
    val status = body.path("playabilityStatus", "status").stringOrNull()
    if (status != "OK") {
        val known = status != null && STATUS_TEXT.matches(status)
        val detail = if (known) YoutubeParseError.PLAYER_PREFIX + status else YoutubeParseError.PLAYER_UNKNOWN
        return Outcome.Err(MvError.BadResponse(detail))
    }
    val streamingData = body.path("streamingData")
    val adaptive = streamingData.path("adaptiveFormats") as? JsonArray
    val muxed = streamingData.path("formats") as? JsonArray
    val formats = adaptive.orEmpty() + muxed.orEmpty()
    val configLoud = body.path("playerConfig", "audioConfig", "loudnessDb").jsNumber()
    val streams =
        formats.mapNotNull { format ->
            val f = format.asObjectOrNull() ?: return@mapNotNull null
            val mime = f["mimeType"].idTextOrNull() ?: ""
            val url = f["url"].stringOrNull()
            // Hanya audio dengan URL langsung (tanpa signatureCipher).
            if (!mime.startsWith("audio/") || url == null) return@mapNotNull null
            val formatLoud = f["loudnessDb"].jsNumber()
            val bitrate = f["bitrate"].jsNumber()
            YoutubeStreamDto(
                url = url,
                bitrate = if (bitrate.isFiniteNumber() && bitrate != 0.0) bitrate.toLong() else 0L,
                mime = mime,
                userAgent = userAgent,
                expiresAtMs = expireOf(url),
                loudnessDb =
                    when {
                        configLoud.isFiniteNumber() -> configLoud
                        formatLoud.isFiniteNumber() -> formatLoud
                        else -> null
                    },
            )
        }
    // MP4/AAC dulu (seek paling andal di WebView), lalu bitrate tertinggi.
    return Outcome.Ok(
        streams.sortedWith(
            compareByDescending<YoutubeStreamDto> { it.mime.contains("mp4") }.thenByDescending { it.bitrate },
        ),
    )
}

/** Tinggi video maksimum yang dipilih untuk sampul-video (hemat data seluler; tampil di kotak sampul, bukan layar penuh). */
const val VIDEO_COVER_MAX_HEIGHT = 480

/**
 * Stream video dari respons `player` (parser kembar [parseYoutubePlayerStreams], tetapi mengambil `video/mp4`).
 *
 * - Status selain `OK` = `BadResponse("player_<STATUS>")`, aturan yang sama dengan parser audio.
 * - Hanya `video/mp4` dengan `url` langsung (tanpa `signatureCipher`); `adaptiveFormats` + `formats`.
 * - Urutan: tinggi <= [VIDEO_COVER_MAX_HEIGHT] dahulu (tertinggi di antaranya), baru yang lebih tinggi (terendah dahulu);
 *   codec avc1 didahulukan pada tinggi sama (paling luas didukung dekoder perangkat).
 */
fun parseYoutubePlayerVideoStreams(
    body: JsonElement?,
    userAgent: String,
): Outcome<List<YoutubeVideoStreamDto>, MvError.BadResponse> {
    val status = body.path("playabilityStatus", "status").stringOrNull()
    if (status != "OK") {
        val known = status != null && STATUS_TEXT.matches(status)
        val detail = if (known) YoutubeParseError.PLAYER_PREFIX + status else YoutubeParseError.PLAYER_UNKNOWN
        return Outcome.Err(MvError.BadResponse(detail))
    }
    val streamingData = body.path("streamingData")
    val formats =
        (streamingData.path("adaptiveFormats") as? JsonArray).orEmpty() + (streamingData.path("formats") as? JsonArray).orEmpty()
    val streams =
        formats.mapNotNull { format ->
            val f = format.asObjectOrNull() ?: return@mapNotNull null
            val mime = f["mimeType"].idTextOrNull() ?: ""
            val url = f["url"].stringOrNull()
            if (!mime.startsWith("video/mp4") || url == null) return@mapNotNull null
            val height = f["height"].jsNumber().takeIf { it.isFiniteNumber() }?.toInt() ?: return@mapNotNull null
            val width = f["width"].jsNumber().takeIf { it.isFiniteNumber() }?.toInt() ?: return@mapNotNull null
            if (width <= 0 || height <= 0) return@mapNotNull null
            YoutubeVideoStreamDto(url, width, height, mime, userAgent, expireOf(url))
        }
    // Kunci: yang muat batas = -tinggi (tertinggi dahulu); yang lebih tinggi = setelahnya, terendah dahulu.
    val ordered =
        streams.sortedWith(
            compareBy<YoutubeVideoStreamDto> { if (it.height <= VIDEO_COVER_MAX_HEIGHT) -it.height else 100_000 + it.height }
                .thenByDescending { it.mime.contains("avc1") },
        )
    return Outcome.Ok(ordered)
}

private val STATUS_TEXT = Regex("[A-Z_]{1,40}")

/**
 * Padanan `fetchVisitor` (setelah teks diterima): buang awalan pelindung `)]}'`, parse JSON, ambil `[0][2][0][0][13]`.
 * `null` bila bukan JSON atau nilainya bukan string tak kosong (legacy menelan semuanya: tanpa `visitorData` masih
 * bisa dicoba).
 */
fun parseYoutubeVisitorData(text: String): String? {
    var body = text
    if (body.startsWith(")]}'")) body = body.substring(4).trimJs()
    val element =
        when (val parsed = parseJsonText(body)) {
            is Outcome.Ok -> parsed.value
            is Outcome.Err -> return null
        }
    return element.at(0).at(2).at(0).at(0).at(13).stringOrNull()?.takeIf { it.isNotEmpty() }
}

private val BROWSE_ID = Regex("\"browseId\":\"(MPLYt[^\"]+)\"")

/**
 * Padanan `parseLyricsBrowseId`: `browseId` tab lirik (awalan `MPLYt`) dari respons `next`, dicari lewat teks JSON
 * kompak (sama dengan `JSON.stringify` legacy). `null` = lagu ini tidak punya lirik di YouTube Music.
 */
fun parseYoutubeLyricsBrowseId(next: JsonElement?): String? =
    next?.let { BROWSE_ID.find(it.toString())?.groupValues?.get(1) }

private const val MAX_DEPTH = 40

/**
 * Padanan `findKey`: nilai pertama [key] di pohon JSON (depth-first, urutan kunci), maksimal kedalaman 40. `null`
 * = tidak ditemukan (`undefined`); nilai JSON `null` TETAP dianggap ditemukan ([JsonNull]), seperti legacy.
 */
private fun findKey(
    node: JsonElement?,
    key: String,
    depth: Int = 0,
): JsonElement? {
    if (depth > MAX_DEPTH) return null
    when (node) {
        is JsonArray ->
            for (child in node) {
                findKey(child, key, depth + 1)?.let { return it }
            }
        is JsonObject -> {
            node[key]?.let { return it }
            for (child in node.values) {
                findKey(child, key, depth + 1)?.let { return it }
            }
        }
        else -> Unit
    }
    return null
}

/**
 * Padanan `parsePlainLyrics`: `musicDescriptionShelfRenderer.description.runs` digabung; kosong setelah `trim()` =
 * `null`; `\r\n` menjadi `\n`.
 */
fun parseYoutubePlainLyrics(browse: JsonElement?): String? {
    val shelf = findKey(browse, "musicDescriptionShelfRenderer")
    val runs = shelf.path("description", "runs") as? JsonArray ?: return null
    val text = runs.joinToString("") { run -> run.asObjectOrNull()?.get("text").stringOrNull() ?: "" }
    return if (text.trimJs().isEmpty()) null else text.replace("\r\n", "\n").trimJs()
}

private const val MANTISSA_BITS = 52
private const val EXPONENT_BIAS = 1075
private const val MAX_SHIFT = 62

/**
 * Padanan `Number.prototype.toFixed(2)` untuk 0 <= [x] < 2^10 berhingga. JS membulatkan NILAI BINER PERSIS dari
 * [x] (pada nilai tepat di tengah dipilih yang lebih besar), jadi `floor(x * 100 + 0.5)` SALAH: perkalian itu
 * sendiri membulatkan (48,815 menjadi `48,82` padahal JS menulis `48,81`). Di sini mantisa dan eksponen Double
 * dihitung dengan bilangan bulat; hasil identik dengan Node pada 5.500 baris uji (`09` §4i).
 */
private fun toFixed2(x: Double): String {
    val bits = x.toRawBits()
    val rawExponent = ((bits ushr MANTISSA_BITS) and 0x7FF).toInt()
    val fraction = bits and ((1L shl MANTISSA_BITS) - 1)
    val mantissa = if (rawExponent == 0) fraction else fraction or (1L shl MANTISSA_BITS)
    val shift = EXPONENT_BIAS - maxOf(rawExponent, 1)
    val scaled = mantissa * 100
    val hundredths =
        when {
            mantissa == 0L -> 0L
            shift <= 0 -> scaled shl -shift
            shift > MAX_SHIFT -> 0L
            else -> (scaled + (1L shl (shift - 1))) ushr shift
        }
    return "${hundredths / 100}.${(hundredths % 100).toString().padStart(2, '0')}"
}

private fun lrcStamp(ms: Double): String {
    val total = max(0.0, ms) / 1000
    val minutes = floor(total / 60)
    val seconds = total - minutes * 60
    return "[${minutes.toLong().toString().padStart(2, '0')}:${toFixed2(seconds).padStart(5, '0')}]"
}

private const val MIN_TIMED_LINES = 3

/**
 * Padanan `parseTimedLyricsToLrc`: `timedLyricsData` (klien ANDROID_MUSIC) menjadi teks `[mm:ss.xx]baris`. Baris
 * tanpa `lyricLine` string atau tanpa `cueRange.startTimeMilliseconds` berhingga dilewati (string numerik seperti
 * `"1230"` diterima, `null` dihitung 0 seperti `Number(null)`); spasi dalam baris dipadatkan. Kurang dari 3 baris =
 * `null` (satu-dua baris biasanya hanya judul). Menit tidak dibatasi 59 dan detik yang dibulatkan ke 60,00 tidak
 * dikoreksi: sama dengan legacy.
 */
fun parseYoutubeTimedLyricsToLrc(browse: JsonElement?): String? {
    val data = findKey(browse, "timedLyricsData") as? JsonArray ?: return null
    val rows = mutableListOf<String>()
    for (raw in data) {
        val item = raw.asObjectOrNull() ?: continue
        val line = item["lyricLine"].stringOrNull()?.collapseJsWhitespace()?.trimJs() ?: continue
        val start = item["cueRange"].path("startTimeMilliseconds").jsNumber()
        if (!start.isFiniteNumber()) continue
        rows.add("${lrcStamp(start)}$line")
    }
    return if (rows.size >= MIN_TIMED_LINES) rows.joinToString("\n") else null
}

/** Satu acara podcast dari pencarian filter "Podcasts" YouTube Music. [browseId] selalu berawalan `MPSP`. */
data class YoutubePodcastShowDto(
    val browseId: String,
    val title: String,
    val author: String,
    val cover: String,
)

/** Satu episode di halaman acara podcast. [videoId] = id video YouTube yang bisa diputar. */
data class YoutubePodcastEpisodeDto(
    val videoId: String,
    val title: String,
    val durationSec: Long?,
    val cover: String,
)

private const val MAX_PODCAST_SHOWS = 20
/** Batas total episode satu acara (semua halaman digabung); acara panjang bisa ratusan episode. */
private const val MAX_PODCAST_EPISODES = 1500

private fun podcastBrowseId(r: JsonObject): String? =
    r.path("navigationEndpoint", "browseEndpoint", "browseId").stringOrNull()
        ?: r.path("title", "runs").at(0).path("navigationEndpoint", "browseEndpoint", "browseId").stringOrNull()
        ?: r
            .path("flexColumns")
            .at(0)
            .path("musicResponsiveListItemFlexColumnRenderer", "text", "runs")
            .at(0)
            .path("navigationEndpoint", "browseEndpoint", "browseId")
            .stringOrNull()

private fun rendererTitle(r: JsonObject): String =
    joinRuns(r.path("title", "runs")).ifBlank {
        joinRuns(r.path("flexColumns").at(0).path("musicResponsiveListItemFlexColumnRenderer", "text", "runs"))
    }.trimJs()

private fun rendererCover(r: JsonObject): String =
    lastThumbnailUrl(r.path("thumbnail", "musicThumbnailRenderer", "thumbnail", "thumbnails"))
        .ifEmpty { lastThumbnailUrl(r.path("thumbnailRenderer", "musicThumbnailRenderer", "thumbnail", "thumbnails")) }
        .ifEmpty { lastThumbnailUrl(r.path("thumbnail", "thumbnails")) }

private fun podcastShow(renderer: JsonElement): YoutubePodcastShowDto? {
    val r = renderer.asObjectOrNull() ?: return null
    val browseId = podcastBrowseId(r) ?: return null
    if (!browseId.startsWith("MPSP")) return null
    val title = rendererTitle(r)
    if (title.isEmpty()) return null
    val subtitle =
        joinRuns(r.path("subtitle", "runs")).ifBlank {
            joinRuns(r.path("flexColumns").at(1).path("musicResponsiveListItemFlexColumnRenderer", "text", "runs"))
        }
    val author =
        subtitle
            .split(" • ")
            .map { it.trimJs() }
            .firstOrNull { it.isNotEmpty() && !it.equals("Podcast", ignoreCase = true) && !it.equals("Show", ignoreCase = true) }
            ?: ""
    return YoutubePodcastShowDto(browseId, title, author, rendererCover(r))
}

/**
 * Hasil pencarian filter "Podcasts" (param sama dengan `SearchFilter.PODCAST` di Metrolist). Baris/kartu dicari di mana
 * pun (YouTube kadang membungkusnya di carousel/itemSection); hanya yang `browseId`-nya `MPSP...` dan berjudul dipakai.
 */
fun parseYoutubePodcastShows(body: JsonElement?): List<YoutubePodcastShowDto> {
    val renderers = mutableListOf<JsonElement>()
    collectRenderers(body, "musicResponsiveListItemRenderer", renderers)
    collectRenderers(body, "musicTwoRowItemRenderer", renderers)
    return renderers.mapNotNull { podcastShow(it) }.distinctBy { it.browseId }.take(MAX_PODCAST_SHOWS)
}

private fun firstVideoId(node: JsonElement?): String? =
    when (node) {
        is JsonObject -> {
            node["videoId"].stringOrNull()?.takeIf { it.isNotEmpty() }
                ?: node.values.firstNotNullOfOrNull { firstVideoId(it) }
        }
        is JsonArray -> node.firstNotNullOfOrNull { firstVideoId(it) }
        else -> null
    }

private val HUMAN_DURATION = Regex("(?:(\\d+)\\s*hr?s?)?\\s*(?:(\\d+)\\s*min?s?)?", RegexOption.IGNORE_CASE)

/** `55 min`, `1 hr 5 min`, `2 hr`; selain itu null. */
private fun parseHumanDurationSeconds(text: String): Long? {
    val t = text.trimJs()
    if (t.isEmpty() || !t.any { it.isDigit() }) return null
    val m = HUMAN_DURATION.matchEntire(t) ?: return null
    val h = m.groupValues[1].toLongOrNull() ?: 0L
    val min = m.groupValues[2].toLongOrNull() ?: 0L
    val total = h * 3600 + min * 60
    return if (total > 0) total else null
}

private fun collectTexts(
    node: JsonElement?,
    out: MutableList<String>,
) {
    when (node) {
        is JsonObject -> {
            node["text"].stringOrNull()?.let { out.add(it) }
            node["simpleText"].stringOrNull()?.let { out.add(it) }
            for (child in node.values) collectTexts(child, out)
        }
        is JsonArray -> for (child in node) collectTexts(child, out)
        else -> Unit
    }
}

private fun episodeDuration(r: JsonObject): Long? {
    val texts = mutableListOf<String>()
    collectTexts(r.path("fixedColumns"), texts)
    collectTexts(r.path("playbackProgress"), texts)
    collectTexts(r.path("subtitle"), texts)
    collectTexts(r.path("secondTitle"), texts)
    collectTexts(r.path("secondSubtitle"), texts)
    collectTexts(r.path("secondarySubtitle"), texts)
    for (t in texts) parseClockSeconds(t)?.let { return it }
    for (t in texts) parseHumanDurationSeconds(t)?.let { return it }
    return null
}

private fun podcastEpisode(renderer: JsonElement): YoutubePodcastEpisodeDto? {
    val r = renderer.asObjectOrNull() ?: return null
    val videoId = firstVideoId(r) ?: return null
    val title = rendererTitle(r)
    if (title.isEmpty()) return null
    return YoutubePodcastEpisodeDto(videoId, title, episodeDuration(r), rendererCover(r))
}

/** Episode di halaman acara (`browse` `MPSP...`): baris/kartu episode dicari di mana pun, id video dari `watchEndpoint`. */
fun parseYoutubePodcastEpisodes(body: JsonElement?): List<YoutubePodcastEpisodeDto> {
    val renderers = mutableListOf<JsonElement>()
    collectRenderers(body, "musicMultiRowListItemRenderer", renderers)
    collectRenderers(body, "musicResponsiveListItemRenderer", renderers)
    collectRenderers(body, "musicTwoRowItemRenderer", renderers)
    return renderers.mapNotNull { podcastEpisode(it) }.distinctBy { it.videoId }.take(MAX_PODCAST_EPISODES)
}

/**
 * Token halaman berikutnya (daftar episode acara): `nextContinuationData.continuation` atau `continuationCommand.token`.
 * null = tidak ada halaman lagi.
 */
fun parseYoutubeContinuationToken(body: JsonElement?): String? =
    findKey(body, "nextContinuationData").path("continuation").stringOrNull()?.takeIf { it.isNotEmpty() }
        ?: findKey(body, "continuationCommand").path("token").stringOrNull()?.takeIf { it.isNotEmpty() }

/**
 * Satu episode dari pencarian filter "Episodes" YouTube Music. [videoId] = id video YouTube yang bisa diputar;
 * [showName] = nama acara dari subtitle (kosong bila tidak terbaca).
 */
data class YoutubePodcastEpisodeHitDto(
    val videoId: String,
    val title: String,
    val durationSec: Long?,
    val cover: String,
    val showName: String,
)

private const val MAX_PODCAST_EPISODE_HITS = 20

/** Label jenis yang YouTube taruh di subtitle (bahasa `en`); bukan nama acara. */
private val EPISODE_SUBTITLE_LABELS = setOf("episode", "episodes", "podcast", "show")

private val EPISODE_DATE =
    Regex(
        "(?i)^(?:today|yesterday|just now|\\d+\\s+(?:second|minute|hour|day|week|month|year)s?\\s+ago|" +
            "(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\s+\\d{1,2}(?:,\\s*\\d{4})?|" +
            "\\d{1,2}[/-]\\d{1,2}[/-]\\d{2,4}|\\d{4})$",
    )

/**
 * Id video dari `watchEndpoint` (tombol putar baris); bila tidak ada, `videoId` pertama di mana pun (seperti
 * episode acara).
 */
private fun episodeVideoId(r: JsonObject): String? =
    findKey(r, "watchEndpoint").path("videoId").stringOrNull()?.takeIf { it.isNotEmpty() } ?: firstVideoId(r)

private fun episodeSubtitleRuns(r: JsonObject): JsonArray? =
    listOf(
        r.path("subtitle", "runs"),
        r.path("flexColumns").at(1).path("musicResponsiveListItemFlexColumnRenderer", "text", "runs"),
        r.path("secondTitle", "runs"),
        r.path("secondSubtitle", "runs"),
    ).firstNotNullOfOrNull { it as? JsonArray }

private fun isEpisodeNoise(text: String): Boolean =
    text.isEmpty() ||
        text == "•" ||
        text == "|" ||
        text.lowercase() in EPISODE_SUBTITLE_LABELS ||
        EPISODE_DATE.matches(text) ||
        parseClockSeconds(text) != null ||
        parseHumanDurationSeconds(text) != null

/**
 * Nama acara dari subtitle baris episode: tautan ke halaman acara (`browseId` `MPSP...`) paling dapat dipercaya; bila
 * tidak ada, potongan teks pertama yang bukan label ("Episode"), tanggal, atau durasi. Tidak terbaca = kosong.
 */
private fun episodeShowName(r: JsonObject): String {
    val runs = episodeSubtitleRuns(r)?.mapNotNull { it.asObjectOrNull() } ?: return ""
    val linked =
        runs
            .firstOrNull { run ->
                run.path("navigationEndpoint", "browseEndpoint", "browseId").stringOrNull()?.startsWith("MPSP") == true
            }?.get("text")
            .stringOrNull()
            ?.trimJs()
            ?.takeIf { it.isNotEmpty() }
    if (linked != null) return linked
    return runs.map { it["text"].stringOrNull()?.trimJs().orEmpty() }.firstOrNull { !isEpisodeNoise(it) } ?: ""
}

private fun podcastEpisodeHit(renderer: JsonElement): YoutubePodcastEpisodeHitDto? {
    val r = renderer.asObjectOrNull() ?: return null
    if (podcastBrowseId(r)?.startsWith("MPSP") == true) return null
    val videoId = episodeVideoId(r) ?: return null
    val title = rendererTitle(r)
    if (title.isEmpty()) return null
    return YoutubePodcastEpisodeHitDto(videoId, title, episodeDuration(r), rendererCover(r), episodeShowName(r))
}

/**
 * Hasil pencarian filter "Episodes" (param sama dengan `SearchFilter.EPISODE` di Metrolist). Baris dicari di mana pun
 * (pola sama dengan [parseYoutubePodcastEpisodes]); baris acara (`MPSP...`), tanpa video, atau tanpa judul dilewati.
 */
fun parseYoutubePodcastEpisodeHits(body: JsonElement?): List<YoutubePodcastEpisodeHitDto> {
    val renderers = mutableListOf<JsonElement>()
    collectRenderers(body, "musicMultiRowListItemRenderer", renderers)
    collectRenderers(body, "musicResponsiveListItemRenderer", renderers)
    return renderers.mapNotNull { podcastEpisodeHit(it) }.distinctBy { it.videoId }.take(MAX_PODCAST_EPISODE_HITS)
}

/** Baris hasil filter Video/Album/Artis: id = videoId (video) atau browseId (album, artis). */
fun parseYoutubeCatalog(body: JsonElement?, kind: CatalogKind): List<CatalogItem> {
    val renderers = mutableListOf<JsonElement>()
    collectRenderers(body, "musicResponsiveListItemRenderer", renderers)
    return renderers.mapNotNull { node ->
        val r = node.asObjectOrNull() ?: return@mapNotNull null
        val id =
            if (kind == CatalogKind.Video) {
                r.path("playlistItemData", "videoId").stringOrNull()
            } else {
                r.path("navigationEndpoint", "browseEndpoint", "browseId").stringOrNull()
            }
        val columns = (r["flexColumns"] as? JsonArray).orEmpty().map {
            textOf(it.asObjectOrNull()?.path("musicResponsiveListItemFlexColumnRenderer", "text"))
        }
        val title = columns.firstOrNull().orEmpty()
        if (id.isNullOrEmpty() || title.isBlank()) return@mapNotNull null
        val cover = lastThumbnailUrl(r.path("thumbnail", "musicThumbnailRenderer", "thumbnail", "thumbnails"))
        CatalogItem(id, title, columns.getOrNull(1).orEmpty(), cover.ifBlank { null })
    }.distinctBy { it.id }
}
