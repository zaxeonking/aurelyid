package com.musicverse.shared.library

import com.musicverse.shared.domain.source.ManualPick
import com.musicverse.shared.domain.source.SourceHit
import com.musicverse.shared.domain.source.SourcePlugin
import com.musicverse.shared.domain.source.StreamSource
import com.musicverse.shared.domain.source.WantedTrack
import com.musicverse.shared.domain.source.toWanted
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun hit(
    id: String,
    title: String = "Judul $id",
) = SourceHit(id, title, "Artis", "", 200.0, "")

private class FakePlugin(
    override val id: String,
    override val displayName: String,
    private val hits: List<SourceHit>? = emptyList(),
) : SourcePlugin {
    val queries = ArrayList<String>()

    override suspend fun search(query: String): List<SourceHit> {
        queries.add(query)
        return hits ?: error("penyedia gagal")
    }

    override suspend fun streams(hitId: String): List<StreamSource> = emptyList()
}

private class FakePinStore : ManualPinStore {
    val pins = HashMap<String, ManualPick>()
    var failWrites = false

    override suspend fun pinFor(wanted: WantedTrack): ManualPick? = pins[wanted.title]

    override suspend fun pin(
        wanted: WantedTrack,
        pick: ManualPick,
    ): Boolean {
        if (failWrites) return false
        pins[wanted.title] = pick
        return true
    }

    override suspend fun forget(wanted: WantedTrack) {
        pins.remove(wanted.title)
    }
}

class ManualSearchTest {
    @Test
    fun defaultQueryIsTitlePlusArtistWithTidySpaces() {
        val t = Track(TrackId("x"), "  Judul   Lagu ", "A,  B", "", null, null, null, null)
        assertEquals("Judul Lagu A, B", defaultManualQuery(t))
        val blankArtist = Track(TrackId("y"), "Solo", "", "", null, null, null, null)
        assertEquals("Solo", defaultManualQuery(blankArtist))
    }

    @Test
    fun searchesEveryPluginInOrderAndDedupes() =
        runTest {
            val a = FakePlugin("ytmusic", "YouTube Music", listOf(hit("1"), hit("2"), hit("1"), hit(" ")))
            val b = FakePlugin("ytvideo", "YouTube", listOf(hit("1"), hit("9")))
            val result = ManualSearcher(listOf(a, b)).search("  lagu  ")
            assertEquals(listOf("ytmusic:1", "ytmusic:2", "ytvideo:1", "ytvideo:9"), result.picks.map { "${it.pluginId}:${it.hit.id}" })
            assertEquals("YouTube", result.picks[2].pluginName)
            assertEquals(listOf("lagu"), a.queries)
            assertTrue(result.failedPlugins.isEmpty())
        }

    @Test
    fun limitsResultsPerPlugin() =
        runTest {
            val many = FakePlugin("p", "P", (1..20).map { hit("h$it") })
            val result = ManualSearcher(listOf(many), perPlugin = 3).search("x")
            assertEquals(listOf("h1", "h2", "h3"), result.picks.map { it.hit.id })
        }

    @Test
    fun oneFailingPluginDoesNotHideTheOthers() =
        runTest {
            val ok = FakePlugin("ok", "OK", listOf(hit("1")))
            val bad = FakePlugin("bad", "Rusak", null)
            val result = ManualSearcher(listOf(bad, ok)).search("x")
            assertEquals(listOf("1"), result.picks.map { it.hit.id })
            assertEquals(listOf("Rusak"), result.failedPlugins)
            assertFalse(result.looksOffline)
        }

    @Test
    fun allPluginsFailingLooksOffline() =
        runTest {
            val result = ManualSearcher(listOf(FakePlugin("a", "A", null), FakePlugin("b", "B", null))).search("x")
            assertTrue(result.looksOffline)
            assertEquals(listOf("A", "B"), result.failedPlugins)
        }

    @Test
    fun blankQueryDoesNotCallAnyPlugin() =
        runTest {
            val p = FakePlugin("a", "A", listOf(hit("1")))
            val result = ManualSearcher(listOf(p)).search("   ")
            assertTrue(result.picks.isEmpty())
            assertTrue(p.queries.isEmpty())
            assertFalse(result.looksOffline)
        }

    @Test
    fun pinStoresTheChoiceUnderTheTracksWantedKeyAndClearForgetsIt() =
        runTest {
            val store = FakePinStore()
            val pinner = ManualPinner(store)
            val track = libTrack(1)
            val pick = ManualPick("ytmusic", "YouTube Music", hit("abc"))
            assertNull(pinner.current(track))
            assertEquals(LibraryNotice.ManualPinned("Judul abc"), pinner.pin(track, pick))
            assertEquals(pick, pinner.current(track))
            assertEquals(track.toWanted().title, store.pins.keys.single())
            assertEquals(LibraryNotice.ManualPinCleared("Lagu 1"), pinner.clear(track))
            assertNull(pinner.current(track))
        }

    @Test
    fun aFailedWriteHasItsOwnNotice() =
        runTest {
            val store = FakePinStore().also { it.failWrites = true }
            val notice = ManualPinner(store).pin(libTrack(1), ManualPick("p", "P", hit("1")))
            assertEquals(LibraryNotice.ManualPinFailed, notice)
        }
}
