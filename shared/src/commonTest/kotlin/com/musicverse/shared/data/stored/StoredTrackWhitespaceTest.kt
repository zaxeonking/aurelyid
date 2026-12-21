package com.musicverse.shared.data.stored

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** "Kosong" untuk judul/URL = `trim()` JavaScript, bukan `isBlank` Kotlin (`08` M5). Ekspektasi dari legacy di Node. */
class StoredTrackWhitespaceTest {
    private fun parse(
        title: String,
        url: String = "https://open.spotify.com/track/axx",
    ) = parseStoredTrack(Json.parseToJsonElement("""{"id":"a","title":"$title","url":"$url"}"""))

    @Test
    fun jsWhitespaceOnlyTitleOrUrlIsRejected() {
        assertNull(parse("\\ufeff"))
        assertNull(parse("\\u00a0"))
        assertNull(parse("x", "\\ufeff"))
    }

    @Test
    fun controlCharacterIsNotWhitespaceForJs() {
        val t = parse("\\u001f")
        assertNotNull(t)
        assertEquals(1, t.title.length)
    }

    @Test
    fun surroundingSpacesAreKeptInStoredTitle() {
        assertEquals(" x ", parse(" x ")?.title)
    }
}
