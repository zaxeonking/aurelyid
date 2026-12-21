package com.musicverse.app.ui.home

import com.musicverse.app.designsystem.mvStrokeIcon

/**
 * Ikon khusus Beranda (padanan lucide: `UserRound`, `Bell`, `Timer`, `AudioLines`, `Mic2`), digambar ulang
 * sebagai jalur absolut 24x24 bergaya garis (D19-6). Geometri dari ingatan, belum dilihat di perangkat.
 */
object HomeIcons {
    val UserRound =
        mvStrokeIcon("UserRound", "M12 3 A5 5 0 1 0 12 13 A5 5 0 1 0 12 3 Z M20 21 A8 8 0 0 0 4 21")
    val Bell =
        mvStrokeIcon(
            "Bell",
            "M6 8 A6 6 0 0 1 18 8 C18 15 21 17 21 17 H3 C3 17 6 15 6 8 Z M10.3 21 A1.94 1.94 0 0 0 13.7 21",
        )
    val Timer = mvStrokeIcon("Timer", "M10 2 H14 M12 14 L15 11 M12 6 A8 8 0 1 0 12 22 A8 8 0 1 0 12 6 Z")
    // Ikon AudioLines khusus semua penanda Equalizer.
    val AudioLines = mvStrokeIcon("AudioLines", "M2 10 V14 M6 6 V18 M10 3 V21 M14 8 V16 M18 5 V19 M22 10 V14")
    val Mic =
        mvStrokeIcon(
            "Mic",
            "M12 2 A3 3 0 0 0 9 5 V12 A3 3 0 0 0 15 12 V5 A3 3 0 0 0 12 2 Z M19 10 V12 A7 7 0 0 1 5 12 V10 M12 19 V22",
        )
}
