package com.musicverse.shared.sync

import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlin.test.Test
import kotlin.test.assertEquals

class StaleRemoteImportsTest {
    private fun track(
        id: String,
        title: String,
        artist: String,
    ) = Track(
        id = TrackId(id),
        title = title,
        artistText = artist,
        album = "",
        durationSeconds = 200,
        coverUrl = null,
        externalUrl = null,
        isrc = null,
    )

    private fun remote(
        videoId: String,
        title: String,
        artist: String,
    ) = RemoteTrack(videoId, track("ytm-$videoId", title, artist))

    @Test
    fun laguYtmYangTidakAdaDiRemoteJadiCalon() {
        val local =
            listOf(
                track("ytm-aaa", "Teh Hijau", "Tulus"),
                track("ytm-bbb", "Beauty And A Beat", "Justin Bieber"),
                track("ytm-ccc", "Dunia Yang Nanti", "Raim Laode"),
            )
        val remote = listOf(remote("aaa", "Teh Hijau", "Tulus"))
        assertEquals(listOf("ytm-bbb", "ytm-ccc"), staleRemoteImports(local, remote).map { it.id.value })
    }

    @Test
    fun laguLokalBukanYtmTidakPernahJadiCalon() {
        val local = listOf(track("sp-1", "Lagu Lokal", "Siapa"), track("ytm-aaa", "Teh Hijau", "Tulus"))
        val remote = listOf(remote("aaa", "Teh Hijau", "Tulus"))
        assertEquals(emptyList(), staleRemoteImports(local, remote))
    }

    @Test
    fun remoteKosongDianggapMeragukanDanTidakAdaCalon() {
        val local = listOf(track("ytm-bbb", "Beauty And A Beat", "Justin Bieber"))
        assertEquals(emptyList(), staleRemoteImports(local, emptyList()))
    }
}
