package com.musicverse.shared.data.remote

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.text.encodeUriComponent
import com.musicverse.shared.data.dto.asObjectOrNull
import com.musicverse.shared.data.dto.normalizeIsrc
import com.musicverse.shared.data.dto.numberOrNull
import com.musicverse.shared.data.dto.parseJsonText
import com.musicverse.shared.data.dto.stringOrNull
import com.musicverse.shared.domain.lyrics.AttributedLines
import com.musicverse.shared.domain.lyrics.LyricAttribution
import com.musicverse.shared.domain.lyrics.MAX_DURATION_DIFF_S
import com.musicverse.shared.domain.lyrics.matchesTrack
import com.musicverse.shared.domain.lyrics.parseTtml
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlin.math.abs

internal const val LRC_RED_BASE_URL = "https://lrc.red"

/** lrc.red meminta User-Agent yang mengenali aplikasi beserta kontak. */
private val LRC_RED_HEADERS = mapOf("User-Agent" to "MusicVerse-Android (https://musicverseid.vercel.app; zaxeon5@gmail.com)")

/**
 * lrc.red: `GET /s/{ISRC}.ttml`; tanpa ISRC, `GET /search.json?q=` lalu TTML dari ISRC hasil yang cocok.
 * Syaratnya: tampilkan kredit bertaut ke halaman lagu.
 *
 * BELUM diverifikasi terhadap server langsung. Alamatnya diambil dari proyek lain yang memakainya; bentuk JSON
 * `search.json` tidak terdokumentasi di sumber yang terbaca, jadi pembacanya sengaja longgar. Sesuaikan
 * [parseHits] setelah melihat satu respons asli.
 */
class LrcRedApi(
    private val http: ApiHttp,
    baseUrl: String = LRC_RED_BASE_URL,
) {
    private val base = baseUrl.trim().trimEnd('/')

    internal data class Hit(
        val isrc: String,
        val title: String,
        val artist: String,
        val durationSeconds: Double?,
    )

    suspend fun lines(query: WordLyricsQuery): AppResult<AttributedLines?> {
        if (base.isEmpty()) return Outcome.Err(MvError.Unsupported)
        val own = normalizeIsrc(query.isrc)
        if (own != null) {
            val direct = ttml(own)
            if (direct !is Outcome.Ok || direct.value != null) return direct
        }
        if (query.title.isEmpty()) return Outcome.Ok(null)
        val keyword = listOf(query.artist, query.title).filter { it.isNotEmpty() }.joinToString(" ")
        val body =
            when (val result = http.getText("$base/search.json?q=${encodeUriComponent(keyword)}", WORD_LYRICS_TIMEOUTS.perRequestMs, LRC_RED_HEADERS)) {
                is Outcome.Err -> return if (result.error == MvError.BadResponse("http_404")) Outcome.Ok(null) else result
                is Outcome.Ok -> (parseJsonText(result.value) as? Outcome.Ok)?.value ?: return Outcome.Ok(null)
            }
        val wanted = query.durationSeconds
        val hit =
            parseHits(body)
                .filter { matchesTrack(it.title, it.artist, query.title, query.artist) }
                .filter { wanted == null || it.durationSeconds == null || abs(it.durationSeconds - wanted) <= MAX_DURATION_DIFF_S }
                .minByOrNull { if (wanted == null || it.durationSeconds == null) Double.MAX_VALUE else abs(it.durationSeconds - wanted) }
                ?: return Outcome.Ok(null)
        return ttml(hit.isrc)
    }

    private suspend fun ttml(isrc: String): AppResult<AttributedLines?> =
        when (val result = http.getText("$base/s/$isrc.ttml", WORD_LYRICS_TIMEOUTS.perRequestMs, LRC_RED_HEADERS)) {
            is Outcome.Err -> if (result.error == MvError.BadResponse("http_404")) Outcome.Ok(null) else result
            is Outcome.Ok -> {
                val lines = parseTtml(result.value)
                val timed = lines.map { it.time }.distinct().size > 1
                Outcome.Ok(if (timed) AttributedLines(lines, LyricAttribution(songUrl = "$LRC_RED_BASE_URL/s/$isrc")) else null)
            }
        }

    internal fun parseHits(body: JsonElement): List<Hit> {
        val list =
            body as? JsonArray
                ?: listOf("results", "tracks", "songs", "data", "hits").firstNotNullOfOrNull { body.asObjectOrNull()?.get(it) as? JsonArray }
                ?: return emptyList()
        return list.mapNotNull { element ->
            val item = element.asObjectOrNull() ?: return@mapNotNull null
            val isrc = normalizeIsrc(item["isrc"].stringOrNull()) ?: return@mapNotNull null
            val title = listOf("title", "trackName", "name").firstNotNullOfOrNull { item[it].stringOrNull() } ?: return@mapNotNull null
            val artist =
                listOf("artist", "artistName").firstNotNullOfOrNull { item[it].stringOrNull() }
                    ?: (item["artists"] as? JsonArray)
                        ?.mapNotNull { it.stringOrNull() ?: it.asObjectOrNull()?.get("name").stringOrNull() }
                        ?.joinToString(", ")
                    ?: return@mapNotNull null
            val duration =
                item["duration"].numberOrNull()
                    ?: (item["durationMs"].numberOrNull() ?: item["duration_ms"].numberOrNull())?.div(1000.0)
            Hit(isrc, title, artist, duration)
        }
    }
}
