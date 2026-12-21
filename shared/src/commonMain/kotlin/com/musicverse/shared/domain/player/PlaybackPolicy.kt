package com.musicverse.shared.domain.player

/**
 * Konstanta perilaku playback (Fase 11). Angka bertanda **[K]** dikutip dari konstanta legacy
 * (`useAudioPlayerController.ts`, lihat `01-current-state.md` §8); **[I]** = inferensi yang belum diverifikasi ke
 * kode legacy (lihat `11-playback-domain.md` §6). Semua waktu dalam milidetik kecuali bernama `*_SECONDS`.
 */
object PlaybackPolicy {
    /**
     * Total percobaan resolve per permintaan **[K]**: 1 percobaan awal + maks. 6 coba ulang (`RESOLVE_RETRY_MAX = 6`,
     * legacy menyerah bila `resolveFailures > 6`), jadi kegagalan ke-7 = Error. Jeda coba ulang: 2, 4, 6, 8, 8, 8 dtk.
     */
    const val RESOLVE_MAX_ATTEMPTS: Int = 7

    /** Jeda coba ulang resolve: 2 dtk naik 2 dtk per kegagalan, batas 8 dtk **[K]**. */
    const val RESOLVE_RETRY_STEP_MS: Long = 2_000L
    const val RESOLVE_RETRY_CAP_MS: Long = 8_000L

    /** Stream putus: maks. 3x muat ulang per tautan (percobaan) dan 6x per lagu **[K]**. */
    const val STREAM_RETRY_PER_LINK: Int = 3
    const val STREAM_RETRY_PER_TRACK: Int = 6

    /** Putar lancar sejauh ini (detik lagu) sejak gangguan terakhir = jatah ulang per lagu dimulai dari nol lagi. */
    const val HEALTHY_PLAY_RESET_SECONDS: Double = 30.0

    /** Jeda sebelum meminta ulang sumber yang ditolak (klip/tidak cocok) **[K]** (`MISMATCH_RETRY_DELAY_MS`). */
    const val MISMATCH_RETRY_DELAY_MS: Long = 1_500L

    /** Jeda muat ulang = 1,5 dtk x n **[K]**. */
    const val STREAM_RETRY_STEP_MS: Long = 1_500L

    /** Audio tidak mulai berjalan dalam 30 dtk = galat `Timeout` **[K]**. */
    const val LOAD_TIMEOUT_MS: Long = 30_000L

    /** `waiting` lebih lama dari 900 ms baru dianggap `Buffering` **[K]**. */
    const val BUFFERING_GRACE_MS: Long = 900L

    /** Dijeda lebih dari 10 menit: Resume memakai tautan baru **[K]**. */
    const val STALE_PAUSE_MS: Long = 10 * 60_000L

    /** Menunggu internet kembali, tanpa menghabiskan jatah percobaan, maks. 10 menit **[K]**. */
    const val WAIT_ONLINE_MAX_MS: Long = 10 * 60_000L

    /** `ended` ganda dalam 2,5 dtk diabaikan **[K]**. */
    const val DOUBLE_ENDED_WINDOW_MS: Long = 2_500L

    /** Galat jaringan saat sisa lagu kurang dari 12 dtk = lagu selesai **[K]**. */
    const val NEAR_END_SECONDS: Double = 12.0

    /**
     * Melanjutkan dari posisi yang tinggal kurang dari ini sebelum akhir lagu = mulai dari awal **[K]**
     * (`RESUME_END_MARGIN_S`: posisi dibuang bila `resumeAt >= durasi - 3`).
     */
    const val RESUME_END_MARGIN_SECONDS: Double = 3.0

    /** Previous setelah lebih dari 3 dtk (dan bisa seek) = ulang dari 0:00 **[K]**. */
    const val PREVIOUS_RESTART_SECONDS: Double = 3.0

    /** Sumber ditolak (klip/tidak cocok) lalu diminta ulang: maks. 3x **[K]**. */
    const val MISMATCH_RETRY_MAX: Int = 3

    /** Preload lagu berikutnya mulai sekian detik sebelum selesai (tingkat jaringan "baik") **[K]**. */
    const val PRELOAD_LEAD_SECONDS: Double = 20.0

    /**
     * Batas menunggu pemulihan otomatis setelah gangguan fokus audio (`PAR-AND-02`: maks. 24 jam). Legacy punya dua
     * batas berbeda di TS dan Java (`01` §9); angka ini mengikuti `02-feature-parity.md` **[I]**.
     */
    const val INTERRUPTION_GIVE_UP_MS: Long = 24 * 60 * 60_000L

    /** Jeda coba ulang resolve setelah kegagalan ke-[failures] (1-basis). */
    fun resolveRetryDelayMs(failures: Int): Long =
        minOf(RESOLVE_RETRY_STEP_MS * maxOf(failures, 1), RESOLVE_RETRY_CAP_MS)

    /** Jeda muat ulang untuk percobaan ke-[attempt] (1-basis). */
    fun streamRetryDelayMs(attempt: Int): Long = STREAM_RETRY_STEP_MS * maxOf(attempt, 1)
}
