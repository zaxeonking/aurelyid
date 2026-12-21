package com.musicverse.shared.update

/**
 * Keputusan notifikasi pembaruan di latar belakang (murni: tidak tahu Android, bisa dites di JVM).
 * Pekerja periodik Android memeriksa rilis terbaru lalu bertanya ke sini: kirim notifikasi atau tidak.
 */
object UpdateNotifyPolicy {
    /** Selang cek latar belakang. Kecil datanya (satu JSON rilis), jadi tidak dibatasi Wi-Fi. */
    const val INTERVAL_HOURS: Long = 6

    /** Jendela fleksibel WorkManager di ujung tiap selang. */
    const val FLEX_MINUTES: Long = 60

    /** Cek latar belakang pertama sesudah jadwal dipasang. */
    const val INITIAL_DELAY_MINUTES: Long = 15

    /**
     * Notifikasi dikirim hanya bila [latest] benar-benar lebih baru dari [installed] DAN versi itu belum pernah
     * diberitahukan ([lastNotified]). Rilis yang lebih baru lagi diberitahukan ulang. [installed] atau [latest] yang
     * bukan versi angka = tidak ada notifikasi (lebih baik diam daripada menawarkan yang keliru).
     */
    fun shouldNotify(
        installed: String?,
        latest: String,
        lastNotified: String?,
    ): Boolean {
        if (installed == null) return false
        val diff = compareVersions(latest, installed) ?: return false
        if (diff <= 0) return false
        if (lastNotified != null && compareVersions(latest, lastNotified) == 0) return false
        return true
    }

    /** Notifikasi lama sudah tidak berlaku: versi terpasang sudah sama dengan atau lebih baru dari yang diberitahukan. */
    fun isObsolete(
        installed: String?,
        lastNotified: String?,
    ): Boolean {
        if (installed == null || lastNotified == null) return false
        val diff = compareVersions(installed, lastNotified) ?: return false
        return diff >= 0
    }
}
