package com.musicverse.shared.data.remote

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.result.map
import com.musicverse.shared.core.text.encodeUriComponent
import com.musicverse.shared.core.text.stripLyricCredits
import com.musicverse.shared.core.text.trimJs
import com.musicverse.shared.data.dto.LyricsRecordDto
import com.musicverse.shared.data.dto.LyricsSource
import com.musicverse.shared.data.dto.NeteaseSongDto
import com.musicverse.shared.data.dto.parseJsonText
import com.musicverse.shared.data.dto.parseLrclibList
import com.musicverse.shared.data.dto.parseLrclibRecord
import com.musicverse.shared.data.dto.parseNeteaseLyric
import com.musicverse.shared.data.dto.parseNeteaseSongs
import com.musicverse.shared.data.dto.parseOvhLyrics
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlin.math.floor

/** Host sumber lirik lama (`lyricsApi.ts`). NetEase = kelas B (tidak resmi), dipindah 1:1 (D9-1 b). */
internal const val LRCLIB_BASE_URL = "https://lrclib.net/api"
internal const val LYRICS_OVH_BASE_URL = "https://api.lyrics.ovh/v1"
internal const val NETEASE_BASE_URL = "https://music.163.com"

/** `TIMEOUT_MS` legacy: 12 dtk untuk SETIAP permintaan lirik (LRCLIB, NetEase, lyrics.ovh). */
internal const val LYRICS_TIMEOUT_MS = 12_000L

/** NetEase: hasil pencarian yang lolos saringan dan lirik yang diminta (`.slice(0, 3)` legacy). */
internal const val NETEASE_MAX_LYRIC_REQUESTS = 3

private val JSON_HEADERS = mapOf("Accept" to "application/json")

/**
 * Masukan pencarian lirik. Semua teks sudah DITURUNKAN pemanggil (`lookupContext` legacy: `stripArtistPrefix`,
 * `cleanTitle`, `primaryArtist`); menurunkannya = Fase 17 (D9-5), klien hanya memakainya apa adanya.
 *
 * @property baseTitle judul tanpa awalan "Artis - " (dipakai `/get` LRCLIB).
 * @property title judul bersih tanpa "(feat. ...)"/"[Remastered]" (dipakai pencarian dan sumber lain).
 * @property artists seluruh teks artis (`track.artists`, dipakai `/get`).
 * @property primaryArtist artis utama ("A, B" -> "A"); kosong = pencarian tanpa artis.
 * @property album `track.album`; `null` atau kosong = parameter `album_name` tidak dikirim.
 * @property durationSeconds durasi lagu; `null` atau 0 = parameter `duration` tidak dikirim.
 */
data class LyricsQuery(
    val baseTitle: String,
    val title: String,
    val artists: String,
    val primaryArtist: String,
    val album: String?,
    val durationSeconds: Double?,
)

/**
 * Klien sumber lirik lama: LRCLIB (kelas A), lyrics.ovh (kelas A), NetEase (kelas B). Padanan `lrclibRecords`,
 * `neteaseRecords`, `ovhRecords`, dan `getJson` di `services/lyricsApi.ts`. Mengembalikan rekaman MENTAH
 * ([LyricsRecordDto]); pencocokan judul/artis, pemeringkatan, parse LRC, pemilihan sumber, dan YouTube Music
 * adalah Fase 17 (D9-5, N14).
 *
 * Semua permintaan: batas waktu 12 dtk, header `Accept: application/json`, tanpa coba-ulang (sama dengan legacy).
 * HTTP 404 = "tidak ada" (bukan galat, seperti `getJson` legacy); status non-2xx lain = `BadResponse("http_<n>")`;
 * badan bukan JSON = `BadResponse("not_json")`; jaringan/waktu habis = `Network` (N1).
 *
 * @param neteaseBaseUrl basis NetEase. Legacy: APK langsung `https://music.163.com`; web lewat proxy `/netease`
 *   (D7: di luar parity). Bisa diganti tanpa mengubah kode (N16).
 */
class LyricsApi(
    private val http: ApiHttp,
    neteaseBaseUrl: String = NETEASE_BASE_URL,
) {
    private val neteaseBase: String = neteaseBaseUrl.trim().trimEnd('/')

    /**
     * Tiga permintaan PARALEL (`Promise.allSettled`): `/get` (cocok persis: `track_name`=[LyricsQuery.baseTitle],
     * `artist_name`=[LyricsQuery.artists], `album_name`, `duration` dibulatkan), `/search?track_name&artist_name`,
     * dan `/search?q=`. Semua rekaman yang terbaca dikumpulkan (`/get` dulu). Galat dikembalikan HANYA bila tidak
     * ada rekaman sama sekali (galat pertama menurut urutan permintaan); selain itu permintaan yang gagal diabaikan.
     */
    suspend fun lrclibRecords(query: LyricsQuery): AppResult<List<LyricsRecordDto>> =
        coroutineScope<AppResult<List<LyricsRecordDto>>> {
            val exactParams = mutableListOf("track_name" to query.baseTitle, "artist_name" to query.artists)
            val album = query.album
            if (!album.isNullOrEmpty()) exactParams += "album_name" to album
            val duration = query.durationSeconds
            if (duration != null && duration != 0.0 && !duration.isNaN()) {
                exactParams += "duration" to roundHalfUp(duration).toString()
            }
            val fieldParams =
                if (query.primaryArtist.isNotEmpty()) {
                    listOf("track_name" to query.title, "artist_name" to query.primaryArtist)
                } else {
                    listOf("track_name" to query.title)
                }
            val freeText = "${query.title} ${query.primaryArtist}".trimJs()

            val requests =
                listOf(
                    async { getJson(LRCLIB_BASE_URL, "/get", exactParams) },
                    async { getJson(LRCLIB_BASE_URL, "/search", fieldParams) },
                    async { getJson(LRCLIB_BASE_URL, "/search", listOf("q" to freeText)) },
                )
            val results = requests.awaitAll()

            val records = mutableListOf<LyricsRecordDto>()
            (results[0] as? Outcome.Ok)?.value?.let { parseLrclibRecord(it) }?.let { records += it }
            for (result in results.drop(1)) {
                val body = (result as? Outcome.Ok)?.value
                if (body is JsonArray) records += parseLrclibList(body)
            }
            val failed = results.firstOrNull { it is Outcome.Err } as? Outcome.Err
            if (failed != null && records.isEmpty()) Outcome.Err(failed.error) else Outcome.Ok(records)
        }

    /**
     * `/api/search/get?s={judul artis}&type=1&limit=8&offset=0`: lagu mentah, belum disaring. Galat pencarian
     * dikembalikan langsung (legacy: dilempar); 404 atau isi tak berbentuk = daftar kosong.
     */
    suspend fun searchNetease(
        title: String,
        artist: String,
    ): AppResult<List<NeteaseSongDto>> {
        val params =
            listOf("s" to "$title $artist".trimJs(), "type" to "1", "limit" to "8", "offset" to "0")
        return when (val result = getJson(neteaseBase, "/api/search/get", params)) {
            is Outcome.Ok -> Outcome.Ok(parseNeteaseSongs(result.value))
            is Outcome.Err -> result
        }
    }

    /**
     * `/api/song/lyric?id={id}&lv=-1&kv=-1&tv=-1`: teks LRC mentah (masih berisi baris kredit) bila ada penanda
     * waktu; `null` bila 404, tidak ada `lrc.lyric`, atau tanpa waktu.
     */
    suspend fun neteaseSyncedLyric(songId: String): AppResult<String?> {
        val params = listOf("id" to songId, "lv" to "-1", "kv" to "-1", "tv" to "-1")
        return when (val result = getJson(neteaseBase, "/api/song/lyric", params)) {
            is Outcome.Ok -> Outcome.Ok(parseNeteaseLyric(result.value))
            is Outcome.Err -> result
        }
    }

    /**
     * Padanan `neteaseRecords`: cari, saring dengan [isMatch], ambil paling banyak [NETEASE_MAX_LYRIC_REQUESTS]
     * lagu pertama, minta liriknya PARALEL, buang baris kredit (`stripLyricCredits`). Lagu tanpa lirik bertanda
     * waktu dilewati. Galat permintaan lirik dikembalikan HANYA bila tidak ada rekaman dan ada lagu yang diminta.
     *
     * [isMatch] = `matchesTrack` legacy (judul DAN artis cocok): pencocokan bukan tugas klien (Fase 17/18, N14),
     * jadi disuntikkan pemanggil.
     */
    suspend fun neteaseRecords(
        title: String,
        artist: String,
        isMatch: (NeteaseSongDto) -> Boolean,
    ): AppResult<List<LyricsRecordDto>> {
        val found =
            when (val search = searchNetease(title, artist)) {
                is Outcome.Ok -> search.value
                is Outcome.Err -> return search
            }
        val songs = found.filter(isMatch).take(NETEASE_MAX_LYRIC_REQUESTS)
        val lyrics = coroutineScope { songs.map { song -> async { neteaseSyncedLyric(song.id) } }.awaitAll() }

        val records = mutableListOf<LyricsRecordDto>()
        lyrics.forEachIndexed { index, result ->
            val lrc = (result as? Outcome.Ok)?.value ?: return@forEachIndexed
            val song = songs[index]
            records +=
                LyricsRecordDto(
                    trackName = song.name,
                    artistName = song.artist,
                    durationSeconds = song.durationSeconds,
                    instrumental = false,
                    plainLyrics = null,
                    syncedLyrics = stripLyricCredits(lrc),
                    source = LyricsSource.Netease,
                )
        }
        val failed = lyrics.firstOrNull { it is Outcome.Err } as? Outcome.Err
        return if (failed != null && records.isEmpty() && songs.isNotEmpty()) {
            Outcome.Err(failed.error)
        } else {
            Outcome.Ok(records)
        }
    }

    /**
     * lyrics.ovh `/v1/{artis}/{judul}`: hanya teks biasa (tanpa waktu), cadangan terakhir. [artist] kosong =
     * daftar kosong TANPA permintaan (legacy). 404 atau `lyrics` kosong = daftar kosong.
     */
    suspend fun ovhRecords(
        title: String,
        artist: String,
    ): AppResult<List<LyricsRecordDto>> {
        if (artist.isEmpty()) return Outcome.Ok(emptyList())
        val path = "/${encodeUriComponent(artist)}/${encodeUriComponent(title)}"
        return when (val result = getJson(LYRICS_OVH_BASE_URL, path, emptyList())) {
            is Outcome.Err -> result
            is Outcome.Ok -> {
                val lyrics = parseOvhLyrics(result.value)
                Outcome.Ok(
                    if (lyrics == null) {
                        emptyList()
                    } else {
                        listOf(
                            LyricsRecordDto(
                                trackName = title,
                                artistName = artist,
                                durationSeconds = null,
                                instrumental = false,
                                plainLyrics = lyrics,
                                syncedLyrics = null,
                                source = LyricsSource.Ovh,
                            ),
                        )
                    },
                )
            }
        }
    }

    /**
     * Padanan `getJson` (`lyricsApi.ts`): 404 -> `Ok(null)`; JSON `null` -> `Ok(null)`; badan bukan JSON ->
     * `BadResponse("not_json")`. Parameter dikodekan dengan `encodeUriComponent` (spasi `%20`, bukan `+` seperti
     * `URLSearchParams`; sama bagi server, N15). [params] kosong = tanpa `?` (legacy menyisakan `?` kosong).
     */
    private suspend fun getJson(
        base: String,
        path: String,
        params: List<Pair<String, String>>,
    ): AppResult<JsonElement?> {
        val query = if (params.isEmpty()) "" else params.joinToString("&", prefix = "?") { formPair(it) }
        return when (val result = http.getText("$base$path$query", LYRICS_TIMEOUT_MS, JSON_HEADERS)) {
            is Outcome.Err ->
                if (result.error == MvError.BadResponse("http_404")) Outcome.Ok(null) else result
            is Outcome.Ok ->
                parseJsonText(result.value).map { if (it is JsonNull) null else it }
        }
    }
}

private fun formPair(pair: Pair<String, String>): String =
    "${encodeUriComponent(pair.first)}=${encodeUriComponent(pair.second)}"

/** `Math.round` JavaScript untuk angka positif: setengah ke atas (bukan ke genap). */
private fun roundHalfUp(value: Double): Long = floor(value + 0.5).toLong()
