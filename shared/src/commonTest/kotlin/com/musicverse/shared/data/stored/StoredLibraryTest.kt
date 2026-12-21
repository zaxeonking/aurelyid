package com.musicverse.shared.data.stored

import com.musicverse.shared.core.error.StorageHealth
import com.musicverse.shared.domain.playlist.PlaylistKind
import com.musicverse.shared.domain.track.TrackId
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * Fixture SINTETIS meniru bentuk `musicverse:library:v1` (kode `libraryStorage.ts`); data pengguna asli belum
 * tersedia (G3). Ekspektasi diambil dari fungsi parse legacy yang dijalankan di Node.
 */
class StoredLibraryTest {
    private val pid = "37i9dQZF1DXcBWIGoYBM5M"

    private fun json(text: String): JsonElement = Json.parseToJsonElement(text)

    private fun track(
        id: String,
        extra: String = "",
    ) = """{"id":"$id","title":"Judul $id","artists":"A, B","album":"Alb","duration":"3:05",
        |"cover":"https://img/x.jpg","url":"https://open.spotify.com/track/${id}xx"$extra}
    """.trimMargin()

    private fun playlist(
        id: String = pid,
        url: String = "https://open.spotify.com/playlist/$pid?si=1",
        extra: String = """"author":"Ani"""",
        tracks: String = """${track("a")},${track("a")},${track("b")},{"bad":1}""",
        savedAt: String = "1700000000000",
    ) = """{"id":"$id","url":"$url","title":" Mix ","cover":"c",$extra,"tracks":[$tracks],"savedAt":$savedAt}"""

    @Test
    fun storedTrackKeepsOnlyWhitelistedFields() {
        val t = parseStoredTrack(json(track("0-abc", ""","mp3_url":"SECRET","audioUrl":"S2","isrc":"X"""")))
        assertNotNull(t)
        assertEquals(TrackId("0-abc"), t.id)
        assertEquals("Judul 0-abc", t.title)
        assertEquals(185, t.durationSeconds)
        assertEquals("https://img/x.jpg", t.coverUrl)
        assertNull(t.isrc) // legacy juga membuang isrc saat menyimpan
    }

    @Test
    fun storedTrackRequiresIdTitleUrl() {
        assertNull(parseStoredTrack(json(track("a").replace("\"id\":\"a\"", "\"id\":\"\""))))
        assertNull(parseStoredTrack(json(track("a").replace("Judul a", "  "))))
        assertNull(parseStoredTrack(json("""{"id":"a","title":"t","url":" "}""")))
        assertNull(parseStoredTrack(json("[]")))
        assertNull(parseStoredTrack(json("null")))
    }

    @Test
    fun storedTrackWrongTypesBecomeEmptyAndTextIsNotTrimmed() {
        val t =
            parseStoredTrack(
                json("""{"id":"1","title":" T ","url":" u ","artists":5,"album":null,"duration":{},"cover":true}"""),
            )
        assertNotNull(t)
        assertEquals(" T ", t.title)
        assertEquals(" u ", t.externalUrl)
        assertEquals("", t.artistText)
        assertEquals("", t.album)
        assertNull(t.durationSeconds)
        assertNull(t.coverUrl)
    }

    @Test
    fun savedPlaylistNormalizesAndDedupesTracks() {
        val saved = parseSavedPlaylist(json(playlist()))
        assertNotNull(saved)
        val p = saved.playlist
        assertEquals(pid, p.id)
        assertEquals("https://open.spotify.com/playlist/$pid", p.url)
        assertEquals("Mix", p.title)
        assertEquals("Ani", p.author)
        assertEquals(PlaylistKind.Remote, p.kind)
        assertEquals(listOf("a", "b"), p.tracks.map { it.id.value }) // ID ganda dan entri rusak dibuang
        assertEquals(1700000000000L, saved.savedAt)
    }

    @Test
    fun savedPlaylistRejections() {
        assertNull(parseSavedPlaylist(json(playlist(extra = """"author":null"""))))
        assertNull(parseSavedPlaylist(json(playlist(extra = """"author":3"""))))
        assertNull(parseSavedPlaylist(json(playlist(id = "other"))))
        assertNull(parseSavedPlaylist(json(playlist().replace("\"tracks\":[", "\"tracks\":\"x\",\"x\":["))))
    }

    @Test
    fun emptyAuthorIsDropped() {
        assertNull(parseSavedPlaylist(json(playlist(extra = "\"author\":\"\"")))!!.playlist.author)
    }

    @Test
    fun invalidSavedAtBecomesZero() {
        assertEquals(0L, parseSavedPlaylist(json(playlist(savedAt = "-5")))!!.savedAt)
    }

    @Test
    fun searchResultKeepsKeywordUrlAndHasNoAuthor() {
        val raw =
            """{"id":"s1","url":" kata kunci ","title":" T ","cover":"","source":"search","author":"zz",
              |"tracks":[${track("0-a")}],"savedAt":"x"}
            """.trimMargin()
        val saved = parseSavedPlaylist(json(raw))
        assertNotNull(saved)
        assertEquals(PlaylistKind.SearchResult, saved.playlist.kind)
        assertEquals("kata kunci", saved.playlist.url)
        assertEquals("T", saved.playlist.title)
        assertNull(saved.playlist.author)
        assertNull(saved.playlist.coverUrl)
        assertEquals(0L, saved.savedAt)
    }

    @Test
    fun searchResultWithoutTracksIsRejected() {
        assertNull(parseSavedPlaylist(json("""{"id":"s1","url":"k","title":"T","source":"search","tracks":[]}""")))
    }

    @Test
    fun readSavedPlaylistsHealthyList() {
        val read = readSavedPlaylists(json("""{"version":1,"playlists":[${playlist()}]}"""))
        assertEquals(StorageHealth.Ok, read.health)
        assertEquals(1, read.items.size)
    }

    @Test
    fun readSavedPlaylistsBadWrapperIsRecovered() {
        for (raw in listOf("""{"version":2,"playlists":[]}""", """{"version":1}""", "[]", "null")) {
            val read = readSavedPlaylists(json(raw))
            assertEquals(StorageHealth.Recovered, read.health, raw)
            assertEquals(0, read.items.size, raw)
        }
    }

    @Test
    fun readSavedPlaylistsDropsInvalidEntriesAndMarksRecovered() {
        val read = readSavedPlaylists(json("""{"version":1,"playlists":[${playlist()},{"id":1}]}"""))
        assertEquals(StorageHealth.Recovered, read.health)
        assertEquals(1, read.items.size)
    }

    @Test
    fun readSavedPlaylistsDuplicateIdKeepsNewestInFirstPosition() {
        val other = "AAAAAAAAAAAAAAAAAAAAAA"
        val raw =
            """{"version":1,"playlists":[
              |${playlist(savedAt = "100")},
              |${playlist(id = other, url = "https://open.spotify.com/playlist/$other", savedAt = "50")},
              |${playlist(savedAt = "200")}]}
            """.trimMargin()
        val read = readSavedPlaylists(json(raw))
        assertEquals(StorageHealth.Recovered, read.health)
        assertEquals(listOf(pid, other), read.items.map { it.playlist.id })
        assertEquals(200L, read.items[0].savedAt)
    }

    @Test
    fun readSavedPlaylistsDropsSearchEntriesSilentlyAndCapsAtThirty() {
        val search = """{"id":"s1","url":"k","title":"T","source":"search","tracks":[${track("0-a")}]}"""
        val read = readSavedPlaylists(json("""{"version":1,"playlists":[$search,${playlist()}]}"""))
        assertEquals(StorageHealth.Ok, read.health)
        assertEquals(listOf(pid), read.items.map { it.playlist.id })

        val many =
            (0 until 35).joinToString(",") { i ->
                val id = i.toString().padStart(22, 'A')
                playlist(id = id, url = "https://open.spotify.com/playlist/$id")
            }
        val capped = readSavedPlaylists(json("""{"version":1,"playlists":[$many]}"""))
        assertEquals(30, capped.items.size)
    }
}
