package com.musicverse.shared.data.remote

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.result.map
import com.musicverse.shared.core.text.encodeUriComponent
import com.musicverse.shared.data.dto.asObjectOrNull
import com.musicverse.shared.data.dto.normalizeIsrc
import com.musicverse.shared.data.dto.numberOrNull
import com.musicverse.shared.data.dto.parseJsonText
import com.musicverse.shared.data.dto.stringOrNull
import com.musicverse.shared.domain.lyrics.AttributedLines
import com.musicverse.shared.domain.lyrics.LyricAttribution
import com.musicverse.shared.domain.lyrics.LyricLine
import com.musicverse.shared.domain.lyrics.MAX_DURATION_DIFF_S
import com.musicverse.shared.domain.lyrics.matchesTrack
import com.musicverse.shared.domain.lyrics.parseLrc
import com.musicverse.shared.domain.lyrics.parseTtml
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlin.math.abs
import kotlin.math.floor

internal const val UNISON_BASE_URL = "https://unison.betterlyrics.org"
internal const val QQ_LYRICS_BASE_URL = "https://c.y.qq.com"

private val JSON_HEADERS = mapOf("Accept" to "application/json")
private val QQ_HEADERS = mapOf("Accept" to "application/json", "Referer" to "https://y.qq.com/")

/**
 * Sumber lirik tambahan yang ada di daftar sumber Mochy: Unison (komunitas Better Lyrics) dan QQ Music.
 *
 * ATURAN PENTING: hasil TANPA stempel waktu (lirik polos) SELALU dikembalikan `Ok(null)`, tidak pernah sebagai baris
 * berwaktu 0. Baris berwaktu nol yang dianggap sinkron adalah salah satu penyebab lirik tersangkut di baris terakhir.
 *
 * Unison: dokumentasi resmi https://docs.betterlyrics.org/unison (`GET /lyrics?song&artist&album&duration&isrc`,
 * bungkus `{ success, data }`, `data.format` = ttml | lrc | plain). Pengguna wajib menampilkan kredit
 * "Lyrics from Unison" bertaut ke `https://unison.betterlyrics.org/song/<videoId>` DAN `submitter.displayName`
 * bertaut ke `.../curator/<submitter.keyId>` (batas 7 Feb 2027).
 *
 * QQ Music: endpoint web publik `c.y.qq.com` (butuh header Referer). BELUM diverifikasi terhadap server langsung.
 */
class ExtraLyricsApi(
    private val http: ApiHttp,
    unisonBaseUrl: String = UNISON_BASE_URL,
    qqBaseUrl: String = QQ_LYRICS_BASE_URL,
) {
    private val unisonBase = unisonBaseUrl.trim().trimEnd('/')
    private val qqBase = qqBaseUrl.trim().trimEnd('/')

    suspend fun unisonLines(query: WordLyricsQuery): AppResult<AttributedLines?> {
        if (query.title.isEmpty()) return Outcome.Ok(null)
        if (unisonBase.isEmpty()) return Outcome.Err(MvError.Unsupported)
        val params =
            buildList {
                add("song=${encodeUriComponent(query.title)}")
                if (query.artist.isNotEmpty()) add("artist=${encodeUriComponent(query.artist)}")
                if (!query.album.isNullOrEmpty()) add("album=${encodeUriComponent(query.album)}")
                query.durationSeconds?.takeIf { it > 0.0 && it.isFinite() }?.let { add("duration=${floor(it + 0.5).toLong()}") }
                normalizeIsrc(query.isrc)?.let { add("isrc=$it") }
            }.joinToString("&")
        val body =
            when (val result = getJson("$unisonBase/lyrics?$params", JSON_HEADERS)) {
                is Outcome.Err -> return result
                is Outcome.Ok -> result.value
            }
        val root = body.asObjectOrNull() ?: return Outcome.Ok(null)
        if ((root["success"] as? kotlinx.serialization.json.JsonPrimitive)?.content == "false") return Outcome.Ok(null)
        val data = root["data"].asObjectOrNull() ?: return Outcome.Ok(null)
        val text = data["lyrics"].stringOrNull()?.takeIf { it.isNotBlank() } ?: return Outcome.Ok(null)
        val lines =
            when (data["format"].stringOrNull()?.lowercase()) {
                "ttml" -> parseTtml(text)
                "lrc" -> parseLrc(text)
                else -> emptyList() // plain / tak dikenal: tanpa waktu, jangan dipalsukan jadi sinkron
            }
        if (lines.isEmpty() || !hasRealTimes(lines)) return Outcome.Ok(null)
        return Outcome.Ok(AttributedLines(lines, unisonAttribution(data)))
    }

    /** Aturan atribusi Unison: tautan halaman lagu + nama pengirim bertaut ke profil kurator. */
    private fun unisonAttribution(data: JsonObject): LyricAttribution {
        val videoId = data["videoId"].stringOrNull()?.takeIf { it.isNotBlank() }
        val submitter = data["submitter"].asObjectOrNull()
        val name = submitter?.get("displayName").stringOrNull()?.trim()?.takeIf { it.isNotEmpty() }
        val keyId = submitter?.get("keyId").stringOrNull()?.takeIf { it.isNotBlank() }
        return LyricAttribution(
            // Tautan publik selalu ke domain resmi, bukan ke alamat API yang bisa diganti.
            songUrl = videoId?.let { "$UNISON_BASE_URL/song/${encodeUriComponent(it)}" } ?: UNISON_BASE_URL,
            submitterName = name,
            submitterUrl = keyId?.let { "$UNISON_BASE_URL/curator/${encodeUriComponent(it)}" },
        )
    }

    suspend fun qqMusicLines(query: WordLyricsQuery): AppResult<List<LyricLine>?> {
        if (query.title.isEmpty()) return Outcome.Ok(null)
        if (qqBase.isEmpty()) return Outcome.Err(MvError.Unsupported)
        val keyword = listOf(query.title, query.artist).filter { it.isNotEmpty() }.joinToString(" ")
        val search =
            when (val result = getJson("$qqBase/soso/fcgi-bin/client_search_cp?w=${encodeUriComponent(keyword)}&format=json&p=1&n=8", QQ_HEADERS)) {
                is Outcome.Err -> return result
                is Outcome.Ok -> result.value
            }
        val list = search.asObjectOrNull()?.get("data").asObjectOrNull()?.get("song").asObjectOrNull()?.get("list") as? JsonArray
        val mid =
            list
                ?.mapNotNull { it.asObjectOrNull() }
                ?.firstOrNull { song ->
                    val name = song["songname"].stringOrNull() ?: return@firstOrNull false
                    val singer = (song["singer"] as? JsonArray)?.mapNotNull { it.asObjectOrNull()?.get("name").stringOrNull() }?.joinToString(", ").orEmpty()
                    val interval = song["interval"].numberOrNull()
                    matchesTrack(name, singer, query.title, query.artist) &&
                        (interval == null || query.durationSeconds == null || abs(interval - query.durationSeconds) <= MAX_DURATION_DIFF_S)
                }?.get("songmid").stringOrNull()
                ?: return Outcome.Ok(null)
        val lyricBody =
            when (val result = getJson("$qqBase/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid=${encodeUriComponent(mid)}&format=json&nobase64=1", QQ_HEADERS)) {
                is Outcome.Err -> return result
                is Outcome.Ok -> result.value
            }
        val raw = lyricBody.asObjectOrNull()?.get("lyric").stringOrNull()?.takeIf { it.isNotBlank() } ?: return Outcome.Ok(null)
        val lines = parseLrc(decodeHtmlEntities(raw))
        return Outcome.Ok(lines.takeIf { it.isNotEmpty() && hasRealTimes(it) })
    }

    /** true bila stempel waktunya benar-benar berbeda-beda (bukan semua 0 / berdempetan). */
    private fun hasRealTimes(lines: List<LyricLine>): Boolean = lines.map { it.time }.distinct().size > 1

    private fun decodeHtmlEntities(s: String): String =
        s.replace("&#58;", ":").replace("&#46;", ".").replace("&#10;", "\n").replace("&#13;", "")
            .replace("&apos;", "'").replace("&quot;", "\"").replace("&amp;", "&")

    /** 404 -> `Ok(null)`; JSON `null` -> `Ok(null)`; bukan JSON -> `BadResponse("not_json")`. */
    private suspend fun getJson(
        url: String,
        headers: Map<String, String>,
    ): AppResult<JsonElement?> =
        when (val result = http.getText(url, WORD_LYRICS_TIMEOUTS.perRequestMs, headers)) {
            is Outcome.Err -> if (result.error == MvError.BadResponse("http_404")) Outcome.Ok(null) else result
            is Outcome.Ok -> parseJsonText(result.value).map { if (it is JsonNull) null else it }
        }
}
