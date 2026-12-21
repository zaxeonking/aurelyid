package com.musicverse.shared.sync.remote

import com.musicverse.shared.animatedcover.isTrustedCanvasUrl
import kotlinx.serialization.json.JsonObject

internal val SPOTIFY_TRACK_ID = Regex("[A-Za-z0-9]{22}")
private val PLAIN_MP4 = Regex("""\.mp4(?:[?#]|$)""", RegexOption.IGNORE_CASE)

/**
 * Isi jawaban operasi partner `canvas` (`data.trackUnion.canvas.url`). Null bila lagu tanpa Canvas, bentuknya tak dikenal,
 * URL bukan https `*.scdn.co`, atau bukan berkas mp4 biasa (Canvas bertipe lain, mis. gambar, tidak dipakai).
 */
internal fun parseCanvasAnswer(data: JsonObject): String? {
    val canvas = data.at("trackUnion", "canvas") as? JsonObject ?: return null
    val url = canvas.at("url").str()?.trim() ?: return null
    return url.takeIf { isTrustedCanvasUrl(it) && PLAIN_MP4.containsMatchIn(it) }
}
