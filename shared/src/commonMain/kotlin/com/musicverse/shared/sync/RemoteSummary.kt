package com.musicverse.shared.sync

/** Ringkasan isi playlist/album remote untuk kepala halaman: jumlah lagu dan total waktu (detik, null bila tak ada durasi). */
data class RemoteSummary(
    val songCount: Int,
    val totalSeconds: Int?,
)

/** Jumlah lagu = semua baris; total waktu = jumlah durasi yang diketahui (lagu tanpa durasi dilewati). */
fun summarize(tracks: List<RemoteTrack>): RemoteSummary {
    val known = tracks.mapNotNull { it.track.durationSeconds?.takeIf { s -> s > 0 } }
    return RemoteSummary(tracks.size, if (known.isEmpty()) null else known.sumOf { it.toLong() }.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
}

/** 4608 -> "1:16:48", 185 -> "3:05". */
fun formatTotalTime(seconds: Int): String {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    val ss = s.toString().padStart(2, '0')
    return if (h > 0) "$h:${m.toString().padStart(2, '0')}:$ss" else "$m:$ss"
}
