package com.musicverse.app.ui.library

import com.musicverse.app.designsystem.mvStrokeIcon

/** Ikon bagikan tautan (gaya garis, kotak 24, sama dengan [LibraryIcons]). */
object ShareLinkIcons {
    val Link =
        mvStrokeIcon(
            "Link",
            "M10 13 A5 5 0 0 0 17 13 L20 10 A5 5 0 0 0 13 3 L12 4 M14 11 A5 5 0 0 0 7 11 L4 14 A5 5 0 0 0 11 21 L12 20",
        )
    val Send = mvStrokeIcon("Send", "M22 2 L11 13 M22 2 L15 22 L11 13 L2 9 Z")
    val Message =
        mvStrokeIcon(
            "Message",
            "M21 15 A2 2 0 0 1 19 17 L7 17 L3 21 L3 5 A2 2 0 0 1 5 3 L19 3 A2 2 0 0 1 21 5 Z",
        )
    val Mail =
        mvStrokeIcon(
            "Mail",
            "M4 4 H20 A2 2 0 0 1 22 6 L22 18 A2 2 0 0 1 20 20 L4 20 A2 2 0 0 1 2 18 L2 6 A2 2 0 0 1 4 4 Z M22 7 L12 13 L2 7",
        )
    /** Gambar (kartu cerita): bingkai, matahari kecil, dan punggung bukit. */
    val Card =
        mvStrokeIcon(
            "Card",
            "M5 3 H19 A2 2 0 0 1 21 5 L21 19 A2 2 0 0 1 19 21 L5 21 A2 2 0 0 1 3 19 L3 5 A2 2 0 0 1 5 3 Z M8.5 8 A1.5 1.5 0 1 0 8.5 11 A1.5 1.5 0 1 0 8.5 8 M21 15 L16 10 L5 21",
        )
    val Clipboard =
        mvStrokeIcon(
            "Clipboard",
            "M9 3 H15 V7 H9 Z M8 5 H6 A2 2 0 0 0 4 7 L4 20 A2 2 0 0 0 6 22 L18 22 A2 2 0 0 0 20 20 L20 7 A2 2 0 0 0 18 5 L16 5",
        )

    /** WhatsApp: gelembung percakapan dengan gagang telepon, tetap outline. */
    val WhatsApp = mvStrokeIcon(
        "WhatsApp",
        "M20.5 11.5 A8.5 8.5 0 0 1 7.8 19 L3 20 L4.2 15.5 A8.5 8.5 0 1 1 20.5 11.5 Z M8.5 8.2 C8.1 7.8 7.5 8 7.3 8.5 C6.8 9.8 8.4 12.6 10.6 14.3 C12.2 15.5 14.4 16.2 15.2 15.2 L15.9 14.2 L13.5 12.8 L12.5 13.7 C11.5 13.3 10.4 12.3 10 11.4 L10.8 10.4 Z",
    )
    /** Telegram: bidang pesawat kertas khas dengan garis lipatan. */
    val Telegram = mvStrokeIcon(
        "Telegram",
        "M22 3 L2.8 10.4 L9.8 13 L12.5 21 L16.2 7.5 L9.8 13 M12.5 21 L16.2 7.5 L22 3",
    )
    /** Discord: pengendali dengan dua mata dan lengkung bawah khas. */
    val Discord = mvStrokeIcon(
        "Discord",
        "M7 6.5 C10.2 5.2 13.8 5.2 17 6.5 L19.5 17 C17.8 18.5 15.8 19.4 13.8 19.8 L12.8 18.2 M11.2 18.2 L10.2 19.8 C8.2 19.4 6.2 18.5 4.5 17 L7 6.5 Z M9 12.2 L9.1 12.2 M15 12.2 L15.1 12.2 M8.5 15 C10.8 16.4 13.2 16.4 15.5 15",
    )
    /** Messenger: gelembung dengan petir zig-zag. */
    val Messenger = mvStrokeIcon(
        "Messenger",
        "M12 3 C6.8 3 3 6.7 3 11.4 C3 14 4.2 16.2 6.2 17.7 L6.2 21 L9.5 19.2 C10.3 19.4 11.1 19.5 12 19.5 C17.2 19.5 21 15.8 21 11.1 C21 6.5 17.2 3 12 3 Z M7.2 13.8 L11.2 9.5 L14.1 12 L18.2 9 L14.2 13.5 L11.3 11 Z",
    )
    /** Gmail: amplop dengan lipatan M yang menjadi ciri logonya. */
    val Gmail = mvStrokeIcon(
        "Gmail",
        "M3 19 L3 6 C3 4.9 4.3 4.3 5.2 5 L12 10.2 L18.8 5 C19.7 4.3 21 4.9 21 6 L21 19 M3 7 L12 13 L21 7",
    )
}
