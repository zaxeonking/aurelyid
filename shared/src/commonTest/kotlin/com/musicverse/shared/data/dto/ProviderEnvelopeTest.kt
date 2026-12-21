package com.musicverse.shared.data.dto

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.Outcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** Ekspektasi dari `getJson`/`getList` legacy yang dijalankan di Node dengan `pluginFetch` palsu (`08` §5). */
class ProviderEnvelopeTest {
    private fun size(body: String): Int {
        val result = parseProviderList(body, ProviderListKey.DEEZER)
        return assertIs<Outcome.Ok<List<kotlinx.serialization.json.JsonElement>>>(result).value.size
    }

    private fun errorDetail(body: String): String {
        val result = parseProviderList(body, ProviderListKey.DEEZER)
        val error = assertIs<Outcome.Err<MvError.BadResponse>>(result).error
        return error.detail
    }

    @Test
    fun truthyErrorFieldIsProviderError() {
        assertEquals(
            ProviderParseError.PROVIDER_ERROR,
            errorDetail("""{"error":{"type":"Exception","message":"Quota limit exceeded","code":4}}"""),
        )
        assertEquals(ProviderParseError.PROVIDER_ERROR, errorDetail("""{"error":{},"data":[]}"""))
        assertEquals(ProviderParseError.PROVIDER_ERROR, errorDetail("""{"error":"x","data":[]}"""))
        assertEquals(ProviderParseError.PROVIDER_ERROR, errorDetail("""{"error":[],"data":[]}"""))
    }

    @Test
    fun falsyErrorFieldIsNotAnError() {
        assertEquals(0, size("""{"error":0,"data":[]}"""))
        assertEquals(0, size("""{"error":"","data":[]}"""))
        assertEquals(1, size("""{"error":false,"data":[{"title":"a"}]}"""))
        assertEquals(1, size("""{"error":null,"data":[{"title":"a"}]}"""))
    }

    @Test
    fun nonListShapesGiveEmptyList() {
        assertEquals(0, size("[]"))
        assertEquals(0, size("\"x\""))
        assertEquals(0, size("5"))
        assertEquals(0, size("""{"data":{"a":1}}"""))
        assertEquals(0, size("{}"))
    }

    @Test
    fun itunesUsesResultsKey() {
        val result = parseProviderList("""{"results":[{"a":1},{"b":2}],"data":[]}""", ProviderListKey.ITUNES)
        assertEquals(2, assertIs<Outcome.Ok<List<kotlinx.serialization.json.JsonElement>>>(result).value.size)
    }

    @Test
    fun nullBodyAndInvalidJsonAreBadResponses() {
        assertEquals(ProviderParseError.NULL_BODY, errorDetail("null"))
        assertEquals(ProviderParseError.NOT_JSON, errorDetail("<html>"))
        assertEquals(ProviderParseError.NOT_JSON, errorDetail(""))
    }

    @Test
    fun nonObjectRowsAreSkippedByRowParsers() {
        val ok = parseProviderList("""{"data":[5,"x",{"title":"ok"}]}""", ProviderListKey.DEEZER)
        val rows = assertIs<Outcome.Ok<List<kotlinx.serialization.json.JsonElement>>>(ok).value
        assertEquals(listOf("ok"), parseDeezerTracks(rows).map { it.title })
        // Legacy melempar TypeError pada `null` di dalam daftar; Kotlin melewatinya (`08` D9).
        val withNull = parseProviderList("""{"data":[null,{"title":"ok"}]}""", ProviderListKey.DEEZER)
        val nullRows = assertIs<Outcome.Ok<List<kotlinx.serialization.json.JsonElement>>>(withNull).value
        assertEquals(listOf("ok"), parseDeezerTracks(nullRows).map { it.title })
    }
}
