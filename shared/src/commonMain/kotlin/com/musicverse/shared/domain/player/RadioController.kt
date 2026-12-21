package com.musicverse.shared.domain.player

import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Isi ulang antrean oleh radio (`AutoRadioSync.tsx` legacy **[K]**). Pemanggil menyuapkan tiap [PlayerSnapshot] ke
 * [onSnapshot] (thread coordinator). Bereaksi HANYA saat lagu aktif, antrean, indeks, urutan acak, ulang, atau
 * berhenti-setelah-lagu berubah (bukan status/posisi); mengabaikan perubahan lain seperti `useEffect` legacy.
 * Pencarian yang berjalan dibatalkan saat salah satunya berubah; lagu yang ditemukan ditambahkan ke AKHIR antrean satu
 * per satu lewat [dispatch] (`AddToQueue(End, fromSearch = true)`). Hasil kosong tidak diulang sampai salah satu
 * masukan di atas berubah lagi (padanan `triedFor` legacy).
 *
 * Radio mulai-manual ("Mulai radio dari lagu ini", [beginRadio]) menyala sampai pengguna pindah ke lagu di luar radio.
 * Toast "tidak menemukan" legacy = urusan UI; lihat [onNothingFound].
 */
class RadioController(
    private val scope: CoroutineScope,
    private val finder: RadioFinder,
    private val dispatch: (PlayerEvent) -> Unit,
    private val autoEnabled: () -> Boolean,
    private val onNothingFound: () -> Unit = {},
) {
    private data class Deps(
        val trackId: TrackId?,
        val queue: List<Track>,
        val index: Int?,
        val order: List<Int>?,
        val repeat: RepeatMode,
        val stopAfter: Boolean,
    )

    private var lastDeps: Deps? = null
    private var lastSnapshot: PlayerSnapshot? = null
    private var job: Job? = null
    private var active = false
    private val radioIds = HashSet<TrackId>()

    val isRadioActive: Boolean get() = active

    fun beginRadio(seed: Track) {
        active = true
        radioIds.clear()
        radioIds += seed.id
    }

    fun endRadio() {
        active = false
        radioIds.clear()
    }

    /**
     * Periksa ulang dengan snapshot terakhir. Legacy menaruh `auto` di daftar dependensi efeknya, jadi menyalakan
     * "Radio otomatis" saat antrean sudah hampir habis langsung mengisi; tanpa ini baru terisi saat lagu berganti.
     */
    fun refresh() {
        val last = lastSnapshot ?: return
        lastDeps = null
        onSnapshot(last)
    }

    fun onSnapshot(snapshot: PlayerSnapshot) {
        lastSnapshot = snapshot
        val p = snapshot.state
        val deps =
            Deps(
                p.currentTrack?.id,
                p.queue,
                p.currentIndex,
                p.shuffleOrder,
                snapshot.queueState.repeat,
                snapshot.queueState.stopAfterTrack,
            )
        if (deps == lastDeps) return
        lastDeps = deps
        val current = p.currentTrack
        if (current != null && active && current.id !in radioIds) endRadio() // pengguna keluar dari radio
        // Pembersihan efek legacy: pencarian lama dibatalkan (lagu/antrean sudah berubah).
        job?.cancel()
        job = null
        if (current == null) return
        val upcoming = upcomingTracks(p.queue, p.currentIndex, p.shuffleOrder).size
        if (!shouldRefillRadio(autoEnabled(), active, deps.repeat, deps.stopAfter, p.currentIndex, upcoming)) return
        job =
            scope.launch {
                val found =
                    try {
                        finder.findEndless(current, p.queue)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        emptyList()
                    }
                radioIds += found.map { it.id }
                for (track in found) dispatch(UserAction.AddToQueue(track, QueuePosition.End, fromSearch = true))
                if (found.isEmpty() && active) onNothingFound()
            }
    }
}
