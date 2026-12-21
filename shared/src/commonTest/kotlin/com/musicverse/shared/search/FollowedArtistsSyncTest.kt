package com.musicverse.shared.search

import com.musicverse.shared.data.storage.isBackupKey
import com.musicverse.shared.domain.catalog.Artist
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FollowedArtistsSyncTest {
    private val tulusDeezer = Artist("1", "Tulus", null, 12)
    private val tulusSpotify = Artist(remoteArtistId("spotify", "abc"), "TULUS", "pic", 0)
    private val raisaSpotify = Artist(remoteArtistId("spotify", "def"), "Raisa", null, 0)
    private val raisaYtm = Artist(remoteArtistId("ytmusic", "UC1"), "Raisa", "yt", 0)

    @Test
    fun namaSamaDariDeezerTidakDobelDanFotoDilengkapi() {
        val local = followedWith(emptyList(), tulusDeezer, 10)
        val m = mergeRemoteFollows(local, listOf(tulusSpotify, raisaSpotify), emptySet(), 1000)
        assertEquals(1, m.added)
        assertEquals(1, m.skipped)
        assertEquals(listOf("spotify:def", "1"), m.list.map { it.artist.id })
        assertEquals("1", m.list.first { it.artist.name == "Tulus" }.artist.id) // id lokal tidak berubah
        assertEquals("pic", m.list.first { it.artist.name == "Tulus" }.artist.pictureUrl)
        assertTrue("spotify:abc" in m.seen)
    }

    @Test
    fun sumberKeduaDenganNamaSamaTidakDobel() {
        val first = mergeRemoteFollows(emptyList(), listOf(raisaSpotify), emptySet(), 1000)
        val second = mergeRemoteFollows(first.list, listOf(raisaYtm), first.seen, 2000)
        assertEquals(1, second.list.size)
        assertEquals(0, second.added)
    }

    @Test
    fun artisYangDibuangPenggunaTidakDihidupkanLagi() {
        val first = mergeRemoteFollows(emptyList(), listOf(raisaSpotify), emptySet(), 1000)
        val unfollowed = followedWithout(first.list, raisaSpotify)
        val again = mergeRemoteFollows(unfollowed, listOf(raisaSpotify), first.seen, 3000)
        assertEquals(0, again.list.size)
        assertEquals(1, again.skipped)
    }

    @Test
    fun mengikutiDariCariSetelahSinkronMenggantiIdTanpaDobel() {
        val synced = mergeRemoteFollows(emptyList(), listOf(tulusSpotify), emptySet(), 1000).list
        assertTrue(isFollowingArtist(synced, tulusDeezer))
        val after = followedWith(synced, tulusDeezer, 5000)
        assertEquals(1, after.size)
        assertEquals("1", after.single().artist.id)
        assertEquals(1000L, after.single().followedAtMs)
        // satu ketukan berhenti mengikuti membuang entrinya walau id-nya beda sumber
        assertEquals(0, toggleFollow(synced, tulusDeezer, 6000).list.size)
    }

    @Test
    fun urutanAkunTerjagaDanSemuaLebihLamaDariIkutanBaru() {
        val a = Artist("spotify:1", "A", null, 0)
        val b = Artist("spotify:2", "B", null, 0)
        val m = mergeRemoteFollows(emptyList(), listOf(a, b), emptySet(), 1000)
        assertEquals(listOf("spotify:1", "spotify:2"), m.list.map { it.artist.id })
        val newer = followedWith(m.list, Artist("9", "Baru", null, 0), 1001)
        assertEquals("9", newer.first().artist.id)
    }

    @Test
    fun cadanganDigabungBukanMenimpaDanBukanDilewati() {
        val mine = FollowedArtistStore.encode(followedWith(emptyList(), tulusDeezer, 10))
        val backup =
            FollowedArtistStore.encode(
                listOf(FollowedArtist(tulusSpotify, 5), FollowedArtist(raisaSpotify, 7)),
            )
        val merged = FollowedArtistStore.parse(mergeFollowKeyRaw(ARTIST_FOLLOWED_KEY, mine, backup))
        assertEquals(listOf("1", "spotify:def"), merged.map { it.artist.id }) // Tulus tidak dobel; Raisa ikut
        assertEquals(12L, merged.first().artist.fans)
    }

    @Test
    fun cadanganDaftarSudahDiimporGabungUnion() {
        val raw = mergeFollowKeyRaw(ARTIST_FOLLOW_SEEN_KEY, FollowSeenStore.encode(setOf("a")), FollowSeenStore.encode(setOf("a", "b")))
        assertEquals(setOf("a", "b"), FollowSeenStore.parse(raw))
        assertNull(mergeFollowKeyRaw("mv:lain", "x", "y"))
    }

    @Test
    fun kunciSudahDiimporIkutCadangan() {
        assertTrue(isBackupKey(ARTIST_FOLLOW_SEEN_KEY))
        assertFalse(FollowSeenStore.parse("bukan json").isNotEmpty())
    }
}
