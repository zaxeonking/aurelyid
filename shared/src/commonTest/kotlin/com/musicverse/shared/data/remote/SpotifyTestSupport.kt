package com.musicverse.shared.data.remote

import com.musicverse.shared.core.time.Clock
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.content.TextContent

/** Satu permintaan yang dicatat [fakeSpotifyHttp]. */
internal class Req(
    val method: String,
    val url: String,
    val auth: String?,
    val body: String?,
)

/** `Clock` tetap: 1.700.000.000 detik epoch. */
internal val FIXED_CLOCK =
    object : Clock {
        override fun nowMs(): Long = 1_700_000_000_000L
    }

/** `ApiHttp` di atas `MockEngine` yang mencatat metode, URL, header Authorization, dan badan. */
internal fun fakeSpotifyHttp(
    requests: MutableList<Req> = mutableListOf(),
    handler: (Req) -> Reply,
): ApiHttp =
    ApiHttp(
        HttpClient(
            MockEngine { request ->
                val req =
                    Req(
                        method = request.method.value,
                        url = request.url.toString(),
                        auth = request.headers["Authorization"],
                        body = (request.body as? TextContent)?.text,
                    )
                requests.add(req)
                val reply = handler(req)
                respond(content = reply.body, status = reply.status)
            },
        ),
    )

internal fun nextDataPage(payload: String) =
    "<html><script id=\"__NEXT_DATA__\" type=\"application/json\">$payload</script></html>"

/** Halaman embed berisi token (kedaluwarsa jauh di masa depan) dan, bila diberi, sebuah entitas. */
internal fun embedWithToken(
    token: String,
    entityJson: String? = null,
): String {
    val entity = if (entityJson != null) ",\"state\":{\"data\":{\"entity\":$entityJson}}" else ""
    return nextDataPage(
        "{\"props\":{\"pageProps\":{\"session\":{\"accessToken\":\"$token\"," +
            "\"accessTokenExpirationTimestampMs\":1700003600000}$entity}}}",
    )
}

/** Embed dengan entitas tetapi tanpa token. */
internal fun embedEntityOnly(entityJson: String): String =
    nextDataPage("{\"props\":{\"pageProps\":{\"state\":{\"data\":{\"entity\":$entityJson}}}}}")

internal fun apiTrackJson(
    id: String,
    name: String,
): String =
    "{\"id\":\"$id\",\"name\":\"$name\",\"duration_ms\":185000," +
        "\"artists\":[{\"name\":\"Art\"}],\"album\":{\"name\":\"Alb\"}}"

/** Halaman `/v1/playlists/{id}/tracks` berisi lagu [tracks] (JSON objek track); [next] opsional. */
internal fun apiPage(
    vararg tracks: String,
    next: String? = null,
): String {
    val items = tracks.joinToString(",") { "{\"track\":$it}" }
    val nextPart = if (next != null) ",\"next\":\"$next\"" else ""
    return "{\"items\":[$items]$nextPart}"
}

/** Badan `/v1/search` berisi lagu [tracks]. */
internal fun searchPage(vararg tracks: String): String = "{\"tracks\":{\"items\":[${tracks.joinToString(",")}]}}"
