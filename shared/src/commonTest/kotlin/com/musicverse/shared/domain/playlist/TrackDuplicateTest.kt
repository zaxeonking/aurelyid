package com.musicverse.shared.domain.playlist

import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TrackDuplicateTest {
    private fun t(
        id: String,
        title: String,
        artist: String,
        seconds: Int?,
        url: String?,
    ) = Track(TrackId(id), title, artist, "", seconds, null, url, null)

    @Test
    fun sameIdentityIsDuplicate() {
        val a = t("1", "A", "X", 100, "https://open.spotify.com/track/s1")
        val b = t("2", "Lain", "Y", 10, "https://open.spotify.com/track/s1")
        assertTrue(isSameTrack(a, b))
    }

    @Test
    fun otherServiceWithCloseDurationIsDuplicate() {
        val sp = t("1", "Judul (Remastered)", "Artis, Teman", 200, "https://open.spotify.com/track/s1")
        val yt = t("2", "Judul", "Artis", 203, "https://music.youtube.com/watch?v=aaaaaaaaaaa")
        assertTrue(isSameTrack(sp, yt))
    }

    @Test
    fun farDurationOrUnknownDurationIsNotDuplicate() {
        val sp = t("1", "Judul", "Artis", 200, "https://open.spotify.com/track/s1")
        assertFalse(isSameTrack(sp, t("2", "Judul - Live", "Artis", 260, "https://music.youtube.com/watch?v=bbbbbbbbbbb")))
        assertFalse(isSameTrack(sp, t("3", "Judul", "Artis", null, "https://music.youtube.com/watch?v=ccccccccccc")))
    }

    @Test
    fun dedupeKeepsFirstAndOrder() {
        val a = t("1", "Judul", "Artis", 200, "https://open.spotify.com/track/s1")
        val b = t("2", "Judul", "Artis", 201, "https://music.youtube.com/watch?v=ddddddddddd")
        val c = t("3", "Lain", "Artis", 150, "https://music.youtube.com/watch?v=eeeeeeeeeee")
        assertEquals(listOf("1", "3"), dedupeTracks(listOf(a, b, c)).map { it.id.value })
    }
}
