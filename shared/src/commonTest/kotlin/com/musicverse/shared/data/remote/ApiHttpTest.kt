package com.musicverse.shared.data.remote

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.Outcome
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class ApiHttpTest {
    @Test
    fun returnsBodyAndSendsUrlAndHeaders() =
        runTest {
            var seenUrl: String? = null
            var seenAccept: String? = null
            val http =
                ApiHttp(
                    HttpClient(
                        MockEngine { request ->
                            seenUrl = request.url.toString()
                            seenAccept = request.headers["Accept"]
                            respond(content = "{\"ok\":1}", status = HttpStatusCode.OK)
                        },
                    ),
                )

            val result = http.getText("https://example.test/a?x=1", 1_000, mapOf("Accept" to "application/json"))

            assertEquals(Outcome.Ok("{\"ok\":1}"), result)
            assertEquals("https://example.test/a?x=1", seenUrl)
            assertEquals("application/json", seenAccept)
        }

    @Test
    fun nonSuccessStatusBecomesBadResponseWithStatusCode() =
        runTest {
            for (status in listOf(HttpStatusCode.BadRequest, HttpStatusCode.NotFound, HttpStatusCode.TooManyRequests)) {
                val http =
                    ApiHttp(HttpClient(MockEngine { respond(content = "{\"message\":\"x\"}", status = status) }))
                val result = http.getText("https://example.test/", 1_000)
                assertEquals(Outcome.Err(MvError.BadResponse("http_${status.value}")), result)
            }
            val server = ApiHttp(HttpClient(MockEngine { respond(content = "", status = HttpStatusCode.BadGateway) }))
            assertEquals(
                Outcome.Err(MvError.BadResponse("http_502")),
                server.getText("https://example.test/", 1_000),
            )
        }

    @Test
    fun exceptionFromEngineBecomesNetworkErrorNotTimeout() =
        runTest {
            val http = ApiHttp(HttpClient(MockEngine { throw IllegalStateException("boom") }))

            val result = http.getText("https://example.test/", 1_000)

            assertEquals(Outcome.Err(MvError.Network(timedOut = false)), result)
        }

    @Test
    fun hangingRequestBecomesTimeout() =
        runTest {
            val http = ApiHttp(HttpClient(MockEngine { awaitCancellation() }))

            val result = http.getText("https://example.test/", 50)

            assertEquals(Outcome.Err(MvError.Network(timedOut = true)), result)
        }
}
