package com.musicverse.shared.domain.player.focus

/** Perubahan fokus audio dari sistem, sudah diterjemahkan dari konstanta platform. */
enum class FocusChange {
    /** Fokus kembali (setelah hilang sementara atau diturunkan). */
    Gain,

    /** Hilang permanen: app lain mengambil alih; sistem tidak mengirim `Gain` lagi sebelum fokus diminta ulang. */
    Loss,

    /** Hilang sementara (panggilan, navigasi): sistem mengirim `Gain` saat selesai. */
    LossTransient,

    /** Boleh tetap memutar dengan volume rendah. */
    LossTransientCanDuck,
}

/** Hasil meminta fokus. Fokus "tertunda" (delayed) tidak dipakai dan dihitung [Denied]. */
enum class FocusResult { Granted, Denied }

/**
 * Port fokus audio (Fase 12, 12.4; D12-2). Implementasi Android = `AndroidAudioFocusPort`.
 * Semua metode dan [onChange] berjalan di thread pemilik coordinator (D12-5).
 */
interface AudioFocusPort {
    /** Penerima perubahan fokus; diatur sekali oleh [AudioFocusController]. */
    var onChange: ((FocusChange) -> Unit)?

    /** Minta fokus penuh untuk musik. Aman dipanggil berulang. */
    fun request(): FocusResult

    /** Lepas fokus dan berhenti menerima [onChange]. Aman dipanggil tanpa fokus. */
    fun abandon()
}

/** Pembaca "apakah ada audio lain yang sedang berbunyi" (padanan `InterruptionResumer.quiet` legacy). */
interface AudioActivityProbe {
    /** True bila tidak ada audio lain yang berbunyi dan tidak sedang panggilan. Gagal membaca = true. */
    fun isQuiet(): Boolean

    /** Mulai memberi tahu saat app lain mulai/berhenti memutar. Menggantikan pendengar lama. */
    fun startWatching(onChange: () -> Unit)

    fun stopWatching()
}
