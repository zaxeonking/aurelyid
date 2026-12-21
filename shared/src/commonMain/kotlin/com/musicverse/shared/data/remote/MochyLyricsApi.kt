package com.musicverse.shared.data.remote

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.result.map
import com.musicverse.shared.core.text.encodeUriComponent
import com.musicverse.shared.data.dto.KugouCandidate
import com.musicverse.shared.data.dto.decodeKrcContent
import com.musicverse.shared.data.dto.parseJsonText
import com.musicverse.shared.data.dto.parseKrc
import com.musicverse.shared.data.dto.parseKugouCandidates
import com.musicverse.shared.data.dto.parseKugouContent
import com.musicverse.shared.data.dto.parseKugouSongs
import com.musicverse.shared.data.dto.parseSimpMusicHits
import com.musicverse.shared.data.dto.toLines
import com.musicverse.shared.domain.lyrics.LyricLine
import com.musicverse.shared.domain.lyrics.MAX_DURATION_DIFF_S
import com.musicverse.shared.domain.lyrics.matchesTrack
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlin.math.abs
import kotlin.math.floor

internal const val SIMPMUSIC_BASE_URL = "https://api-lyrics.simpmusic.org"
internal const val KUGOU_LYRICS_BASE_URL = "https://lyrics.kugou.com"
internal const val KUGOU_SEARCH_BASE_URL = "https://mobilecdn.kugou.com"

private val JSON_HEADERS = mapOf("Accept" to "application/json")

/**
 * Provider lirik per kata yang diambil dari daftar provider Mochy: SimpMusic (rich sync per kata, cadangan LRC) dan
 * Kugou (KRC per kata). Sama seperti [WordLyricsApi]: pihak ketiga tidak resmi, batas 4 dtk per permintaan, tanpa
 * coba-ulang, 404 / `null` = "tidak ada" (`Ok(null)`), galat jaringan = `Err`. Host bisa diganti lewat konstruktor
 * (basis kosong = provider mati, `Unsupported`) bila alamatnya berubah.
 */
class MochyLyricsApi(
    private val http: ApiHttp,
    simpMusicBaseUrl: String = SIMPMUSIC_BASE_URL,
    kugouLyricsBaseUrl: String = KUGOU_LYRICS_BASE_URL,
    kugouSearchBaseUrl: String = KUGOU_SEARCH_BASE_URL,
) {
    private val simpBase = simpMusicBaseUrl.trim().trimEnd('/')
    private val kugouBase = kugouLyricsBaseUrl.trim().trimEnd('/')
    private val kugouSearchBase = kugouSearchBaseUrl.trim().trimEnd('/')

    /**
     * SimpMusic: cari lewat judul + artis, ambil entri pertama yang judul/artisnya cocok dan durasinya selisih
     * <= [MAX_DURATION_DIFF_S] (bila keduanya diketahui); entri yang punya rich sync didahulukan.
     */
    suspend fun simpMusicLines(query: WordLyricsQuery): AppResult<List<LyricLine>?> {
        if (query.title.isEmpty()) return Outcome.Ok(null)
        if (simpBase.isEmpty()) return Outcome.Err(MvError.Unsupported)
        val keyword = listOf(query.title, query.artist).filter { it.isNotEmpty() }.joinToString(" ")
        val body =
            when (val result = getJson("$simpBase/v1/search?q=${encodeUriComponent(keyword)}")) {
                is Outcome.Err -> return result
                is Outcome.Ok -> result.value
            }
        val matches =
            parseSimpMusicHits(body).filter { hit ->
                matchesTrack(hit.title, hit.artist, query.title, query.artist) &&
                    durationClose(hit.durationSeconds, query.durationSeconds)
            }
        val ordered = matches.sortedByDescending { it.richSyncLyrics != null }
        for (hit in ordered) {
            hit.toLines()?.let { return Outcome.Ok(it) }
        }
        return Outcome.Ok(null)
    }

    /**
     * Kugou: cari kandidat lirik (kata kunci "artis - judul"; bila kosong, cari hash lagu dulu lewat pencarian lagu
     * lalu cari lirik dengan hash itu), unduh KRC kandidat pertama yang cocok, buka (base64, XOR, zlib) dan parse.
     */
    suspend fun kugouLines(query: WordLyricsQuery): AppResult<List<LyricLine>?> {
        if (query.title.isEmpty()) return Outcome.Ok(null)
        if (kugouBase.isEmpty()) return Outcome.Err(MvError.Unsupported)
        val keyword = listOf(query.artist, query.title).filter { it.isNotEmpty() }.joinToString(" - ")
        var firstError: MvError? = null

        var candidates = emptyList<KugouCandidate>()
        when (val result = searchLyrics(keyword, query.durationSeconds, hash = "")) {
            is Outcome.Err -> firstError = result.error
            is Outcome.Ok -> candidates = result.value
        }
        var picked = pickKugou(candidates, query)
        if (picked == null && kugouSearchBase.isNotEmpty()) {
            val hash = findKugouHash(keyword, query)
            if (hash != null) {
                when (val result = searchLyrics(keyword, query.durationSeconds, hash)) {
                    is Outcome.Err -> if (firstError == null) firstError = result.error
                    is Outcome.Ok -> picked = pickKugou(result.value, query) ?: result.value.firstOrNull()
                }
            }
        }
        val candidate = picked ?: return if (firstError != null) Outcome.Err(firstError) else Outcome.Ok(null)

        val url =
            "$kugouBase/download?ver=1&client=pc&id=${encodeUriComponent(candidate.id)}" +
                "&accesskey=${encodeUriComponent(candidate.accessKey)}&fmt=krc&charset=utf8"
        val body =
            when (val result = getJson(url)) {
                is Outcome.Err -> return result
                is Outcome.Ok -> result.value
            }
        val krc = parseKugouContent(body)?.let { decodeKrcContent(it) } ?: return Outcome.Ok(null)
        return Outcome.Ok(parseKrc(krc))
    }

    private suspend fun searchLyrics(
        keyword: String,
        durationSeconds: Double?,
        hash: String,
    ): AppResult<List<KugouCandidate>> {
        val duration = durationSeconds?.takeIf { it > 0.0 && it.isFinite() }?.let { floor(it * 1000 + 0.5).toLong() } ?: 0L
        val url =
            "$kugouBase/search?ver=1&man=yes&client=pc&keyword=${encodeUriComponent(keyword)}" +
                "&duration=$duration&hash=${encodeUriComponent(hash)}"
        return getJson(url).map { parseKugouCandidates(it) }
    }

    private suspend fun findKugouHash(
        keyword: String,
        query: WordLyricsQuery,
    ): String? {
        val url =
            "$kugouSearchBase/api/v3/search/song?format=json&keyword=${encodeUriComponent(keyword)}" +
                "&page=1&pagesize=8&showtype=1"
        val body = (getJson(url) as? Outcome.Ok)?.value ?: return null
        val songs = parseKugouSongs(body)
        return songs
            .firstOrNull {
                matchesTrack(it.name, it.singer, query.title, query.artist) &&
                    durationClose(it.durationSeconds, query.durationSeconds)
            }?.hash
    }

    private fun pickKugou(
        candidates: List<KugouCandidate>,
        query: WordLyricsQuery,
    ): KugouCandidate? =
        candidates.firstOrNull {
            matchesTrack(it.song, it.singer, query.title, query.artist) &&
                durationClose(it.durationMs?.div(1000.0), query.durationSeconds)
        }

    private fun durationClose(
        hit: Double?,
        wanted: Double?,
    ): Boolean = hit == null || wanted == null || abs(hit - wanted) <= MAX_DURATION_DIFF_S

    /** 404 -> `Ok(null)`; JSON `null` -> `Ok(null)`; badan bukan JSON -> `BadResponse("not_json")`. */
    private suspend fun getJson(url: String): AppResult<JsonElement?> =
        when (val result = http.getText(url, WORD_LYRICS_TIMEOUTS.perRequestMs, JSON_HEADERS)) {
            is Outcome.Err ->
                if (result.error == MvError.BadResponse("http_404")) Outcome.Ok(null) else result
            is Outcome.Ok -> parseJsonText(result.value).map { if (it is JsonNull) null else it }
        }
}
