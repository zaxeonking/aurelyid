package com.musicverse.shared.sync.remote

import com.musicverse.shared.search.artistNameKey
import com.musicverse.shared.sync.RemoteTrack

/** Batas rilis (album/single/kompilasi) yang dibuka untuk satu artis, supaya artis dengan diskografi raksasa tidak menghujani layanan. */
internal const val MAX_ARTIST_RELEASES = 120

/** Berhenti membuka rilis setelah sekian kegagalan beruntun (biasanya layanan sedang membatasi); yang sudah didapat tetap dipakai. */
internal const val MAX_RELEASE_FAILURES = 3

/**
 * Gabungkan "lagu teratas" + isi semua rilis artis menjadi satu daftar.
 *
 * Urutan: lagu teratas di depan (seperti halaman artis Spotify), lalu isi rilis sesuai urutan [releases] (terbaru dulu).
 * Lagu kembar dibuang: ID sama, atau judul + artis utama sama (lagu yang sama sering ada di single DAN album).
 * Hanya lagu yang memuat nama [artistName] yang dipakai (kompilasi bisa memuat artis lain); bila penyaringan itu membuang
 * SEMUA lagu rilis (mis. penulisan nama berbeda), isi rilis dipakai apa adanya. [artistName] kosong = tanpa penyaringan.
 */
internal fun mergeArtistSongs(
    top: List<RemoteTrack>,
    releases: List<List<RemoteTrack>>,
    artistName: String,
): List<RemoteTrack> {
    val artistKey = artistNameKey(artistName)
    val all = releases.flatten()
    val matching =
        if (artistKey.isEmpty()) all else all.filter { artistNameKey(it.track.artistText).contains(artistKey) }
    val fromReleases = if (matching.isEmpty()) all else matching

    val seenIds = HashSet<String>()
    val seenTitles = HashSet<String>()
    val out = ArrayList<RemoteTrack>()
    for (t in top + fromReleases) {
        val titleKey = artistNameKey(t.track.title) + "|" + artistNameKey(t.track.artistText.substringBefore(','))
        if (!seenIds.add(t.providerId)) continue
        if (!seenTitles.add(titleKey)) continue
        out.add(t)
    }
    return out
}
