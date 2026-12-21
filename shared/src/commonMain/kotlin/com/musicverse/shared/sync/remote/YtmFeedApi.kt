package com.musicverse.shared.sync.remote

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.remote.ApiHttp
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** `browse` publik tanpa login, bahasa dan wilayah Indonesia. Belum diuji terhadap server. */
class YtmFeedApi(
    private val http: ApiHttp,
    private val clientVersion: String = "1.20260222.01.00",
) {
    suspend fun home() = browse("FEmusic_home")

    suspend fun charts() = browse("FEmusic_charts")

    suspend fun moodsAndGenres() = browse("FEmusic_moods_and_genres")

    suspend fun newReleases() = browse("FEmusic_new_releases")

    suspend fun category(params: String) = browse("FEmusic_moods_and_genres_category", params)

    private suspend fun browse(
        browseId: String,
        params: String? = null,
    ): AppResult<JsonElement> {
        val body =
            buildJsonObject {
                put("browseId", browseId)
                params?.let { put("params", it) }
                putJsonObject("context") {
                    putJsonObject("client") {
                        put("clientName", "WEB_REMIX")
                        put("clientVersion", clientVersion)
                        put("hl", "id")
                        put("gl", "ID")
                    }
                }
            }
        val headers = mapOf("Origin" to YTM_ORIGIN, "Referer" to "$YTM_ORIGIN/", "Accept" to "application/json")
        val url = "$YTM_ORIGIN/youtubei/v1/browse?prettyPrint=false"
        return when (val r = http.postJson(url, body.toString(), 15_000L, headers)) {
            is Outcome.Ok -> parseJsonOrNull(r.value)?.let { Outcome.Ok(it) } ?: Outcome.Err(MvError.BadResponse("not_json"))
            is Outcome.Err -> r
        }
    }
}
