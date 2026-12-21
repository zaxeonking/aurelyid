package com.musicverse.shared.history

/**
 * Gelar pendengar (15 tingkat). Satu sumber kebenaran untuk kartu identitas, halaman Riwayat, dan sheet
 * daftar gelar. Dasarnya poin = jumlah lagu (unik, di semua playlist) + jumlah putaran (log Riwayat), lihat
 * [listenerScore]; [min] = poin minimal untuk gelar ini.
 */
enum class ListenerTitle(val min: Int) {
    NewListener(0),
    TuneLover(50),
    BeatSeeker(150),
    SongHunter(300),
    GrooveFinder(600),
    MelodyCollector(1000),
    RhythmKeeper(2000),
    PlaylistLegend(3500),
    VinylMaster(6000),
    HarmonySage(10000),
    SonicMaestro(15000),
    MusicVirtuoso(25000),
    EternalEcho(50000),
    CosmicVerse(100000),
    Infinity(250000),
    ;

    /** Gelar berikutnya; null bila sudah tertinggi. */
    val next: ListenerTitle? get() = entries.getOrNull(ordinal + 1)

    /** Poin terbanyak yang masih di gelar ini; null bila tertinggi (tanpa batas atas). */
    val maxSongs: Int? get() = next?.let { it.min - 1 }
}

/** Poin pendengar: tiap lagu di playlist = 1 poin, tiap putaran di Riwayat = 1 poin. */
fun listenerScore(songs: Int, plays: Int): Int = songs.coerceAtLeast(0) + plays.coerceAtLeast(0)

fun listenerTitleOf(points: Int): ListenerTitle = ListenerTitle.entries.last { points >= it.min }
