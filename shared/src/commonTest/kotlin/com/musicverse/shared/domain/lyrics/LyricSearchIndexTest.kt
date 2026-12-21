package com.musicverse.shared.domain.lyrics

import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LyricSearchIndexTest {
    private fun track(
        id: String,
        title: String,
        artist: String = "Artis",
    ) = Track(TrackId(id), title, artist, "", 200, null, null, null)

    private fun synced(vararg lines: Pair<Double, String>) =
        LyricsResult.Synced(lines.map { LyricLine(it.first, it.second) }, 200.0, emptyList(), null)

    @Test
    fun normalizeStripsPunctuationAndCase() {
        assertEquals("don t stop me now", normalizeLyricText("Don't  STOP, me... now!"))
        assertEquals("", normalizeLyricText("  --  "))
    }

    @Test
    fun exactPhraseInOneLineBeatsScatteredWords() =
        runTest {
            val idx = LyricSearchIndex(InMemoryKeyValueStore())
            idx.record(track("1", "A"), synced(0.0 to "kita menari di bawah hujan", 5.0 to "tanpa takut"), 1)
            idx.record(track("2", "B"), synced(0.0 to "di sini sepi", 5.0 to "bawah langit", 9.0 to "kita menari"), 1)
            val hits = idx.search("menari di bawah")
            assertEquals(listOf("1", "2"), hits.map { it.track.id.value })
            assertEquals(3, hits[0].score)
            assertEquals(1, hits[1].score)
            assertEquals(0.0, hits[0].atSeconds)
        }

    @Test
    fun allTokensInOneLineScoresTwo() =
        runTest {
            val idx = LyricSearchIndex(InMemoryKeyValueStore())
            idx.record(track("1", "A"), synced(0.0 to "hujan di bawah kita menari"), 1)
            val hit = idx.search("menari bawah").single()
            assertEquals(2, hit.score)
        }

    @Test
    fun shortQueryAndNonMatchesReturnNothing() =
        runTest {
            val idx = LyricSearchIndex(InMemoryKeyValueStore())
            idx.record(track("1", "A"), synced(0.0 to "halo dunia"), 1)
            assertTrue(idx.search("ha").isEmpty())
            assertTrue(idx.search("  ").isEmpty())
            assertTrue(idx.search("selamat tinggal").isEmpty())
        }

    @Test
    fun plainLyricsHaveNoTimestamp() =
        runTest {
            val idx = LyricSearchIndex(InMemoryKeyValueStore())
            idx.record(track("1", "A"), LyricsResult.Plain(listOf("baris satu", "baris dua"), null, null), 1)
            assertEquals(null, idx.search("baris dua").single().atSeconds)
        }

    @Test
    fun instrumentalAndMissingAreNotRecorded() =
        runTest {
            val idx = LyricSearchIndex(InMemoryKeyValueStore())
            idx.record(track("1", "A"), LyricsResult.Instrumental, 1)
            idx.record(track("2", "B"), LyricsResult.None, 1)
            assertEquals(0, idx.size())
        }

    @Test
    fun sameSongFromAnotherSourceReplacesInsteadOfDuplicating() =
        runTest {
            val idx = LyricSearchIndex(InMemoryKeyValueStore())
            idx.record(track("1", "Lagu", "X"), synced(0.0 to "versi lama"), 1)
            idx.record(track("9", "Lagu", "X"), synced(0.0 to "versi baru"), 2)
            assertEquals(1, idx.size())
            assertEquals(1, idx.search("versi baru").size)
            assertTrue(idx.search("versi lama").isEmpty())
        }

    @Test
    fun trimsOldestWhenFarOverTheLimit() =
        runTest {
            val idx = LyricSearchIndex(InMemoryKeyValueStore())
            for (i in 0 until LYRIC_INDEX_MAX_TRACKS + 45) idx.record(track("t$i", "Lagu $i"), synced(0.0 to "lirik nomor $i"), i.toLong() + 1)
            assertEquals(LYRIC_INDEX_MAX_TRACKS, idx.size())
            assertTrue(idx.search("lirik nomor 0").none { it.track.id.value == "t0" })
        }

    @Test
    fun clearEmptiesTheIndex() =
        runTest {
            val idx = LyricSearchIndex(InMemoryKeyValueStore())
            idx.record(track("1", "A"), synced(0.0 to "satu dua tiga"), 1)
            idx.clear()
            assertEquals(0, idx.size())
        }
}
