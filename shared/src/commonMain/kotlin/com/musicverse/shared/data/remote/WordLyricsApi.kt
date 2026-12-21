package com.musicverse.shared.data.remote

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.policy.TimeoutPolicy
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.result.map
import com.musicverse.shared.core.text.encodeUriComponent
import com.musicverse.shared.data.dto.LyricsPlusLineDto
import com.musicverse.shared.data.dto.firstBinimumLyricsUrl
import com.musicverse.shared.data.dto.normalizeIsrc
import com.musicverse.shared.data.dto.parseBetterLyricsTtml
import com.musicverse.shared.data.dto.parseJsonText
import com.musicverse.shared.data.dto.parseLyricsPlusLines
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlin.math.floor

/**
 * Host lirik per kata (`wordLyrics.ts`). Semuanya pihak ketiga tidak resmi (kelas B/C), dipindah 1:1 (D9-1 b).
 * Legacy APK memanggil ketiga mirror LyricsPlus langsung; web memakai satu proxy (di luar parity, D7).
 */
internal val LYRICSPLUS_DEFAULT_MIRRORS =
    listOf(
        "https://lyricsplus.prjktla.my.id",
        "https://lyricsplus.binimum.org",
        "https://lyricsplus.atomix.one",
    )
internal const val BETTERLYRICS_BASE_URL = "https://lyrics-api.boidu.dev"
internal const val BINIMUM_BASE_URL = "https://lyrics-api.binimum.org"

/**
 * `REQUEST_TIMEOUT_MS` (4 dtk per permintaan, dipakai klien ini) dan `TOTAL_TIMEOUT_MS` (7 dtk untuk SEMUA provider
 * kata sekaligus, dipakai orkestrator Fase 17 lewat `withTotalBudget`; klien ini tidak menerapkannya, N31).
 */
val WORD_LYRICS_TIMEOUTS = TimeoutPolicy(perRequestMs = 4_000L, totalMs = 7_000L)

private val JSON_HEADERS = mapOf("Accept" to "application/json")

/**
 * Masukan pencarian lirik per kata (`WordLyricsQuery` legacy). Teks sudah diturunkan pemanggil (Fase 17).
 *
 * @property album `null` atau kosong = parameter tidak dikirim.
 * @property isrc ISRC mentah; dinormalisasi klien ([normalizeIsrc]), yang tidak valid dibuang.
 * @property durationSeconds durasi lagu; `null`, 0, atau bukan angka berhingga = parameter tidak dikirim.
 */
data class WordLyricsQuery(
    val title: String,
    val artist: String,
    val album: String? = null,
    val isrc: String? = null,
    val durationSeconds: Double?,
)

/**
 * Klien provider lirik PER KATA: LyricsPlus (3 mirror), BetterLyrics, dan Binimum. Padanan `viaLyricsPlus`,
 * `viaBetterLyrics`, `viaBinimum`, dan `getJsonQuiet`/`getTextQuiet` di `services/wordLyrics.ts`. Mengembalikan
 * data MENTAH: DTO LyricsPlus ([LyricsPlusLineDto]) atau teks TTML. Parse TTML (`parseTtml`), `finalizeLines`,
 * `plausibleFor`, urutan/saklar provider (`loadProviderPrefs`), anggaran total 7 dtk, dan `fetchWordLyrics` =
 * Fase 17 (D9-5, N28 dan N31).
 *
 * Urutan yang harus ditiru orkestrator (legacy `viaLyricsPlus`): [binimumTtml] dahulu; bila hasilnya dapat
 * diparse dan masuk akal dipakai, selain itu (galat, `null`, kosong, tak masuk akal) lanjut ke [lyricsPlusLines].
 * [betterLyricsTtml] adalah provider kedua dalam urutan bawaan.
 *
 * Semua permintaan: batas 4 dtk ([WORD_LYRICS_TIMEOUTS]), tanpa coba-ulang. HTTP 404 dan badan JSON `null` =
 * "tidak ada" (`Ok(null)`, N19); non-2xx lain = `BadResponse("http_<n>")`; bukan JSON = `BadResponse("not_json")`;
 * jaringan/waktu habis = `Network`. Metode TIDAK mengembalikan galat bila ada hasil (legacy menelan galat).
 *
 * @param lyricsPlusMirrors urutan mirror yang dicoba. Legacy `VITE_LYRICS_PLUS_BASE` = satu mirror; daftar kosong =
 *   LyricsPlus dimatikan (`Unsupported`, tanpa permintaan).
 * @param betterLyricsBaseUrl basis BetterLyrics (kosong = `Unsupported`).
 * @param binimumBaseUrl basis Binimum (kosong = `Unsupported`).
 */
class WordLyricsApi(
    private val http: ApiHttp,
    lyricsPlusMirrors: List<String> = LYRICSPLUS_DEFAULT_MIRRORS,
    betterLyricsBaseUrl: String = BETTERLYRICS_BASE_URL,
    binimumBaseUrl: String = BINIMUM_BASE_URL,
) {
    private val mirrors: List<String> = lyricsPlusMirrors.map { it.trim().trimEnd('/') }.filter { it.isNotEmpty() }
    private val betterLyricsBase: String = betterLyricsBaseUrl.trim().trimEnd('/')
    private val binimumBase: String = binimumBaseUrl.trim().trimEnd('/')

    /**
     * `GET {mirror}/v2/lyrics/get?title&artist&album&duration`, mirror satu per satu menurut urutan. Mirror pertama
     * yang menjawab 2xx dengan JSON MENANG, apa pun isinya (isi tak dikenal = `Ok(null)`, mirror lain tidak dicoba);
     * 404 atau JSON `null` = `Ok(null)` dan berhenti (mirror lain berbagi data yang sama); galat (jaringan, waktu
     * habis, non-2xx, bukan JSON) = coba mirror berikutnya. Bila SEMUA mirror gagal: galat PERTAMA menurut urutan.
     * [LyricsPlusLineDto] belum diurutkan atau dipisah kata latarnya (N28). Judul kosong = `Ok(null)` tanpa
     * permintaan (penjaga `fetchWordLyrics` legacy, N30).
     */
    suspend fun lyricsPlusLines(query: WordLyricsQuery): AppResult<List<LyricsPlusLineDto>?> {
        if (query.title.isEmpty()) return Outcome.Ok(null)
        if (mirrors.isEmpty()) return Outcome.Err(MvError.Unsupported)
        val params =
            queryString(
                "title" to query.title,
                "artist" to query.artist,
                "album" to query.album,
                "duration" to durationParam(query.durationSeconds),
            )
        var firstError: MvError? = null
        for (mirror in mirrors) {
            when (val result = getJson("$mirror/v2/lyrics/get?$params")) {
                is Outcome.Err -> if (firstError == null) firstError = result.error
                is Outcome.Ok -> return Outcome.Ok(result.value?.let { parseLyricsPlusLines(it) })
            }
        }
        return Outcome.Err(firstError ?: MvError.Unsupported)
    }

    /**
     * `GET {base}/getLyrics?s&a&al&d`: TTML dari field `ttml` (gaya Apple Music). `null` bila 404, badan tak
     * berbentuk, atau `ttml` bukan string yang memuat `<`.
     */
    suspend fun betterLyricsTtml(query: WordLyricsQuery): AppResult<String?> {
        if (query.title.isEmpty()) return Outcome.Ok(null)
        if (betterLyricsBase.isEmpty()) return Outcome.Err(MvError.Unsupported)
        val params =
            queryString(
                "s" to query.title,
                "a" to query.artist,
                "al" to query.album,
                "d" to durationParam(query.durationSeconds),
            )
        return when (val result = getJson("$betterLyricsBase/getLyrics?$params")) {
            is Outcome.Err -> result
            is Outcome.Ok -> Outcome.Ok(parseBetterLyricsTtml(result.value))
        }
    }

    /**
     * Binimum: pencarian `?isrc=` (hanya bila ISRC valid), lalu `?track&artist&album&duration`; hasil pertama ber-
     * `lyricsUrl` `https://` diunduh sebagai TEKS (TTML) dan itulah jawabannya. Perilaku legacy yang dipertahankan:
     * begitu ada `lyricsUrl` yang lolos, unduhan itu adalah kata akhir; unduhan gagal = galatnya dikembalikan dan
     * pencarian berikutnya TIDAK dicoba. Pencarian yang galat atau tanpa hasil = lanjut ke pencarian berikutnya.
     * Tidak ada hasil sama sekali: galat pertama bila ada, selain itu `Ok(null)`. Teks kosong = `Ok(null)`.
     */
    suspend fun binimumTtml(query: WordLyricsQuery): AppResult<String?> {
        if (query.title.isEmpty()) return Outcome.Ok(null)
        if (binimumBase.isEmpty()) return Outcome.Err(MvError.Unsupported)
        val isrc = normalizeIsrc(query.isrc)
        val byMetadata =
            queryString(
                "track" to query.title,
                "artist" to query.artist,
                "album" to query.album,
                "duration" to durationParam(query.durationSeconds),
            )
        val searches = if (isrc != null) listOf(queryString("isrc" to isrc), byMetadata) else listOf(byMetadata)

        var firstError: MvError? = null
        for (search in searches) {
            val body =
                when (val result = getJson("$binimumBase/?$search")) {
                    is Outcome.Err -> {
                        if (firstError == null) firstError = result.error
                        continue
                    }
                    is Outcome.Ok -> result.value
                }
            val url = firstBinimumLyricsUrl(body) ?: continue
            return http.getText(url, WORD_LYRICS_TIMEOUTS.perRequestMs).map { text -> text.takeIf { it.isNotEmpty() } }
        }
        val failed = firstError
        return if (failed != null) Outcome.Err(failed) else Outcome.Ok(null)
    }

    /**
     * Padanan `getJsonQuiet`: 404 -> `Ok(null)`; JSON `null` -> `Ok(null)` (di legacy sama dengan 404 untuk
     * LyricsPlus); badan bukan JSON -> `BadResponse("not_json")`. Parameter dikodekan `%20` (N15).
     */
    private suspend fun getJson(url: String): AppResult<JsonElement?> =
        when (val result = http.getText(url, WORD_LYRICS_TIMEOUTS.perRequestMs, JSON_HEADERS)) {
            is Outcome.Err ->
                if (result.error == MvError.BadResponse("http_404")) Outcome.Ok(null) else result
            is Outcome.Ok ->
                parseJsonText(result.value).map { if (it is JsonNull) null else it }
        }
}

/** Padanan `query()` legacy: pasangan bernilai `null` atau kosong dibuang (`if (v)`); urutan dipertahankan. */
private fun queryString(vararg params: Pair<String, String?>): String =
    params
        .mapNotNull { (name, value) ->
            if (value.isNullOrEmpty()) null else "${encodeUriComponent(name)}=${encodeUriComponent(value)}"
        }.joinToString("&")

/** `String(Math.round(durationS))` legacy bila `durationS` truthy; `null`, 0, NaN, tak berhingga = dibuang. */
private fun durationParam(seconds: Double?): String? {
    if (seconds == null || seconds == 0.0 || seconds.isNaN() || seconds.isInfinite()) return null
    return floor(seconds + 0.5).toLong().toString()
}
