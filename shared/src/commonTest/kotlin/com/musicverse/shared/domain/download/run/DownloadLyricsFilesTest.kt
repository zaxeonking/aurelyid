package com.musicverse.shared.domain.download.run

import com.musicverse.shared.domain.download.downloadKeyOf
import com.musicverse.shared.domain.lyrics.LyricLine
import com.musicverse.shared.domain.lyrics.LyricOrigin
import com.musicverse.shared.domain.lyrics.LyricsResult
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class MemoryTextFiles : TextFilePort {
    val map = LinkedHashMap<String, String>()

    override suspend fun read(path: String): String? = map[path]

    override suspend fun write(
        path: String,
        text: String,
    ): Boolean {
        map[path] = text
        return true
    }
}

class DownloadLyricsFilesTest {
    private val track = sampleTrack()
    private val key = downloadKeyOf(track)
    private val synced = LyricsResult.Synced(listOf(LyricLine(1.0, "halo")), 200.0, emptyList(), LyricOrigin.Lrclib)

    @Test
    fun writesToLegacyPathAndReadsBack() =
        runTest {
            val files = MemoryTextFiles()
            val lyrics = DownloadLyricsFiles(files)
            assertTrue(lyrics.write(key, synced))
            assertEquals(listOf("download/lyrics/$key.json"), files.map.keys.toList())
            val back = lyrics.read(key) as LyricsResult.Synced
            assertEquals("halo", back.lines.single().text)
        }

    @Test
    fun notFoundIsNeverStored() =
        runTest {
            val files = MemoryTextFiles()
            assertFalse(DownloadLyricsFiles(files).write(key, LyricsResult.None))
            assertTrue(files.map.isEmpty())
        }

    @Test
    fun invalidKeyAndCorruptFileGiveNothing() =
        runTest {
            val files = MemoryTextFiles()
            val lyrics = DownloadLyricsFiles(files)
            assertFalse(lyrics.write("../x", synced))
            assertNull(lyrics.read("../x"))
            files.map["download/lyrics/$key.json"] = "{rusak"
            assertNull(lyrics.read(key))
        }

    @Test
    fun offlineStoreSavesOnlyForDownloadedTracks() =
        runTest {
            val files = MemoryTextFiles()
            var downloaded = false
            val store = FileOfflineLyrics(DownloadLyricsFiles(files)) { downloaded }
            store.save(track, synced)
            assertTrue(files.map.isEmpty())
            assertNull(store.read(track))
            downloaded = true
            store.save(track, synced)
            assertTrue(store.read(track) is LyricsResult.Synced)
        }
}
