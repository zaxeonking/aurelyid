package com.musicverse.app.shell

import com.musicverse.app.designsystem.mvStrokeIcon

/**
 * Ikon kerangka (Fase 20). Padanan lucide yang dipakai legacy (`Home`, `Compass`, `Library`, `HardDriveDownload`,
 * `Settings`, `History`, `BarChart3`, `Palette`, `ArrowLeft`, `ListMusic`), digambar ulang sebagai jalur 24x24
 * bergaya garis (D19-6). Home/Compass/Library/Download/Settings mengikuti geometri lucide (dari ingatan, **belum
 * dilihat di perangkat**); gerigi roda Pengaturan dan palet paling mungkin perlu dirapikan.
 */
object ShellIcons {
    val Home =
        mvStrokeIcon(
            "Home",
            "M15 21 V13 A1 1 0 0 0 14 12 H10 A1 1 0 0 0 9 13 V21 " +
                "M3 10 A2 2 0 0 1 3.709 8.472 L10.709 2.473 A2 2 0 0 1 13.291 2.473 L20.291 8.472 A2 2 0 0 1 21 10 V19 A2 2 0 0 1 19 21 H5 A2 2 0 0 1 3 19 Z",
        )
    val Compass =
        mvStrokeIcon(
            "Compass",
            "M12 2 A10 10 0 1 0 12 22 A10 10 0 1 0 12 2 Z M16.24 7.76 L14.12 14.12 L7.76 16.24 L9.88 9.88 Z",
        )
    val Library = mvStrokeIcon("Library", "M16 6 L20 20 M12 6 V20 M8 8 V20 M4 4 V20")
    val Download =
        mvStrokeIcon(
            "Download",
            // Lucide hard-drive-download: panah turun + nampan dengan dua titik.
            "M12 2 V10 M16 6 L12 10 L8 6 M4 14 H20 A2 2 0 0 1 22 16 V20 A2 2 0 0 1 20 22 H4 A2 2 0 0 1 2 20 V16 A2 2 0 0 1 4 14 Z M6 18 H6.01 M10 18 H10.01",
        )
    val Settings =
        mvStrokeIcon(
            "Settings",
            // Lucide settings: roda gerigi bergelombang + lingkaran tengah.
            "M12.22 2 H11.78 A2 2 0 0 0 9.78 4 V4.18 A2 2 0 0 1 8.78 5.91 L8.35 6.16 A2 2 0 0 1 6.35 6.16 L6.2 6.08 " +
                "A2 2 0 0 0 3.47 6.81 L3.25 7.19 A2 2 0 0 0 3.98 9.92 L4.13 10.02 A2 2 0 0 1 5.13 11.74 V12.25 " +
                "A2 2 0 0 1 4.13 13.99 L3.98 14.08 A2 2 0 0 0 3.25 16.81 L3.47 17.19 A2 2 0 0 0 6.2 17.92 L6.35 17.84 " +
                "A2 2 0 0 1 8.35 17.84 L8.78 18.09 A2 2 0 0 1 9.78 19.82 V20 A2 2 0 0 0 11.78 22 H12.22 " +
                "A2 2 0 0 0 14.22 20 V19.82 A2 2 0 0 1 15.22 18.09 L15.65 17.84 A2 2 0 0 1 17.65 17.84 L17.8 17.92 " +
                "A2 2 0 0 0 20.53 17.19 L20.75 16.8 A2 2 0 0 0 20.02 14.07 L19.87 13.99 A2 2 0 0 1 18.87 12.25 V11.75 " +
                "A2 2 0 0 1 19.87 10.01 L20.02 9.93 A2 2 0 0 0 20.75 7.2 L20.53 6.81 A2 2 0 0 0 17.8 6.08 L17.65 6.16 " +
                "A2 2 0 0 1 15.65 6.16 L15.22 5.91 A2 2 0 0 1 14.22 4.18 V4 A2 2 0 0 0 12.22 2 Z " +
                "M12 9 A3 3 0 1 0 12 15 A3 3 0 1 0 12 9 Z",
        )
    val History =
        mvStrokeIcon("History", "M3 12 A9 9 0 1 0 6 5.3 L3 8 M3 3 V8 H8 M12 7 V12 L16 14")
    val Chart = mvStrokeIcon("Chart", "M3 3 V21 H21 M18 17 V9 M13 17 V5 M8 17 V14")
    val Palette =
        mvStrokeIcon(
            "Palette",
            "M12 2 C6.5 2 2 6.5 2 12 C2 17.5 6.5 22 12 22 C13.7 22 14.5 20.8 14.5 19.7 C14.5 19 14.2 18.5 14 18 " +
                "C13.6 17.4 14 16.5 15 16.5 H17 C19.8 16.5 22 14.3 22 11.5 C22 6.2 17.5 2 12 2 Z " +
                "M7.5 11 L7.5 11.01 M10 7 L10 7.01 M15 7 L15 7.01 M17.5 11 L17.5 11.01",
        )
    val ArrowLeft = mvStrokeIcon("ArrowLeft", "M19 12 H5 M12 19 L5 12 L12 5")
    val ListMusic =
        mvStrokeIcon(
            "ListMusic",
            "M21 15 V6 M18.5 18 A2.5 2.5 0 1 0 18.5 13 A2.5 2.5 0 1 0 18.5 18 Z M12 12 H3 M16 6 H3 M12 18 H3",
        )
    val HelpCircle =
        mvStrokeIcon(
            "HelpCircle",
            "M12 2 A10 10 0 1 0 12 22 A10 10 0 1 0 12 2 Z M9.1 9 A3 3 0 0 1 14.9 10 C14.9 12 12 13 12 13 M12 17 L12 17.01",
        )
    val ChevronDown = mvStrokeIcon("ChevronDown", "M6 9 L12 15 L18 9")
}
