package com.musicverse.shared.data.remote

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode

/** Jawaban palsu untuk satu permintaan. */
internal class Reply(
    val body: String,
    val status: HttpStatusCode = HttpStatusCode.OK,
)

/** `ApiHttp` di atas `MockEngine` (tanpa internet). Setiap URL yang diminta dicatat di [requests]. */
internal fun fakeApiHttp(
    requests: MutableList<String> = mutableListOf(),
    handler: (String) -> Reply,
): ApiHttp =
    ApiHttp(
        HttpClient(
            MockEngine { request ->
                val url = request.url.toString()
                requests.add(url)
                val reply = handler(url)
                respond(content = reply.body, status = reply.status)
            },
        ),
    )

internal fun dataBody(vararg rows: String): String = "{\"data\":[${rows.joinToString(",")}]}"

internal fun resultsBody(vararg rows: String): String = "{\"results\":[${rows.joinToString(",")}]}"

internal fun deezerTrackJson(
    id: Int,
    title: String,
    artist: String = "Art",
): String =
    "{\"id\":$id,\"title\":\"$title\",\"duration\":185,\"link\":\"https://www.deezer.com/track/$id\"," +
        "\"artist\":{\"name\":\"$artist\"},\"album\":{\"title\":\"Alb\",\"cover_medium\":\"https://img.test/c.jpg\"}}"

internal fun itunesArtistJson(
    id: Int,
    name: String,
): String = "{\"wrapperType\":\"artist\",\"artistId\":$id,\"artistName\":\"$name\"}"

internal fun itunesTrackJson(
    id: Int,
    title: String,
    artist: String = "Art",
): String =
    "{\"wrapperType\":\"track\",\"trackId\":$id,\"trackName\":\"$title\",\"artistName\":\"$artist\"," +
        "\"collectionName\":\"Alb\",\"trackTimeMillis\":200000," +
        "\"artworkUrl100\":\"https://img.test/100x100bb.jpg\",\"trackViewUrl\":\"https://music.test/$id\"}"
