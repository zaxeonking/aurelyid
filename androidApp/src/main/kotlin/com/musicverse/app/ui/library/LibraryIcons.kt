package com.musicverse.app.ui.library

import androidx.compose.ui.unit.dp
import com.musicverse.app.designsystem.mvStrokeIcon

/** Ikon halaman playlist (padanan lucide `ArrowUp`, `ArrowDown`, `Pencil`, `Pin`, `ListChecks`, `ArrowRightLeft`), jalur 24x24 dari ingatan, belum dilihat di perangkat. */
object LibraryIcons {
    val ArrowUp = mvStrokeIcon("ArrowUp", "M12 19 L12 5 M5 12 L12 5 L19 12")
    val ArrowDown = mvStrokeIcon("ArrowDown", "M12 5 L12 19 M19 12 L12 19 L5 12")
    val Pencil = mvStrokeIcon("Pencil", "M17 3 L21 7 L7 21 L3 21 L3 17 Z M14 6 L18 10")
    val Pin = mvStrokeIcon("Pin", "M12 17 L12 22 M5 17 L19 17 L17 11 L18 4 L6 4 L7 11 Z")
    val ListChecks = mvStrokeIcon("ListChecks", "M3 6 L5 8 L9 4 M12 6 L21 6 M3 15 L5 17 L9 13 M12 15 L21 15")
    val Transfer = mvStrokeIcon("ArrowRightLeft", "M8 3 L4 7 L8 11 M4 7 L20 7 M16 21 L20 17 L16 13 M20 17 L4 17")
    val Refresh = mvStrokeIcon("RefreshCw", "M21 12 A9 9 0 0 0 6 5.3 L3 8 M3 3 L3 8 L8 8 M3 12 A9 9 0 0 0 18 18.7 L21 16 M16 16 L21 16 L21 21")
    val Download = mvStrokeIcon("Download", "M12 3 L12 15 M7 10 L12 15 L17 10 M5 21 L19 21")
    val Copy = mvStrokeIcon("Copy", "M9 9 H20 V20 H9 Z M5 15 H4 V4 H15 V5")
    val ListPlus = mvStrokeIcon("ListPlus", "M11 12 H3 M16 6 H3 M16 18 H3 M18 9 V15 M21 12 H15")
    val FolderPlus = mvStrokeIcon("FolderPlus", "M12 10 V16 M9 13 H15 M20 20 H4 V4 H9 L11 7 H20 Z")
    val FolderInput = mvStrokeIcon("FolderInput", "M2 9 V5 H9 L11 8 H20 V20 H2 V15 M2 13 H10 M7 10 L10 13 L7 16")
    val Plus = mvStrokeIcon("Plus", "M12 5 L12 19 M5 12 L19 12")
    val Check = mvStrokeIcon("Check", "M20 6 L9 17 L4 12")
    val Ban = mvStrokeIcon("Ban", "M12 2 A10 10 0 1 0 12 22 A10 10 0 1 0 12 2 Z M4.9 4.9 L19.1 19.1")
    val HeartOff =
        mvStrokeIcon(
            "HeartOff",
            "M2 2 L22 22 M16.5 16.5 L12 21 L5 14 C3.5 12.6 2 10.8 2 8.5 A5.5 5.5 0 0 1 4.1 4.2 " +
                "M8.8 3.1 C9.9 3.3 10.9 3.9 12 5 C13.5 3.5 14.7 3 16.5 3 A5.5 5.5 0 0 1 22 8.5 C22 10.6 20.7 12.3 19.3 13.7",
        )
    val WifiOff =
        mvStrokeIcon(
            "WifiOff",
            "M2 2 L22 22 M12 20 L12.01 20 M8.5 16.4 A5 5 0 0 1 15.5 16.4 M5 12.9 A10 10 0 0 1 10.2 10.2 " +
                "M13.8 10.2 A10 10 0 0 1 19 12.9 M2 8.8 A15 15 0 0 1 6 6.6 M10.7 5.1 A15 15 0 0 1 22 8.8",
        )
    val Battery =
        mvStrokeIcon("Battery", "M4 6 H16 A2 2 0 0 1 18 8 V16 A2 2 0 0 1 16 18 H4 A2 2 0 0 1 2 16 V8 A2 2 0 0 1 4 6 Z M22 11 V13")
    val AlertCircle =
        mvStrokeIcon("AlertCircle", "M12 2 A10 10 0 1 0 12 22 A10 10 0 1 0 12 2 Z M12 8 V12 M12 16 L12.01 16")
    val Smartphone =
        mvStrokeIcon("Smartphone", "M7 2 H17 A2 2 0 0 1 19 4 V20 A2 2 0 0 1 17 22 H7 A2 2 0 0 1 5 20 V4 A2 2 0 0 1 7 2 Z M12 18 L12.01 18")
    /** Segitiga/batang terisi (legacy `RoundAction fill="currentColor"`): ikon `Play`/`Pause` bawaan hanya garis. */
    val PlayFilled = mvFilledIcon("PlayFilled", "M7 4 L20 12 L7 20 Z")
    val PauseFilled = mvFilledIcon("PauseFilled", "M6 4 H10 V20 H6 Z M14 4 H18 V20 H14 Z")

    /** Padanan lucide `PinOff` (jalur dari ingatan, belum dilihat di perangkat). */
    val PinOff =
        mvStrokeIcon(
            "PinOff",
            "M12 17 V22 M15 9.34 V7 A1 1 0 0 1 16 6 A2 2 0 0 0 16 2 H7.89 M2 2 L22 22 " +
                "M9 9 V10.76 A2 2 0 0 1 7.89 12.55 L6.11 13.45 A2 2 0 0 0 5 15.24 V16 A1 1 0 0 0 6 17 H17",
        )
}

/** Ikon terisi 24x24 (isi + garis 1,5 berujung bulat supaya sudut lunak seperti lucide `fill=currentColor`). */
private fun mvFilledIcon(name: String, pathData: String): androidx.compose.ui.graphics.vector.ImageVector =
    androidx.compose.ui.graphics.vector.ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).addPath(
        pathData = androidx.compose.ui.graphics.vector.PathParser().parsePathString(pathData).toNodes(),
        fill = androidx.compose.ui.graphics.SolidColor(androidx.compose.ui.graphics.Color.Black),
        stroke = androidx.compose.ui.graphics.SolidColor(androidx.compose.ui.graphics.Color.Black),
        strokeLineWidth = 1.5f,
        strokeLineJoin = androidx.compose.ui.graphics.StrokeJoin.Round,
    ).build()
