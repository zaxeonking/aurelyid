package com.musicverse.shared.domain.player.engine

import com.musicverse.shared.domain.audio.ResolvedAudio
import com.musicverse.shared.domain.player.EngineEvent

/** Penerima laporan mesin audio. Di produksi = `PlaybackCoordinator::dispatch`. */
fun interface EngineEventSink {
    fun onEvent(event: EngineEvent)
}

/**
 * Port mesin audio (Fase 12, irisan 12.1). `commonMain` bebas tipe Android; implementasi nyata =
 * `Media3PlaybackEngine` (12.3, `androidMain`).
 *
 * Kontrak (diturunkan dari Fase 11 §6 dan `12-android-playback-engine.md` §2–§3):
 * 1. **Stempel `loadId`.** Setiap [EngineEvent] yang dikirim membawa `loadId` dari [load] terakhir. Setelah [load]
 *    baru atau [stop], laporan dari muatan lama TIDAK boleh dikirim (mesin Fase 11 mengabaikannya, tetapi
 *    adapter tidak boleh bergantung pada itu).
 * 2. **Tidak ada fokus audio.** Mesin tidak menjeda/melanjutkan sendiri karena fokus atau noisy (D12-2 = A);
 *    jeda semacam itu BUKAN [EngineEvent.Paused]. Hanya jeda dari luar (tombol media/notifikasi) yang dilaporkan
 *    sebagai [EngineEvent.Paused].
 * 3. **Perintah sendiri tidak dilaporkan sebagai jeda luar.** [pause], [stop], dan jeda internal karena [load]
 *    tidak menghasilkan [EngineEvent.Paused].
 * 4. **Satu thread.** Semua metode dan [EngineEventSink.onEvent] berjalan di dispatcher pemilik coordinator (D12-5).
 * 5. **Galat stall** (T2): tangga stall milik adapter; ujungnya [EngineEvent.Failed] dengan `Network`.
 */
interface PlaybackEngine {
    /** Penerima laporan; null = laporan dibuang. Diatur sekali oleh `PlaybackHost`. */
    var sink: EngineEventSink?

    /** `loadId` muatan aktif; null bila belum ada muatan atau setelah [stop]. */
    val activeLoadId: Long?

    /**
     * Titik sambung EQ/`audiofx` (D12-7). Null bila belum ada muatan atau mesin tidak punya sesi audio.
     * Fase 12 hanya menyediakan nilainya.
     */
    val audioSessionId: Int?

    /**
     * Muat [audio] dan mulai dari [startAtSeconds]; [autoplay] = mulai memutar setelah siap. Menggantikan muatan lama.
     * [cacheKey] (lagu + sumber, `null` = jangan di-cache) membuat cache disk dipakai ulang walau tautannya baru.
     */
    fun load(
        loadId: Long,
        audio: ResolvedAudio,
        startAtSeconds: Double,
        autoplay: Boolean,
        cacheKey: String? = null,
    )

    fun play()

    fun pause()

    fun seekTo(seconds: Double)

    /** Hentikan dan lepas sumber. [activeLoadId] menjadi null. */
    fun stop()

    /**
     * Volume mesin 0.0..1.0 untuk ducking (`CAN_DUCK`: turunkan volume, jangan jeda; D12-2). Nilai di luar rentang
     * dijepit. Tidak mengubah status pemutaran.
     */
    fun setVolume(fraction: Float)

    /**
     * Kecepatan putar (1.0 = normal), nada tetap sama. Berlaku untuk lagu aktif dan lagu berikutnya; dijepit 0.5..2.
     * Tidak mengubah status pemutaran.
     */
    fun setSpeed(speed: Float)

    /**
     * Lewati bagian hening di dalam lagu. Berlaku untuk lagu aktif dan berikutnya. Bawaan no-op: mesin tanpa
     * dukungan tetap benar. Tidak mengubah status pemutaran.
     */
    fun setSkipSilence(enabled: Boolean) = Unit

    /** Lepas semua sumber daya. Setelah ini objek tidak dipakai lagi. */
    fun release()

    /**
     * True bila mesin punya pemain kedua untuk crossfade/gapless ([preloadNext], [armCrossfade]). Bawaan false:
     * mesin yang tidak mengimplementasikannya tetap benar (pergantian lagu lewat [stop] + [load] biasa).
     */
    val supportsCrossfade: Boolean get() = false

    /**
     * Siapkan [audio] (lagu berikutnya) di pemain kedua, tanpa suara, sambil lagu aktif tetap berbunyi. Panggilan
     * ini hanya petunjuk: bila nanti [load] membawa `cacheKey` yang sama, mesin memakai pemain yang sudah siap itu
     * (mulai dari 0:00, tanpa menunggu buffering); bila tidak, hasil persiapan dibuang. Memanggilnya lagi
     * menggantikan persiapan sebelumnya. Tidak melaporkan [EngineEvent] apa pun.
     */
    fun preloadNext(
        audio: ResolvedAudio,
        cacheKey: String?,
    ) = Unit

    /**
     * Beri tahu bahwa [stop] dan [load] yang tiba sebentar lagi adalah pergantian lagu berikutnya: lagu aktif
     * JANGAN dihentikan, melainkan dipudarkan keluar selama [durationMs] sementara lagu yang dimuat dipudarkan
     * masuk (kurva daya-sama). Berlaku sekali dan kedaluwarsa sendiri bila [stop] tidak datang. Tanpa pemain
     * yang cocok dari [preloadNext], [load] jatuh ke muat biasa (lagu lama langsung dihentikan).
     */
    fun armCrossfade(durationMs: Long) = Unit

    /** Rencana otomatis untuk lagu aktif; null = belum dianalisis. */
    fun autoPlan(): com.musicverse.shared.crossmix.TransitionPlan? = null

    /** Kurva untuk pemudaran yang baru saja di-[armCrossfade]. */
    fun armCurve(curve: com.musicverse.shared.crossmix.FadeCurve) = Unit
}
