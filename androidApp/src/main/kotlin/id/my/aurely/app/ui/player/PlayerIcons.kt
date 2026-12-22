package id.my.aurely.app.ui.player

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import id.my.aurely.app.designsystem.mvStrokeIcon

/** Ikon isi (segitiga padat berujung bulat + garis), dipakai tombol sebelumnya/berikutnya pemutar penuh. */
private fun mvSolidIcon(name: String, fillPath: String, linePath: String): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        .addPath(
            pathData = PathParser().parsePathString(fillPath).toNodes(),
            fill = SolidColor(Color.Black),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
        .addPath(
            pathData = PathParser().parsePathString(linePath).toNodes(),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2.5f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
        .build()

/** Ikon pemutar (garis 24x24, digambar sendiri seperti `MvIcons`, D19-6). Geometri belum dilihat di perangkat. */
object PlayerIcons {
    val SkipBack = mvStrokeIcon("SkipBack", "M18 5 L8 12 L18 19 Z M5 5 V19")
    val SkipNext = mvStrokeIcon("SkipNext", "M6 5 L16 12 L6 19 Z M19 5 V19")
    /** Padat (pemutar penuh): segitiga terisi + garis tebal. */
    val SkipBackSolid = mvSolidIcon("SkipBackSolid", "M18 6 L9 12 L18 18 Z", "M6 6 V18")
    val SkipNextSolid = mvSolidIcon("SkipNextSolid", "M6 6 L15 12 L6 18 Z", "M18 6 V18")
    val Shuffle =
        mvStrokeIcon(
            "Shuffle",
            "M3 7 H6 C12 7 12 17 18 17 H21 M18 14 L21 17 L18 20 M3 17 H6 C8 17 9 16 10 14.5 " +
                "M14 9.5 C15 8 16 7 18 7 H21 M18 4 L21 7 L18 10",
        )
    private const val REPEAT =
        "M4 11 V10 A3 3 0 0 1 7 7 H20 M17 4 L20 7 L17 10 M20 13 V14 A3 3 0 0 1 17 17 H4 M7 14 L4 17 L7 20"
    val Repeat = mvStrokeIcon("Repeat", REPEAT)

    /** Ulang aktif: garis atas berhenti di x=13, titik 17,7 ditempati lencana "1"/"\u221E" (lihat MvToggleControl). */
    val RepeatBadged =
        mvStrokeIcon("RepeatBadged", "M4 11 V10 A3 3 0 0 1 7 7 H12 M20 13 V14 A3 3 0 0 1 17 17 H4 M7 14 L4 17 L7 20")
    val RepeatOne = mvStrokeIcon("RepeatOne", "$REPEAT M11 10 L12 9 V15")

    // 23.1 (padanan lucide Moon, TimerOff, Gauge, Waves, VolumeX; digambar ulang, belum dilihat di perangkat).
    val Moon = mvStrokeIcon("Moon", "M21 12.8 A9 9 0 1 1 11.2 3 A7 7 0 0 0 21 12.8 Z")
    val TimerOff = mvStrokeIcon("TimerOff", "M10 2 H14 M12 14 L12 10 M4 4 L20 20 M17.5 8.5 A8 8 0 0 1 8.5 17.5 M6.3 6.3 A8 8 0 0 0 17.7 17.7")
    val Gauge = mvStrokeIcon("Gauge", "M12 14 L16 10 M3.3 17 A10 10 0 1 1 20.7 17")
    val Waves =
        mvStrokeIcon(
            "Waves",
            "M2 6 C4 4 6 8 8 6 C10 4 12 8 14 6 C16 4 18 8 20 6 M2 12 C4 10 6 14 8 12 C10 10 12 14 14 12 " +
                "C16 10 18 14 20 12 M2 18 C4 16 6 20 8 18 C10 16 12 20 14 18 C16 16 18 20 20 18",
        )
    val VolumeX = mvStrokeIcon("VolumeX", "M11 5 L6 9 H2 V15 H6 L11 19 Z M22 9 L16 15 M16 9 L22 15")
    /** Speaker berbunyi (padanan lucide Volume2): tombol bisukan tamu Dengar bareng. */
    val Volume2 = mvStrokeIcon("Volume2", "M11 5 L6 9 H2 V15 H6 L11 19 Z M15.5 8.5 A5 5 0 0 1 15.5 15.5 M19 5 A10 10 0 0 1 19 19")

    // 23.3-23.6 (padanan lucide ChevronDown, ListMusic, Mic2, Share2, Languages; digambar ulang, belum dilihat di perangkat).
    val ChevronDown = mvStrokeIcon("ChevronDown", "M6 9 L12 15 L18 9")
    val ChevronUp = mvStrokeIcon("ChevronUp", "M6 15 L12 9 L18 15")
    val ListMusic = mvStrokeIcon("ListMusic", "M21 15 V6 M18.5 18 A2.5 2.5 0 1 0 18.5 13 A2.5 2.5 0 1 0 18.5 18 Z M12 12 H3 M16 6 H3 M12 18 H3")
    /** Menu ringkas tiga garis horizontal untuk kontrol tambahan pemutar. */
    val Menu = mvStrokeIcon("Menu", "M3 6 H21 M3 12 H21 M3 18 H21")
    val Mic = mvStrokeIcon("Mic", "M16 2 A5 5 0 1 0 16 12 A5 5 0 1 0 16 2 Z M11 8 L5.3 15.8 Q4.8 16.7 5.6 17.4 L6.6 18.4 Q7.4 19.1 8.3 18.5 L15 12.5 M16.5 21 C15.5 20.3 14.4 20 13 20 C11 20 9 22 7 21.7 C5 21.4 4.3 18.6 5.5 17.5")
    val Share = mvStrokeIcon("Share", "M18 3 A3 3 0 1 0 18 9 A3 3 0 1 0 18 3 Z M6 9 A3 3 0 1 0 6 15 A3 3 0 1 0 6 9 Z M18 15 A3 3 0 1 0 18 21 A3 3 0 1 0 18 15 Z M8.6 13.5 L15.4 17.5 M15.4 6.5 L8.6 10.5")
    val Chat = mvStrokeIcon("Chat", "M21 15 A2 2 0 0 1 19 17 H7 L3 21 V5 A2 2 0 0 1 5 3 H19 A2 2 0 0 1 21 5 Z")
    val Minus = mvStrokeIcon("Minus", "M5 12 H19")
    val Plus = mvStrokeIcon("Plus", "M5 12 H19 M12 5 V19")
    val Layers = mvStrokeIcon("Layers", "M12 2 L2 7 L12 12 L22 7 Z M2 17 L12 22 L22 17 M2 12 L12 17 L22 12")
    val GripVertical = mvStrokeIcon("GripVertical", "M9 5 A1 1 0 1 0 9 7 A1 1 0 1 0 9 5 Z M9 11 A1 1 0 1 0 9 13 A1 1 0 1 0 9 11 Z M9 17 A1 1 0 1 0 9 19 A1 1 0 1 0 9 17 Z M15 5 A1 1 0 1 0 15 7 A1 1 0 1 0 15 5 Z M15 11 A1 1 0 1 0 15 13 A1 1 0 1 0 15 11 Z M15 17 A1 1 0 1 0 15 19 A1 1 0 1 0 15 17 Z")
    val MoreVertical =
        mvStrokeIcon("MoreVertical", "M12 4 A1 1 0 1 0 12 6 A1 1 0 1 0 12 4 Z M12 11 A1 1 0 1 0 12 13 A1 1 0 1 0 12 11 Z M12 18 A1 1 0 1 0 12 20 A1 1 0 1 0 12 18 Z")
    val AlarmClock = mvStrokeIcon("AlarmClock", "M12 21 A8 8 0 1 0 12 5 A8 8 0 0 0 12 21 Z M12 9 V13 L14 15 M5 3 L2 6 M22 6 L19 3")
    /** Cast (lucide cast): layar dengan gelombang di pojok kiri bawah; tombol "Putar di perangkat lain". */
    /** Dengar bareng (Listen Together): dua orang, geometri dari lucide `users` (ISC); lingkaran ditulis sebagai dua busur. */
    val Users =
        mvStrokeIcon(
            "Users",
            "M16 21 V19 A4 4 0 0 0 12 15 H6 A4 4 0 0 0 2 19 V21 M5 7 A4 4 0 1 0 13 7 A4 4 0 1 0 5 7 " +
                "M22 21 V19 A4 4 0 0 0 19 15.13 M16 3.13 A4 4 0 0 1 16 10.88",
        )
    /** Menu Dengar bareng di drawer (padanan lucide headphones); Users tetap untuk Teman. */
    val Headphones =
        mvStrokeIcon(
            "Headphones",
            "M3 14 H6 A2 2 0 0 1 8 16 V19 A2 2 0 0 1 6 21 H5 A2 2 0 0 1 3 19 V12 A9 9 0 0 1 21 12 V19 " +
                "A2 2 0 0 1 19 21 H18 A2 2 0 0 1 16 19 V16 A2 2 0 0 1 18 14 H21",
        )
    val Cast = mvStrokeIcon("Cast", "M2 8 V6 A2 2 0 0 1 4 4 H20 A2 2 0 0 1 22 6 V18 A2 2 0 0 1 20 20 H14 M2 12 A9 9 0 0 1 8 20 M2 16 A5 5 0 0 1 6 20 M2 20 H2.01")
    /** AudioLines dipakai untuk semua pintasan Equalizer di pemutar. */
    val AudioLines = mvStrokeIcon("AudioLines", "M2 10 V14 M6 6 V18 M10 3 V21 M14 8 V16 M18 5 V19 M22 10 V14")

    // Langkah 2 (menu titik tiga pemutar): padanan lucide RotateCcw dan Radio; belum dilihat di perangkat.
    val RotateCcw = mvStrokeIcon("RotateCcw", "M3 12 A9 9 0 1 0 6 5.3 L3 8 M3 3 V8 H8")
    val Radio =
        mvStrokeIcon(
            "Radio",
            "M12 10 A2 2 0 1 0 12 14 A2 2 0 1 0 12 10 Z M4.9 19.1 C1 15.2 1 8.8 4.9 4.9 " +
                "M7.8 16.2 C5.5 13.9 5.5 10.1 7.8 7.7 M16.2 7.8 C18.5 10.1 18.5 13.9 16.2 16.3 " +
                "M19.1 4.9 C23 8.8 23 15.1 19.1 19.1",
        )

    /** Layar penuh lirik (lucide maximize-2) dan keluarnya (minimize-2). */
    val Maximize = mvStrokeIcon("Maximize", "M15 3 H21 V9 M9 21 H3 V15 M21 3 L14 10 M3 21 L10 14")
    val Minimize = mvStrokeIcon("Minimize", "M4 14 H10 V20 M20 10 H14 V4 M14 10 L21 3 M3 21 L10 14")

    /** Hati terisi (lagu sudah disukai); bentuknya sama dengan `MvIcons.Heart`, hanya diberi isi. */
    val HeartFilled: ImageVector =
        ImageVector.Builder("HeartFilled", 24.dp, 24.dp, 24f, 24f)
            .addPath(
                pathData =
                    PathParser()
                        .parsePathString(
                            "M19 14 C20.5 12.5 22 10.8 22 8.5 A5.5 5.5 0 0 0 16.5 3 C14.7 3 13.5 3.5 12 5 " +
                                "C10.5 3.5 9.3 3 7.5 3 A5.5 5.5 0 0 0 2 8.5 C2 10.8 3.5 12.6 5 14 L12 21 Z",
                        ).toNodes(),
                fill = SolidColor(Color.Black),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ).build()
}
