package com.musicverse.shared.search

import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import com.musicverse.shared.domain.playlist.PlaylistKind
import com.musicverse.shared.domain.playlist.RemotePlaylist
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class LastPlaylistStoreTest {
    private val id = "37i9dQZF1DXcBWIGoYBM5M"
    private val url = "https://open.spotify.com/playlist/$id"
    private val store = InMemoryKeyValueStore()
    private val last = LastPlaylistStore(store)

    private fun playlist(kind: PlaylistKind = PlaylistKind.Remote) =
        RemotePlaylist(
            id = id,
            url = url,
            title = "Top",
            coverUrl = "https://c/1.jpg",
            author = "Spotify",
            tracks =
                listOf(
                    Track(
                        TrackId("0-AAA"),
                        "Lagu A",
                        "X, Y",
                        "Alb",
                        185,
                        "https://c/a.jpg",
                        "https://open.spotify.com/track/AAA",
                        null,
                    ),
                ),
            kind = kind,
            related = emptyList(),
        )

    @Test
    fun roundTripKeepsEverythingTheUiNeeds() =
        runTest {
            last.save(playlist())
            assertEquals(playlist(), last.load())
        }

    @Test
    fun writesTheLegacyShape() =
        runTest {
            last.save(playlist())
            val json = Json.parseToJsonElement(assertNotNull(store.get(LAST_PLAYLIST_KEY))).jsonObject
            assertEquals("https://c/1.jpg", json["cover"]?.jsonPrimitive?.content)
            val track = json.getValue("tracks").toString()
            assertEquals(true, track.contains("\"artists\":\"X, Y\""))
            assertEquals(true, track.contains("\"duration\":\"3:05\""))
            assertEquals(true, track.contains("\"cover\":\"https://c/a.jpg\""))
        }

    @Test
    fun readsDataWrittenByLegacy() =
        runTest {
            store.set(
                LAST_PLAYLIST_KEY,
                """{"id":"$id","url":"$url","title":"Top","cover":"https://c/1.jpg","author":"Spotify",
                |"tracks":[{"id":"0-AAA","title":"Lagu A","artists":"X, Y","album":"Alb","duration":"3:05",
                |"cover":"https://c/a.jpg","url":"https://open.spotify.com/track/AAA"}]}
                """.trimMargin(),
            )
            assertEquals(playlist(), last.load())
        }

    @Test
    fun searchResultsAreNeverSaved() =
        runTest {
            last.save(playlist(PlaylistKind.SearchResult))
            assertNull(store.get(LAST_PLAYLIST_KEY))
        }

    @Test
    fun invalidStructureIsRemovedButUnreadableJsonIsLeftAlone() =
        runTest {
            store.set(LAST_PLAYLIST_KEY, """{"id":"x","title":"","url":"nope","cover":"","tracks":[]}""")
            assertNull(last.load())
            assertNull(store.get(LAST_PLAYLIST_KEY))

            store.set(LAST_PLAYLIST_KEY, "{bukan json")
            assertNull(last.load())
            assertNotNull(store.get(LAST_PLAYLIST_KEY))
        }

    @Test
    fun clearRemovesTheKey() =
        runTest {
            last.save(playlist())
            last.clear()
            assertNull(store.get(LAST_PLAYLIST_KEY))
            assertNull(last.load())
        }
}
