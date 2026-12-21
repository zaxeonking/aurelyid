package com.musicverse.shared.together

/**
 * Selisih posisi di bawah ini TIDAK di-`seek`: diredam halus lewat kecepatan ([DriftNudger]). Dulu 250 ms; terlalu ketat untuk
 * lagu streaming: `seek` kecil memicu buffering, tamu jadi tertinggal, lalu `seek` lagi (terdengar maju-mundur / patah).
 */
const val SYNC_IGNORE_DRIFT_MS: Long = 750L

/** Jeda minimal antar koreksi `seek` agar tidak "bergetar" (dulu 3 dtk; diberi waktu buffering selesai dulu). */
const val SYNC_MIN_CORRECTION_GAP_MS: Long = 10_000L

/**
 * Posisi yang SEHARUSNYA didengar tamu sekarang. Bila sedang memutar: posisi host + waktu yang berlalu sejak server
 * memberi stempel. Bila jeda: posisi host apa adanya. Waktu "negatif" (galat jam) dianggap 0; hasil dijepit ke 0..durasi.
 * [serverNowMs] = `TogetherClock.serverNow(...)`.
 */
fun targetPositionMs(
    state: TogetherState,
    serverNowMs: Long,
): Long {
    var pos = state.posMs.coerceAtLeast(0)
    val stamped = stampOf(state)
    if (state.playing && stamped != null) pos += (serverNowMs - stamped).coerceAtLeast(0)
    val durationMs = state.track?.durationSeconds?.let { it * 1_000L }
    if (durationMs != null && durationMs > 0) pos = pos.coerceAtMost(durationMs)
    return pos
}

/** Host mengambil posisi paling lama sekian ms sebelum server menerimanya; lebih dari ini = jam host tidak dipercaya. */
const val HOST_STAMP_MAX_AGE_MS: Long = 3_000L

/**
 * Waktu (jam server) saat [TogetherState.posMs] benar. Memakai cap host ([TogetherState.hostMs]) bila masuk akal: tidak
 * lebih baru dari cap server dan tidak lebih tua dari [HOST_STAMP_MAX_AGE_MS]. Selain itu cap server (diterima server).
 */
fun stampOf(state: TogetherState): Long? {
    val received = state.serverMs ?: return null
    val host = state.hostMs ?: return received
    return if (host <= received && received - host <= HOST_STAMP_MAX_AGE_MS) host else received
}

/** Pesan lama atau kembar dibuang: hanya `seq` yang lebih besar dari yang terakhir diterima yang dipakai. */
fun acceptSeq(
    lastSeq: Long?,
    newSeq: Long,
): Boolean = lastSeq == null || newSeq > lastSeq

sealed interface SyncDecision {
    /** Selisih kecil: biarkan. */
    data object InSync : SyncDecision

    /** Selisih besar tapi koreksi terakhir baru saja: tunggu. */
    data object Wait : SyncDecision

    data class Seek(
        val toMs: Long,
    ) : SyncDecision
}

/**
 * Pengambil keputusan koreksi drift. Menyimpan waktu koreksi terakhir. Murni; satu thread.
 * [immediate] = true (host baru saja geser, atau lagu baru dimuat) melewati jeda antar koreksi.
 */
class DriftCorrector(
    private val ignoreBelowMs: Long = SYNC_IGNORE_DRIFT_MS,
    private val minGapMs: Long = SYNC_MIN_CORRECTION_GAP_MS,
) {
    private var lastCorrectionAt: Long? = null

    fun decide(
        localPosMs: Long,
        targetMs: Long,
        nowMonoMs: Long,
        immediate: Boolean = false,
        /** Ambang sementara (mis. pemutar sedang jeda: `seek` murah, boleh lebih rapat). Null = ambang bawaan. */
        thresholdMs: Long? = null,
    ): SyncDecision {
        val drift = localPosMs - targetMs
        val magnitude = if (drift < 0) -drift else drift
        if (magnitude < (thresholdMs ?: ignoreBelowMs)) return SyncDecision.InSync
        val last = lastCorrectionAt
        if (!immediate && last != null && nowMonoMs - last < minGapMs) return SyncDecision.Wait
        lastCorrectionAt = nowMonoMs
        return SyncDecision.Seek(targetMs)
    }

    fun reset() {
        lastCorrectionAt = null
    }
}

/** Langkah yang harus dilakukan tamu saat `state` baru tiba. Urutan dalam daftar = urutan eksekusi. */
enum class GuestStep {
    /** Host tidak punya lagu: hentikan. */
    Stop,

    /** Lagu berbeda: resolve + muat pada posisi target (memuat sudah memuat status play/jeda dari state). */
    LoadTrack,
    Pause,
    Resume,

    /** Cek drift terhadap posisi target, lalu `seek` bila perlu. */
    SeekCheck,

    /** Antrean berubah tanpa mengganti lagu: perbarui daftar saja. */
    UpdateQueue,
}

/** Menerjemahkan perubahan [prev] -> [next] jadi langkah tamu. [prev] null = state pertama (mis. dari `welcome`). */
fun guestStepsFor(
    prev: TogetherState?,
    next: TogetherState,
): List<GuestStep> {
    val track = next.track
    if (track == null) return if (prev?.track != null) listOf(GuestStep.Stop) else emptyList()
    val before = prev ?: return listOf(GuestStep.LoadTrack)
    if (before.track?.id != track.id) return listOf(GuestStep.LoadTrack)
    val steps = ArrayList<GuestStep>(3)
    val wasPlaying = before.playing
    when {
        wasPlaying && !next.playing -> {
            steps += GuestStep.Pause
            steps += GuestStep.SeekCheck
        }
        !wasPlaying && next.playing -> {
            steps += GuestStep.SeekCheck
            steps += GuestStep.Resume
        }
        else -> steps += GuestStep.SeekCheck
    }
    val nextQueue = next.queue
    if (nextQueue != null && nextQueue.map { it.id } != before.queue?.map { it.id }) steps += GuestStep.UpdateQueue
    return steps
}

/** Koreksi halus (T-4): mulai menyesuaikan kecepatan bila selisih mencapai ini... */
const val SYNC_NUDGE_START_MS: Long = 50L

/** ...dan berhenti (kecepatan normal lagi) bila selisih turun di bawah ini. Jarak keduanya = histeresis, supaya tidak berganti-ganti. */
const val SYNC_NUDGE_STOP_MS: Long = 20L

/** Penyesuaian kecepatan terbesar (±1,5%): di bawah ambang terdengar, jadi koreksi besar dipecah jadi waktu yang lebih panjang. */
const val SYNC_NUDGE_MAX: Float = 0.015f

/** Selisih (ms) yang menghasilkan penyesuaian penuh 1,0; penyesuaian = selisih / ini, dijepit ke [SYNC_NUDGE_MAX]. */
const val SYNC_NUDGE_GAIN_MS: Float = 15_000f

/** Penyesuaian dibulatkan ke kelipatan ini supaya kecepatan mesin tidak diubah-ubah tiap detik untuk selisih sepele. */
const val SYNC_NUDGE_QUANT: Float = 0.0025f

/**
 * Koreksi drift halus lewat kecepatan putar (T-4), untuk selisih yang terlalu kecil untuk `seek` (< [SYNC_IGNORE_DRIFT_MS])
 * tetapi masih terdengar. PROPORSIONAL: makin jauh makin kuat, paling banyak [SYNC_NUDGE_MAX]. Tamu di depan = diperlambat;
 * tertinggal = dipercepat. Nada tetap (mesin memakai pitch 1). Murni; satu thread. Mengembalikan FAKTOR terhadap kecepatan
 * pilihan pengguna (1.0 = tidak ada koreksi).
 */
class DriftNudger(
    private val startMs: Long = SYNC_NUDGE_START_MS,
    private val stopMs: Long = SYNC_NUDGE_STOP_MS,
    private val seekAtMs: Long = SYNC_IGNORE_DRIFT_MS,
) {
    private var active = false

    /** [driftMs] = posisi lokal - target (positif = tamu di depan). */
    fun factorFor(driftMs: Long): Float {
        val magnitude = if (driftMs < 0) -driftMs else driftMs
        // Selisih besar ditangani `seek` (DriftCorrector); jangan menggandakan koreksi.
        if (magnitude >= seekAtMs) {
            active = false
            return 1f
        }
        active = if (active) magnitude >= stopMs else magnitude >= startMs
        if (!active) return 1f
        val raw = (magnitude / SYNC_NUDGE_GAIN_MS).coerceAtMost(SYNC_NUDGE_MAX)
        val steps = kotlin.math.round(raw / SYNC_NUDGE_QUANT).coerceAtLeast(1f)
        val delta = (steps * SYNC_NUDGE_QUANT).coerceAtMost(SYNC_NUDGE_MAX)
        return if (driftMs > 0) 1f - delta else 1f + delta
    }

    fun reset() {
        active = false
    }
}

/**
 * Jeda sebelum sync otomatis tamu: [baseMs] lalu berlipat dua tiap percobaan beruntun (2, 4, 8, 16 dtk), maksimal [maxMs].
 * Mencegah tamu terus ditarik-lepas-ditarik bila penyebab lepasnya masih ada (mis. aplikasi lain merebut fokus audio).
 */
fun autoResyncDelayMs(
    attempts: Int,
    baseMs: Long,
    maxMs: Long = 16_000L,
): Long = (baseMs shl attempts.coerceIn(0, 4)).coerceAtMost(maxMs)
