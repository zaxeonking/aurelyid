package com.musicverse.shared.home

import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import com.musicverse.shared.domain.player.radioTrackKey
import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SpeedDialTest {
    private fun tracks(vararg ids: String) = ids.map { homeTrack(it) }

    @Test
    fun pinsComeFirstThenRecommendationsWithoutDuplicates() {
        val merged = mergeSpeedDial(tracks("p1", "p2"), tracks("r1", "p2", "r2"))
        assertEquals(listOf("p1", "p2", "r1", "r2"), merged.map { it.id.value })
    }

    @Test
    fun sameSongFromAnotherSourceCountsAsOne() {
        val pinned = homeTrack("a").copy(title = "Hati-Hati", artistText = "Tulus")
        val rec = homeTrack("b").copy(title = "hati-hati", artistText = "Tulus, Lain")
        assertEquals(1, mergeSpeedDial(listOf(pinned), listOf(rec)).size)
    }

    @Test
    fun limitTrimsRecommendationsButNeverPins() {
        val many = (1..40).map { homeTrack("r$it") }
        assertEquals(SPEED_DIAL_TILE_LIMIT, mergeSpeedDial(emptyList(), many).size)
        val pins = (1..SPEED_DIAL_MAX_PINS).map { homeTrack("p$it") }
        assertEquals(SPEED_DIAL_MAX_PINS, mergeSpeedDial(pins, many).size)
    }

    @Test
    fun surpriseNeedsAtLeastOneItem() {
        assertFalse(shouldShowSurprise(0))
        assertTrue(shouldShowSurprise(1))
        assertNull(pickSurprise(emptyList()))
    }

    @Test
    fun surpriseAvoidsThePreviousPickWhileThereIsAChoice() {
        val items = tracks("a", "b")
        val previous = radioTrackKey(items[0])
        repeat(30) { assertEquals("b", pickSurprise(items, Random(it), previous)?.id?.value) }
        // Hanya satu lagu: tetap dikembalikan walau sama dengan sebelumnya.
        assertEquals("a", pickSurprise(listOf(items[0]), Random(1), previous)?.id?.value)
    }

    @Test
    fun surpriseCanReachEveryItem() {
        val items = tracks("a", "b", "c")
        val seen = (0 until 60).mapNotNull { pickSurprise(items, Random(it))?.id?.value }.toSet()
        assertEquals(setOf("a", "b", "c"), seen)
    }

    @Test
    fun toggleTogglesAndPersists() =
        runTest {
            val store = InMemoryKeyValueStore()
            val pins = SpeedDialPins(store)
            val t = homeTrack("x").copy(coverUrl = "https://img/x.jpg", durationSeconds = null, isrc = "ID123")
            assertEquals(PinResult.Pinned, pins.toggle(t))
            assertTrue(pins.isPinned(t))
            // Proses baru membaca ulang dari KV, semua bidang utuh.
            val reloaded = SpeedDialPins(store).read()
            assertEquals(listOf(t), reloaded)
            assertEquals(PinResult.Unpinned, pins.toggle(t))
            assertEquals(emptyList(), SpeedDialPins(store).read())
        }

    @Test
    fun pinsStopAtTheLimit() =
        runTest {
            val pins = SpeedDialPins(InMemoryKeyValueStore())
            (1..SPEED_DIAL_MAX_PINS).forEach { assertEquals(PinResult.Pinned, pins.toggle(homeTrack("t$it", artist = "A$it"))) }
            assertEquals(PinResult.Full, pins.toggle(homeTrack("extra", artist = "Z")))
            assertEquals(SPEED_DIAL_MAX_PINS, pins.read().size)
            // Melepas tetap boleh saat penuh.
            assertEquals(PinResult.Unpinned, pins.toggle(homeTrack("t1", artist = "A1")))
        }

    @Test
    fun brokenStoredDataIsIgnored() {
        assertEquals(emptyList(), parsePins(null))
        assertEquals(emptyList(), parsePins("bukan json"))
        assertEquals(emptyList(), parsePins("{\"a\":1}"))
        val ok = parsePins("[{\"id\":\"1\",\"t\":\"Lagu\",\"a\":\"X\"},{\"id\":\"\"},5,{\"id\":\"1\",\"t\":\"Lagu\",\"a\":\"X\"}]")
        assertEquals(1, ok.size)
        assertEquals("Lagu", ok[0].title)
    }

    @Test
    fun homeBlockAppearsOnlyWhenInstalledAndWorthShowing() {
        val empty = HomeFeed(emptyList(), emptyList(), emptyList(), emptyList())
        val quick = RecSection(QUICK_PICKS_SECTION_ID, "Quick picks", null, (1..5).map { homeTrack("q$it", artist = "A$it") })
        val feed = empty.copy(sections = listOf(quick))
        assertTrue(homeBlocks(feed, hasRecent = false).none { it is HomeBlock.SpeedDial })
        assertTrue(homeBlocks(empty, hasRecent = false, speedDialPins = emptyList()).none { it is HomeBlock.SpeedDial })
        val keys = homeBlocks(feed, hasRecent = true, speedDialPins = emptyList()).map { it.key }
        assertEquals(listOf("speed-dial", "recently"), keys.take(2))
        val pinOnly = homeBlocks(empty, hasRecent = false, speedDialPins = listOf(homeTrack("p")))
        assertEquals("speed-dial", pinOnly.first().key)
        val block = pinOnly[0] as HomeBlock.SpeedDial
        assertEquals(setOf(radioTrackKey(homeTrack("p"))), block.pinnedKeys)
    }

    @Test
    fun cacheHonoursTtlFingerprintAndEmptyWrites() =
        runTest {
            val cache = QuickPicksCache(InMemoryKeyValueStore(), ttlMs = 1_000)
            val picks = (1..5).map { homeTrack("c$it", artist = "A$it") }
            cache.write(100, "fp", picks)
            assertEquals(picks, cache.read(500, "fp"))
            assertNull(cache.read(1_100, "fp"))
            assertNull(cache.read(500, "lain"))
            assertNull(cache.read(50, "fp"))
            cache.write(2_000, "fp2", emptyList())
            assertEquals(picks, cache.read(500, "fp"))
        }

    @Test
    fun fingerprintChangesWithSeedsAndBlockedKeys() {
        val a = quickPicksFingerprint(listOf("x|y", "z|w"), emptySet())
        assertEquals(a, quickPicksFingerprint(listOf("x|y", "z|w"), emptySet()))
        assertNotEquals(a, quickPicksFingerprint(listOf("z|w", "x|y"), emptySet()))
        assertNotEquals(a, quickPicksFingerprint(listOf("x|y", "z|w"), setOf("k")))
    }

    @Test
    fun moveToFrontReordersAndPersists() =
        runTest {
            val store = InMemoryKeyValueStore()
            val pins = SpeedDialPins(store)
            listOf("a", "b", "c").forEach { pins.toggle(homeTrack(it, artist = it)) }
            assertTrue(pins.moveToFront(homeTrack("c", artist = "c")))
            assertEquals(listOf("c", "a", "b"), SpeedDialPins(store).read().map { it.id.value })
            assertFalse(pins.moveToFront(homeTrack("c", artist = "c"))) // sudah pertama
            assertFalse(pins.moveToFront(homeTrack("zzz", artist = "zzz"))) // tidak tersemat
        }

    @Test
    fun surprisePinPersistsAndKeepsBlockVisibleWithoutTracks() =
        runTest {
            val store = InMemoryKeyValueStore()
            val pins = SpeedDialPins(store)
            assertFalse(pins.read().isNotEmpty() || SpeedDialPins(store).apply { restore() }.surprisePinned.value)
            pins.setSurprisePinned(true)
            val again = SpeedDialPins(store).apply { restore() }
            assertTrue(again.surprisePinned.value)
            val empty = HomeFeed(emptyList(), emptyList(), emptyList(), emptyList())
            val feed = empty.copy(replay = (1..4).map { homeTrack("r$it", artist = "R$it") })
            assertTrue(homeBlocks(feed, hasRecent = false, speedDialPins = emptyList()).none { it is HomeBlock.SpeedDial })
            val block = homeBlocks(feed, hasRecent = false, speedDialPins = emptyList(), surprisePinned = true)[0] as HomeBlock.SpeedDial
            assertTrue(block.surprisePinned)
            assertEquals(4, block.surprisePool.size)
            again.setSurprisePinned(false)
            assertFalse(SpeedDialPins(store).apply { restore() }.surprisePinned.value)
        }
}

class SpeedDialLinksTest {
    private val mine = PinnedLink(LinkKind.Mine, "pl1", "Santai", null, "https://img/p.jpg")
    private val artist = PinnedLink(LinkKind.Artist, "Tulus", "Tulus")

    @Test
    fun toggleTogglesAndPersistsAllFields() =
        runTest {
            val store = InMemoryKeyValueStore()
            val links = SpeedDialLinks(store)
            assertEquals(PinResult.Pinned, links.toggle(mine))
            assertTrue(links.isPinned(mine))
            assertEquals(listOf(mine), SpeedDialLinks(store).apply { restore() }.links.value)
            assertEquals(PinResult.Unpinned, links.toggle(mine))
            assertEquals(emptyList(), SpeedDialLinks(store).apply { restore() }.links.value)
        }

    @Test
    fun artistNameIdentityIgnoresCase() {
        assertEquals(artist.key, artist.copy(id = " tulus ").key)
        assertTrue(PinnedLink(LinkKind.Album, "1", "A").key != PinnedLink(LinkKind.Playlist, "1", "A").key)
    }

    @Test
    fun linksStopAtTheLimitAndBlankInputIsRejected() =
        runTest {
            val links = SpeedDialLinks(InMemoryKeyValueStore())
            // Satu batas bersama dengan lagu: tautan sendirian bisa memenuhi semua [SPEED_DIAL_MAX_PINS] sematan.
            (1..SPEED_DIAL_MAX_PINS).forEach { assertEquals(PinResult.Pinned, links.toggle(PinnedLink(LinkKind.Album, "$it", "A$it"))) }
            assertEquals(PinResult.Full, links.toggle(PinnedLink(LinkKind.Album, "x", "X")))
            assertEquals(PinResult.Full, SpeedDialLinks(InMemoryKeyValueStore()).toggle(PinnedLink(LinkKind.Album, " ", "X")))
            assertEquals(PinResult.Unpinned, links.toggle(PinnedLink(LinkKind.Album, "1", "A1")))
        }

    @Test
    fun brokenDataIsIgnored() {
        assertEquals(emptyList(), parseLinks(null))
        assertEquals(emptyList(), parseLinks("nope"))
        val ok = parseLinks("""[{"k":"mine","id":"1","t":"X"},{"k":"zzz","id":"1","t":"X"},{"k":"mine","id":"","t":"X"},7,{"k":"mine","id":"1","t":"X"}]""")
        assertEquals(1, ok.size)
    }

    @Test
    fun blockShowsLinksEvenWithoutSongs() {
        val empty = HomeFeed(emptyList(), emptyList(), emptyList(), emptyList())
        val blocks = homeBlocks(empty, hasRecent = false, speedDialPins = emptyList(), speedDialLinks = listOf(mine))
        val block = blocks[1] as HomeBlock.SpeedDial
        assertEquals(listOf(mine), block.links)
        assertTrue(homeBlocks(empty, hasRecent = false, speedDialPins = emptyList()).none { it is HomeBlock.SpeedDial })
    }
}
