package com.musicverse.shared.domain.lyrics

import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import com.musicverse.shared.domain.player.radioTrackKey
import com.musicverse.shared.domain.playlist.LIKED_ID
import com.musicverse.shared.domain.playlist.LIKED_PODCASTS_ID
import com.musicverse.shared.domain.playlist.UserPlaylist
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest

class LyricIndexBackfillTest {
    private fun track(id: String) = Track(TrackId(id), "Judul $id", "Artis", "", 200, null, null, null)

    private val now = 1_000_000_000_000L

    @Test
    fun skipsIndexedRecentlyTriedAndDuplicates() {
        val a = track("a")
        val b = track("b")
        val c = track("c")
        val plan =
            planLyricBackfill(
                listOf(a, b, c, c),
                indexedKeys = setOf(radioTrackKey(a)),
                tried = mapOf(radioTrackKey(b) to now - 1000L),
                nowMs = now,
            )
        assertEquals(listOf("c"), plan.map { it.id.value })
    }

    @Test
    fun triedLongAgoIsRetried() {
        val a = track("a")
        val plan = planLyricBackfill(listOf(a), emptySet(), mapOf(radioTrackKey(a) to now - LYRIC_BACKFILL_RETRY_MS - 1), now)
        assertEquals(1, plan.size)
    }

    @Test
    fun respectsLimitAndIndexRoom() {
        val many = (1..10).map { track("t$it") }
        assertEquals(3, planLyricBackfill(many, emptySet(), emptyMap(), now, limit = 3).size)
        val full = (1..LYRIC_INDEX_MAX_TRACKS).map { "k$it" }.toSet()
        assertEquals(0, planLyricBackfill(many, full, emptyMap(), now).size)
        val almost = (1..LYRIC_INDEX_MAX_TRACKS - 2).map { "k$it" }.toSet()
        assertEquals(2, planLyricBackfill(many, almost, emptyMap(), now).size)
    }

    private fun synced(text: String) = LyricsResult.Synced(listOf(LyricLine(1.0, text)), 200.0, emptyList(), null)

    @Test
    fun runIndexesAvailableAndRemembersFailures() =
        runTest {
            val store = InMemoryKeyValueStore()
            val index = LyricSearchIndex(store)
            val withLyrics = track("ada")
            val without = track("kosong")
            val backfill =
                LyricIndexBackfill(store, index, prefetch = { t -> if (t.id.value == "ada") index.record(t, synced("halo dunia"), now) }, nowMs = { now }, pauseMs = 0)
            val first = backfill.run(listOf(withLyrics, without))
            assertEquals(2, first.attempted)
            assertEquals(1, first.indexed)
            assertEquals(0, first.remaining)
            // putaran kedua: yang gagal tidak dicoba lagi sebelum masa tunggu habis
            val second = backfill.run(listOf(withLyrics, without))
            assertEquals(0, second.attempted)
            assertEquals(1, index.search("halo dunia").size)
        }

    @Test
    fun runStopsWhenToldTo() =
        runTest {
            val store = InMemoryKeyValueStore()
            val backfill = LyricIndexBackfill(store, LyricSearchIndex(store), prefetch = {}, nowMs = { now }, pauseMs = 0)
            var calls = 0
            val report = backfill.run((1..5).map { track("t$it") }, shouldContinue = { calls++ < 2 })
            assertEquals(2, report.attempted)
            assertEquals(3, report.remaining)
        }

    private fun playlist(
        id: String,
        vararg tracks: Track,
        pinned: Boolean = false,
    ) = UserPlaylist(id, id, 0, 0, tracks.toList(), null, pinned)

    @Test
    fun candidatesOrderLikedThenDownloadsThenPinnedThenOtherPlaylists() {
        val got =
            lyricBackfillCandidates(
                playlists =
                    listOf(
                        playlist(LIKED_ID, track("l1")),
                        playlist("p1", track("p1a")),
                        playlist("p2", track("p2a"), pinned = true),
                    ),
                downloads = listOf(track("d1")),
            ).map { it.id.value }
        assertEquals(listOf("l1", "d1", "p2a", "p1a"), got)
    }

    @Test
    fun candidatesDedupeAcrossSourcesAndDropPodcasts() {
        val dup = track("same")
        val podcast = Track(TrackId("ytpod:ep1"), "Episode", "Acara", "", 600, null, null, null)
        val got =
            lyricBackfillCandidates(
                playlists =
                    listOf(
                        playlist(LIKED_ID, dup),
                        playlist(LIKED_PODCASTS_ID, track("pod-liked")),
                        playlist("p1", dup, podcast, track("x")),
                    ),
                downloads = listOf(dup),
            ).map { it.id.value }
        assertEquals(listOf("same", "x"), got)
    }

    @Test
    fun candidatesWithoutPlaylistsAreDownloadsOnly() {
        val got = lyricBackfillCandidates(listOf(playlist(LIKED_ID, track("l1"))), listOf(track("d1")), includePlaylists = false)
        assertEquals(listOf("d1"), got.map { it.id.value })
    }
}
