package com.musicverse.shared.home

import com.musicverse.shared.domain.history.PlayLogEntry
import com.musicverse.shared.domain.history.RecentPlay
import com.musicverse.shared.domain.playlist.PlaylistKind
import com.musicverse.shared.domain.playlist.RemotePlaylist
import com.musicverse.shared.domain.playlist.SavedPlaylist
import com.musicverse.shared.domain.playlist.UserPlaylist
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Ekspektasi `sameArtist`, `hashOf` dan replay diambil dari salinan harfiah legacy di Node (21 §5). */
class HomeFeedRulesTest {
    private fun track(
        id: String,
        cover: String? = null,
    ) = Track(TrackId(id), "judul $id", "artis $id", "", null, cover, null, null)



    @Test
    fun sameArtistMatchesSubstringsAndIgnoresAccents() {
        assertTrue(sameArtist("Dewa 19", "dewa 19"))
        assertTrue(sameArtist("Dewa", "Dewa 19"))
        assertTrue(sameArtist("Béyonce", "beyonce"))
        assertFalse(sameArtist("", "x"))
        assertFalse(sameArtist("  ", "  "))
        assertFalse(sameArtist("Noah", "Peterpan"))
    }

    @Test
    fun hashOfMatchesUnsigned32BitJsHash() {
        assertEquals(2_934_611L, hashOf("a-1x"))
        assertEquals(2_934_642L, hashOf("a-2x"))
        assertEquals(3_500_888L, hashOf("t-9x"))
        assertEquals(3_381_600L, hashOf("p-5x"))
        assertEquals(3_907_720_759L, hashOf("a-123seed")) // melewati 2^31: tak bertanda
        assertEquals(233L, hashOf("é"))
        assertEquals(1_772_394L, hashOf("\uD834\uDD1E")) // dua unit UTF-16
    }

    @Test
    fun greetingBoundaries() {
        val want =
            listOf(
                0 to "Good evening", 3 to "Good evening", 4 to "Good morning", 10 to "Good morning",
                11 to "Good afternoon", 14 to "Good afternoon", 15 to "Good evening", 17 to "Good evening",
                18 to "Good evening", 23 to "Good evening",
            )
        for ((hour, text) in want) assertEquals(text, greetingForHour(hour), "jam $hour")
    }

    private val now = 1_800_000_000_000L

    private fun at(
        key: String,
        daysAgo: Long,
        extraMs: Long = 0,
    ) = PlayLogEntry(track(key), now - daysAgo * DAY_MS - extraMs, false)

    @Test
    fun replayNeedsTwoPlaysAndMoreThanTwoIdleDays() {
        val log =
            listOf(
                at("A", 5), at("A", 4), at("A", 10),
                at("B", 3), at("B", 1), // terlalu baru
                at("C", 9), at("C", 8),
                at("D", 3), // sekali saja
                at("E", 20), at("E", 30),
                at("F", 2), at("F", 2, extraMs = 1), // terakhir tepat 2 hari: belum cukup lama
            )
        assertEquals(listOf("A", "C", "E"), replayCandidates(log, now).map { it.id.value })
    }

    @Test
    fun replayKeepsFirstSeenTrackAndCapsAtFifteen() {
        val many = (1..20).flatMap { n -> listOf(at("k$n", 10), at("k$n", 11)) }
        val out = replayCandidates(many, now)
        assertEquals(15, out.size)
        // Semua sama jumlah dan waktu terakhir: urutan awal log dipertahankan (sort stabil).
        assertEquals("k1", out.first().id.value)
        assertEquals("k15", out.last().id.value)
    }

    @Test
    fun favoritePlaylistsGroupsMatchesAndSorts() {
        fun play(
            id: String?,
            title: String?,
            at: Long,
            cover: String?,
        ) = RecentPlay(track("t$at", cover), at, id, title)
        val recent =
            listOf(
                play("pl1", "Satu", 500, "c1"),
                play("pl1", null, 400, "c2"),
                play("pl2", "Dua", 450, "c3"),
                play("mine-src", null, 300, null),
                play("ghost", null, 200, null),
                play(null, null, 100, null),
                play("srch", null, 50, null),
            )
        fun remote(
            id: String,
            title: String,
            cover: String?,
            kind: PlaylistKind = PlaylistKind.Remote,
        ) = SavedPlaylist(RemotePlaylist(id, "u-$id", title, cover, null, emptyList(), kind, emptyList()), 1)
        val saved =
            listOf(
                remote("pl1", "Tersimpan Satu", "sc1"),
                remote("pl2", "Tersimpan Dua", null),
                remote("srch", "Hasil cari", "x", PlaylistKind.SearchResult),
            )
        val mine = listOf(UserPlaylist("m1", "Punyaku", 1, 1, listOf(track("z", "mc")), sourceId = "mine-src"))

        val out = favoritePlaylists(recent, saved, mine)
        assertEquals(listOf("pl1", "pl2", "mine-src"), out.map { it.id })
        assertEquals(FavPlaylist("pl1", "Tersimpan Satu", "sc1", 2, 500, savedUrl = "u-pl1"), out[0])
        assertEquals(FavPlaylist("pl2", "Tersimpan Dua", "c3", 1, 450, savedUrl = "u-pl2"), out[1])
        assertEquals(FavPlaylist("mine-src", "Punyaku", "mc", 1, 300, mineId = "m1"), out[2])
    }

    @Test
    fun favoritePlaylistsDeduplicatesTheSameOwnPlaylist() {
        val recent =
            listOf(
                RecentPlay(track("a"), 10, "id-a", null),
                RecentPlay(track("b"), 20, "id-b", null),
            )
        // Dua id berbeda menunjuk satu Playlist saya (id dan sourceId): hanya yang pertama muncul.
        val mine = listOf(UserPlaylist("id-a", "P", 1, 1, emptyList(), sourceId = "id-b"))
        val out = favoritePlaylists(recent, emptyList(), mine)
        assertEquals(listOf("id-a"), out.map { it.id })
    }
}
