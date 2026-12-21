package com.musicverse.shared.data.remote

import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.dto.asObjectOrNull
import com.musicverse.shared.data.dto.numberOrNull
import com.musicverse.shared.data.dto.parseJsonText
import com.musicverse.shared.data.dto.stringOrNull
import com.musicverse.shared.domain.lyrics.LyricLine
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement

/** Satu jalur teks pada respons `player`. [auto] = hasil pengenal suara (`kind: "asr"`). */
internal data class CaptionTrack(
    val url: String,
    val language: String,
    val auto: Boolean,
)

internal fun parseCaptionTracks(player: JsonElement): List<CaptionTrack> {
    val list =
        player.asObjectOrNull()?.get("captions").asObjectOrNull()
            ?.get("playerCaptionsTracklistRenderer").asObjectOrNull()
            ?.get("captionTracks") as? JsonArray ?: return emptyList()
    return list.mapNotNull { element ->
        val item = element.asObjectOrNull() ?: return@mapNotNull null
        val url = item["baseUrl"].stringOrNull()?.takeIf { it.startsWith("https://www.youtube.com/") } ?: return@mapNotNull null
        CaptionTrack(url, item["languageCode"].stringOrNull().orEmpty(), item["kind"].stringOrNull() == "asr")
    }
}

/**
 * Jalur yang dipakai. Bahasa teks otomatis = bahasa vokal, jadi subtitle unggahan harus berbahasa sama (kalau tidak,
 * itu terjemahan, bukan lirik). Tanpa teks otomatis, subtitle unggahan pertama dipakai.
 */
internal fun pickCaptionTrack(
    tracks: List<CaptionTrack>,
    auto: Boolean,
): CaptionTrack? {
    val spoken = tracks.firstOrNull { it.auto }
    if (auto) return spoken
    val uploaded = tracks.filter { !it.auto }
    val language = spoken?.language?.substringBefore('-') ?: return uploaded.firstOrNull()
    return uploaded.firstOrNull { it.language.substringBefore('-') == language }
}

private val SOUND_TAG = Regex("\\[[^\\]]*]|\\([^)]*(?:music|musik|applause|tepuk)[^)]*\\)", RegexOption.IGNORE_CASE)

/** Format `json3`: `events[{tStartMs, dDurationMs, segs[{utf8}]}]`. Sengaja per baris (tanpa waktu kata). */
internal fun parseJson3Captions(body: JsonElement): List<LyricLine> {
    val events = body.asObjectOrNull()?.get("events") as? JsonArray ?: return emptyList()
    val lines =
        events.mapNotNull { element ->
            val event = element.asObjectOrNull() ?: return@mapNotNull null
            val start = event["tStartMs"].numberOrNull() ?: return@mapNotNull null
            val segments = event["segs"] as? JsonArray ?: return@mapNotNull null
            val text =
                segments.joinToString("") { it.asObjectOrNull()?.get("utf8").stringOrNull().orEmpty() }
                    .replace('\n', ' ')
                    .replace(SOUND_TAG, "")
                    .replace("\u266a", "")
                    .replace("\u266b", "")
                    .trim()
            if (text.isEmpty()) return@mapNotNull null
            val end = event["dDurationMs"].numberOrNull()?.let { (start + it) / 1000.0 }
            LyricLine(time = start / 1000.0, text = text, end = end)
        }.sortedBy { it.time }
    // Teks otomatis bergulir: akhir satu baris menimpa awal baris berikutnya.
    return lines.mapIndexed { i, line ->
        val next = lines.getOrNull(i + 1)?.time
        val end = line.end
        if (next != null && end != null && end > next) line.copy(end = next) else line
    }
}

/**
 * Subtitle YouTube lewat `youtubei/v1/player`. API tidak resmi: YouTube bisa sewaktu-waktu meminta PO token untuk
 * alamat teksnya, dan saat itu hasilnya kosong. BELUM diverifikasi terhadap server langsung.
 */
class YoutubeCaptionsApi(
    private val youtube: YoutubeApi,
    private val http: ApiHttp,
) {
    suspend fun lines(
        videoId: String,
        auto: Boolean,
    ): AppResult<List<LyricLine>?> {
        for (client in listOf(YOUTUBE_ANDROID_SDKLESS, YOUTUBE_IOS, YOUTUBE_ANDROID_VR)) {
            val player = (youtube.playerResponse(client, videoId, null) as? Outcome.Ok)?.value ?: continue
            val tracks = parseCaptionTracks(player)
            if (tracks.isEmpty()) continue
            val track = pickCaptionTrack(tracks, auto) ?: return Outcome.Ok(null)
            val url = track.url.replace(Regex("&fmt=[^&]*"), "") + "&fmt=json3"
            val text =
                when (val result = http.getText(url, WORD_LYRICS_TIMEOUTS.perRequestMs, mapOf("User-Agent" to client.userAgent))) {
                    is Outcome.Err -> return result
                    is Outcome.Ok -> result.value
                }
            val body = (parseJsonText(text) as? Outcome.Ok)?.value ?: return Outcome.Ok(null)
            return Outcome.Ok(parseJson3Captions(body).takeIf { it.size > 1 })
        }
        return Outcome.Ok(null)
    }
}
