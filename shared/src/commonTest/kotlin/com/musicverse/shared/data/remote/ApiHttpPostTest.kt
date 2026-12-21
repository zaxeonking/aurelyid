package com.musicverse.shared.data.remote

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.Outcome
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ApiHttpPostTest {
    @Test
    fun postsJsonBodyWithMethodHeadersAndContentType() =
        runTest {
            var method: String? = null
            var body: String? = null
            var auth: String? = null
            var contentType: String? = null
            val http =
                ApiHttp(
                    HttpClient(
                        MockEngine { request ->
                            method = request.method.value
                            body = (request.body as? TextContent)?.text
                            auth = request.headers["Authorization"]
                            contentType = request.body.contentType?.toString()
                            respond(content = "{\"ok\":1}", status = HttpStatusCode.OK)
                        },
                    ),
                )

            val headers = mapOf("Authorization" to "Bearer t")
            val result = http.postJson("https://example.test/q", "{\"a\":1}", 1_000, headers)

            assertEquals(Outcome.Ok("{\"ok\":1}"), result)
            assertEquals("POST", method)
            assertEquals("{\"a\":1}", body)
            assertEquals("Bearer t", auth)
            assertTrue(contentType!!.startsWith("application/json"))
        }

    @Test
    fun postErrorsMapLikeGet() =
        runTest {
            val bad = ApiHttp(HttpClient(MockEngine { respond(content = "", status = HttpStatusCode.Forbidden) }))
            val forbidden = bad.postJson("https://example.test/", "{}", 1_000)
            assertEquals(Outcome.Err(MvError.BadResponse("http_403")), forbidden)
            val boom = ApiHttp(HttpClient(MockEngine { throw IllegalStateException("x") }))
            val failed = boom.postJson("https://example.test/", "{}", 1_000)
            assertEquals(Outcome.Err(MvError.Network(timedOut = false)), failed)
        }
}
