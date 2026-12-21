package com.musicverse.shared.data.remote

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.share.ShareBackend
import com.musicverse.shared.share.ShareErrors
import com.musicverse.shared.share.ShareMode
import com.musicverse.shared.share.ShareReceipt
import com.musicverse.shared.share.SharedPlaylist
import com.musicverse.shared.share.parseSharedPlaylist
import com.musicverse.shared.share.tracksJson
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

private const val SHARE_TIMEOUT_MS = 15_000L

/**
 * Klien bagikan ke satu proyek Supabase lewat fungsi RPC (`/rest/v1/rpc/<nama>`; skema: `docs/supabase/anon-share-schema.sql`).
 * Hanya kunci PUBLIK (`sb_publishable_...`) yang boleh dipakai di sini, dikirim lewat header `apikey` SAJA (kunci publik
 * bukan JWT, jadi TIDAK ditaruh di `Authorization`). Kosong = [MvError.Unsupported]. Satu kelas untuk kedua mode: yang
 * beda hanya proyek (URL + kunci) dan [mode].
 *
 * Server selalu menjawab HTTP 200 dengan `{"ok":...}`; galat server dibawa sebagai [MvError.BadResponse] berkode
 * [ShareErrors]. Simpan TIDAK diulang otomatis (bisa membuat tautan ganda).
 */
class SupabaseShareBackend(
    private val http: ApiHttp,
    private val baseUrl: String?,
    private val publishableKey: String?,
    override val mode: ShareMode,
) : ShareBackend {
    private fun base(): String? = baseUrl?.trim()?.trimEnd('/')?.takeIf { it.startsWith("https://") }

    private fun key(): String? = publishableKey?.trim()?.takeIf { it.isNotEmpty() }

    override suspend fun create(
        playlist: SharedPlaylist,
        playlistId: String,
    ): AppResult<ShareReceipt> =
        rpc(
            "save_shared_playlist",
            buildJsonObject {
                put("p_title", playlist.title)
                put("p_tracks", playlist.tracksJson())
            },
        ) { obj ->
            val code = text(obj, "code")
            val token = text(obj, "token")
            if (code == null || token == null) bad() else Outcome.Ok(ShareReceipt(code, token))
        }

    override suspend fun fetch(code: String): AppResult<SharedPlaylist> =
        rpc("get_shared_playlist", buildJsonObject { put("p_code", code) }) { obj ->
            val title = text(obj, "title")
            val parsed = title?.let { parseSharedPlaylist(it, obj["tracks"]) }
            if (parsed == null) bad() else Outcome.Ok(parsed)
        }

    override suspend fun update(
        code: String,
        manageToken: String,
        playlist: SharedPlaylist,
    ): AppResult<Unit> =
        rpc(
            "update_shared_playlist",
            buildJsonObject {
                put("p_code", code)
                put("p_token", manageToken)
                put("p_title", playlist.title)
                put("p_tracks", playlist.tracksJson())
            },
        ) { Outcome.Ok(Unit) }

    override suspend fun revoke(
        code: String,
        manageToken: String,
    ): AppResult<Unit> =
        rpc(
            "revoke_shared_playlist",
            buildJsonObject {
                put("p_code", code)
                put("p_token", manageToken)
            },
        ) { Outcome.Ok(Unit) }

    private fun text(
        obj: JsonObject,
        name: String,
    ): String? = (obj[name] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.takeIf { it.isNotEmpty() }

    private fun <T> bad(): AppResult<T> = Outcome.Err(MvError.BadResponse("share_response"))

    private suspend fun <T> rpc(
        function: String,
        body: JsonObject,
        onOk: (JsonObject) -> AppResult<T>,
    ): AppResult<T> {
        val url = base() ?: return Outcome.Err(MvError.Unsupported)
        val apiKey = key() ?: return Outcome.Err(MvError.Unsupported)
        val text =
            when (
                val sent =
                    http.postJson(
                        url = "$url/rest/v1/rpc/$function",
                        jsonBody = body.toString(),
                        timeoutMs = SHARE_TIMEOUT_MS,
                        extraHeaders = mapOf("apikey" to apiKey, "Accept" to "application/json"),
                    )
            ) {
                is Outcome.Err -> return sent
                is Outcome.Ok -> sent.value
            }
        val parsed =
            try {
                Json.parseToJsonElement(text)
            } catch (e: Exception) {
                null
            }
        val obj = parsed as? JsonObject ?: return bad()
        val ok = (obj["ok"] as? JsonPrimitive)?.booleanOrNull ?: return bad()
        if (!ok) {
            val code = (obj["error"] as? JsonPrimitive)?.contentOrNull
            return Outcome.Err(MvError.BadResponse(mapError(code)))
        }
        return onOk(obj)
    }

    private fun mapError(code: String?): String =
        when (code) {
            "rate_limited" -> ShareErrors.RATE_LIMITED
            "not_found" -> ShareErrors.NOT_FOUND
            "forbidden" -> ShareErrors.FORBIDDEN
            "too_large" -> ShareErrors.TOO_LARGE
            "busy" -> ShareErrors.BUSY
            "invalid_title", "invalid_tracks", "empty", "invalid_code" -> ShareErrors.INVALID
            else -> "share_response"
        }
}
