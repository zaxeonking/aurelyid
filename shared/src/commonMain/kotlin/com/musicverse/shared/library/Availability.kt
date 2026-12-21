package com.musicverse.shared.library

import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.domain.source.ResolveCache
import com.musicverse.shared.domain.source.ResolveOptions
import com.musicverse.shared.domain.source.ResolveOutcome
import com.musicverse.shared.domain.source.SourceMatcher
import com.musicverse.shared.domain.source.StoredAudioLookup
import com.musicverse.shared.domain.source.toWanted
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.isLocalTrackUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Konstanta PAR-LIB-07 (`useTrackAvailability`, **[F1]**: nilai dari dokumen 02, kode legacy belum dibaca). */
const val AVAILABILITY_CONCURRENCY = 2
const val AVAILABILITY_GAP_MS = 250L
const val AVAILABILITY_TTL_MS = 12L * 60L * 60L * 1000L
const val AVAILABILITY_MAX_ENTRIES = 2000

/** Keadaan satu lagu di [AvailabilityPanel]. */
enum class Availability {
    /** Belum diperiksa, atau pemeriksaan gagal sementara (jaringan/waktu habis) dan boleh diulang. */
    Unknown,
    Checking,
    Available,
    Unavailable,
}

/** Hasil satu pemeriksaan. [Unknown] tidak disimpan di cache supaya bisa diulang. */
enum class ProbeResult { Available, Unavailable, Unknown }

/** Memeriksa apakah sebuah lagu punya sumber audio. Boleh melempar; pembatalan tetap merambat. */
fun interface AvailabilityProbe {
    suspend fun check(track: Track): ProbeResult
}

/**
 * Pemetaan hasil resolve ke [ProbeResult] (legacy `checkOne`): `Ok` = ada; SEMUA hasil lain (tidak ketemu, ditolak,
 * stream tak terbaca, batas waktu cek) = tidak ditemukan, supaya lagunya bisa dicari manual / dicek ulang. "Belum
 * bisa dicek" ([ProbeResult.Unknown]) hanya untuk probe yang melempar galat.
 */
fun ResolveOutcome.toProbeResult(): ProbeResult = if (this == ResolveOutcome.Ok) ProbeResult.Available else ProbeResult.Unavailable

/** Kunci "lagu yang sama" untuk cek ketersediaan: sama dengan kunci cache resolve (judul + artis huruf kecil). */
fun availabilityKey(track: Track): String = ResolveCache.cacheKeyOf(track.toWanted())

/**
 * Cache "ada" (hanya hasil positif) selama 12 jam, maksimum 2.000 entri; yang paling lama disimpan dibuang lebih
 * dulu. Hasil "tidak ada" sengaja tidak disimpan: pengguna bisa memeriksa ulang setelah memilih sumber manual atau
 * sinyalnya membaik. Aman dipakai dari beberapa coroutine.
 */
class AvailabilityCache(
    private val clock: Clock,
    private val ttlMs: Long = AVAILABILITY_TTL_MS,
    private val maxEntries: Int = AVAILABILITY_MAX_ENTRIES,
) {
    private val mutex = Mutex()
    private val entries = LinkedHashMap<String, Long>()

    suspend fun hasFresh(key: String): Boolean =
        mutex.withLock {
            val at = entries[key] ?: return@withLock false
            if (clock.nowMs() - at >= ttlMs) {
                entries.remove(key)
                false
            } else {
                true
            }
        }

    suspend fun remember(key: String) =
        mutex.withLock {
            entries.remove(key)
            entries[key] = clock.nowMs()
            while (entries.size > maxEntries) {
                val oldest = entries.keys.first()
                entries.remove(oldest)
            }
        }

    suspend fun forget(key: String) {
        mutex.withLock { entries.remove(key) }
    }

    suspend fun size(): Int = mutex.withLock { entries.size }
}

/**
 * Pemeriksa ketersediaan di latar (PAR-LIB-07): [concurrency] pekerja, jeda [gapMs] setelah tiap pemeriksaan nyata,
 * lagu yang sama (kunci sama) diperiksa sekali, hasil "ada" yang masih segar dilewati. [onUpdate] dipanggil dari
 * coroutine pekerja (bisa beda thread): penerimanya harus aman untuk itu (mis. `MutableStateFlow.update`).
 */
class AvailabilityChecker(
    private val probe: AvailabilityProbe,
    private val cache: AvailabilityCache,
    private val concurrency: Int = AVAILABILITY_CONCURRENCY,
    private val gapMs: Long = AVAILABILITY_GAP_MS,
    private val keyOf: (Track) -> String = ::availabilityKey,
) {
    suspend fun check(
        tracks: List<Track>,
        onUpdate: (trackId: String, state: Availability) -> Unit,
    ) {
        val groups = LinkedHashMap<String, MutableList<Track>>()
        for (track in tracks) groups.getOrPut(keyOf(track)) { ArrayList() }.add(track)
        if (groups.isEmpty()) return
        val queue = Channel<Pair<String, List<Track>>>(Channel.UNLIMITED)
        for ((key, list) in groups) queue.trySend(key to list)
        queue.close()
        coroutineScope {
            repeat(concurrency.coerceAtLeast(1)) {
                launch {
                    for ((key, list) in queue) {
                        if (cache.hasFresh(key)) {
                            for (t in list) onUpdate(t.id.value, Availability.Available)
                            continue
                        }
                        for (t in list) onUpdate(t.id.value, Availability.Checking)
                        val result = safeProbe(list.first())
                        if (result == ProbeResult.Available) cache.remember(key)
                        val state =
                            when (result) {
                                ProbeResult.Available -> Availability.Available
                                ProbeResult.Unavailable -> Availability.Unavailable
                                ProbeResult.Unknown -> Availability.Unknown
                            }
                        for (t in list) onUpdate(t.id.value, state)
                        delay(gapMs)
                    }
                }
            }
        }
    }

    /** Dipanggil setelah pengguna memilih sumber manual: lagu itu dianggap ada tanpa jaringan (pin = mutlak). */
    suspend fun markAvailable(track: Track) = cache.remember(keyOf(track))

    /** Membuang catatan "ada" (mis. pilihan manual dilepas) supaya pemeriksaan berikutnya benar-benar memeriksa. */
    suspend fun forget(track: Track) = cache.forget(keyOf(track))

    private suspend fun safeProbe(track: Track): ProbeResult =
        try {
            probe.check(track)
        } catch (e: CancellationException) {
            // Pembatalan nyata merambat; CancellationException nyasar (mis. dari batas waktu) hanya "belum diketahui".
            currentCoroutineContext().ensureActive()
            ProbeResult.Unknown
        } catch (e: Exception) {
            ProbeResult.Unknown
        }
}

/** Ringkasan untuk panel. [pending] = Unknown + Checking yang belum selesai. */
data class AvailabilitySummary(
    val total: Int,
    val available: Int,
    val unavailable: Int,
    val checking: Int,
    val unknown: Int,
) {
    val done: Int get() = available + unavailable
    val finished: Boolean get() = checking == 0

    /** Panel hanya perlu tampil bila ada yang bermasalah (tidak ada / belum bisa diperiksa) atau sedang berjalan. */
    val needsAttention: Boolean get() = unavailable > 0 || unknown > 0 || checking > 0
}

fun summarizeAvailability(
    tracks: List<Track>,
    states: Map<String, Availability>,
): AvailabilitySummary {
    var available = 0
    var unavailable = 0
    var checking = 0
    var unknown = 0
    for (track in tracks) {
        when (states[track.id.value] ?: Availability.Unknown) {
            Availability.Available -> available++
            Availability.Unavailable -> unavailable++
            Availability.Checking -> checking++
            Availability.Unknown -> unknown++
        }
    }
    return AvailabilitySummary(tracks.size, available, unavailable, checking, unknown)
}

/**
 * Lagu terkunci SELAMA pengecekan berjalan: belum punya hasil ([Availability.Unknown] / [Availability.Checking] / belum
 * ada) DAN yang sudah dinyatakan tidak ketemu ([Availability.Unavailable]); hanya yang [Availability.Available] boleh
 * diputar. Setelah pengecekan selesai atau dihentikan tidak ada yang terkunci (yang tidak ketemu tetap bisa dicari
 * manual lewat panel). Android meredupkan baris dan menolak ketukan/menu/geser.
 */
fun isTrackLocked(
    checking: Boolean,
    state: Availability?,
): Boolean = checking && state != Availability.Available

/** Lagu yang dinyatakan tidak ada (urutan playlist dipertahankan). */
fun unavailableTracks(
    tracks: List<Track>,
    states: Map<String, Availability>,
): List<Track> = tracks.filter { states[it.id.value] == Availability.Unavailable }

/**
 * Pemeriksa nyata di atas [SourceMatcher] (jalur sama dengan pemutaran, `searchOnly`: batas waktu per lagu dan probe
 * pendek; lagu yang sudah dipin pengguna dianggap ada tanpa jaringan). Lagu lokal dan lagu terunduh dicek ke
 * [StoredAudioLookup] dulu, persis urutan [com.musicverse.shared.domain.source.TrackAudioResolver]. Belum dites
 * (butuh matcher utuh); logika di sekitarnya dites lewat [AvailabilityProbe] palsu.
 */
class MatcherAvailabilityProbe(
    private val matcher: SourceMatcher,
    private val stored: StoredAudioLookup,
) : AvailabilityProbe {
    override suspend fun check(track: Track): ProbeResult {
        if (isLocalTrackUrl(track.externalUrl)) {
            return if (stored.local(track) != null) ProbeResult.Available else ProbeResult.Unavailable
        }
        if (stored.downloaded(track) != null) return ProbeResult.Available
        return matcher.resolve(track.toWanted(), ResolveOptions(searchOnly = true)).outcome.toProbeResult()
    }
}
