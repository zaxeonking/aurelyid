package com.musicverse.app.notify

import android.app.Notification
import android.os.Build

/**
 * "Live Updates" Android 16 (API 36): notifikasi progres yang dipromosikan ke chip status bar / pulau dinamis / layar
 * kunci. Di bawah API 36 semuanya tidak berbuat apa-apa (notifikasi biasa dengan bar progres tetap dipakai).
 * Syarat sistem: ongoing, bergaya progres, tanpa tampilan kustom; pengguna bisa mematikannya per aplikasi di pengaturan
 * notifikasi (izin `POST_PROMOTED_NOTIFICATIONS`). Chip tampil bila sistem/ROM mendukung; ROM yang punya pulau sendiri
 * bisa menampilkannya berbeda **[?]**.
 */
object LiveUpdate {
    const val MIN_SDK: Int = 36

    /**
     * Saklar utama. `false` = Live Update mati total di semua perangkat: notifikasi unduhan dan "memuat lagu" memakai
     * notifikasi biasa dengan bar progres. Ubah ke `true` untuk menyalakan lagi (pengecekan API + try/catch tetap berlaku).
     */
    const val ENABLED: Boolean = false

    /**
     * API level 36 belum menjamin method Live Update ada: build Android 16 awal (mis. BP2A.250605.x) tak punya
     * `Notification.Builder.setRequestPromotedOngoing` (NoSuchMethodError). Cek keberadaan method sekali lewat refleksi.
     */
    private val apiPresent: Boolean by lazy {
        try {
            Notification.Builder::class.java.getMethod("setRequestPromotedOngoing", Boolean::class.javaPrimitiveType)
            Notification.Builder::class.java.getMethod("setShortCriticalText", CharSequence::class.java)
            Class.forName("android.app.Notification\$ProgressStyle")
            true
        } catch (e: Throwable) {
            android.util.Log.w("LiveUpdate", "Live Update API unavailable; disabled", e)
            false
        }
    }

    val supported: Boolean get() = ENABLED && Build.VERSION.SDK_INT >= MIN_SDK && apiPresent

    /**
     * Pasang gaya progres + minta dipromosikan. [percent] null = berjalan terus (memuat). [chip] = teks pendek di chip
     * (mis. "45%", "Memuat"; sistem membatasi panjangnya).
     */
    fun applyProgress(
        builder: Notification.Builder,
        percent: Int?,
        chip: String?,
    ) {
        if (!supported || broken) return
        // ROM Android 16 tertentu (kerangka sendiri) bisa tak punya/menolak API ini (NoSuchMethodError, IllegalArgument...).
        // Live Update hanya pemanis: bila gagal sekali, matikan untuk sisa proses dan pakai notifikasi biasa.
        try {
            val style = Notification.ProgressStyle().setProgressSegments(listOf(Notification.ProgressStyle.Segment(100)))
            if (percent == null) style.setProgressIndeterminate(true) else style.setProgress(percent.coerceIn(0, 100))
            builder.setStyle(style)
            builder.setRequestPromotedOngoing(true)
            if (!chip.isNullOrEmpty()) builder.setShortCriticalText(chip)
        } catch (e: Throwable) {
            broken = true
            android.util.Log.w("LiveUpdate", "Live Update unsupported; disabled", e)
        }
    }

    @Volatile private var broken: Boolean = false

    /** Dipanggil pemanggil lain saat notifikasi Live Update ditolak sistem: matikan untuk sisa proses. */
    fun markBroken() {
        broken = true
    }

    val usable: Boolean get() = supported && !broken
}
