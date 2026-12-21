package com.musicverse.shared.history

import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.storage.KeyValueStore
import com.musicverse.shared.domain.history.PlayLogEntry
import com.musicverse.shared.domain.history.recentKey
import com.musicverse.shared.domain.repository.UserPlaylistRepository
import com.musicverse.shared.domain.track.Track
import kotlinx.coroutines.flow.first

/** Maks. lagu di playlist "baru kutemukan" satu bulan. */
const val DISCOVERY_PLAYLIST_MAX: Int = 100

/**
 * Lagu yang PERTAMA KALI diputar dalam [days] hari terakhir (hari ini termasuk), dari seluruh [log]. Aturannya sama
 * dengan "penemuan baru" di [computeRecap]: yang dihitung baru = waktu putar pertama di seluruh riwayat jatuh di
 * dalam jendela; entri tanpa waktu (`at <= 0`) membuat lagunya dianggap lama. Urutan: paling sering diputar dulu,
 * seri = yang lebih dulu ditemukan. Dibatasi [limit].
 */
fun recentDiscoveries(
    log: List<PlayLogEntry>,
    days: Int,
    nowMs: Long,
    offsetMs: (Long) -> Long,
    limit: Int = DISCOVERY_PLAYLIST_MAX,
): List<TopTrack> {
    if (days <= 0) return emptyList()
    val windowStart = recapDayOf(nowMs, offsetMs) - (days - 1)
    return discoveriesBetween(log, windowStart, Long.MAX_VALUE, offsetMs, limit)
}

/**
 * Inti [recentDiscoveries] untuk jendela hari lokal [fromDay]..[toDay] (termasuk). Lagu dihitung baru bila waktu putar
 * PERTAMA di seluruh [log] jatuh di jendela; jumlah putar hanya dari dalam jendela.
 */
fun discoveriesBetween(
    log: List<PlayLogEntry>,
    fromDay: Long,
    toDay: Long,
    offsetMs: (Long) -> Long,
    limit: Int = DISCOVERY_PLAYLIST_MAX,
): List<TopTrack> {
    fun dayOf(t: Long) = recapDayOf(t, offsetMs)
    val firstHeard = HashMap<String, Long>()
    val counts = LinkedHashMap<String, TopTrack>()
    for (e in log) {
        val key = recentKey(e.track)
        val t = if (e.at > 0L) e.at else 0L
        val old = firstHeard[key]
        firstHeard[key] = if (old == null) t else if (old == 0L || t == 0L) 0L else minOf(old, t)
        if (t > 0L && dayOf(t) in fromDay..toDay) {
            val c = counts[key]
            counts[key] = if (c == null) TopTrack(e.track, 1) else c.copy(count = c.count + 1)
        }
    }
    return counts.entries
        .filter { (key, _) ->
            val first = firstHeard[key] ?: 0L
            first > 0L && dayOf(first) in fromDay..toDay
        }.sortedWith(compareByDescending<Map.Entry<String, TopTrack>> { it.value.count }.thenBy { firstHeard[it.key] ?: 0L })
        .map { it.value }
        .take(limit)
}

/** Hasil [DiscoveryPlaylistSaver.save]. */
sealed interface DiscoverySaveResult {
    data class Created(
        val count: Int,
    ) : DiscoverySaveResult

    data class Updated(
        val added: Int,
    ) : DiscoverySaveResult

    /** Playlist bulan ini sudah berisi semua lagu itu. */
    data object UpToDate : DiscoverySaveResult

    data object Failed : DiscoverySaveResult
}

/**
 * Menyimpan penemuan baru jadi playlist bernama [name] (satu per bulan). Ada playlist bernama sama = hanya lagu yang
 * belum ada ditambahkan (tidak pernah membuat kembar, tidak menghapus apa pun).
 */
class DiscoveryPlaylistSaver(
    private val playlists: UserPlaylistRepository,
) {
    suspend fun save(
        name: String,
        tracks: List<Track>,
    ): DiscoverySaveResult {
        if (tracks.isEmpty()) return DiscoverySaveResult.Failed
        val existing = playlists.playlists().first().firstOrNull { it.name.trim().equals(name.trim(), ignoreCase = true) }
        if (existing != null) {
            return when (val r = playlists.addTracks(existing.id, tracks)) {
                is Outcome.Ok -> if (r.value.added > 0) DiscoverySaveResult.Updated(r.value.added) else DiscoverySaveResult.UpToDate
                is Outcome.Err -> DiscoverySaveResult.Failed
            }
        }
        val created = (playlists.create(name) as? Outcome.Ok)?.value ?: return DiscoverySaveResult.Failed
        return when (val r = playlists.addTracks(created.id, tracks)) {
            is Outcome.Ok -> DiscoverySaveResult.Created(r.value.added)
            is Outcome.Err -> DiscoverySaveResult.Failed
        }
    }
}

// ------------------------------------------------------------------ otomatis tiap awal bulan

/** Kunci KV: bulan terakhir ("2026-10") yang playlist penemuannya sudah diproses otomatis. */
const val DISCOVERY_AUTO_DONE_KEY: String = "mv2:discovery-auto-done:v1"

/** Tanggal sipil (tahun, bulan 1..12, hari) dari nomor hari sejak 1970-01-01 (algoritma kalender proleptik Gregorian). */
fun civilFromDays(days: Long): Triple<Int, Int, Int> {
    val z = days + 719_468L
    val era = (if (z >= 0) z else z - 146_096L) / 146_097L
    val doe = z - era * 146_097L
    val yoe = (doe - doe / 1_460L + doe / 36_524L - doe / 146_096L) / 365L
    val doy = doe - (365L * yoe + yoe / 4L - yoe / 100L)
    val mp = (5L * doy + 2L) / 153L
    val d = doy - (153L * mp + 2L) / 5L + 1L
    val m = if (mp < 10) mp + 3 else mp - 9
    val y = yoe + era * 400L + if (m <= 2) 1 else 0
    return Triple(y.toInt(), m.toInt(), d.toInt())
}

/** Kebalikan [civilFromDays]. */
fun daysFromCivil(
    year: Int,
    month: Int,
    day: Int,
): Long {
    val y = (if (month <= 2) year - 1 else year).toLong()
    val era = (if (y >= 0) y else y - 399L) / 400L
    val yoe = y - era * 400L
    val mp = (if (month > 2) month - 3 else month + 9).toLong()
    val doy = (153L * mp + 2L) / 5L + day - 1L
    val doe = yoe * 365L + yoe / 4L - yoe / 100L + doy
    return era * 146_097L + doe - 719_468L
}

/** Penemuan satu bulan kalender yang sudah selesai. [monthKey] = "YYYY-MM". [tracks] bisa kosong. */
data class MonthlyDiscoveryPlan(
    val monthKey: String,
    val year: Int,
    val month: Int,
    val tracks: List<TopTrack>,
)

private fun monthKeyOf(
    year: Int,
    month: Int,
): String = year.toString().padStart(4, '0') + "-" + month.toString().padStart(2, '0')

/**
 * Rencana playlist penemuan untuk BULAN LALU (bulan yang sudah lengkap) pada hari [nowMs]. Null bila bulan itu (atau yang
 * lebih baru) sudah diproses menurut [lastDoneKey]. Bulan yang berjalan tidak pernah dibuat otomatis: ia masih berubah, dan
 * kartu di Rekap tetap bisa menyimpannya dengan tangan.
 */
fun planMonthlyDiscovery(
    log: List<PlayLogEntry>,
    nowMs: Long,
    offsetMs: (Long) -> Long,
    lastDoneKey: String?,
    limit: Int = DISCOVERY_PLAYLIST_MAX,
): MonthlyDiscoveryPlan? {
    val (year, month, _) = civilFromDays(recapDayOf(nowMs, offsetMs))
    val prevYear = if (month == 1) year - 1 else year
    val prevMonth = if (month == 1) 12 else month - 1
    val key = monthKeyOf(prevYear, prevMonth)
    if (lastDoneKey != null && lastDoneKey >= key) return null
    val from = daysFromCivil(prevYear, prevMonth, 1)
    val to = daysFromCivil(year, month, 1) - 1
    return MonthlyDiscoveryPlan(key, prevYear, prevMonth, discoveriesBetween(log, from, to, offsetMs, limit))
}

/**
 * Menjalankan [planMonthlyDiscovery] dan menyimpannya lewat [saver]. Dipanggil saat aplikasi dibuka; aman diulang (bulan
 * yang sudah diproses dilewati, playlist bernama sama hanya ditambah). Gagal menyimpan = tidak ditandai selesai, jadi
 * dicoba lagi pada pembukaan berikutnya. Bulan tanpa penemuan ditandai selesai tanpa membuat playlist kosong.
 */
class MonthlyDiscoveryRunner(
    private val store: KeyValueStore,
    private val saver: DiscoveryPlaylistSaver,
    private val nameFor: (year: Int, month: Int) -> String,
) {
    /** Hasil penyimpanan; null = tidak ada yang perlu dilakukan (sudah diproses, atau bulan itu kosong). */
    suspend fun run(
        log: List<PlayLogEntry>,
        nowMs: Long,
        offsetMs: (Long) -> Long,
    ): DiscoverySaveResult? {
        val plan = planMonthlyDiscovery(log, nowMs, offsetMs, store.get(DISCOVERY_AUTO_DONE_KEY)) ?: return null
        if (plan.tracks.isEmpty()) {
            markDone(plan.monthKey)
            return null
        }
        val result = saver.save(nameFor(plan.year, plan.month), plan.tracks.map { it.track })
        if (result !is DiscoverySaveResult.Failed) markDone(plan.monthKey)
        return result
    }

    private suspend fun markDone(key: String) {
        store.set(DISCOVERY_AUTO_DONE_KEY, key)
    }
}
