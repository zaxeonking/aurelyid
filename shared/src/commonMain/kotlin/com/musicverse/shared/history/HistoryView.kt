package com.musicverse.shared.history

import com.musicverse.shared.domain.history.PlayLogEntry
import com.musicverse.shared.domain.history.recentKey
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.home.TopArtist
import com.musicverse.shared.home.topArtistsOf

/** Banyak baris per kartu statistik di halaman Riwayat. */
const val HISTORY_TOP_COUNT = 5

private const val DAY_MS = 86_400_000L

/** Lagu yang paling sering diputar dan jumlah putarannya ("lagu sama" = `recentKey`). */
data class TopTrack(
    val track: Track,
    val count: Int,
)

/** Statistik halaman Riwayat (legacy `computeStats`): [total] putaran, [unique] lagu berbeda. */
data class HistoryStats(
    val total: Int,
    val unique: Int,
    val topTracks: List<TopTrack>,
    val topArtists: List<TopArtist>,
)

/**
 * Hitung statistik dari [log] (terbaru di atas). Lagu dengan jumlah sama menurut kemunculan pertama di log;
 * yang ditampilkan = versi terbaru lagu itu. Artis memakai [topArtistsOf] (dipisah koma).
 */
fun computeHistoryStats(
    log: List<PlayLogEntry>,
    top: Int = HISTORY_TOP_COUNT,
): HistoryStats {
    val counts = LinkedHashMap<String, TopTrack>()
    for (entry in log) {
        val key = recentKey(entry.track)
        val old = counts[key]
        counts[key] = if (old == null) TopTrack(entry.track, 1) else old.copy(count = old.count + 1)
    }
    return HistoryStats(
        total = log.size,
        unique = counts.size,
        topTracks = counts.values.sortedByDescending { it.count }.take(top),
        topArtists = topArtistsOf(log, top),
    )
}

/**
 * Satu kelompok tanggal di daftar Riwayat. [daysAgo] = 0 hari ini, 1 kemarin, dst.; null = entri tanpa waktu
 * (data legacy `at` <= 0). [dayIndex] = nomor hari lokal sejak 1970 (kali 86.400.000 = tengah malam lokal bila
 * diformat dengan zona UTC); dipakai UI untuk label tanggal. Untuk entri tanpa waktu nilainya 0.
 */
data class HistoryDay(
    val daysAgo: Int?,
    val dayIndex: Long,
    val entries: List<PlayLogEntry>,
)

/**
 * Kelompokkan [log] per hari lokal, urutan log dipertahankan (terbaru di atas); entri tanpa waktu di akhir.
 * [offsetMs] = selisih zona waktu lokal terhadap UTC pada waktu tertentu (Android: `TimeZone.getOffset`), diberikan
 * sebagai fungsi supaya perpindahan DST tetap benar tanpa pustaka tanggal di modul bersama.
 */
fun groupHistoryByDay(
    log: List<PlayLogEntry>,
    nowMs: Long,
    offsetMs: (Long) -> Long,
): List<HistoryDay> {
    fun dayOf(t: Long): Long = (t + offsetMs(t)).floorDiv(DAY_MS)
    val today = dayOf(nowMs)
    val groups = LinkedHashMap<Long, MutableList<PlayLogEntry>>()
    val undated = mutableListOf<PlayLogEntry>()
    for (e in log) {
        if (e.at <= 0L) undated += e else groups.getOrPut(dayOf(e.at)) { mutableListOf() } += e
    }
    val dated =
        groups.entries.map { (day, list) ->
            HistoryDay(daysAgo = (today - day).coerceAtLeast(0L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), dayIndex = day, entries = list)
        }
    return if (undated.isEmpty()) dated else dated + HistoryDay(null, 0L, undated)
}
