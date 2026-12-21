package com.musicverse.app.designsystem

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Pembungkus ikon (Fase 19). Legacy memakai lucide-react (109 ikon, 03 §12); di sini ikon dibuat sebagai
 * `ImageVector` bergaya garis 24x24 (tebal 2, ujung bulat) supaya tanpa dependensi baru. Himpunan ikon ini HANYA
 * yang dipakai komponen dan galeri; sisanya ditambah per fitur (Fase 21-24) lewat [mvStrokeIcon].
 *
 * [contentDescription] WAJIB diisi untuk ikon yang membawa arti; `null` = dekoratif (disembunyikan dari TalkBack).
 */
@Composable
fun MvIcon(
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = MvTheme.colors.ink,
    size: Dp = MvTheme.dims.icon,
) {
    val semantics = if (contentDescription == null) Modifier.clearAndSetSemantics { } else Modifier
    Image(
        imageVector = icon,
        contentDescription = contentDescription,
        modifier = modifier.size(size).then(semantics),
        colorFilter = ColorFilter.tint(tint),
    )
}

/** Membuat ikon garis 24x24 dari data jalur SVG (satu string, boleh beberapa subjalur). */
fun mvStrokeIcon(name: String, pathData: String): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).addPath(
        pathData = PathParser().parsePathString(pathData).toNodes(),
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 2f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    ).build()

/**
 * Seperti [mvStrokeIcon] tetapi terisi penuh (bentuk padat dengan sudut membulat lewat garis tepi). Dipakai ikon
 * putar/jeda supaya tidak berongga di atas tombol putih pemutar.
 */
fun mvFilledIcon(name: String, pathData: String): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).addPath(
        pathData = PathParser().parsePathString(pathData).toNodes(),
        fill = SolidColor(Color.Black),
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 2f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    ).build()

/** Ikon bawaan design system. Geometri digambar ulang bergaya lucide (ISC); bukan salinan berkas lucide. */
object MvIcons {
    val Play = mvFilledIcon("Play", "M6 3 L20 12 L6 21 Z")
    val Pause = mvFilledIcon("Pause", "M6 4 H10 V20 H6 Z M14 4 H18 V20 H14 Z")
    val Search = mvStrokeIcon("Search", "M11 3 A8 8 0 1 0 11 19 A8 8 0 1 0 11 3 Z M21 21 L16.7 16.7")
    val Close = mvStrokeIcon("Close", "M18 6 L6 18 M6 6 L18 18")
    val ChevronRight = mvStrokeIcon("ChevronRight", "M9 18 L15 12 L9 6")
    val MoreHorizontal =
        mvStrokeIcon(
            "MoreHorizontal",
            "M12 13 A1 1 0 1 0 12 11 A1 1 0 1 0 12 13 Z M19 13 A1 1 0 1 0 19 11 A1 1 0 1 0 19 13 Z " +
                "M5 13 A1 1 0 1 0 5 11 A1 1 0 1 0 5 13 Z",
        )
    val MoreVertical =
        mvStrokeIcon(
            "MoreVertical",
            "M12 6 A1 1 0 1 0 12 4 A1 1 0 1 0 12 6 Z M12 13 A1 1 0 1 0 12 11 A1 1 0 1 0 12 13 Z " +
                "M12 20 A1 1 0 1 0 12 18 A1 1 0 1 0 12 20 Z",
        )
    val Music =
        mvStrokeIcon(
            "Music",
            "M9 18 V5 L21 3 V16 M6 21 A3 3 0 1 0 6 15 A3 3 0 1 0 6 21 Z M18 19 A3 3 0 1 0 18 13 A3 3 0 1 0 18 19 Z",
        )
    val Heart =
        mvStrokeIcon(
            "Heart",
            "M19 14 C20.5 12.5 22 10.8 22 8.5 A5.5 5.5 0 0 0 16.5 3 C14.7 3 13.5 3.5 12 5 " +
                "C10.5 3.5 9.3 3 7.5 3 A5.5 5.5 0 0 0 2 8.5 C2 10.8 3.5 12.6 5 14 L12 21 Z",
        )
    val Pin =
        mvStrokeIcon(
            "Pin",
            "M12 17 V22 M5 17 H19 V15.2 A2 2 0 0 0 17.9 13.4 L16 12.5 V6 H17 A1 1 0 0 0 17 4 H7 A1 1 0 0 0 7 6 H8 V12.5 " +
                "L6.1 13.4 A2 2 0 0 0 5 15.2 Z",
        )
    val Dice =
        mvStrokeIcon(
            "Dice",
            "M5 3 H19 A2 2 0 0 1 21 5 V19 A2 2 0 0 1 19 21 H5 A2 2 0 0 1 3 19 V5 A2 2 0 0 1 5 3 Z " +
                "M8 8 H8.01 M16 8 H16.01 M12 12 H12.01 M8 16 H8.01 M16 16 H16.01",
        )
    val Trash = mvStrokeIcon("Trash", "M3 6 H21 M8 6 V4 H16 V6 M19 6 L18 20 H6 L5 6")
    val Check = mvStrokeIcon("Check", "M20 6 L9 17 L4 12")
    val CheckCircle =
        mvStrokeIcon(
            "CheckCircle",
            "M12 2 A10 10 0 1 0 12 22 A10 10 0 1 0 12 2 Z M9 12 L11 14 L15 10",
        )
    val ListMusic =
        mvStrokeIcon(
            "ListMusic",
            "M21 15 V6 M18.5 18 A2.5 2.5 0 1 0 18.5 13 A2.5 2.5 0 1 0 18.5 18 Z M12 12 H3 M16 6 H3 M12 18 H3",
        )
}
