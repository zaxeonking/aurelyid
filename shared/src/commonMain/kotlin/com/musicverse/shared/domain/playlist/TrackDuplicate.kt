package com.musicverse.shared.domain.playlist

import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.library.songKey
import kotlin.math.abs

/** Selisih durasi (detik) yang masih dianggap lagu yang sama lintas layanan (Spotify vs YouTube Music beda sedikit). */
const val SAME_SONG_DURATION_TOLERANCE_SECONDS = 3

/**
 * Aturan tunggal "lagu kembar" untuk semua jalur masuk lagu ke satu playlist (menambah dari MusicVerse, sinkron Spotify /
 * YouTube Music, restore backup, salin/pindah). Dua lagu SAMA bila:
 *  1. [trackIdentity] sama (id Spotify / URL / id lokal), ATAU
 *  2. [songKey] sama (judul inti + artis utama) DAN kedua durasi diketahui dan selisihnya paling banyak
 *     [SAME_SONG_DURATION_TOLERANCE_SECONDS]. Durasi tak diketahui = hanya aturan 1 (tidak menebak), dan versi live/remix
 *     yang durasinya jauh berbeda tetap lagu berbeda.
 * Indeks ini dibangun sekali per playlist supaya penambahan massal (maks. 1.000 lagu) tidak kuadratik.
 */
class TrackDedupIndex(
    initial: Iterable<Track> = emptyList(),
) {
    private val identities = HashSet<String>()
    private val durationsByKey = HashMap<String, MutableList<Int>>()

    init {
        for (t in initial) add(t)
    }

    private fun keyOf(track: Track): String? {
        val key = songKey(track)
        val (title, artist) = key.split('|', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
        return if (title.isEmpty() || artist.isEmpty()) null else key
    }

    fun contains(track: Track): Boolean {
        if (trackIdentity(track) in identities) return true
        val seconds = track.durationSeconds ?: return false
        val key = keyOf(track) ?: return false
        return durationsByKey[key]?.any { abs(it - seconds) <= SAME_SONG_DURATION_TOLERANCE_SECONDS } == true
    }

    /** Masukkan [track]; false bila sudah ada lagu yang sama (tidak ditambahkan). */
    fun add(track: Track): Boolean {
        if (contains(track)) return false
        identities += trackIdentity(track)
        val seconds = track.durationSeconds
        val key = keyOf(track)
        if (seconds != null && key != null) durationsByKey.getOrPut(key) { ArrayList() } += seconds
        return true
    }
}

/** Dua lagu sama menurut [TrackDedupIndex]. */
fun isSameTrack(
    a: Track,
    b: Track,
): Boolean = TrackDedupIndex(listOf(a)).contains(b)

/** [tracks] tanpa lagu kembar (yang pertama dipertahankan, urutan terjaga). */
fun dedupeTracks(tracks: List<Track>): List<Track> {
    val index = TrackDedupIndex()
    return tracks.filter { index.add(it) }
}
