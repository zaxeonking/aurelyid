package com.musicverse.shared.home

import com.musicverse.shared.domain.player.radioTrackKey
import com.musicverse.shared.domain.history.PlayLogEntry
import com.musicverse.shared.domain.history.recentKey
import com.musicverse.shared.domain.player.SimilarTrackSource
import com.musicverse.shared.domain.track.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException
import kotlin.random.Random

/**
 * Rekomendasi lokal bergaya Metrolist: "Quick picks" dan "Forgotten favorites". Murni (tanpa waktu sistem dan tanpa
 * acak bawaan: keduanya diberikan pemanggil) supaya bisa dites. Ditulis ulang dari PERILAKU yang dikenal, bukan
 * disalin dari kode Metrolist (GPL-3.0), jadi MusicVerse tidak terikat GPL karenanya.
 *
 * Bobot = LAMA DENGAR ([PlayTimeLog], padanan kolom `playTime`), bukan jumlah putaran. Relasi "lagu mirip" Metrolist
 * (`related_song_map`, disimpan dari YouTube Music) diganti [SimilarTrackSource] (radio artis Deezer) yang sudah dipakai radio.
 */
const val QUICK_PICK_RECENT_SEEDS = 5
const val QUICK_PICK_WEEK_SEEDS = 5
const val QUICK_PICK_ALL_TIME_SEEDS = 10
const val QUICK_PICK_WEEK_DAYS = 7
const val QUICK_PICK_MAX = 100

/** Tiap benih memanggil radio jaringan (beberapa permintaan Deezer): batasi jumlah benih dan permintaan serentak. */
const val QUICK_PICK_MAX_SEEDS = 9
private const val QUICK_PICK_CONCURRENCY = 5

const val FORGOTTEN_WINDOW_DAYS = 30
const val FORGOTTEN_MAX = 100

/** Lagu lama dianggap terlupakan bila putaran 30 hari terakhir kurang dari 20% putaran sebelumnya. */
const val FORGOTTEN_RATIO = 0.2

/** Pola "classic": campur Quick picks + sedikit Forgotten favorites, acak, ambil sekian. */
const val CLASSIC_FORGOTTEN_TAKE = 8
const val CLASSIC_PICK_COUNT = 20

/**
 * Lama dengar per putaran ("event" Metrolist). Dasarnya [timed] (lama dengar sungguhan, dari [PlayTimeLog]); putaran
 * di [log] yang tidak punya catatan lama dengar = "playTimeKnown = 0" = bernilai 0, sama seperti Metrolist. Bila
 * [timed] kosong sama sekali (pengguna lama yang belum punya catatan), tiap putaran log dihitung 1 supaya baris
 * tidak kosong sampai catatan terkumpul (satu-satunya beda dari Metrolist di sini).
 */
private fun events(
    log: List<PlayLogEntry>,
    timed: List<PlayTimeEntry>,
): List<PlayTimeEntry> =
    if (timed.isEmpty()) {
        log.map { PlayTimeEntry(it.at, recentKey(it.track), 1L) }
    } else {
        timed
    }

private fun trackByKey(log: List<PlayLogEntry>): Map<String, Track> {
    val out = HashMap<String, Track>()
    for (entry in log.sortedByDescending { it.at }) out.putIfAbsent(recentKey(entry.track), entry.track)
    return out
}

/**
 * Benih Quick picks, tanpa kembar (kunci [recentKey]), urutan: (a) [QUICK_PICK_RECENT_SEEDS] putaran terakhir,
 * (b) [QUICK_PICK_WEEK_SEEDS] lagu dengan LAMA DENGAR terbanyak dalam 7 hari terakhir, (c) [QUICK_PICK_ALL_TIME_SEEDS]
 * lagu dengan lama dengar terbanyak sepanjang waktu. [log] boleh urutan apa saja. Seri dipecah oleh yang terbaru dulu.
 */
fun quickPickSeeds(
    log: List<PlayLogEntry>,
    timed: List<PlayTimeEntry>,
    nowMs: Long,
): List<Track> {
    if (log.isEmpty()) return emptyList()
    val tracks = trackByKey(log)
    val out = LinkedHashMap<String, Track>()

    for (entry in log.sortedByDescending { it.at }.take(QUICK_PICK_RECENT_SEEDS)) {
        out.putIfAbsent(recentKey(entry.track), entry.track)
    }

    val all = events(log, timed).sortedByDescending { it.at }
    val weekStart = nowMs - QUICK_PICK_WEEK_DAYS * DAY_MS
    for (key in topByTime(all.filter { it.at > weekStart }, QUICK_PICK_WEEK_SEEDS)) tracks[key]?.let { out.putIfAbsent(key, it) }
    for (key in topByTime(all, QUICK_PICK_ALL_TIME_SEEDS)) tracks[key]?.let { out.putIfAbsent(key, it) }
    return out.values.toList()
}

/** Kunci dengan jumlah [PlayTimeEntry.ms] terbesar; [newestFirst] terbaru-dulu (pemecah seri; sortir stabil). */
private fun topByTime(
    newestFirst: List<PlayTimeEntry>,
    limit: Int,
): List<String> {
    val sums = LinkedHashMap<String, Long>()
    for (e in newestFirst) sums[e.key] = (sums[e.key] ?: 0L) + e.ms
    return sums.entries.filter { it.value > 0L }.sortedByDescending { it.value }.take(limit).map { it.key }
}

/**
 * Suara Quick picks: tiap benih memberi satu suara kepada tiap lagu mirip miliknya (satu suara per benih, walau
 * lagu itu muncul dua kali di daftarnya); urut suara terbanyak, seri = yang pertama muncul. [exclude] membuang
 * lagu (mis. "tidak suka") SEBELUM dihitung. Benih sendiri tidak dibuang di sini, sama seperti Metrolist; hasil
 * bisa disaring lagi lewat [excludeKeys] (kunci [recentKey]) bila pemanggil ingin menyembunyikan yang baru diputar.
 */
fun voteQuickPicks(
    relatedBySeed: List<List<Track>>,
    limit: Int = QUICK_PICK_MAX,
    exclude: (Track) -> Boolean = { false },
    excludeKeys: Set<String> = emptySet(),
): List<Track> {
    class Vote(
        val track: Track,
        var votes: Int = 0,
    )

    val map = LinkedHashMap<String, Vote>()
    for (related in relatedBySeed) {
        val seenForSeed = HashSet<String>()
        for (track in related) {
            val key = recentKey(track)
            if (key in excludeKeys || exclude(track) || !seenForSeed.add(key)) continue
            map.getOrPut(key) { Vote(track) }.votes += 1
        }
    }
    return map.values.sortedByDescending { it.votes }.take(limit).map { it.track }
}

/**
 * Memuat Quick picks: ambil lagu mirip tiap benih lewat [source] (galat satu benih dilewati, pembatalan merambat),
 * lalu [voteQuickPicks]. Tanpa benih atau tanpa hasil = daftar kosong (pemanggil menyembunyikan baris).
 */
suspend fun loadQuickPicks(
    seeds: List<Track>,
    source: SimilarTrackSource,
    exclude: (Track) -> Boolean = { false },
    excludeKeys: Set<String> = emptySet(),
    maxSeeds: Int = QUICK_PICK_MAX_SEEDS,
): List<Track> {
    val chosen = seeds.take(maxSeeds)
    if (chosen.isEmpty()) return emptyList()
    val gate = Semaphore(QUICK_PICK_CONCURRENCY)
    val related =
        coroutineScope {
            chosen
                .map { seed ->
                    async {
                        gate.withPermit {
                            try {
                                // Balasan JSON diurai di thread pemanggil: pindahkan dari thread feed tunggal agar benih berjalan paralel.
                                withContext(Dispatchers.Default) { source.similarTo(seed) }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                emptyList()
                            }
                        }
                    }
                }.awaitAll()
        }
    return voteQuickPicks(related, QUICK_PICK_MAX, exclude, excludeKeys)
}

/**
 * Lagu favorit yang terlupakan (cara Metrolist): ada putaran SEBELUM 30 hari terakhir, dan lama dengar 30 hari
 * terakhir kurang dari [FORGOTTEN_RATIO] x lama dengar sebelumnya (`0,2 x lama > baru`). Urut menaik menurut lama
 * dengar lama, maks. [FORGOTTEN_MAX]. Lama dengar = [timed]; lihat [events] untuk cadangan bila belum ada catatan.
 */
fun forgottenFavorites(
    log: List<PlayLogEntry>,
    timed: List<PlayTimeEntry>,
    nowMs: Long,
): List<Track> {
    class Group(
        var oldMs: Long = 0,
        var recentMs: Long = 0,
        var oldRows: Int = 0,
    )

    val tracks = trackByKey(log)
    val cutoff = nowMs - FORGOTTEN_WINDOW_DAYS * DAY_MS
    val map = LinkedHashMap<String, Group>()
    for (e in events(log, timed).sortedByDescending { it.at }) {
        val g = map.getOrPut(e.key) { Group() }
        if (e.at < cutoff) {
            g.oldMs += e.ms
            g.oldRows += 1
        } else {
            g.recentMs += e.ms
        }
    }
    return map.entries
        .filter { it.value.oldRows > 0 && FORGOTTEN_RATIO * it.value.oldMs > it.value.recentMs }
        .sortedBy { it.value.oldMs }
        .mapNotNull { tracks[it.key] }
        .take(FORGOTTEN_MAX)
}

/**
 * Baris "classic": campuran [quick] + [CLASSIC_FORGOTTEN_TAKE] teratas [forgotten], tanpa kembar, yang disaring
 * lebih dulu ([exclude]) SEBELUM diambil supaya baris yang ditolak tidak memakan jatah, lalu diacak dan diambil
 * [CLASSIC_PICK_COUNT] (acak lewat [random]).
 */
fun classicQuickPicks(
    quick: List<Track>,
    forgotten: List<Track>,
    random: Random = Random.Default,
    exclude: (Track) -> Boolean = { false },
): List<Track> {
    val seen = HashSet<String>()
    return (quick + forgotten.take(CLASSIC_FORGOTTEN_TAKE))
        .filter { !exclude(it) && seen.add(recentKey(it)) }
        .shuffled(random)
        .take(CLASSIC_PICK_COUNT)
}

private const val SURPRISE_WINDOW_DAYS = 30
private const val SURPRISE_MOST_PLAYED = 20
private const val SURPRISE_RECENT_EVENTS = 15

/**
 * Bahan lokal undian "Kejutan" (meniru kolam gacha Mochy): lagu terbanyak didengar 30 hari terakhir, favorit
 * terlupakan, dan putaran terbaru. Rekomendasi ditambahkan belakangan lewat [surprisePoolOf].
 */
fun surpriseHistory(
    log: List<PlayLogEntry>,
    timed: List<PlayTimeEntry>,
    forgotten: List<Track>,
    nowMs: Long,
): List<Track> {
    val tracks = trackByKey(log)
    val all = events(log, timed)
    val cutoff = nowMs - SURPRISE_WINDOW_DAYS * DAY_MS
    val mostPlayed =
        all
            .filter { it.at >= cutoff }
            .groupBy { it.key }
            .entries
            .sortedByDescending { entry -> entry.value.sumOf { it.ms } }
            .mapNotNull { tracks[it.key] }
            .take(SURPRISE_MOST_PLAYED)
    val recent = all.sortedByDescending { it.at }.mapNotNull { tracks[it.key] }.take(SURPRISE_RECENT_EVENTS)
    return mostPlayed + forgotten + recent
}

/** Kolam undian akhir: hanya yang bersampul, tanpa kembar, tanpa lagu "tidak suka". */
fun surprisePoolOf(
    history: List<Track>,
    recommendations: List<Track>,
    blockedKeys: Set<String>,
): List<Track> =
    (history + recommendations)
        .filter { !it.coverUrl.isNullOrBlank() && radioTrackKey(it) !in blockedKeys }
        .distinctBy(::radioTrackKey)
