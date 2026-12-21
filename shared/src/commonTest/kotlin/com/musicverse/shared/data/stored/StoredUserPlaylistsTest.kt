package com.musicverse.shared.data.stored

import com.musicverse.shared.core.error.StorageHealth
import com.musicverse.shared.domain.track.TrackId
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Fixture SINTETIS meniru bentuk `musicverse:my-playlists:v1` (`myPlaylistStorage.ts`); data pengguna asli belum
 * tersedia (G3). Ekspektasi diambil dari `parseMyPlaylist`/`readMyPlaylists` legacy yang dijalankan di Node.
 * Bagian `readJson` legacy (kunci kosong/rusak/tak tersedia) adalah urusan Fase 10, jadi tidak ditiru di sini.
 */
class StoredUserPlaylistsTest {
    private fun json(text: String): JsonElement = Json.parseToJsonElement(text)

    private fun track(id: String) =
        """{"id":"$id","title":"Judul $id","artists":"A, B","album":"Alb","duration":"3:05",""" +
            """"cover":"https://img/x.jpg","url":"https://open.spotify.com/track/${id}xx"}"""

    private fun pl(
        id: String,
        extra: String = "",
    ) = """{"id":"$id","name":"N $id","createdAt":10,"updatedAt":20,"tracks":[${track("a")}]$extra}"""

    private fun wrap(vararg entries: String) = json("""{"version":1,"playlists":[${entries.joinToString(",")}]}""")

    @Test
    fun parsesFullPlaylistWithDedupeAndTrim() {
        val raw =
            """{"id":"my-a","name":" Mix  Saya ","createdAt":100,"updatedAt":200,"sourceId":"S1","pinned":true,
            |"tracks":[${track("a")},${track("a")},${track("b")},{"bad":1}]}
            """.trimMargin()
        val p = parseUserPlaylist(json(raw))
        assertNotNull(p)
        assertEquals("my-a", p.id)
        assertEquals("Mix Saya", p.name)
        assertEquals(100L, p.createdAt)
        assertEquals(200L, p.updatedAt)
        assertEquals(listOf(TrackId("a"), TrackId("b")), p.tracks.map { it.id })
        assertEquals("S1", p.sourceId)
        assertTrue(p.pinned)
    }

    @Test
    fun likedPlaylistIsNeverPinnedAndKeepsStoredName() {
        val p = parseUserPlaylist(json("""{"id":"my-liked","name":"x","createdAt":5,"tracks":[],"pinned":true}"""))
        assertNotNull(p)
        assertFalse(p.pinned)
        assertEquals("x", p.name) // nama baku dipaksa oleh ensureLiked, bukan oleh parser
        assertEquals(5L, p.createdAt)
        assertEquals(5L, p.updatedAt)
        assertNull(p.sourceId)
    }

    @Test
    fun badTimestampsBecomeZeroAndUpdatedFallsBackToCreated() {
        val zero = parseUserPlaylist(json("""{"id":"my-b","name":"N","tracks":[],"updatedAt":"x","createdAt":-1}"""))
        assertNotNull(zero)
        assertEquals(0L, zero.createdAt)
        assertEquals(0L, zero.updatedAt)
        val fallback = parseUserPlaylist(json("""{"id":"my-e","name":"N","createdAt":50,"updatedAt":0,"tracks":[]}"""))
        assertNotNull(fallback)
        assertEquals(50L, fallback.updatedAt)
    }

    @Test
    fun emptySourceIdAndNonBooleanPinnedAreIgnored() {
        val rawA = """{"id":"my-d","name":"N","createdAt":50,"tracks":[],"sourceId":"","pinned":"true"}"""
        val a = parseUserPlaylist(json(rawA))
        assertNotNull(a)
        assertNull(a.sourceId)
        assertFalse(a.pinned)
        val rawB = """{"id":"my-e","name":"N","createdAt":50,"tracks":[],"sourceId":5,"pinned":1}"""
        val b = parseUserPlaylist(json(rawB))
        assertNotNull(b)
        assertNull(b.sourceId)
        assertFalse(b.pinned)
    }

    @Test
    fun invalidStructureIsRejected() {
        assertNull(parseUserPlaylist(json("""{"id":"abc","name":"N","tracks":[]}""")))
        assertNull(parseUserPlaylist(json("""{"id":"my-c","name":"   ","tracks":[]}""")))
        assertNull(parseUserPlaylist(json("""{"id":"my-c","name":"N","tracks":{}}""")))
        assertNull(parseUserPlaylist(json("""{"id":"my-c","name":"N"}""")))
        assertNull(parseUserPlaylist(json("""{"id":7,"name":"N","tracks":[]}""")))
        assertNull(parseUserPlaylist(json("""{"id":"my-f","name":5,"tracks":[]}""")))
        assertNull(parseUserPlaylist(json("[]")))
        assertNull(parseUserPlaylist(json("null")))
    }

    @Test
    fun keepsOnlyFirstThousandTracks() {
        val many = (0 until 1005).joinToString(",") { track("t$it") }
        val p = parseUserPlaylist(json("""{"id":"my-big","name":"Big","createdAt":1,"tracks":[$many]}"""))
        assertNotNull(p)
        assertEquals(1000, p.tracks.size)
        assertEquals(TrackId("t0"), p.tracks.first().id)
        assertEquals(TrackId("t999"), p.tracks.last().id)
    }

    @Test
    fun invalidWrapperIsRecovered() {
        assertEquals(StorageHealth.Recovered, readUserPlaylists(json("""{"version":2,"playlists":[]}""")).health)
        assertEquals(StorageHealth.Recovered, readUserPlaylists(json("""{"version":1}""")).health)
        assertEquals(StorageHealth.Recovered, readUserPlaylists(json("[]")).health)
        assertEquals(StorageHealth.Recovered, readUserPlaylists(json("null")).health)
        assertTrue(readUserPlaylists(json("[]")).items.isEmpty())
    }

    @Test
    fun readsValidListInOrderWithOkHealth() {
        val r = readUserPlaylists(wrap(pl("my-liked"), pl("my-a", ""","pinned":true"""), pl("my-b")))
        assertEquals(StorageHealth.Ok, r.health)
        assertEquals(listOf("my-liked", "my-a", "my-b"), r.items.map { it.id })
        assertEquals(listOf(false, true, false), r.items.map { it.pinned })
    }

    @Test
    fun droppedEntryMeansRecovered() {
        val r = readUserPlaylists(wrap(pl("my-a"), """{"bad":1}""", pl("my-b")))
        assertEquals(listOf("my-a", "my-b"), r.items.map { it.id })
        assertEquals(StorageHealth.Recovered, r.health)
    }

    @Test
    fun duplicateIdKeepsFirstNotNewest() {
        val first = """{"id":"my-a","name":"Pertama","updatedAt":99,"tracks":[]}"""
        val second = """{"id":"my-a","name":"Kedua","updatedAt":999,"tracks":[]}"""
        val r = readUserPlaylists(wrap(first, second))
        assertEquals(listOf("Pertama"), r.items.map { it.name })
        assertEquals(StorageHealth.Recovered, r.health)
    }

    @Test
    fun capsAtHundredPlaylists() {
        val over = readUserPlaylists(wrap(*Array(105) { pl("my-p$it") }))
        assertEquals(100, over.items.size)
        assertEquals("my-p99", over.items.last().id)
        assertEquals(StorageHealth.Recovered, over.health)
        val exact = readUserPlaylists(wrap(*Array(100) { pl("my-p$it") }))
        assertEquals(100, exact.items.size)
        assertEquals(StorageHealth.Ok, exact.health)
    }
}
