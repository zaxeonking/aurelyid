package com.musicverse.shared.data.remote

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.policy.TimeoutPolicy
import com.musicverse.shared.core.policy.withRequestTimeout
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Parameters
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException

/**
 * Lapisan GET tipis di atas Ktor (D9-3 b) untuk semua klien Fase 9. Padanan `requestJson` legacy
 * (`services/spotifyApi.ts`) tanpa teks pesan: galat berupa [MvError], bukan exception.
 *
 * Pemetaan galat (keputusan N1, `docs/migration/09-networking.md`):
 * - batas waktu habis = `Network(timedOut = true)` (legacy: kode `timeout`);
 * - exception apa pun dari pemanggilan HTTP selain pembatalan = `Network(timedOut = false)`. Common code tidak
 *   punya tipe I/O platform, dan legacy juga menganggap semua kegagalan `fetch` non-batal sebagai `network`;
 * - status bukan 2xx = `BadResponse("http_<status>")` (kode tetap, M3; isi body galat sengaja tidak dibaca);
 * - pembatalan korutin SELALU dilempar ulang (bukan galat; legacy: kode `aborted`).
 *
 * URL dan header tidak pernah masuk ke [MvError] atau log di kelas ini.
 */
class ApiHttp(
    private val client: HttpClient,
) {
    suspend fun getText(
        url: String,
        timeoutMs: Long,
        extraHeaders: Map<String, String> = emptyMap(),
    ): AppResult<String> =
        TimeoutPolicy(perRequestMs = timeoutMs, totalMs = timeoutMs).withRequestTimeout {
            execute {
                client.get(url) {
                    for ((name, value) in extraHeaders) header(name, value)
                }
            }
        }

    /** GET byte mentah (mis. Range probe signature FLAC); tidak mengubah payload biner menjadi teks. */
    suspend fun getBytes(
        url: String,
        timeoutMs: Long,
        extraHeaders: Map<String, String> = emptyMap(),
    ): AppResult<ByteArray> =
        TimeoutPolicy(perRequestMs = timeoutMs, totalMs = timeoutMs).withRequestTimeout {
            val response = try {
                client.get(url) {
                    for ((name, value) in extraHeaders) header(name, value)
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (e: Exception) {
                return@withRequestTimeout Outcome.Err(MvError.Network(timedOut = false))
            }
            if (!response.status.isSuccess()) return@withRequestTimeout Outcome.Err(MvError.BadResponse("http_${response.status.value}"))
            try {
                Outcome.Ok(response.body<ByteArray>())
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (e: Exception) {
                Outcome.Err(MvError.Network(timedOut = false))
            }
        }

    /**
     * POST badan JSON ([jsonBody] = teks JSON jadi). Pemetaan galat sama dengan [getText]. Irisan 9.5: pathfinder
     * Spotify (`pluginFetch` legacy method POST). `Content-Type` dipasang lewat `contentType`, bukan header mentah
     * (Ktor menolak header itu), jadi jangan menaruhnya di [extraHeaders].
     */
    suspend fun postJson(
        url: String,
        jsonBody: String,
        timeoutMs: Long,
        extraHeaders: Map<String, String> = emptyMap(),
    ): AppResult<String> =
        TimeoutPolicy(perRequestMs = timeoutMs, totalMs = timeoutMs).withRequestTimeout {
            execute {
                client.post(url) {
                    for ((name, value) in extraHeaders) header(name, value)
                    contentType(ContentType.Application.Json)
                    setBody(jsonBody)
                }
            }
        }

    /** PUT JSON untuk endpoint pembaruan resource (mis. Supabase Auth update user). */
    suspend fun putJson(
        url: String,
        jsonBody: String,
        timeoutMs: Long,
        extraHeaders: Map<String, String> = emptyMap(),
    ): AppResult<String> =
        TimeoutPolicy(perRequestMs = timeoutMs, totalMs = timeoutMs).withRequestTimeout {
            execute {
                client.put(url) {
                    for ((name, value) in extraHeaders) header(name, value)
                    contentType(ContentType.Application.Json)
                    setBody(jsonBody)
                }
            }
        }

    /**
     * POST `application/x-www-form-urlencoded` ([form] = pasangan nama-nilai; Ktor yang menyandikan). Dipakai penukaran
     * token OAuth (Spotify PKCE). Pemetaan galat sama dengan [getText]; isi [form] (kode, token) tidak pernah masuk
     * ke [MvError] atau log.
     */
    suspend fun postForm(
        url: String,
        form: Map<String, String>,
        timeoutMs: Long,
        extraHeaders: Map<String, String> = emptyMap(),
    ): AppResult<String> =
        TimeoutPolicy(perRequestMs = timeoutMs, totalMs = timeoutMs).withRequestTimeout {
            execute {
                client.post(url) {
                    for ((name, value) in extraHeaders) header(name, value)
                    setBody(
                        FormDataContent(
                            Parameters.build { for ((k, v) in form) append(k, v) },
                        ),
                    )
                }
            }
        }

    private suspend fun execute(send: suspend () -> HttpResponse): AppResult<String> {
        val response =
            try {
                send()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (e: Exception) {
                return Outcome.Err(MvError.Network(timedOut = false))
            }
        if (!response.status.isSuccess()) {
            return Outcome.Err(MvError.BadResponse("http_${response.status.value}"))
        }
        return try {
            Outcome.Ok(response.bodyAsText())
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (e: Exception) {
            Outcome.Err(MvError.Network(timedOut = false))
        }
    }
}
