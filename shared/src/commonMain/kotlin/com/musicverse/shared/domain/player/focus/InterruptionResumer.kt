package com.musicverse.shared.domain.player.focus

import com.musicverse.shared.domain.player.PlaybackPolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Angka waktu `InterruptionResumer.java` legacy **[K]**. */
object InterruptionTiming {
    /** Sepi sekian ms berturut-turut sebelum memutar lagi. */
    const val QUIET_MS: Long = 2_000L

    /** App lain tak pernah terlihat berbunyi: putar lagi setelah ini (gangguan singkat, mis. suara navigasi). */
    const val NO_SIGNAL_MS: Long = 8_000L

    /** Selang pengecekan berkala (jaring pengaman bila callback tak datang). */
    const val POLL_MS: Long = 3_000L

    /** Pengecekan pertama setelah gangguan dimulai, dan selang saat sepi tetapi belum cukup lama. */
    const val QUICK_CHECK_MS: Long = 1_000L

    /** Tahan CPU selama sepi-tapi-belum-siap, agar pengecekan berikutnya jalan walau layar mati. */
    const val WAKE_HOLD_MS: Long = QUIET_MS + 2_000L

    /** Batas pengaman 24 jam; sama dengan batas di mesin Fase 11. */
    const val GIVE_UP_MS: Long = PlaybackPolicy.INTERRUPTION_GIVE_UP_MS
}

/** Pembukuan satu penantian. Waktu = milidetik monoton (padanan `SystemClock.elapsedRealtime`). */
internal data class WaitState(
    val since: Long,
    val quietSince: Long? = null,
    val sawBusy: Boolean = false,
)

internal sealed interface InterruptionVerdict {
    /** Gangguan tak perlu ditunggu lagi (pengguna sudah jeda/putar, lagu berganti). */
    data object Resolved : InterruptionVerdict

    /** Batas 24 jam terlampaui. */
    data object GiveUp : InterruptionVerdict

    data class Continue(
        val next: WaitState,
        val resume: Boolean,
        val holdWakeMs: Long?,
        val nextCheckMs: Long,
    ) : InterruptionVerdict
}

/**
 * Keputusan satu pengecekan, MURNI (port `InterruptionResumer.check` legacy, tanpa Android). Urutan sama dengan
 * legacy: selesai -> batas 24 jam (`>` ketat) -> baca sepi -> siap memutar bila sepi dan (pernah terlihat sibuk
 * lalu sepi >= [InterruptionTiming.QUIET_MS], atau tak pernah terlihat sibuk dan sudah >=
 * [InterruptionTiming.NO_SIGNAL_MS]).
 */
internal fun evaluateInterruption(
    wait: WaitState,
    now: Long,
    quiet: Boolean,
    resolved: Boolean,
): InterruptionVerdict {
    if (resolved) return InterruptionVerdict.Resolved
    if (now - wait.since > InterruptionTiming.GIVE_UP_MS) return InterruptionVerdict.GiveUp
    var sawBusy = wait.sawBusy
    var quietSince = wait.quietSince
    if (!quiet) {
        sawBusy = true
        quietSince = null
    } else if (quietSince == null) {
        quietSince = now
    }
    val quietLongEnough = quietSince != null && now - quietSince >= InterruptionTiming.QUIET_MS
    val noSignalLongEnough = !sawBusy && now - wait.since >= InterruptionTiming.NO_SIGNAL_MS
    val ready = quiet && ((sawBusy && quietLongEnough) || noSignalLongEnough)
    // Legacy: setelah mencoba memutar, tetap menunggu (play yang diterima belum tentu berbunyi); hitung sepi lagi.
    if (ready) quietSince = now
    return InterruptionVerdict.Continue(
        next = WaitState(wait.since, quietSince, sawBusy),
        resume = ready,
        holdWakeMs = if (quiet && !ready) InterruptionTiming.WAKE_HOLD_MS else null,
        nextCheckMs = if (quiet && !ready) InterruptionTiming.QUICK_CHECK_MS else InterruptionTiming.POLL_MS,
    )
}

/**
 * Putar-ulang otomatis setelah gangguan fokus audio (Fase 12, 12.4; padanan `InterruptionResumer.java`).
 * Tidak punya batas waktu pendek: menunggu sampai [InterruptionTiming.GIVE_UP_MS], lalu memanggil [Host.resume]
 * begitu app lain sepi.
 *
 * Perbedaan dari legacy (sengaja, **[I]**): (1) penantian berakhir saat [Host.isResolved] true (state mesin Fase 11
 * tidak lagi punya `interruption`), bukan dari `player.getPlayWhenReady`; (2) setelah [Host.resume] pengecekan
 * `isResolved` dilakukan segera, bukan 3 dtk kemudian.
 *
 * Threading: [begin], [end], [setEnabled] dipanggil dari dispatcher pemilik coordinator (D12-5); [scope] harus
 * memakai dispatcher yang sama.
 */
class InterruptionResumer(
    private val scope: CoroutineScope,
    private val elapsedMs: () -> Long,
    private val probe: AudioActivityProbe,
    private val host: Host,
) {
    interface Host {
        /** True bila gangguan tak perlu ditunggu lagi. */
        fun isResolved(): Boolean

        /** Coba lanjut memutar (minta fokus, kirim `AudioFocusGained`). */
        fun resume()

        /** Tahan CPU sebentar (wake lock berbatas waktu; diwujudkan layanan di 12.5). */
        fun holdWake(ms: Long)

        /** Menunggu sampai batas pengaman tanpa hasil. */
        fun gaveUp()
    }

    var isWaiting: Boolean = false
        private set

    private var enabled = true
    private var wait = WaitState(since = 0L)
    private var pokes = Channel<Unit>(Channel.CONFLATED)
    private var job: Job? = null

    /** Pengaturan "Putar otomatis setelah gangguan". Dimatikan = penantian yang berjalan dibatalkan. */
    fun setEnabled(on: Boolean) {
        enabled = on
        if (!on) end()
    }

    /** Dipanggil saat pemutar berhenti karena kehilangan fokus audio. Aman dipanggil berulang. */
    fun begin() {
        if (!enabled || isWaiting) return
        isWaiting = true
        wait = WaitState(since = elapsedMs())
        val channel = Channel<Unit>(Channel.CONFLATED)
        pokes = channel
        probe.startWatching { poke() }
        job = scope.launch { loop(channel) }
    }

    /** Gangguan selesai atau dibatalkan (jeda pengguna, lagu baru, berhenti). Aman dipanggil berulang. */
    fun end() {
        if (!isWaiting) return
        isWaiting = false
        job?.cancel()
        job = null
        probe.stopWatching()
    }

    private fun poke() {
        if (isWaiting) pokes.trySend(Unit)
    }

    private suspend fun loop(channel: Channel<Unit>) {
        var delayMs = InterruptionTiming.QUICK_CHECK_MS
        while (isWaiting) {
            // Menunggu waktu habis ATAU app lain berubah (poke): periksa segera.
            withTimeoutOrNull(delayMs) { channel.receive() }
            if (!isWaiting) return
            when (val v = evaluateInterruption(wait, elapsedMs(), probe.isQuiet(), host.isResolved())) {
                InterruptionVerdict.Resolved -> {
                    end()
                    return
                }
                InterruptionVerdict.GiveUp -> {
                    end()
                    host.gaveUp()
                    return
                }
                is InterruptionVerdict.Continue -> {
                    wait = v.next
                    if (v.resume) {
                        host.resume()
                        if (host.isResolved()) {
                            end()
                            return
                        }
                    }
                    v.holdWakeMs?.let { host.holdWake(it) }
                    delayMs = v.nextCheckMs
                }
            }
        }
    }
}
