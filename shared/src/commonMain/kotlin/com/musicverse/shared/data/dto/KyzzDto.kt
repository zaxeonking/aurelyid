package com.musicverse.shared.data.dto

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.error.PlayerErrorCode
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.text.trimJs
import com.musicverse.shared.domain.track.isSafeHttpUrl
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/**
 * Isi `data` respons backend audio cadangan `app.kyzznekoo.my.id` ("Cadangan 1" di `plugins/thirdParty.ts`):
 * `{ status: true, data: { url, metadata?: { name, artist, album, duration, image } } }`
 * (dicocokkan dengan `src/plugins/thirdParty.ts` legacy v0.5.54.7, 12 Nov 2026).
 *
 * [audioUrl] adalah URL sementara pihak ketiga; [toString] tidak memuatnya (M3, seperti `PlaybackDataDto`).
 * Semua field metadata opsional dan "" bila tidak ada/bertipe salah. Hanya audio penuh: `preview` tidak dibaca.
 */
data class KyzzAudioDto(
    val audioUrl: String,
    val title: String,
    val artist: String,
    val album: String,
    /** Teks `m:ss` bila diketahui; BUKAN acuan (durasi sebenarnya dibaca dari audionya, verifikasi = Fase 18). */
    val duration: String,
    val image: String,
) {
    override fun toString(): String = "KyzzAudioDto(title=$title, artist=$artist, album=$album)"
}

/** Kode galat tambahan khusus kyzz; kode lain memakai [PlaybackParseError]. */
object KyzzParseError {
    const val NOT_JSON = "kyzz_not_json"
}

/**
 * Padanan pemeriksaan "Cadangan 1": bukan objek -> `not_object`; `status` bukan boolean sungguhan ->
 * `missing_status`; `status:false` -> `status_false`; `data` bukan objek -> `data_incomplete`; `data.url` kosong
 * setelah `trimJs` ATAU bukan http(s) aman -> [MvError.Playback] `NoAudio` (legacy `audioUrlOf` menyatukan keduanya
 * jadi "tidak memberi audio"). Hanya audio penuh; `preview` tidak pernah dibaca.
 */
fun parseKyzzResponse(body: JsonElement): Outcome<KyzzAudioDto, MvError> {
    fun bad(code: String) = Outcome.Err(MvError.BadResponse(code))

    val obj = body.asObjectOrNull() ?: return bad(PlaybackParseError.NOT_OBJECT)
    val status =
        (obj["status"] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
            ?: return bad(PlaybackParseError.MISSING_STATUS)
    if (!status) return bad(PlaybackParseError.STATUS_FALSE)

    val data = obj["data"].asObjectOrNull() ?: return bad(PlaybackParseError.DATA_INCOMPLETE)
    val url = data["url"].text().trimJs()
    if (url.isEmpty() || !isSafeHttpUrl(url)) return Outcome.Err(MvError.Playback(PlayerErrorCode.NoAudio))

    val meta = data["metadata"].asObjectOrNull()
    return Outcome.Ok(
        KyzzAudioDto(
            audioUrl = url,
            title = meta?.get("name").text(),
            artist = meta?.get("artist").text(),
            album = meta?.get("album").text(),
            duration = meta?.get("duration").text(),
            image = meta?.get("image").text(),
        ),
    )
}

/** Versi teks: JSON tidak valid -> [KyzzParseError.NOT_JSON]. */
fun parseKyzzResponse(body: String): Outcome<KyzzAudioDto, MvError> {
    val element =
        when (val parsed = parseJsonText(body, KyzzParseError.NOT_JSON)) {
            is Outcome.Err -> return parsed
            is Outcome.Ok -> parsed.value
        }
    return parseKyzzResponse(element)
}
