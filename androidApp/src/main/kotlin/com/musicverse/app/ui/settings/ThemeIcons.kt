package com.musicverse.app.ui.settings

import com.musicverse.app.designsystem.mvStrokeIcon

/**
 * Ikon layar Tema (padanan lucide: `Check`, `X`, `Copy`, `ClipboardPaste`, `Dices`, `BookmarkPlus`, `RotateCcw`, `Moon`, `Sun`,
 * `Smartphone`, `Sparkles`, `Sunrise`, `Wind`), jalur 24x24 bergaya garis (D19-6). Geometri dari ingatan, BELUM dilihat di perangkat.
 */
object ThemeIcons {
    val Check = mvStrokeIcon("Check", "M20 6 L9 17 L4 12")
    val X = mvStrokeIcon("X", "M18 6 L6 18 M6 6 L18 18")
    val Copy =
        mvStrokeIcon(
            "Copy",
            "M10 8 H20 A2 2 0 0 1 22 10 V20 A2 2 0 0 1 20 22 H10 A2 2 0 0 1 8 20 V10 A2 2 0 0 1 10 8 Z " +
                "M4 16 C2.9 16 2 15.1 2 14 V4 C2 2.9 2.9 2 4 2 H14 C15.1 2 16 2.9 16 4",
        )
    val ClipboardPaste =
        mvStrokeIcon(
            "ClipboardPaste",
            "M8 4 H6 A2 2 0 0 0 4 6 V20 A2 2 0 0 0 6 22 H18 A2 2 0 0 0 20 20 V6 A2 2 0 0 0 18 4 H16 " +
                "M9 2 H15 V6 H9 Z M9 14 H15 M12 11 V17",
        )
    val Dices =
        mvStrokeIcon(
            "Dices",
            "M5 3 H19 A2 2 0 0 1 21 5 V19 A2 2 0 0 1 19 21 H5 A2 2 0 0 1 3 19 V5 A2 2 0 0 1 5 3 Z " +
                "M8 8 H8.01 M16 8 H16.01 M12 12 H12.01 M8 16 H8.01 M16 16 H16.01",
        )
    val BookmarkPlus =
        mvStrokeIcon(
            "BookmarkPlus",
            "M19 21 L12 17 L5 21 V5 A2 2 0 0 1 7 3 H12 M18 2 V8 M15 5 H21",
        )
    val RotateCcw = mvStrokeIcon("RotateCcw", "M3 12 A9 9 0 1 0 6 5.3 L3 8 M3 3 V8 H8")
    val Moon = mvStrokeIcon("Moon", "M12 3 A6 6 0 0 0 21 12 A9 9 0 1 1 12 3 Z")
    val Sun =
        mvStrokeIcon(
            "Sun",
            "M12 8 A4 4 0 1 0 12 16 A4 4 0 1 0 12 8 Z M12 2 V4 M12 20 V22 M4.9 4.9 L6.3 6.3 M17.7 17.7 L19.1 19.1 " +
                "M2 12 H4 M20 12 H22 M4.9 19.1 L6.3 17.7 M17.7 6.3 L19.1 4.9",
        )
    val Smartphone =
        mvStrokeIcon(
            "Smartphone",
            "M7 2 H17 A2 2 0 0 1 19 4 V20 A2 2 0 0 1 17 22 H7 A2 2 0 0 1 5 20 V4 A2 2 0 0 1 7 2 Z M12 18 H12.01",
        )
    val Sparkles =
        mvStrokeIcon(
            "Sparkles",
            "M12 3 L13.9 8.1 L19 10 L13.9 11.9 L12 17 L10.1 11.9 L5 10 L10.1 8.1 Z M19 3 V7 M17 5 H21 M5 17 V21 M3 19 H7",
        )
    val Sunrise =
        mvStrokeIcon(
            "Sunrise",
            "M12 2 V8 M4.9 10.9 L6.3 12.3 M2 18 H4 M20 18 H22 M17.7 12.3 L19.1 10.9 M22 22 H2 M16 18 A4 4 0 0 0 8 18 M8 6 L12 2 L16 6",
        )
    val Wind =
        mvStrokeIcon(
            "Wind",
            "M17.7 7.7 A2.5 2.5 0 1 1 19.5 12 H2 M9.6 4.6 A2 2 0 1 1 11 8 H2 M12.6 19.4 A2 2 0 1 0 14 16 H2",
        )
}
