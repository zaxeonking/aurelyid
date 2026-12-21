package com.musicverse.shared.history

import com.musicverse.shared.domain.history.PlayLogEntry
import com.musicverse.shared.domain.history.recentKey
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.home.TopArtist

private const val DAY_MILLIS = 86_400_000L
private const val HOUR_MILLIS = 3_600_000L

/** Lama putar bila durasi lagu tidak diketahui (3,5 menit, rata-rata lagu pop). */
private const val DEFAULT_TRACK_SECONDS = 210

/** Jumlah minggu di peta panas (selalu 12 minggu terakhir, tidak ikut periode). */
const val RECAP_HEATMAP_WEEKS = 12

/** Banyak baris di daftar teratas Rekap. */
const val RECAP_TOP_COUNT = 5

/** Putaran minimum supaya "tipe pendengar" dan "lagu diulang" berarti; di bawahnya terlalu sedikit data. */
const val RECAP_MIN_PLAYS_FOR_PERSONA = 10
const val RECAP_MIN_REPLAYS_IN_A_DAY = 3

/** Rentang yang bisa dipilih di halaman Rekap. [days] null = seluruh riwayat. */
enum class RecapPeriod(
    val days: Int?,
) {
    Week(7),
    Month(30),
    Year(365),
    All(null),
}

/** Tipe pendengar, ditentukan dari pola putaran (urutan pemeriksaan = urutan di [classifyPersona]). */
enum class RecapPersona { Newcomer, Loyalist, NightOwl, EarlyBird, Repeater, Explorer, Balanced }

/** Jumlah putaran pada satu hari lokal ([dayIndex] = hari sejak 1970). [plays] = -1 untuk hari yang belum tiba. */
data class RecapDay(
    val dayIndex: Long,
    val plays: Int,
)

/** Lagu yang diputar berulang pada satu hari ([count] kali pada [dayIndex]). */
data class RecapReplay(
    val track: Track,
    val count: Int,
    val dayIndex: Long,
)

/**
 * Hasil Rekap untuk satu [period].
 *
 * - [previousPlays] = putaran pada rentang sebelumnya yang sama panjang (null untuk "Semua").
 * - [hourly] 24 nilai (jam lokal 0..23), [weekly] 7 nilai (Senin = 0).
 * - [heatmap] = 12 minggu x 7 hari, urut per minggu lalu per hari (indeks = minggu * 7 + hari-minggu); hari mendatang -1.
 * - [currentStreak] dihitung dari SELURUH riwayat (bukan periode); [longestStreak] di dalam periode.
 */
data class RecapStats(
    val period: RecapPeriod,
    val plays: Int,
    val previousPlays: Int?,
    val uniqueTracks: Int,
    val uniqueArtists: Int,
    val listeningMs: Long,
    val activeDays: Int,
    val spanDays: Int,
    val currentStreak: Int,
    val longestStreak: Int,
    val hourly: List<Int>,
    val weekly: List<Int>,
    val peakHour: Int?,
    val peakWeekday: Int?,
    val topTracks: List<TopTrack>,
    val topArtists: List<TopArtist>,
    val topArtistShare: Float,
    val newTracks: Int,
    val discoveries: List<TopTrack>,
    val replay: RecapReplay?,
    val busiestDay: RecapDay?,
    val heatmap: List<RecapDay>,
    val persona: RecapPersona,
)

/** Hari lokal (sejak 1970) dari [t]; [offsetMs] = selisih zona waktu pada waktu itu. */
fun recapDayOf(
    t: Long,
    offsetMs: (Long) -> Long,
): Long = (t + offsetMs(t)).floorDiv(DAY_MILLIS)

/** Senin = 0 ... Minggu = 6. Hari ke-0 (1 Jan 1970) adalah Kamis. */
fun recapWeekdayOf(dayIndex: Long): Int = (((dayIndex + 3L) % 7L) + 7L).toInt() % 7

/**
 * Hitung Rekap dari [log] (terbaru di atas). Fungsi murni: waktu sekarang dan zona waktu diberikan pemanggil
 * (sama seperti [groupHistoryByDay]). Entri tanpa waktu (`at <= 0`, data legacy) hanya ikut hitungan total pada
 * periode "Semua"; mereka tidak punya jam/hari sehingga tidak masuk grafik waktu.
 */
fun computeRecap(
    log: List<PlayLogEntry>,
    period: RecapPeriod,
    nowMs: Long,
    offsetMs: (Long) -> Long,
): RecapStats {
    fun dayOf(t: Long) = recapDayOf(t, offsetMs)

    val today = dayOf(nowMs)
    val dated = log.filter { it.at > 0L }
    val windowStart: Long? = period.days?.let { today - (it - 1) }
    val scoped = if (windowStart == null) log else dated.filter { dayOf(it.at) >= windowStart }
    val scopedDated = if (windowStart == null) dated else scoped

    val previousPlays =
        if (windowStart == null) {
            null
        } else {
            val prevStart = windowStart - period.days!!
            dated.count { dayOf(it.at) in prevStart until windowStart }
        }

    val perDay = LinkedHashMap<Long, Int>()
    val hourly = IntArray(24)
    val weekly = IntArray(7)
    for (e in scopedDated) {
        val day = dayOf(e.at)
        perDay[day] = (perDay[day] ?: 0) + 1
        val local = e.at + offsetMs(e.at)
        val hour = (((local % DAY_MILLIS) + DAY_MILLIS) % DAY_MILLIS / HOUR_MILLIS).toInt()
        hourly[hour]++
        weekly[recapWeekdayOf(day)]++
    }

    val base = computeHistoryStats(scoped, RECAP_TOP_COUNT)
    val uniqueArtists = scoped.flatMap { com.musicverse.shared.home.splitArtists(it.track.artistText) }.toSet().size
    val listeningMs = scoped.sumOf { (it.track.durationSeconds?.takeIf { s -> s > 0 } ?: DEFAULT_TRACK_SECONDS) * 1000L }

    val spanDays =
        when {
            period.days != null -> period.days
            perDay.isEmpty() -> 0
            else -> (today - perDay.keys.min() + 1L).coerceAtLeast(1L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        }

    val allDays = dated.map { dayOf(it.at) }.toSet()
    var currentStreak = 0
    run {
        var d = if (today in allDays) today else today - 1
        while (d in allDays) {
            currentStreak++
            d--
        }
    }
    var longestStreak = 0
    run {
        var streak = 0
        var prev = Long.MIN_VALUE
        for (d in perDay.keys.sorted()) {
            streak = if (prev != Long.MIN_VALUE && d == prev + 1) streak + 1 else 1
            if (streak > longestStreak) longestStreak = streak
            prev = d
        }
    }

    // Penemuan baru: lagu yang pertama kali didengar di dalam periode (riwayat tanpa waktu = tidak dianggap baru).
    val firstHeard = HashMap<String, Long>()
    for (e in log) {
        val key = recentKey(e.track)
        val t = if (e.at > 0L) e.at else 0L
        val old = firstHeard[key]
        firstHeard[key] = if (old == null) t else if (old == 0L || t == 0L) 0L else minOf(old, t)
    }
    val scopedCounts = LinkedHashMap<String, TopTrack>()
    for (e in scoped) {
        val key = recentKey(e.track)
        val old = scopedCounts[key]
        scopedCounts[key] = if (old == null) TopTrack(e.track, 1) else old.copy(count = old.count + 1)
    }
    val fresh =
        if (windowStart == null) {
            emptyList()
        } else {
            scopedCounts.entries
                .filter { (key, _) ->
                    val first = firstHeard[key] ?: 0L
                    first > 0L && dayOf(first) >= windowStart
                }.map { it.value }
        }
    val newTracks = if (windowStart == null) scopedCounts.size else fresh.size

    // Lagu yang paling sering diulang dalam SATU hari.
    var replay: RecapReplay? = null
    run {
        val perTrackDay = LinkedHashMap<String, RecapReplay>()
        for (e in scopedDated) {
            val day = dayOf(e.at)
            val key = recentKey(e.track) + "#" + day
            val old = perTrackDay[key]
            perTrackDay[key] = if (old == null) RecapReplay(e.track, 1, day) else old.copy(count = old.count + 1)
        }
        val best = perTrackDay.values.maxByOrNull { it.count }
        if (best != null && best.count >= RECAP_MIN_REPLAYS_IN_A_DAY) replay = best
    }

    val busiest = perDay.entries.maxByOrNull { it.value }?.let { RecapDay(it.key, it.value) }

    // Peta panas: 12 minggu penuh, kolom pertama dimulai Senin 11 minggu sebelum minggu ini.
    val dayCounts = HashMap<Long, Int>()
    for (e in dated) {
        val d = dayOf(e.at)
        dayCounts[d] = (dayCounts[d] ?: 0) + 1
    }
    val heatStart = today - recapWeekdayOf(today) - (RECAP_HEATMAP_WEEKS - 1) * 7L
    val heatmap =
        List(RECAP_HEATMAP_WEEKS * 7) { i ->
            val day = heatStart + i
            RecapDay(day, if (day > today) -1 else dayCounts[day] ?: 0)
        }

    val topArtist = base.topArtists.firstOrNull()
    val topArtistShare = if (topArtist != null && scoped.isNotEmpty()) topArtist.count.toFloat() / scoped.size else 0f
    val hourlyList = hourly.toList()
    val weeklyList = weekly.toList()
    val persona =
        classifyPersona(
            plays = scoped.size,
            uniqueTracks = base.unique,
            topArtistShare = topArtistShare,
            hourly = hourlyList,
        )

    return RecapStats(
        period = period,
        plays = scoped.size,
        previousPlays = previousPlays,
        uniqueTracks = base.unique,
        uniqueArtists = uniqueArtists,
        listeningMs = listeningMs,
        activeDays = perDay.size,
        spanDays = spanDays,
        currentStreak = currentStreak,
        longestStreak = longestStreak,
        hourly = hourlyList,
        weekly = weeklyList,
        peakHour = hourlyList.peakIndex(),
        peakWeekday = weeklyList.peakIndex(),
        topTracks = base.topTracks,
        topArtists = base.topArtists,
        topArtistShare = topArtistShare,
        newTracks = newTracks,
        discoveries = fresh.sortedByDescending { it.count }.take(3),
        replay = replay,
        busiestDay = busiest,
        heatmap = heatmap,
        persona = persona,
    )
}

private fun List<Int>.peakIndex(): Int? {
    val max = maxOrNull() ?: return null
    return if (max <= 0) null else indexOf(max)
}

/**
 * Tipe pendengar. Urutan: artis dominan (>= 40% putaran) -> larut malam (22.00-04.59 >= 35%) -> pagi (05.00-10.59
 * >= 35%) -> banyak putar ulang (rata-rata >= 3 putaran per lagu) -> penjelajah (>= 15 lagu, >= 80% berbeda) ->
 * seimbang. Kurang dari [RECAP_MIN_PLAYS_FOR_PERSONA] putaran = [RecapPersona.Newcomer].
 */
fun classifyPersona(
    plays: Int,
    uniqueTracks: Int,
    topArtistShare: Float,
    hourly: List<Int>,
): RecapPersona {
    if (plays < RECAP_MIN_PLAYS_FOR_PERSONA) return RecapPersona.Newcomer
    val timed = hourly.sum()
    val night = if (timed == 0) 0f else (hourly.slice(22..23).sum() + hourly.slice(0..4).sum()).toFloat() / timed
    val morning = if (timed == 0) 0f else hourly.slice(5..10).sum().toFloat() / timed
    return when {
        topArtistShare >= 0.40f -> RecapPersona.Loyalist
        night >= 0.35f -> RecapPersona.NightOwl
        morning >= 0.35f -> RecapPersona.EarlyBird
        uniqueTracks > 0 && plays.toFloat() / uniqueTracks >= 3f -> RecapPersona.Repeater
        uniqueTracks >= 15 && uniqueTracks.toFloat() / plays >= 0.8f -> RecapPersona.Explorer
        else -> RecapPersona.Balanced
    }
}
