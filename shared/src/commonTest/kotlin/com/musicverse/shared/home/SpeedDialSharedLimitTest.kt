package com.musicverse.shared.home

import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import com.musicverse.shared.domain.player.radioTrackKey
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Empat perilaku yang disamakan dengan Metrolist: satu batas, Kejutan dari semua petak, data disegarkan, Koleksi tersemat. */
class SpeedDialSharedLimitTest {
    private fun link(
        n: Int,
        kind: LinkKind = LinkKind.Album,
    ) = PinnedLink(kind, "id$n", "Tautan $n", null, null)

    private fun pair(store: InMemoryKeyValueStore = InMemoryKeyValueStore()): Pair<SpeedDialPins, SpeedDialLinks> {
        val gate = SpeedDialGate()
        return SpeedDialPins(store, gate) to SpeedDialLinks(store, gate)
    }

    // ---- 1. Satu batas 27 untuk lagu + tautan ----

    @Test
    fun songsAndLinksShareOneLimit() =
        runTest {
            val (pins, links) = pair()
            (1..20).forEach { assertEquals(PinResult.Pinned, pins.toggle(homeTrack("t$it", artist = "A$it"))) }
            (1..7).forEach { assertEquals(PinResult.Pinned, links.toggle(link(it))) }
            // 20 lagu + 7 tautan = 27: penuh untuk jenis apa pun.
            assertEquals(PinResult.Full, links.toggle(link(99)))
            assertEquals(PinResult.Full, pins.toggle(homeTrack("extra", artist = "Z")))
            // Melepas satu jenis membuka tempat untuk jenis lain.
            assertEquals(PinResult.Unpinned, links.toggle(link(1)))
            assertEquals(PinResult.Pinned, pins.toggle(homeTrack("extra", artist = "Z")))
            assertEquals(PinResult.Full, links.toggle(link(98)))
        }

    @Test
    fun limitCountsStoredPinsOfTheOtherKindBeforeItIsRestored() =
        runTest {
            val store = InMemoryKeyValueStore()
            val (pins0, links0) = pair(store)
            (1..SPEED_DIAL_MAX_PINS - 1).forEach { links0.toggle(link(it)) }
            assertEquals(PinResult.Pinned, pins0.toggle(homeTrack("one")))
            // Proses baru: penyimpan lagu belum memuat tautan, tetapi batas tetap dihitung dari data tersimpan.
            val (pins, links) = pair(store)
            assertEquals(PinResult.Full, pins.toggle(homeTrack("two", artist = "B")))
            assertEquals(PinResult.Full, links.toggle(link(500)))
        }

    @Test
    fun parallelPinsNeverExceedTheLimit() =
        runTest {
            val (pins, links) = pair()
            val jobs =
                (1..40).map { n ->
                    async { if (n % 2 == 0) pins.toggle(homeTrack("p$n", artist = "A$n")) else links.toggle(link(n)) }
                }
            jobs.awaitAll()
            assertEquals(SPEED_DIAL_MAX_PINS, pins.read().size + links.links.value.size)
        }

    @Test
    fun oldDataAboveTheNewLimitIsKeptButNothingNewIsAdded() =
        runTest {
            val store = InMemoryKeyValueStore()
            // Pengguna lama: 27 lagu + 5 tautan (batas lama terpisah). Tidak ada yang dihapus diam-diam.
            val (pins0, _) = pair(store)
            (1..SPEED_DIAL_MAX_PINS).forEach { pins0.toggle(homeTrack("t$it", artist = "A$it")) }
            store.set(SPEED_DIAL_LINKS_KEY, linksText((1..5).map { link(it) }))
            val (pins, links) = pair(store)
            pins.restore()
            links.restore()
            assertEquals(SPEED_DIAL_MAX_PINS, pins.pins.value.size)
            assertEquals(5, links.links.value.size)
            assertEquals(PinResult.Full, links.toggle(link(77)))
            assertEquals(PinResult.Unpinned, links.toggle(link(1)))
        }

    @Test
    fun linksTakeTilesFromTheSameBudgetAsSongs() {
        val empty = HomeFeed(emptyList(), emptyList(), emptyList(), emptyList())
        val quick = RecSection(QUICK_PICKS_SECTION_ID, "Quick picks", null, (1..40).map { homeTrack("q$it", artist = "A$it") })
        val feed = empty.copy(sections = listOf(quick))
        val links = (1..10).map { link(it) }
        val block = homeBlocks(feed, hasRecent = false, speedDialPins = emptyList(), speedDialLinks = links)[0] as HomeBlock.SpeedDial
        // Total petak (tautan + lagu) = 26 + petak Kejutan = 27.
        assertEquals(SPEED_DIAL_TILE_LIMIT, block.links.size + block.tracks.size)
        // Sematan tidak pernah terpotong walau tautan + sematan melewati batas tampilan.
        val pinned = (1..SPEED_DIAL_MAX_PINS - 10).map { homeTrack("p$it", artist = "P$it") }
        val full = homeBlocks(feed, hasRecent = false, speedDialPins = pinned, speedDialLinks = links)[0] as HomeBlock.SpeedDial
        assertEquals(pinned.size, full.tracks.size)
    }

    // ---- 2. Kejutan memilih dari semua petak ----

    @Test
    fun surpriseCanLandOnEveryKindOfTile() {
        val tracks = listOf(homeTrack("a"))
        val links = listOf(link(1, LinkKind.Mine), link(2, LinkKind.Saved), link(3, LinkKind.Artist), link(4, LinkKind.Album), link(5, LinkKind.Playlist))
        val seen = (0 until 400).mapNotNull { pickSurpriseTarget(tracks, links, Random(it))?.key }.toSet()
        assertEquals(6, seen.size)
        assertTrue(seen.any { it.startsWith("link:playlist:") })
        assertTrue(seen.any { it.startsWith("link:artist:") })
        assertTrue(seen.any { it.startsWith("link:album:") })
        assertTrue(seen.any { it.startsWith("link:saved:") })
    }

    @Test
    fun surpriseWorksWithOnlyLinksAndAvoidsPreviousPick() {
        assertNull(pickSurpriseTarget(emptyList(), emptyList()))
        val only = listOf(link(1), link(2))
        val first = pickSurpriseTarget(emptyList(), only, Random(1))
        assertNotNull(first)
        repeat(30) {
            assertTrue(pickSurpriseTarget(emptyList(), only, Random(it), previous = first.key)?.key != first.key)
        }
        // Satu petak saja: tetap dikembalikan walau sama dengan sebelumnya.
        val one = pickSurpriseTarget(emptyList(), listOf(link(1)), Random(1), previous = "link:album:id1")
        assertEquals("link:album:id1", one?.key)
    }

    @Test
    fun surpriseSeedComesFromThePlaylistTracksOnly() {
        assertNull(pickSurpriseSeed(emptyList()))
        val tracks = listOf(homeTrack("a"), homeTrack("b"), homeTrack("c"))
        val seen = (0 until 80).mapNotNull { pickSurpriseSeed(tracks, Random(it))?.id?.value }.toSet()
        assertEquals(setOf("a", "b", "c"), seen)
        assertNull(pickSurpriseSeed(listOf(homeTrack("x").copy(title = " "))))
    }

    // ---- 3. Judul dan sampul disegarkan ----

    private class FakeSource(
        var playlist: LinkMeta? = null,
        var album: LinkMeta? = null,
        var artist: LinkMeta? = null,
        var fail: Boolean = false,
    ) : LinkMetaSource {
        var calls = 0

        private fun <T> respond(value: T): T {
            calls++
            if (fail) error("jaringan putus")
            return value
        }

        override suspend fun playlist(id: String) = respond(playlist)

        override suspend fun album(link: PinnedLink) = respond(album)

        override suspend fun artist(name: String) = respond(artist)
    }

    @Test
    fun mergeNeverBlanksTitleOrCover() {
        val old = PinnedLink(LinkKind.Playlist, "1", "Lama", "Siapa", "https://img/lama.jpg")
        assertEquals(old, mergeLinkMeta(old, null))
        assertEquals(old, mergeLinkMeta(old, LinkMeta(title = " ", subtitle = "", coverUrl = "")))
        // Sampul bukan http(s) ditolak.
        assertEquals(old, mergeLinkMeta(old, LinkMeta(coverUrl = "file:///x.jpg")))
        val merged = mergeLinkMeta(old, LinkMeta(title = " Baru ", coverUrl = "https://img/baru.jpg"))
        assertEquals("Baru", merged.title)
        assertEquals("https://img/baru.jpg", merged.coverUrl)
        assertEquals("Siapa", merged.subtitle)
        assertEquals(old.key, merged.key)
    }

    @Test
    fun renamedLocalPlaylistsAndCollectionFollowImmediately() =
        runTest {
            val store = InMemoryKeyValueStore()
            val (_, links) = pair(store)
            links.toggle(PinnedLink(LinkKind.Mine, "m1", "Santai", null, "https://img/a.jpg"))
            links.toggle(PinnedLink(LinkKind.Saved, "s1", "Hits", "Budi", "https://img/s.jpg"))
            val refresher = SpeedDialLinkRefresher(links, source = null)
            val changed =
                refresher.refreshLocal(
                    LocalLinkData(
                        mine = mapOf("m1" to LinkMeta(title = "Santai Banget", coverUrl = "https://img/b.jpg")),
                        saved = mapOf("s1" to LinkMeta(title = "Hits 2026", subtitle = "Budi", coverUrl = null)),
                    ),
                )
            assertEquals(2, changed)
            val now = links.links.value
            assertEquals("Santai Banget", now[0].title)
            assertEquals("https://img/b.jpg", now[0].coverUrl)
            assertEquals("Hits 2026", now[1].title)
            // Sampul kosong di sumber tidak menghapus sampul tersimpan.
            assertEquals("https://img/s.jpg", now[1].coverUrl)
            // Tersimpan: proses baru melihat nilai baru.
            assertEquals("Santai Banget", SpeedDialLinks(store).apply { restore() }.links.value[0].title)
            // Tidak ada perubahan lagi = tidak ada penulisan.
            assertEquals(0, refresher.refreshLocal(LocalLinkData(mine = mapOf("m1" to LinkMeta(title = "Santai Banget", coverUrl = "https://img/b.jpg")))))
        }

    @Test
    fun remoteRefreshUpdatesAndIsThrottledPerLinkFor24Hours() =
        runTest {
            val (_, links) = pair()
            links.toggle(PinnedLink(LinkKind.Playlist, "p1", "Lama", null, "https://img/lama.jpg"))
            links.toggle(PinnedLink(LinkKind.Artist, "Tulus", "Tulus", null, null))
            val source =
                FakeSource(
                    playlist = LinkMeta(title = "Baru", subtitle = "Deezer", coverUrl = "https://img/baru.jpg"),
                    artist = LinkMeta(title = "Tulus", coverUrl = "https://img/tulus.jpg"),
                )
            val refresher = SpeedDialLinkRefresher(links, source)
            val t0 = 1_000_000L
            assertEquals(2, refresher.refreshRemote(t0))
            assertEquals("Baru", links.links.value[0].title)
            assertEquals("https://img/tulus.jpg", links.links.value[1].coverUrl)
            assertEquals(2, source.calls)
            // Dalam 24 jam dan sampul sudah ada: tidak menghubungi jaringan lagi.
            assertEquals(0, refresher.refreshRemote(t0 + 3_600_000L))
            assertEquals(2, source.calls)
            // Lewat 24 jam: disegarkan lagi.
            source.playlist = LinkMeta(title = "Baru Lagi")
            assertEquals(1, refresher.refreshRemote(t0 + SPEED_DIAL_LINK_REFRESH_TTL_MS + 1))
            assertEquals("Baru Lagi", links.links.value[0].title)
            // Sampul kosong -> dicoba lagi walau belum 24 jam (padanan Metrolist).
            links.toggle(PinnedLink(LinkKind.Album, "al1", "Album", "Artis", null))
            val calls = source.calls
            source.album = LinkMeta(coverUrl = "https://img/al.jpg")
            assertEquals(1, refresher.refreshRemote(t0 + SPEED_DIAL_LINK_REFRESH_TTL_MS + 2))
            assertEquals(calls + 1, source.calls)
        }

    @Test
    fun failedOrEmptyRemoteRefreshKeepsStoredDataAndRetriesNextTime() =
        runTest {
            val (_, links) = pair()
            val original = PinnedLink(LinkKind.Album, "al1", "Album", "Artis", "https://img/a.jpg")
            links.toggle(original)
            val source = FakeSource(fail = true)
            val refresher = SpeedDialLinkRefresher(links, source)
            assertEquals(0, refresher.refreshRemote(10L))
            assertEquals(listOf(original), links.links.value)
            // Gagal tidak dicatat sebagai "sudah segar": kunjungan berikutnya mencoba lagi.
            source.fail = false
            source.album = LinkMeta(title = "Album Baru")
            assertEquals(1, refresher.refreshRemote(20L))
            assertEquals("Album Baru", links.links.value[0].title)
        }

    @Test
    fun refreshIgnoresLinksUnpinnedMeanwhileAndKeepsOrder() =
        runTest {
            val (_, links) = pair()
            val a = PinnedLink(LinkKind.Album, "1", "A")
            val b = PinnedLink(LinkKind.Album, "2", "B")
            val c = PinnedLink(LinkKind.Album, "3", "C")
            listOf(a, b, c).forEach { links.toggle(it) }
            links.toggle(b)
            val changed = links.applyRefresh(mapOf(b.key to b.copy(title = "B baru"), c.key to c.copy(title = "C baru")))
            assertEquals(1, changed)
            assertEquals(listOf("A", "C baru"), links.links.value.map { it.title })
        }

    @Test
    fun refreshTimesAreStoredOnlyForPinnedLinksAndBrokenDataIsIgnored() =
        runTest {
            val store = InMemoryKeyValueStore()
            val (_, links) = pair(store)
            val a = PinnedLink(LinkKind.Album, "1", "A")
            links.toggle(a)
            links.writeRefreshTimes(mapOf(a.key to 5L, "album:gone" to 9L))
            assertEquals(mapOf(a.key to 5L), links.readRefreshTimes())
            assertEquals(emptyMap(), parseRefreshTimes("rusak"))
            assertEquals(emptyMap(), parseRefreshTimes(null))
        }

    @Test
    fun songPinsTakeFreshMetadataButKeepIdentityAndOrder() {
        val pin = homeTrack("pin").copy(coverUrl = null, album = "", durationSeconds = null)
        val other = homeTrack("lain", artist = "Tulus").copy(title = pin.title, coverUrl = "https://img/n.jpg", album = "Album Baru", durationSeconds = 180)
        val second = homeTrack("kedua", artist = "B")
        val merged = mergeSpeedDial(listOf(pin, second), listOf(other))
        assertEquals(listOf("pin", "kedua"), merged.map { it.id.value })
        assertEquals("https://img/n.jpg", merged[0].coverUrl)
        assertEquals("Album Baru", merged[0].album)
        assertEquals(180, merged[0].durationSeconds)
        // Data baru yang kosong tidak menghapus data sematan.
        val keep = homeTrack("k").copy(coverUrl = "https://img/k.jpg")
        val blank = homeTrack("k2").copy(title = keep.title, coverUrl = null)
        assertEquals("https://img/k.jpg", enrichSpeedDialPins(listOf(keep), listOf(blank))[0].coverUrl)
        assertEquals(radioTrackKey(keep), radioTrackKey(enrichSpeedDialPins(listOf(keep), listOf(blank))[0]))
    }

    // ---- 4. Playlist Koleksi bisa disematkan ----

    @Test
    fun collectionPlaylistsCanBePinnedAndSurvivePersistence() =
        runTest {
            val store = InMemoryKeyValueStore()
            val (_, links) = pair(store)
            val saved = PinnedLink(LinkKind.Saved, "37i9dQ", "Today's Top Hits", "Spotify", "https://img/t.jpg")
            assertEquals(PinResult.Pinned, links.toggle(saved))
            assertTrue(links.isPinned(saved))
            assertEquals(listOf(saved), SpeedDialLinks(store).apply { restore() }.links.value)
            // Jenis tersendiri: id yang sama dengan Playlist Deezer/Playlist saya bukan sematan yang sama.
            assertFalse(links.isPinned(saved.copy(kind = LinkKind.Playlist)))
            assertEquals(PinResult.Unpinned, links.toggle(saved))
            assertEquals("saved", LinkKind.Saved.key)
            assertEquals(LinkKind.Saved, LinkKind.fromKey("saved"))
        }

    @Test
    fun blockShowsCollectionLinkWithoutSongs() {
        val empty = HomeFeed(emptyList(), emptyList(), emptyList(), emptyList())
        val saved = PinnedLink(LinkKind.Saved, "s1", "Koleksi satu")
        val block = homeBlocks(empty, hasRecent = false, speedDialPins = emptyList(), speedDialLinks = listOf(saved))[0] as HomeBlock.SpeedDial
        assertEquals(listOf(saved), block.links)
    }
}

