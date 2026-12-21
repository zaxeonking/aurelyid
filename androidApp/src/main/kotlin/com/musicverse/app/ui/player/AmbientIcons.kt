package com.musicverse.app.ui.player

import com.musicverse.app.designsystem.mvStrokeIcon

/**
 * Ikon mode ambient (garis 24x24, gaya lucide, digambar ulang seperti [PlayerIcons]). Geometri belum dilihat di
 * perangkat **[?]**.
 */
object AmbientIcons {
    /** Tombol pembuka mode ambient: piringan (sama dengan sampul berbentuk piringan di layar ambient). */
    val Disc = mvStrokeIcon("AmbientDisc", "M12 2 A10 10 0 1 0 12 22 A10 10 0 1 0 12 2 Z M12 10 A2 2 0 1 0 12 14 A2 2 0 1 0 12 10 Z")

    val Wifi =
        mvStrokeIcon(
            "AmbientWifi",
            "M12 20 H12.01 M2 8.82 A15 15 0 0 1 22 8.82 M5 12.86 A10 10 0 0 1 19 12.86 M8.5 16.43 A5 5 0 0 1 15.5 16.43",
        )
    val WifiOff =
        mvStrokeIcon(
            "AmbientWifiOff",
            "M12 20 H12.01 M8.5 16.43 A5 5 0 0 1 15.5 16.43 M5 12.86 A10 10 0 0 1 10.17 10.17 " +
                "M19 12.86 A10 10 0 0 0 16.99 11.34 M2 8.82 A15 15 0 0 1 6.18 6.18 " +
                "M22 8.82 A15 15 0 0 0 10.71 5.06 M2 2 L22 22",
        )

    /** Data seluler: lima batang naik. */
    val Cellular = mvStrokeIcon("AmbientCellular", "M2 20 H2.01 M7 20 V16 M12 20 V12 M17 20 V8 M22 20 V4")

    /** Ethernet / jaringan lain (VPN, dsb.): bola dunia. */
    val Globe =
        mvStrokeIcon(
            "AmbientGlobe",
            "M12 2 A10 10 0 1 0 12 22 A10 10 0 1 0 12 2 Z M2 12 H22 " +
                "M12 2 A15.3 15.3 0 0 1 16 12 A15.3 15.3 0 0 1 12 22 A15.3 15.3 0 0 1 8 12 A15.3 15.3 0 0 1 12 2 Z",
        )

    private const val SPEAKER = "M11 5 L6 9 H2 V15 H6 L11 19 Z"
    val VolumeLow = mvStrokeIcon("AmbientVolumeLow", "$SPEAKER M15.54 8.46 A5 5 0 0 1 15.54 15.54")
    val VolumeHigh =
        mvStrokeIcon("AmbientVolumeHigh", "$SPEAKER M15.54 8.46 A5 5 0 0 1 15.54 15.54 M19.07 4.93 A10 10 0 0 1 19.07 19.07")
}
