package id.my.aurely.shared.data.remote

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.policy.TimeoutPolicy
import id.my.aurely.shared.core.policy.withRequestTimeout
import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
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
