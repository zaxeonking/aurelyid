package com.musicverse.shared.scrobble

import com.musicverse.shared.domain.track.Track
import kotlin.math.min

/** Aturan kapan lagu dihitung "didengar" (aturan umum Last.fm: >= 30 dtk, setengah lagu atau 4 menit). */
data class ScrobbleRules(
    val minTrackSeconds: Int = 30,
    val fraction: Float = 0.5f,
    val maxDelaySeconds: Int = 240,
) {
    /** Milidetik terdengar yang dibutuhkan; null = lagu terlalu pendek / durasi tak diketahui (tidak di-scrobble). */
    fun thresholdMs(durationSeconds: Int?): Long? {
        val duration = durationSeconds?.takeIf { it > 0 && it >= minTrackSeconds } ?: return null
        return min((duration * 1000L * fraction).toLong(), maxDelaySeconds * 1000L)
    }
}

/** Satu pemutaran yang sudah memenuhi syarat dikirim. [startedAtSeconds] = epoch detik saat lagu mulai. */
data class ScrobbleCandidate(
    val track: Track,
    val startedAtSeconds: Long,
)

sealed interface ScrobbleAction {
    /** Lagu baru mulai terdengar: kirim "sedang diputar". */
    data class NowPlaying(
        val track: Track,
    ) : ScrobbleAction

    /** Ambang terdengar terlewati: antrekan scrobble. Keluar tepat sekali per putaran lagu. */
    data class Submit(
        val candidate: ScrobbleCandidate,
    ) : ScrobbleAction
}

/**
 * Penghitung waktu dengar tanpa I/O. Dipanggil [update] berkala (mis. tiap detik dan saat status berubah) dengan
 * lagu aktif, apakah sedang benar-benar berbunyi, jam monoton, dan jam dinding.
 *
 * - Waktu hanya bertambah saat [playing] true; jeda/buffering tidak dihitung, seek tidak mengubah hitungan.
 * - Ganti lagu = putaran baru. Lagu yang sama diulang (ulang-satu) = putaran baru setelah total terdengar
 *   melewati durasinya.
 * - Siaran/durasi tak diketahui tidak pernah di-scrobble.
 * - Satu [ScrobbleAction.Submit] per putaran.
 */
class ScrobbleTracker(
    private val rules: () -> ScrobbleRules = { ScrobbleRules() },
) {
    private var track: Track? = null
    private var startedAtSeconds = 0L
    private var playedMs = 0L
    private var lastMonoMs: Long? = null
    private var submitted = false
    private var announced = false

    fun update(
        current: Track?,
        playing: Boolean,
        monoMs: Long,
        wallMs: Long,
        durationSecondsOverride: Int? = null,
    ): List<ScrobbleAction> {
        val out = ArrayList<ScrobbleAction>(2)
        accumulate(monoMs)

        val previous = track
        if (current == null) {
            reset()
            return out
        }
        val duration = current.durationSeconds ?: durationSecondsOverride
        val looped =
            submitted && duration != null && duration > 0 && playedMs >= duration * 1000L
        if (previous == null || previous.id != current.id || looped) {
            reset()
            track = current
            startedAtSeconds = wallMs / 1000
        } else if (previous != current) {
            // Metadata yang sama lagunya tapi diperkaya (mis. durasi terisi): tetap putaran yang sama.
            track = current
        }

        if (playing) {
            lastMonoMs = lastMonoMs ?: monoMs
            if (!announced) {
                announced = true
                out += ScrobbleAction.NowPlaying(current)
            }
        } else {
            lastMonoMs = null
        }

        if (!submitted) {
            val needed = rules().thresholdMs(duration)
            if (needed != null && playedMs >= needed) {
                submitted = true
                out += ScrobbleAction.Submit(ScrobbleCandidate(current, startedAtSeconds))
            }
        }
        return out
    }

    private fun accumulate(monoMs: Long) {
        val last = lastMonoMs ?: return
        playedMs += (monoMs - last).coerceAtLeast(0L)
        lastMonoMs = monoMs
    }

    private fun reset() {
        track = null
        startedAtSeconds = 0L
        playedMs = 0L
        lastMonoMs = null
        submitted = false
        announced = false
    }
}

/** Artis utama dari `artistText` legacy (dipisah koma). */
fun primaryArtist(artistText: String): String = artistText.substringBefore(',').trim()
