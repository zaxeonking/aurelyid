package com.musicverse.shared.domain.player.service

/** Lama layanan yang dijeda bertahan sebelum berhenti sendiri (`IDLE_LIMIT_MS` legacy: 60 menit **[K]**). */
const val IDLE_STOP_MS: Long = 60L * 60L * 1000L

/**
 * Batas waktu "layanan dijeda terlalu lama" (Fase 12, irisan 12.6; legacy `idleStop`/`idleScheduled` **[K]**). Murni:
 * jam dan keputusan di sini, penjadwalan di layanan (ticker 1 dtk memanggil [update]).
 *
 * Aturan legacy yang dipertahankan:
 * - Memutar = batas dibatalkan; jeda berikutnya menghitung dari NOL.
 * - Dihitung dari saat mulai dijeda, TIDAK diperpanjang oleh pembaruan berikutnya selama masih dijeda.
 * - Menunggu gangguan selesai (panggilan, app lain; `AudioFocusController.isWaitingForInterruption`) = batas
 *   dibatalkan, layanan tidak boleh berhenti sendiri; pengamannya 24 jam di `InterruptionResumer` (12.4).
 *
 * Satu thread (thread utama).
 */
class IdleStop(
    private val limitMs: Long = IDLE_STOP_MS,
) {
    private var since: Long? = null

    /** True bila batas dipasang (sedang dijeda dan tidak menunggu gangguan). */
    val isArmed: Boolean get() = since != null

    /**
     * Perbarui keadaan pada waktu monoton [nowMs] (`elapsedRealtime`). Mengembalikan true bila batas SUDAH terlewati
     * dan layanan harus berhenti. Waktu mundur (tidak seharusnya) dihitung 0.
     */
    fun update(
        nowMs: Long,
        playing: Boolean,
        waitingForInterruption: Boolean,
    ): Boolean {
        if (playing || waitingForInterruption) {
            since = null
            return false
        }
        val start = since ?: nowMs.also { since = it }
        return maxOf(0L, nowMs - start) >= limitMs
    }

    /** Lupakan batas (layanan berhenti). */
    fun reset() {
        since = null
    }
}

/** Keputusan saat aplikasi digeser dari "recent apps" (`onTaskRemoved`). */
enum class TaskRemovedAction {
    /** Biarkan pemutaran dan notifikasi berjalan. */
    Keep,

    /** Jeda (sesi tersimpan dipertahankan) lalu hentikan layanan. */
    PauseAndStop,
}

/**
 * Padanan `onTaskRemoved` legacy, TIDAK identik **[I]** (D12-15): legacy selalu `shutdown()` karena WebView (dan
 * audionya) ikut mati. Di app Kotlin audio hidup di proses, bukan di UI, jadi yang sedang memutar (atau menunggu
 * gangguan selesai) dibiarkan lanjut seperti pemutar musik biasa; yang dijeda dihentikan (notifikasi yatim) tanpa
 * menghapus sesi. DIUBAH atas permintaan pemilik: geser dari recent apps = selalu [TaskRemovedAction.PauseAndStop]
 * (perilaku legacy; musik ikut berhenti, sesi tetap tersimpan untuk dipulihkan). Parameter dipertahankan agar pemanggil
 * dan [TaskRemovedAction.Keep] tidak berubah bila ingin dikembalikan.
 */
fun taskRemovedActionOf(
    playing: Boolean,
    waitingForInterruption: Boolean,
): TaskRemovedAction =
    TaskRemovedAction.PauseAndStop

/**
 * Kapan `PlaybackHost` (androidApp) boleh menyalakan layanan: hanya
 * saat memutar. Sesi yang BARU DIPULIHKAN (jeda, tanpa audio) atau yang layanannya sudah berhenti karena [IdleStop]
 * tidak memunculkan notifikasi sampai pengguna menekan putar.
 */
fun shouldStartService(
    hasMedia: Boolean,
    playing: Boolean,
): Boolean = hasMedia && playing
