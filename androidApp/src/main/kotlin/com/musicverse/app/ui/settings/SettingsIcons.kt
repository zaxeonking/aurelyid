package com.musicverse.app.ui.settings

import com.musicverse.app.designsystem.mvStrokeIcon

/**
 * Ikon Pengaturan (padanan lucide: `Radio`, `PhoneCall`, `Wifi`, `BatteryCharging`, `HardDriveDownload`, `RefreshCw`, `ShieldCheck`, `FileText`),
 * digambar ulang sebagai jalur 24x24 bergaya garis (D19-6). Geometri dari ingatan, BELUM dilihat di perangkat.
 */
object SettingsIcons {
    val Lock = mvStrokeIcon("Lock", "M5 11 H19 V21 H5 Z M8 11 V7 C8 4.8 9.8 3 12 3 C14.2 3 16 4.8 16 7 V11")
    val Radio =
        mvStrokeIcon(
            "Radio",
            "M4.9 19.1 C1 15.2 1 8.8 4.9 4.9 M7.8 16.2 C5.5 13.9 5.5 10.1 7.8 7.8 " +
                "M16.2 7.8 C18.5 10.1 18.5 13.9 16.2 16.2 M19.1 4.9 C23 8.8 23 15.2 19.1 19.1 " +
                "M12 10 A2 2 0 1 0 12 14 A2 2 0 1 0 12 10 Z",
        )
    val PhoneCall =
        mvStrokeIcon(
            "PhoneCall",
            "M22 16.9 V19.9 A2 2 0 0 1 19.8 21.9 C10.9 21 3 13.2 2.1 4.2 A2 2 0 0 1 4.1 2 H7.1 " +
                "A2 2 0 0 1 9.1 3.7 C9.2 4.7 9.5 5.7 9.8 6.6 A2 2 0 0 1 9.3 8.7 L8 10 C9.4 12.5 11.5 14.6 14 16 " +
                "L15.3 14.7 A2 2 0 0 1 17.4 14.2 C18.3 14.5 19.3 14.8 20.3 14.9 A2 2 0 0 1 22 16.9 Z",
        )
    val HardDrive =
        mvStrokeIcon(
            "HardDrive",
            "M22 12 H2 M5.5 5.1 L2 12 V18 A2 2 0 0 0 4 20 H20 A2 2 0 0 0 22 18 V12 L18.5 5.1 " +
                "A2 2 0 0 0 16.8 4 H7.2 A2 2 0 0 0 5.5 5.1 Z M6 16 H6.01 M10 16 H10.01",
        )
    val RefreshCw =
        mvStrokeIcon(
            "RefreshCw",
            "M3 12 A9 9 0 0 1 15 3.7 L21 8 M21 3 V8 H16 M21 12 A9 9 0 0 1 9 20.3 L3 16 M8 16 H3 V21",
        )
    val ShieldCheck =
        mvStrokeIcon(
            "ShieldCheck",
            "M20 13 C20 18 16.5 20.5 12.3 22 A1 1 0 0 1 11.7 22 C7.5 20.5 4 18 4 13 V6 A1 1 0 0 1 5 5 " +
                "C7 5 9.5 3.8 11.2 2.3 A1.2 1.2 0 0 1 12.8 2.3 C14.5 3.8 17 5 19 5 A1 1 0 0 1 20 6 Z M9 12 L11 14 L15 10",
        )
    val FileText =
        mvStrokeIcon(
            "FileText",
            "M15 2 H6 A2 2 0 0 0 4 4 V20 A2 2 0 0 0 6 22 H18 A2 2 0 0 0 20 20 V7 Z M14 2 V6 A2 2 0 0 0 16 8 H20 " +
                "M10 9 H8 M16 13 H8 M16 17 H8",
        )
    val CheckCircle =
        mvStrokeIcon(
            "CheckCircle",
            "M12 2 A10 10 0 1 0 12 22 A10 10 0 1 0 12 2 Z M9 12 L11 14 L15 10",
        )
    val Wifi =
        mvStrokeIcon(
            "Wifi",
            "M12 20 H12.01 M8.5 16.4 A5 5 0 0 1 15.5 16.4 M5 12.9 A10 10 0 0 1 19 12.9 M2 8.8 A15 15 0 0 1 22 8.8",
        )
    val BatteryCharging =
        mvStrokeIcon(
            "BatteryCharging",
            "M15 7 H16 A2 2 0 0 1 18 9 V15 A2 2 0 0 1 16 17 H13 M5 17 H4 A2 2 0 0 1 2 15 V9 A2 2 0 0 1 4 7 H7 " +
                "M11 7 L7 12 H13 L9 17 M22 11 V13",
        )
    val ArrowUp = mvStrokeIcon("ArrowUp", "M12 19 V5 M5 12 L12 5 L19 12")
    val ArrowDown = mvStrokeIcon("ArrowDown", "M12 5 V19 M19 12 L12 19 L5 12")
    val Mic =
        mvStrokeIcon(
            "Mic",
            "M12 2 A3 3 0 0 0 9 5 V12 A3 3 0 0 0 15 12 V5 A3 3 0 0 0 12 2 Z M19 10 V12 A7 7 0 0 1 5 12 V10 M12 19 V22",
        )
    val Bell =
        mvStrokeIcon(
            "Bell",
            "M6 8 A6 6 0 0 1 18 8 C18 15 21 17 21 17 H3 C3 17 6 15 6 8 Z M10.3 21 A2 2 0 0 0 13.7 21",
        )
}
