package com.musicverse.shared.data.remote

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.content.TextContent

/** Satu permintaan yang dicatat [fakeYoutubeHttp]: metode, URL, semua header (nama persis), dan badan teks. */
internal class YtReq(
    val method: String,
    val url: String,
    val headers: Map<String, String>,
    val body: String?,
)

/** `ApiHttp` di atas `MockEngine` yang mencatat metode, URL, header, dan badan (`Reply`: `ProviderTestSupport`). */
internal fun fakeYoutubeHttp(
    requests: MutableList<YtReq> = mutableListOf(),
    handler: (YtReq) -> Reply,
): ApiHttp =
    ApiHttp(
        HttpClient(
            MockEngine { request ->
                val req =
                    YtReq(
                        method = request.method.value,
                        url = request.url.toString(),
                        headers = request.headers.entries().associate { (name, values) -> name to values.first() },
                        body = (request.body as? TextContent)?.text,
                    )
                requests.add(req)
                val reply = handler(req)
                respond(content = reply.body, status = reply.status)
            },
        ),
    )

internal const val TEST_YTM_KEY = "AIzaSyTESTTESTTESTTESTTESTTESTTESTTEST1"
internal const val TEST_SUGGEST_KEY = "AIzaSyTESTTESTTESTTESTTESTTESTTESTTEST2"

internal val TEST_YT_ENDPOINTS =
    ApiEndpoints(youtubeMusicApiKey = TEST_YTM_KEY, youtubeMusicSuggestApiKey = TEST_SUGGEST_KEY)
