package com.musicverse.app.ui.search

import com.musicverse.app.designsystem.mvStrokeIcon

/**
 * Ikon tab Cari (padanan lucide: `ArrowLeft`, `Shuffle`, `Sparkles`, `Disc3`, `CloudOff`, `History`, `BarChart3`,
 * `Library`, `Download`), digambar ulang sebagai jalur absolut 24x24 (D19-6). Geometri dari ingatan, belum dilihat
 * di perangkat.
 */
object SearchIcons {
    val ArrowLeft = mvStrokeIcon("ArrowLeft", "M19 12 L5 12 M12 19 L5 12 L12 5")
    val Shuffle =
        mvStrokeIcon("Shuffle", "M16 3 H21 V8 M4 20 L21 3 M21 16 V21 H16 M15 15 L21 21 M4 4 L9 9")
    val Sparkles = mvStrokeIcon("Sparkles", "M12 3 L14 10 L21 12 L14 14 L12 21 L10 14 L3 12 L10 10 Z")
    val Disc =
        mvStrokeIcon(
            "Disc",
            "M12 3 A9 9 0 1 0 12 21 A9 9 0 1 0 12 3 Z M12 10 A2 2 0 1 0 12 14 A2 2 0 1 0 12 10 Z",
        )
    val CloudOff =
        mvStrokeIcon(
            "CloudOff",
            "M17 18 H7 A4 4 0 0 1 6.5 10 A6 6 0 0 1 18 9 A4.5 4.5 0 0 1 17 18 Z M3 3 L21 21",
        )
    val History = mvStrokeIcon("History", "M3 12 A9 9 0 1 0 6 5.3 L3 8 M3 3 L3 8 L8 8 M12 7 L12 12 L16 14")
    val BarChart = mvStrokeIcon("BarChart", "M12 20 L12 10 M18 20 L18 4 M6 20 L6 16")
    val Library = mvStrokeIcon("Library", "M4 4 L4 20 M9 4 L9 20 M14 5 L19 20 M14 5 L12 5 L12 20")
    val Clipboard = mvStrokeIcon("Clipboard", "M9 3 H15 V6 H9 Z M7 4 H5 V21 H19 V4 H17")
    val Download = mvStrokeIcon("Download", "M12 3 L12 15 M7 10 L12 15 L17 10 M5 21 L19 21")
    // Tombol aksi kartu hasil (padanan lucide ListEnd, ListPlus, RotateCw; digambar ulang).
    val ListEnd = mvStrokeIcon("ListEnd", "M3 6 H15 M3 12 H15 M3 18 H10 M21 6 V14 A3 3 0 0 1 18 17 H14 M17 14 L14 17 L17 20")
    val ListPlus = mvStrokeIcon("ListPlus", "M3 6 H16 M3 12 H16 M3 18 H11 M18 15 V21 M15 18 H21")
    val Refresh = mvStrokeIcon("Refresh", "M21 12 A9 9 0 1 1 15 3.6 M21 3 V9 H15")
}
