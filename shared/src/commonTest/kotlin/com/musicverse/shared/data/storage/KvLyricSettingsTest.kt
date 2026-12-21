package com.musicverse.shared.data.storage

import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.domain.lyrics.LyricPriority
import com.musicverse.shared.domain.lyrics.LyricProviderPrefs
import com.musicverse.shared.domain.lyrics.LyricSettingsChange
import com.musicverse.shared.domain.lyrics.LyricSourceId
import com.musicverse.shared.domain.lyrics.WordProviderId
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Tes `KvLyricSettings` (17.5): kunci dan format legacy, pengumuman perubahan, penyelarasan. Belum dijalankan. */
class KvLyricSettingsTest {
    private class Clk(
        var now: Long = 5_000,
    ) : Clock {
        override fun nowMs(): Long = now
    }

    private val track = Track(TrackId("t"), "Hello", "Adele", "25", 200, null, null, null)

    private fun settings(store: KeyValueStore = InMemoryKeyValueStore()) = KvLyricSettings(store, Clk())

    @Test
    fun defaultsWhenNothingStored() =
        runTest {
            val s = settings()
            assertEquals(LyricProviderPrefs(bestMatch = true), s.providerPrefs())
            assertNull(s.sourcePin(track))
            assertEquals(0.0, s.offset("hello|adele"))
        }

    @Test
    fun readsDataImportedFromLegacyKeys() =
        runTest {
            val store = InMemoryKeyValueStore()
            store.set(
                "musicverse:lyricProviders",
                """{"priority":"word","wordSync":false,"order":["betterlyrics"],"disabled":["lyricsplus"]}""",
            )
            store.set("mv:lyricSource:v1", """{"hello|adele":{"source":"netease","at":9}}""")
            store.set("musicverse:lyricsOffset:hello|adele", "1.2")
            val s = settings(store)
            val prefs = s.providerPrefs()
            assertEquals(LyricPriority.Word, prefs.priority)
            assertEquals(false, prefs.wordSync)
            assertEquals(
                listOf(WordProviderId.BetterLyrics, WordProviderId.LyricsPlus, WordProviderId.SimpMusic, WordProviderId.Kugou, WordProviderId.Unison, WordProviderId.QqMusic, WordProviderId.LrcRed, WordProviderId.YtSubtitle, WordProviderId.YtAutoCaption),
                prefs.order,
            )
            assertEquals(LyricSourceId.Netease, s.sourcePin(track))
            assertEquals(1.2, s.offset("hello|adele"))
        }

    @Test
    fun savePrefsRoundTripsAndAnnouncesTheChange() =
        runTest {
            val s = settings()
            val seen = mutableListOf<LyricSettingsChange>()
            val job = launch { s.changes.toList(seen) }
            runCurrent()
            val prefs =
                LyricProviderPrefs(
                    LyricPriority.Lrclib,
                    true,
                    listOf(WordProviderId.BetterLyrics, WordProviderId.LyricsPlus, WordProviderId.SimpMusic, WordProviderId.Kugou, WordProviderId.Unison, WordProviderId.QqMusic, WordProviderId.LrcRed, WordProviderId.YtSubtitle, WordProviderId.YtAutoCaption),
                    listOf(WordProviderId.LyricsPlus),
                )
            assertTrue(s.savePrefs(prefs) is Outcome.Ok)
            runCurrent()
            assertEquals(prefs, s.providerPrefs())
            assertEquals(listOf(LyricSettingsChange.Prefs), seen)
            job.cancel()
        }

    @Test
    fun setAndClearSourcePin() =
        runTest {
            val s = settings()
            val seen = mutableListOf<LyricSettingsChange>()
            val job = launch { s.changes.toList(seen) }
            runCurrent()
            s.setSourcePin(track, LyricSourceId.Ovh)
            assertEquals(LyricSourceId.Ovh, s.sourcePin(track))
            s.setSourcePin(track, null)
            assertNull(s.sourcePin(track))
            runCurrent()
            assertEquals(listOf(LyricSettingsChange.Pins, LyricSettingsChange.Pins), seen)
            job.cancel()
        }

    @Test
    fun pinKeyIsCaseInsensitiveAcrossTracks() =
        runTest {
            val s = settings()
            s.setSourcePin(track, LyricSourceId.Word)
            val same = Track(TrackId("other"), "HELLO", "adele", "x", 1, null, null, null)
            assertEquals(LyricSourceId.Word, s.sourcePin(same))
        }

    @Test
    fun offsetIsRoundedClampedAndZeroRemovesTheKey() =
        runTest {
            val store = InMemoryKeyValueStore()
            val s = settings(store)
            s.setOffset("hello|adele", 0.05)
            assertEquals(0.1, s.offset("hello|adele"))
            s.setOffset("hello|adele", 100.0)
            assertEquals(30.0, s.offset("hello|adele"))
            s.setOffset("hello|adele", 0.0)
            assertEquals(0.0, s.offset("hello|adele"))
            assertTrue(store.keys("musicverse:lyricsOffset:").isEmpty())
            assertNull(s.setOffset(null, 1.0))
            assertNull(s.setOffset("", 1.0))
        }

    @Test
    fun offsetFlowEmitsCurrentThenChangesOnlyForItsOwnKey() =
        runTest {
            val s = settings()
            val seen = mutableListOf<Double>()
            val job = launch { s.offsetFlow("hello|adele").toList(seen) }
            runCurrent()
            s.setOffset("hello|adele", 0.4)
            s.setOffset("lain|x", 2.0)
            s.setOffset("HELLO|adele", -0.2)
            runCurrent()
            assertEquals(listOf(0.0, 0.4, -0.2), seen)
            job.cancel()
        }

    @Test
    fun offsetKeyMatchesThePinKey() {
        assertEquals("hello|adele", settings().offsetKey(track))
    }
}
