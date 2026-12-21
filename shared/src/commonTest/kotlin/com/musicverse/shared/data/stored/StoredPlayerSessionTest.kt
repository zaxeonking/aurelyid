package com.musicverse.shared.data.stored

import com.musicverse.shared.domain.player.PlayerPrefs
import com.musicverse.shared.domain.player.RepeatMode
import com.musicverse.shared.domain.player.SavedSession
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * Fixture SINTETIS meniru `musicverse.player.prefs.v1`, `musicverse.player.queue.v1`, dan
 * `musicverse.player.position.v1` (G3). Ekspektasi dari `loadPrefs`, `loadPlayerSession`, dan `savedPositionAt`
 * legacy yang dijalankan di Node dengan `safeStorage` sungguhan di atas localStorage palsu [V]. Kunci kosong/rusak
 * (`readJson` bukan `ok`) = argumen `null` di sini; membaca kunci itu sendiri = Fase 10.
 */
class StoredPlayerSessionTest {
    private fun json(text: String): JsonElement = Json.parseToJsonElement(text)

    private fun trackJson(
        id: String,
        extra: String = "",
        title: String = "T$id",
    ) = """{"id":"$id","title":"$title","artists":"A","album":"Al","duration":"3:05","cover":"",""" +
        """"url":"https://open.spotify.com/track/$id"$extra}"""

    private fun queueJson(
        index: String = "1",
        order: String = "null",
        tracks: List<String> = listOf(trackJson("a"), trackJson("b"), trackJson("c")),
    ): JsonElement = json("""{"v":1,"index":$index,"shuffleOrder":$order,"tracks":[${tracks.joinToString(",")}]}""")

    private fun positionJson(
        trackId: String = "b",
        seconds: String = "42.5",
        at: String = "1700000000000",
    ): JsonElement = json("""{"v":1,"trackId":"$trackId","seconds":$seconds,"at":$at}""")

    private fun session(
        queue: JsonElement?,
        position: JsonElement? = null,
    ): SavedSession? = readPlayerSession(queue, position)

    // --- preferensi [V] ---

    private val defaults = PlayerPrefs(shuffle = true, repeat = RepeatMode.Off, crossfadeSeconds = 0)

    @Test
    fun missingOrNonObjectPrefsAreDefaults() {
        assertEquals(defaults, readPlayerPrefs(null))
        assertEquals(defaults, readPlayerPrefs(json("null")))
        assertEquals(defaults, readPlayerPrefs(json("5")))
        assertEquals(defaults, readPlayerPrefs(json("\"a\"")))
        assertEquals(defaults, readPlayerPrefs(json("[1,2]")))
        assertEquals(defaults, readPlayerPrefs(json("{}")))
    }

    @Test
    fun fullPrefsAreRead() {
        assertEquals(
            PlayerPrefs(true, RepeatMode.One, 8),
            readPlayerPrefs(json("""{"shuffle":true,"repeat":"one","crossfadeSeconds":8}""")),
        )
        assertEquals(
            PlayerPrefs(true, RepeatMode.Once, 0),
            readPlayerPrefs(json("""{"shuffle":true,"repeat":"once","crossfadeSeconds":0}""")),
        )
    }

    @Test
    fun wrongTypedPrefsFallBackFieldByField() {
        // "true" string, "ONE" huruf besar, "5" string: semuanya bawaan.
        assertEquals(defaults, readPlayerPrefs(json("""{"shuffle":"true","repeat":"ONE","crossfadeSeconds":"5"}""")))
        assertEquals(PlayerPrefs(true, RepeatMode.Off, 3), readPlayerPrefs(json("""{"shuffle":true}""")))
    }

    @Test
    fun crossfadeMustBeOneOfTheOptionsAsANumber() {
        assertEquals(12, readPlayerPrefs(json("""{"crossfadeSeconds":12.0}""")).crossfadeSeconds)
        assertEquals(0, readPlayerPrefs(json("""{"crossfadeSeconds":-0}""")).crossfadeSeconds)
        assertEquals(0, readPlayerPrefs(json("""{"crossfadeSeconds":4}""")).crossfadeSeconds)
        assertEquals(0, readPlayerPrefs(json("""{"crossfadeSeconds":3.5}""")).crossfadeSeconds)
        assertEquals(0, readPlayerPrefs(json("""{"crossfadeSeconds":null}""")).crossfadeSeconds)
    }

    // --- sesi: kasus sah [V] ---

    @Test
    fun basicSessionRestoresQueueAndIndex() {
        val s = session(queueJson())
        assertNotNull(s)
        assertEquals(listOf("a", "b", "c"), s.queue.map { it.id.value })
        assertEquals(1, s.index)
        assertNull(s.shuffleOrder)
        assertEquals(0.0, s.positionSeconds)
    }

    @Test
    fun restoredTracksAreMappedLikeStoredTracks() {
        val t = session(queueJson())!!.queue[1]
        assertEquals("Tb", t.title)
        assertEquals("A", t.artistText)
        assertEquals("Al", t.album)
        assertEquals(185, t.durationSeconds)
        assertNull(t.coverUrl)
        assertEquals("https://open.spotify.com/track/b", t.externalUrl)
        assertNull(t.isrc)
    }

    @Test
    fun extraTrackFieldsAreDropped() {
        val withExtras = trackJson("a", extra = ",\"x\":1,\"isrc\":\"I\"")
        val s = session(queueJson(tracks = listOf(withExtras, trackJson("b"), trackJson("c"))))
        assertNotNull(s)
        assertNull(s.queue[0].isrc)
    }

    @Test
    fun versionIsNotChecked() {
        val oldStyle = json("""{"v":9,"index":0,"tracks":[${trackJson("a")}]}""")
        assertEquals(listOf("a"), session(oldStyle)!!.queue.map { it.id.value })
        val noVersion = json("""{"index":0,"tracks":[${trackJson("a")}]}""")
        assertEquals(0, session(noVersion)!!.index)
    }

    @Test
    fun integerValuedFloatsAreAcceptedForIndexAndOrder() {
        assertEquals(1, session(queueJson(index = "1.0"))!!.index)
        assertEquals(0, session(queueJson(index = "-0"))!!.index)
        assertEquals(listOf(2, 0, 1), session(queueJson(order = "[2.0,0.0,1.0]"))!!.shuffleOrder)
    }

    // --- sesi: urutan acak [V] ---

    @Test
    fun validShuffleOrderIsKept() {
        assertEquals(listOf(2, 0, 1), session(queueJson(order = "[2,0,1]"))!!.shuffleOrder)
    }

    @Test
    fun invalidShuffleOrderIsDroppedButSessionSurvives() {
        for (bad in listOf("[0,0,1]", "[0,1]", "[0,1,3]", "[0,1,2.5]", "[\"0\",\"1\",\"2\"]", "\"x\"", "[0,1,-1]")) {
            val s = session(queueJson(order = bad))
            assertNotNull(s, bad)
            assertNull(s.shuffleOrder, bad)
            assertEquals(1, s.index, bad)
        }
    }

    // --- sesi: ditolak seluruhnya [V] ---

    @Test
    fun badIndexRejectsWholeSession() {
        for (bad in listOf("-1", "3", "1.5", "\"1\"", "null", "true")) {
            assertNull(session(queueJson(index = bad)), bad)
        }
        assertNull(session(json("""{"v":1,"tracks":[${trackJson("a")}]}""")))
    }

    @Test
    fun oneBadTrackRejectsWholeSession() {
        assertNull(session(queueJson(tracks = listOf(trackJson("a"), """{"id":"b"}""", trackJson("c")))))
        assertNull(session(queueJson(tracks = listOf(trackJson("a"), "null", trackJson("c")))))
        assertNull(session(queueJson(tracks = listOf(trackJson("a"), trackJson("b", title = "   "), trackJson("c")))))
    }

    @Test
    fun duplicateTrackIdRejectsWholeSession() {
        assertNull(session(queueJson(tracks = listOf(trackJson("a"), trackJson("a"), trackJson("c")))))
    }

    @Test
    fun emptyOrMalformedQueueIsNull() {
        assertNull(session(json("""{"v":1,"index":0,"tracks":[]}""")))
        assertNull(session(json("""{"v":1,"index":0,"tracks":{}}""")))
        assertNull(session(json("[1,2]")))
        assertNull(session(null))
        assertNull(session(json("null")))
    }

    // --- sesi: posisi [V] ---

    @Test
    fun positionIsUsedOnlyForTheActiveTrack() {
        val q = queueJson()
        assertEquals(42.5, session(q, positionJson())!!.positionSeconds)
        assertEquals(0.0, session(q, positionJson(trackId = "a"))!!.positionSeconds)
    }

    @Test
    fun nonPositiveOrWrongTypedPositionIsZero() {
        val q = queueJson()
        assertEquals(0.0, session(q, positionJson(seconds = "0"))!!.positionSeconds)
        assertEquals(0.0, session(q, positionJson(seconds = "-3"))!!.positionSeconds)
        assertEquals(0.0, session(q, positionJson(seconds = "\"9\""))!!.positionSeconds)
        assertEquals(0.0, session(q, json("[[]]"))!!.positionSeconds)
        assertEquals(0.0, session(q, null)!!.positionSeconds)
    }

    @Test
    fun positionAtIsNotRequiredForRestoring() {
        val q = queueJson()
        assertEquals(5.0, session(q, positionJson(seconds = "5", at = "-12.5"))!!.positionSeconds)
        assertEquals(5.0, session(q, positionJson(seconds = "5", at = "\"12\""))!!.positionSeconds)
    }

    // --- savedPositionAt [V] ---

    @Test
    fun savedPositionAtReadsFiniteNumbers() {
        assertEquals(1_700_000_000_000.0, readSavedPositionAt(positionJson()))
        assertEquals(-12.5, readSavedPositionAt(positionJson(at = "-12.5")))
    }

    @Test
    fun savedPositionAtIsZeroWhenUnknown() {
        assertEquals(0.0, readSavedPositionAt(positionJson(at = "\"12\"")))
        assertEquals(0.0, readSavedPositionAt(positionJson(at = "null")))
        assertEquals(0.0, readSavedPositionAt(json("""{"trackId":"b","seconds":5}""")))
        assertEquals(0.0, readSavedPositionAt(json("[[]]")))
        assertEquals(0.0, readSavedPositionAt(null))
    }
}
