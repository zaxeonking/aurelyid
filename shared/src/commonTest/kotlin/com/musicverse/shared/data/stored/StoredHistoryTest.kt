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
 * Fixture SINTETIS meniru `musicverse:recent:v1` dan `musicverse:play-log:v1` (G3). Ekspektasi diambil dari
 * `parseRecentPlay`/`readRecentPlays`/`readPlayLog` legacy yang dijalankan di Node. Bagian `readJson` legacy
 * (kunci kosong/rusak/tak tersedia) adalah urusan Fase 10, jadi tidak ditiru di sini.
 */
class StoredHistoryTest {
    private val pid = "37i9dQZF1DXcBWIGoYBM5M"

    private fun json(text: String): JsonElement = Json.parseToJsonElement(text)

    private fun track(
        id: String,
        extra: String = "",
    ) = """{"id":"$id","title":"Judul $id","artists":"A, B","album":"Alb","duration":"3:05",""" +
        """"cover":"https://img/x.jpg","url":"https://open.spotify.com/track/${id}xx"$extra}"""

    private fun recent(
        id: String,
        at: Int,
        extra: String = "",
    ) = """{"track":${track(id)},"playedAt":$at$extra}"""

    private fun recentList(vararg entries: String) = json("""{"version":1,"items":[${entries.joinToString(",")}]}""")

    private fun parse(extra: String) = parseRecentPlay(json("""{"track":${track("a")},$extra}"""))

    @Test
    fun recentPlayKeepsValidPlaylistFieldsUntrimmed() {
        val r = parse(""""playedAt":1700,"playlistId":"$pid","playlistTitle":" Mix """")
        assertNotNull(r)
        assertEquals(TrackId("a"), r.track.id)
        assertEquals(1700L, r.playedAt)
        assertEquals(pid, r.playlistId)
        assertEquals(" Mix ", r.playlistTitle)
    }

    @Test
    fun recentPlayBadFieldsFallBackToDefaults() {
        assertEquals(0L, parse(""""playedAt":"x"""")?.playedAt)
        assertEquals(0L, parse(""""playedAt":-5,"playlistId":"${pid}x"""")?.playedAt)
        val shortId = parse(""""playedAt":5,"playlistId":"short","playlistTitle":"Mix"""")
        assertNotNull(shortId)
        assertNull(shortId.playlistId)
        assertNull(shortId.playlistTitle)
        val newline = parse(""""playedAt":5,"playlistId":"$pid\n"""")
        assertNotNull(newline)
        assertNull(newline.playlistId)
    }

    @Test
    fun recentPlayBlankOrOrphanTitleIsDropped() {
        val blank = parse(""""playedAt":5,"playlistId":"$pid","playlistTitle":"   """")
        assertNotNull(blank)
        assertEquals(pid, blank.playlistId)
        assertNull(blank.playlistTitle)
        val orphan = parse(""""playedAt":5,"playlistTitle":"Tanpa id"""")
        assertNotNull(orphan)
        assertNull(orphan.playlistTitle)
    }

    @Test
    fun recentPlayNeedsValidTrack() {
        assertNull(parseRecentPlay(json("""{"track":{"id":"","title":"t","url":"u"},"playedAt":5}""")))
        assertNull(parseRecentPlay(json("""{"playedAt":5}""")))
        assertNull(parseRecentPlay(json("[]")))
    }

    @Test
    fun recentWrapperInvalidIsRecovered() {
        assertEquals(StorageHealth.Recovered, readRecentPlays(json("""{"version":2,"items":[]}""")).health)
        assertEquals(StorageHealth.Recovered, readRecentPlays(json("""{"version":1}""")).health)
        assertEquals(StorageHealth.Recovered, readRecentPlays(json("null")).health)
        assertTrue(readRecentPlays(json("[]")).items.isEmpty())
    }

    @Test
    fun recentSortsNewestFirstDedupesAndMarksDroppedEntriesRecovered() {
        val bad = """{"bad":1}"""
        val list = recentList(recent("a", 10), recent("b", 30), bad, recent("c", 20), recent("a", 40), recent("d", 30))
        val r = readRecentPlays(list)
        val got = r.items.map { it.track.id.value to it.playedAt }
        assertEquals(listOf("a" to 40L, "b" to 30L, "d" to 30L, "c" to 20L), got)
        assertEquals(StorageHealth.Recovered, r.health)
    }

    @Test
    fun recentDuplicatesAloneKeepHealthOk() {
        val r = readRecentPlays(recentList(recent("a", 10), recent("a", 20), recent("b", 5)))
        assertEquals(listOf("a" to 20L, "b" to 5L), r.items.map { it.track.id.value to it.playedAt })
        assertEquals(StorageHealth.Ok, r.health)
    }

    @Test
    fun recentCapsAtTwentyKeepingNewest() {
        val r = readRecentPlays(recentList(*Array(25) { recent("t$it", it + 1) }))
        assertEquals(20, r.items.size)
        assertEquals("t24", r.items.first().track.id.value)
        assertEquals("t5", r.items.last().track.id.value)
        assertEquals(StorageHealth.Ok, r.health)
    }

    @Test
    fun recentDedupesByTitleAndArtistWhenNoSpotifyId() {
        fun local(
            id: String,
            title: String,
            artists: String,
            at: Int,
        ) = """{"track":{"id":"$id","title":"$title","artists":"$artists","url":"local:$id"},"playedAt":$at}"""
        val r = readRecentPlays(recentList(local("p", "Sama", "X", 5), local("q", " sama ", "x ", 9)))
        assertEquals(listOf("q" to 9L), r.items.map { it.track.id.value to it.playedAt })
        assertEquals(StorageHealth.Ok, r.health)
    }

    @Test
    fun playLogWithoutUsableItemsIsEmpty() {
        assertTrue(readPlayLog(json("5")).isEmpty())
        assertTrue(readPlayLog(json("null")).isEmpty())
        assertTrue(readPlayLog(json("[]")).isEmpty())
        assertTrue(readPlayLog(json("""{"version":1}""")).isEmpty())
    }

    @Test
    fun playLogIgnoresVersion() {
        val log = readPlayLog(json("""{"version":9,"items":[{"track":${track("a")},"at":5}]}"""))
        assertEquals(1, log.size)
        assertEquals(5L, log.single().at)
    }

    @Test
    fun playLogIsLenientSortedAndSkipsBadEntries() {
        val items =
            listOf(
                """{"track":${track("a")},"at":10}""",
                """{"track":${track("b")},"at":30,"native":true}""",
                """{"track":${track("c")},"at":30}""",
                """{"track":{"id":"","title":"","url":""},"at":20}""",
                """{"track":{"id":"x","title":"t","url":"u","artists":5,"album":null,"duration":7,"cover":{},""" +
                    """"mp3_url":"SECRET"},"at":-3.5}""",
                """{"track":${track("n")},"at":"5"}""",
                """{"track":{"id":"m","title":"t"},"at":5}""",
                """{"track":${track("o")},"at":15,"native":"true"}""",
                "[]",
                "7",
                "null",
                """{"track":[],"at":5}""",
            )
        val log = readPlayLog(json("""{"version":1,"items":[${items.joinToString(",")}]}"""))
        assertEquals(listOf("b", "c", "", "o", "a", "x"), log.map { it.track.id.value })
        assertEquals(listOf(30L, 30L, 20L, 15L, 10L, -3L), log.map { it.at })
        assertEquals(listOf(true, false, false, false, false, false), log.map { it.fromNativeJournal })
    }

    @Test
    fun playLogEntryWithEmptyStringsKeepsThemAndWrongTypesBecomeEmpty() {
        val log = readPlayLog(json("""{"items":[{"track":{"id":"","title":"","url":""},"at":20}]}"""))
        val empty = log.single().track
        assertEquals(TrackId(""), empty.id)
        assertEquals("", empty.title)
        assertEquals("", empty.externalUrl)
        assertNull(empty.coverUrl)
        assertNull(empty.durationSeconds)

        val raw = """{"id":"x","title":"t","url":"u","artists":5,"album":null,"duration":7,"cover":{}}"""
        val wrong = readPlayLog(json("""{"items":[{"track":$raw,"at":1}]}""")).single().track
        assertEquals("", wrong.artistText)
        assertEquals("", wrong.album)
        assertNull(wrong.durationSeconds)
        assertNull(wrong.coverUrl)
        assertNull(wrong.isrc)
    }

    @Test
    fun playLogFractionalTimeIsTruncated() {
        val log = readPlayLog(json("""{"items":[{"track":${track("p")},"at":15.9,"native":true}]}"""))
        assertEquals(15L, log.single().at)
        assertTrue(log.single().fromNativeJournal)
        val numeric = readPlayLog(json("""{"items":[{"track":${track("p")},"at":1,"native":1}]}"""))
        assertFalse(numeric.single().fromNativeJournal)
    }
}
