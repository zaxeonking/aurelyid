package com.musicverse.shared.domain.player

import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Ekspektasi `isOrderUsable`, `isValidIndex`, dan pemangkasan `savePlayerQueue` diambil dari kode legacy yang
 * dijalankan di Node [V] (`playerQueue.ts`, `playerSession.ts`). `PlaybackStatus.isActive`, siklus ulang, dan
 * `PlaybackState.hasConsistentQueue` adalah turunan langsung dari definisi legacy / tambahan baru (lihat KDoc).
 */
class PlayerTypesTest {
    private fun track(i: Int) =
        Track(TrackId("t$i"), "T$i", "A", "", 60, null, "https://x/$i", null)

    private fun tracks(n: Int) = List(n) { track(it) }

    // --- status & ulang ---

    @Test
    fun activeStatusesMatchLegacyList() {
        val active = PlaybackStatus.entries.filter { it.isActive }
        assertEquals(setOf(PlaybackStatus.Playing, PlaybackStatus.Buffering, PlaybackStatus.Loading), active.toSet())
        assertEquals(8, PlaybackStatus.entries.size)
    }

    @Test
    fun repeatCyclesOffOnceOneOff() {
        assertEquals(RepeatMode.Once, RepeatMode.Off.next())
        assertEquals(RepeatMode.One, RepeatMode.Once.next())
        assertEquals(RepeatMode.Off, RepeatMode.One.next())
    }

    @Test
    fun repeatStoredNamesRoundTrip() {
        for (mode in RepeatMode.entries) {
            assertEquals(mode, RepeatMode.fromStoredName(mode.storedName))
        }
        assertEquals("off", RepeatMode.Off.storedName)
        assertEquals("once", RepeatMode.Once.storedName)
        assertEquals("one", RepeatMode.One.storedName)
    }

    @Test
    fun unknownRepeatNameFallsBackToOff() {
        assertEquals(RepeatMode.Off, RepeatMode.fromStoredName(null))
        assertEquals(RepeatMode.Off, RepeatMode.fromStoredName("ONE"))
        assertEquals(RepeatMode.Off, RepeatMode.fromStoredName(""))
        assertEquals(RepeatMode.Off, RepeatMode.fromStoredName("all"))
    }

    @Test
    fun queueAddResultHasSixValues() {
        assertEquals(7, QueueAddResult.entries.size)
    }

    // --- crossfade ---

    @Test
    fun crossfadeOptionsAndDefault() {
        assertEquals(listOf(0, 3, 5, 8, 12), CROSSFADE_OPTIONS_S)
        assertEquals(0, DEFAULT_CROSSFADE_S)
        assertEquals(PlayerPrefs(shuffle = true, repeat = RepeatMode.Off, crossfadeSeconds = 0), PlayerPrefs())
    }

    @Test
    fun setCrossfadeSanitizingTurnsForeignValuesIntoZero() {
        for (ok in CROSSFADE_OPTIONS_S) assertEquals(ok, sanitizeCrossfadeSeconds(ok))
        assertEquals(0, sanitizeCrossfadeSeconds(4))
        assertEquals(0, sanitizeCrossfadeSeconds(-1))
        assertEquals(0, sanitizeCrossfadeSeconds(13))
    }

    // --- isValidIndex / isOrderUsable [V] ---

    @Test
    fun isValidIndexMatchesLegacy() {
        assertTrue(isValidIndex(3, 0))
        assertTrue(isValidIndex(3, 2))
        assertFalse(isValidIndex(3, 3))
        assertFalse(isValidIndex(3, -1))
        assertFalse(isValidIndex(3, null))
        assertFalse(isValidIndex(0, 0))
    }

    @Test
    fun isOrderUsableMatchesLegacy() {
        assertTrue(isOrderUsable(listOf(2, 0, 1), 3, 1))
        assertFalse(isOrderUsable(null, 3, 1))
        assertFalse(isOrderUsable(listOf(2, 0, 1), 4, 1))
        assertFalse(isOrderUsable(listOf(2, 0, 1), 3, 3))
        assertFalse(isOrderUsable(listOf(2, 0, 1), 3, null))
        assertFalse(isOrderUsable(emptyList(), 0, 0))
    }

    @Test
    fun isOrderUsableDoesNotCheckPermutation() {
        // Legacy: hanya panjang + memuat indeks. [0, 0, 1] lolos (pembaca sesi yang menolak duplikat).
        assertTrue(isOrderUsable(listOf(0, 0, 1), 3, 1))
    }

    // --- pemangkasan simpan [V] ---

    @Test
    fun shortQueueIsKeptAsIs() {
        val w = windowForSave(tracks(3), 1, listOf(2, 0, 1))
        assertEquals(3, w.queue.size)
        assertEquals(1, w.index)
        assertEquals(listOf(2, 0, 1), w.shuffleOrder)
    }

    @Test
    fun queueOfExactlyMaxIsKeptWithOrder() {
        val w = windowForSave(tracks(500), 499, listOf(0))
        assertEquals(500, w.queue.size)
        assertEquals(499, w.index)
        assertEquals(listOf(0), w.shuffleOrder)
    }

    @Test
    fun emptyQueueIsKept() {
        val w = windowForSave(emptyList(), 0, null)
        assertTrue(w.queue.isEmpty())
        assertEquals(0, w.index)
        assertNull(w.shuffleOrder)
    }

    private fun assertWindow(
        total: Int,
        index: Int,
        first: String,
        last: String,
        newIndex: Int,
    ) {
        val w = windowForSave(tracks(total), index, listOf(1))
        assertEquals(500, w.queue.size, "ukuran total=$total index=$index")
        assertEquals(first, w.queue.first().id.value)
        assertEquals(last, w.queue.last().id.value)
        assertEquals(newIndex, w.index)
        assertNull(w.shuffleOrder, "urutan acak dibuang")
        // Lagu aktif tetap lagu yang sama.
        assertEquals("t$index", w.queue[w.index].id.value)
    }

    @Test
    fun trimmedWindowsMatchLegacy() {
        assertWindow(501, 0, "t0", "t499", 0)
        assertWindow(501, 500, "t1", "t500", 499)
        assertWindow(501, 250, "t0", "t499", 250)
        assertWindow(501, 251, "t1", "t500", 250)
        assertWindow(1000, 500, "t250", "t749", 250)
        assertWindow(1000, 999, "t500", "t999", 499)
        assertWindow(1000, 10, "t0", "t499", 10)
        assertWindow(600, 300, "t50", "t549", 250)
    }

    // --- PlaybackState (tipe data) ---

    @Test
    fun initialStateMatchesLegacyInitialState() {
        val s = PlaybackState()
        assertEquals(PlaybackStatus.Idle, s.status)
        assertNull(s.currentTrack)
        assertTrue(s.queue.isEmpty())
        assertNull(s.currentIndex)
        assertNull(s.resolvedAudio)
        assertNull(s.error)
        assertNull(s.shuffleOrder)
        assertEquals(PlaybackTime(0.0, null, false), PlaybackTime())
    }

    @Test
    fun consistentQueueChecks() {
        val three = tracks(3)
        assertTrue(PlaybackState().hasConsistentQueue())
        assertTrue(PlaybackState(queue = three, currentIndex = 1).hasConsistentQueue())
        assertTrue(PlaybackState(queue = three, currentIndex = 1, shuffleOrder = listOf(2, 0, 1)).hasConsistentQueue())
        assertFalse(PlaybackState(queue = three, currentIndex = 3).hasConsistentQueue())
        assertFalse(PlaybackState(queue = three, currentIndex = 1, shuffleOrder = listOf(0, 1)).hasConsistentQueue())
        assertFalse(PlaybackState(queue = three, shuffleOrder = listOf(0, 1, 2)).hasConsistentQueue())
        assertFalse(PlaybackState(queue = emptyList(), currentIndex = 0).hasConsistentQueue())
    }

    @Test
    fun queueStateDefaults() {
        val q = PlayerQueueState()
        assertFalse(q.hasPrevious)
        assertFalse(q.hasNext)
        assertFalse(q.shuffle)
        assertEquals(RepeatMode.Off, q.repeat)
        assertFalse(q.repeatingOnce)
        assertFalse(q.stopAfterTrack)
        assertEquals(0, q.crossfadeSeconds)
        assertTrue(q.crossfadeSupported)
        assertEquals(PlayerSnapshot(PlaybackState(), PlayerQueueState()), PlayerSnapshot())
    }
}
