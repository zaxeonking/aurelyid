package com.musicverse.shared.data.source

import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import com.musicverse.shared.domain.source.LearnedLink
import com.musicverse.shared.domain.source.SourceHit
import com.musicverse.shared.domain.source.WantedTrack
import com.musicverse.shared.domain.source.rankHits
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class KvLearnedLinksTest {
    private class TickClock : Clock {
        var now = 1_000L

        override fun nowMs(): Long = now++
    }

    private val wanted = WantedTrack("Yellow", "Coldplay", 266)

    @Test
    fun rememberThenReadThenForget() =
        runTest {
            val links = KvLearnedLinks(InMemoryKeyValueStore(), TickClock())
            assertNull(links.linkFor(wanted))
            links.remember(wanted, LearnedLink("ytmusic", "vid1"))
            assertEquals(LearnedLink("ytmusic", "vid1"), links.linkFor(wanted))
            links.remember(wanted, LearnedLink("ytmusic", "vid2"))
            assertEquals("vid2", links.linkFor(wanted)?.videoId)
            links.forget(wanted)
            assertNull(links.linkFor(wanted))
        }

    @Test
    fun corruptStoreReadsAsEmpty() =
        runTest {
            val store = InMemoryKeyValueStore()
            store.set(LEARNED_LINKS_KEY, "bukan json")
            assertNull(KvLearnedLinks(store, TickClock()).linkFor(wanted))
        }

    @Test
    fun songRecordingExcludesVideoAndUploadCandidates() {
        fun hit(
            id: String,
            type: String?,
        ) = SourceHit(id, "Yellow", "Coldplay", "Parachutes", 266.0, "", type)
        val ranked =
            rankHits(
                wanted,
                listOf(hit("omv", "MUSIC_VIDEO_TYPE_OMV"), hit("atv", "MUSIC_VIDEO_TYPE_ATV"), hit("ugc", "MUSIC_VIDEO_TYPE_UGC")),
                mutableSetOf(),
                emptyList(),
                strict = false,
            )
        assertEquals(listOf("atv"), ranked.map { it.hit.id })
    }

    @Test
    fun withoutSongRecordingOtherVersionsStillAccepted() {
        val omv = SourceHit("omv", "Yellow", "Coldplay", "", 266.0, "", "MUSIC_VIDEO_TYPE_OMV")
        val ranked = rankHits(wanted, listOf(omv), mutableSetOf(), emptyList(), strict = false)
        assertEquals(listOf("omv"), ranked.map { it.hit.id })
    }
}
