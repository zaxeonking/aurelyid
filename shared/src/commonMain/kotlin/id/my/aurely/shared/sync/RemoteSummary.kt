package id.my.aurely.shared.sync

data class RemoteSummary(
    val songCount: Int,
    val totalSeconds: Int?,
)

fun summarize(tracks: List<RemoteTrack>): RemoteSummary {
    val known = tracks.mapNotNull { it.track.durationSeconds?.takeIf { s -> s > 0 } }
    return RemoteSummary(tracks.size, if (known.isEmpty()) null else known.sumOf { it.toLong() }.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
}

fun formatTotalTime(seconds: Int): String {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    val ss = s.toString().padStart(2, '0')
    return if (h > 0) "$h:${m.toString().padStart(2, '0')}:$ss" else "$m:$ss"
}
