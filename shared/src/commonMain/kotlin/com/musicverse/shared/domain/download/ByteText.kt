package com.musicverse.shared.domain.download

/**
 * Padanan `formatBytes` legacy (`utils/formatTime.ts`), dipakai daftar Unduhan dan folder Lokal:
 * di bawah 1 MiB -> "N KB" (dibulatkan, setengah naik, minimal 1); selebihnya "x.y MB" dengan satu desimal.
 *
 * Desimal dihitung dengan bilangan bulat (setengah naik) karena `commonMain` tak punya `toFixed`; hasilnya sama
 * dengan `toFixed(1)` JS, sebab `byte / 2^20` pasti tepat di Double. Bilangan negatif ikut cabang KB (-> "1 KB"),
 * seperti legacy. Di atas ~9e17 byte `bytes * 10` meluap (tak realistis).
 */
fun formatBytes(bytes: Long): String {
    if (bytes < MIB) {
        val kb = kotlin.math.floor(bytes / 1024.0 + 0.5).toLong()
        return "${maxOf(1L, kb)} KB"
    }
    val tenths = (bytes * 10 + MIB / 2) / MIB
    return "${tenths / 10}.${tenths % 10} MB"
}

private const val MIB = 1024L * 1024L
