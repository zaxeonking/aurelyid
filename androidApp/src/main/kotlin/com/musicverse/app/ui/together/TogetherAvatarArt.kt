package com.musicverse.app.ui.together

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import com.musicverse.app.designsystem.mvPressScale
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import com.musicverse.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvMotion
import com.musicverse.app.designsystem.MvTheme

/**
 * Ikon avatar bergaya game untuk Dengar bareng (pengganti emoji polos). Gambarnya vektor buatan sendiri di kanvas 64x64,
 * jadi tajam di ukuran apa pun dan tanpa berkas gambar. KUNCI tetap emoji lama (`TOGETHER_FACES`), sehingga profil
 * tersimpan dan protokol tidak berubah: perangkat tanpa pembaruan ini tetap menampilkan emojinya.
 */
internal class ArtLayer(
    val path: Path,
    val top: Color?,
    val bottom: Color?,
    val stroke: Color?,
    val strokeWidth: Float,
    val alpha: Float,
) {
    private val bounds: Rect = path.getBounds()
    val y0: Float get() = bounds.top
    val y1: Float get() = maxOf(bounds.bottom, bounds.top + 0.01f)
}

internal class AvatarArt(
    val key: String,
    val name: String,
    val layers: List<ArtLayer>,
)

private fun color(argb: Long?): Color? = argb?.let { Color(it) }

private fun path(
    d: String,
    top: Long?,
    bottom: Long?,
    stroke: Long?,
    strokeWidth: Float,
    alpha: Float,
): ArtLayer = ArtLayer(PathParser().parsePathString(d).toPath(), color(top), color(bottom), color(stroke), strokeWidth, alpha)

private fun oval(
    cx: Float,
    cy: Float,
    rx: Float,
    ry: Float,
    top: Long?,
    bottom: Long?,
    stroke: Long?,
    strokeWidth: Float,
    alpha: Float,
): ArtLayer =
    ArtLayer(
        Path().apply { addOval(Rect(cx - rx, cy - ry, cx + rx, cy + ry)) },
        color(top),
        color(bottom),
        color(stroke),
        strokeWidth,
        alpha,
    )

/** Semua ikon, urut tampil. Dibuat sekali (Path mahal dibuat ulang tiap rekomposisi). */
internal val AVATAR_ARTS: List<AvatarArt> by lazy {
    listOf(
        AvatarArt(
            key = "\uD83C\uDFA7",
            name = "Headphones",
            layers =
            listOf(
                path("M11 40 C9 8 55 8 53 40", null, null, 0xFF2A1B5E, 11f, 1f),
                path("M11 40 C9 8 55 8 53 40", null, null, 0xFF9B7BFF, 6f, 1f),
                path("M11 34 L15 34 Q21 34 21 40 L21 50 Q21 56 15 56 L11 56 Q5 56 5 50 L5 40 Q5 34 11 34 Z", 0xFFC9B8FF, 0xFF6D4DF0, 0xFF2A1B5E, 3f, 1f),
                path("M49 34 L53 34 Q59 34 59 40 L59 50 Q59 56 53 56 L49 56 Q43 56 43 50 L43 40 Q43 34 49 34 Z", 0xFFC9B8FF, 0xFF6D4DF0, 0xFF2A1B5E, 3f, 1f),
                path("M12 38 L14 38 Q17 38 17 41 L17 49 Q17 52 14 52 L12 52 Q9 52 9 49 L9 41 Q9 38 12 38 Z", 0xFF2DE2E6, 0xFF1B8FD6, null, 0f, 1f),
                path("M50 38 L52 38 Q55 38 55 41 L55 49 Q55 52 52 52 L50 52 Q47 52 47 49 L47 41 Q47 38 50 38 Z", 0xFF2DE2E6, 0xFF1B8FD6, null, 0f, 1f),
                path("M18 12 Q18.88 15.12 22 16 Q18.88 16.88 18 20 Q17.12 16.88 14 16 Q17.12 15.12 18 12 Z", 0xFFFFFFFF, 0xFFFFFFFF, null, 0f, 1f),
            ),
        ),
        AvatarArt(
            key = "\uD83C\uDFB8",
            name = "Guitar",
            layers =
            listOf(
                path("M33 31 L55 9 L58 12 L36 34 Z", 0xFFC98A4B, 0xFF7A4A22, 0xFF3A1F0C, 2.5f, 1f),
                path("M53 5 L61 3 L59 11 L55 13 Z", 0xFF3A2A4A, 0xFF1D1428, 0xFF10091A, 2f, 1f),
                oval(21f, 43f, 13f, 12f, 0xFFFFB04A, 0xFFE8572A, 0xFF5A1C0A, 3f, 1f),
                oval(31f, 33f, 9f, 8.5f, 0xFFFFB04A, 0xFFE8572A, 0xFF5A1C0A, 3f, 1f),
                oval(21f, 43f, 12f, 11f, 0xFFFFB04A, 0xFFE8572A, null, 0f, 1f),
                oval(31f, 33f, 8f, 7.5f, 0xFFFFB04A, 0xFFE8572A, null, 0f, 1f),
                oval(24f, 40f, 4.5f, 4.5f, 0xFF3A1608, 0xFF1A0804, 0xFFFFD27A, 1.5f, 1f),
                path("M14 50 L22 54", null, null, 0xFF5A1C0A, 2f, 1f),
                path("M12 38 Q16 32 22 31", null, null, 0xFFFFF1C8, 1.6f, 0.7f),
            ),
        ),
        AvatarArt(
            key = "\uD83C\uDFB9",
            name = "Keys",
            layers =
            listOf(
                path("M11 14 L53 14 Q59 14 59 20 L59 46 Q59 52 53 52 L11 52 Q5 52 5 46 L5 20 Q5 14 11 14 Z", 0xFFFFFFFF, 0xFFCFD6FF, 0xFF26306B, 3f, 1f),
                path("M21 16 L21 51 M32 16 L32 51 M43 16 L43 51", null, null, 0xFF9AA6E8, 1.5f, 1f),
                path("M18 16 L23 16 Q25 16 25 18 L25 36 Q25 38 23 38 L18 38 Q16 38 16 36 L16 18 Q16 16 18 16 Z", 0xFF3B4390, 0xFF14183F, null, 0f, 1f),
                path("M29.5 16 L34.5 16 Q36.5 16 36.5 18 L36.5 36 Q36.5 38 34.5 38 L29.5 38 Q27.5 38 27.5 36 L27.5 18 Q27.5 16 29.5 16 Z", 0xFF3B4390, 0xFF14183F, null, 0f, 1f),
                path("M41 16 L46 16 Q48 16 48 18 L48 36 Q48 38 46 38 L41 38 Q39 38 39 36 L39 18 Q39 16 41 16 Z", 0xFF3B4390, 0xFF14183F, null, 0f, 1f),
                path("M9 14 L55 14 Q59 14 59 18 L59 18 Q59 22 55 22 L9 22 Q5 22 5 18 L5 18 Q5 14 9 14 Z", 0xFF7B8CFF, 0xFF4F5BE0, 0xFF26306B, 3f, 1f),
                path("M51 5 Q52.1 8.9 56 10 Q52.1 11.1 51 15 Q49.9 11.1 46 10 Q49.9 8.9 51 5 Z", 0xFFFFFFFF, 0xFFFFFFFF, null, 0f, 1f),
            ),
        ),
        AvatarArt(
            key = "\uD83C\uDFA4",
            name = "Mic",
            layers =
            listOf(
                path("M26 38 L38 38 L35 58 L29 58 Z", 0xFF8D93B8, 0xFF4A4F78, 0xFF1D2147, 2.5f, 1f),
                oval(32f, 22f, 13f, 14f, 0xFFFF8FB8, 0xFFD63A8E, 0xFF4A0F33, 3f, 1f),
                path("M20 18 Q32 24 44 18 M19 25 Q32 31 45 25", null, null, 0xFFFFD0E6, 1.8f, 0.9f),
                path("M25 34 L39 34 Q42 34 42 37 L42 37 Q42 40 39 40 L25 40 Q22 40 22 37 L22 37 Q22 34 25 34 Z", 0xFFFFE27A, 0xFFE0A41D, 0xFF5A3A05, 2.5f, 1f),
                path("M24 10 Q24.88 13.12 28 14 Q24.88 14.88 24 18 Q23.12 14.88 20 14 Q23.12 13.12 24 10 Z", 0xFFFFFFFF, 0xFFFFFFFF, null, 0f, 1f),
            ),
        ),
        AvatarArt(
            key = "\uD83E\uDD41",
            name = "Drum",
            layers =
            listOf(
                path("M8 22 L8 46 Q8 56 32 56 Q56 56 56 46 L56 22 Z", 0xFFFF6A6A, 0xFFC21F3B, 0xFF4A0A18, 3f, 1f),
                path("M8 30 L20 52 L32 32 L44 52 L56 30", null, null, 0xFFFFE0E0, 2f, 0.85f),
                oval(32f, 22f, 24f, 9f, 0xFFFFF4E0, 0xFFE9C999, 0xFF4A0A18, 3f, 1f),
                path("M14 6 L30 24", null, null, 0xFF4A2A10, 7f, 1f),
                path("M14 6 L30 24", null, null, 0xFFF0B25A, 4f, 1f),
                path("M50 6 L34 24", null, null, 0xFF4A2A10, 7f, 1f),
                path("M50 6 L34 24", null, null, 0xFFF0B25A, 4f, 1f),
                oval(14f, 6f, 4f, 4f, 0xFFFFE08A, 0xFFE0A41D, 0xFF4A2A10, 1.5f, 1f),
                oval(50f, 6f, 4f, 4f, 0xFFFFE08A, 0xFFE0A41D, 0xFF4A2A10, 1.5f, 1f),
            ),
        ),
        AvatarArt(
            key = "\uD83C\uDFB7",
            name = "Sax",
            layers =
            listOf(
                path("M22 6 L26 6 L26 38 C26 53 46 53 46 38", null, null, 0xFF4A3005, 13f, 1f),
                path("M22 6 L26 6 L26 38 C26 53 46 53 46 38", null, null, 0xFFFFCF3F, 8f, 1f),
                path("M20 8 L32 8", null, null, 0xFF4A3005, 5f, 1f),
                oval(46f, 34f, 9f, 5f, 0xFFFFE58A, 0xFFE0A41D, 0xFF4A3005, 2.5f, 1f),
                oval(26f, 20f, 2.6f, 2.6f, 0xFFFFF4C2, 0xFFFFF4C2, 0xFF4A3005, 1.2f, 1f),
                oval(26f, 29f, 2.6f, 2.6f, 0xFFFFF4C2, 0xFFFFF4C2, 0xFF4A3005, 1.2f, 1f),
                oval(28f, 39f, 2.6f, 2.6f, 0xFFFFF4C2, 0xFFFFF4C2, 0xFF4A3005, 1.2f, 1f),
                path("M23 12 L23 36", null, null, 0xFFFFFBE0, 1.8f, 0.7f),
                path("M52 7 Q53.1 10.9 57 12 Q53.1 13.1 52 17 Q50.9 13.1 47 12 Q50.9 10.9 52 7 Z", 0xFFFFF4C2, 0xFFFFF4C2, null, 0f, 1f),
            ),
        ),
        AvatarArt(
            key = "\uD83E\uDEA9",
            name = "Disco",
            layers =
            listOf(
                path("M32 2 L32 10", null, null, 0xFFCFD6FF, 3f, 1f),
                oval(32f, 36f, 22f, 22f, 0xFFDFE7FF, 0xFF6A78D8, 0xFF1C2766, 3f, 1f),
                path("M12 28 Q32 36 52 28 M10 40 Q32 49 54 40 M32 14 Q22 36 32 58 M32 14 Q42 36 32 58 M18 20 Q16 38 26 55 M46 20 Q48 38 38 55", null, null, 0xFF1C2766, 1.6f, 0.75f),
                path("M21.5 22 L25.5 22 Q27 22 27 23.5 L27 27.5 Q27 29 25.5 29 L21.5 29 Q20 29 20 27.5 L20 23.5 Q20 22 21.5 22 Z", 0xFFFFFFFF, 0xFFBDE6FF, null, 0f, 1f),
                path("M39.5 30 L43.5 30 Q45 30 45 31.5 L45 35.5 Q45 37 43.5 37 L39.5 37 Q38 37 38 35.5 L38 31.5 Q38 30 39.5 30 Z", 0xFFFFFFFF, 0xFFFFD0F0, null, 0f, 1f),
                path("M28.5 42 L32.5 42 Q34 42 34 43.5 L34 47.5 Q34 49 32.5 49 L28.5 49 Q27 49 27 47.5 L27 43.5 Q27 42 28.5 42 Z", 0xFFFFFFFF, 0xFFFFF3B0, null, 0f, 1f),
                path("M52 6 Q53.32 10.68 58 12 Q53.32 13.32 52 18 Q50.68 13.32 46 12 Q50.68 10.68 52 6 Z", 0xFFFFFFFF, 0xFFFFFFFF, null, 0f, 1f),
                path("M10 48 Q10.88 51.12 14 52 Q10.88 52.88 10 56 Q9.12 52.88 6 52 Q9.12 51.12 10 48 Z", 0xFFFFFFFF, 0xFFFFFFFF, null, 0f, 1f),
                path("M54 51 Q54.66 53.34 57 54 Q54.66 54.66 54 57 Q53.34 54.66 51 54 Q53.34 53.34 54 51 Z", 0xFFFFFFFF, 0xFFFFFFFF, null, 0f, 1f),
            ),
        ),
        AvatarArt(
            key = "\uD83C\uDF19",
            name = "Moon",
            layers =
            listOf(
                path("M40 6 C22 8 10 22 12 38 C14 52 28 60 44 56 C32 52 26 42 28 30 C30 20 34 12 40 6 Z", 0xFFFFF3B8, 0xFFFFB43A, 0xFF5A3A05, 3f, 1f),
                path("M20 22 Q24 16 30 13", null, null, 0xFFFFFFFF, 2.2f, 0.8f),
                path("M48 10 Q49.76 16.24 56 18 Q49.76 19.76 48 26 Q46.24 19.76 40 18 Q46.24 16.24 48 10 Z", 0xFFFFF3B8, 0xFFFFF3B8, null, 0f, 1f),
                path("M54 36 Q54.88 39.12 58 40 Q54.88 40.88 54 44 Q53.12 40.88 50 40 Q53.12 39.12 54 36 Z", 0xFFFFFFFF, 0xFFFFFFFF, null, 0f, 1f),
                path("M42 43 Q42.66 45.34 45 46 Q42.66 46.66 42 49 Q41.34 46.66 39 46 Q41.34 45.34 42 43 Z", 0xFFFFFFFF, 0xFFFFFFFF, null, 0f, 1f),
            ),
        ),
        AvatarArt(
            key = "\uD83D\uDD25",
            name = "Fire",
            layers =
            listOf(
                path("M32 3 C34 16 50 22 50 40 C50 53 41 61 32 61 C23 61 14 53 14 40 C14 30 20 26 22 17 C27 22 28 27 28 32 C34 26 36 14 32 3 Z", 0xFFFFD23A, 0xFFFF3D1F, 0xFF5A1000, 3f, 1f),
                path("M32 28 C35 36 44 38 44 48 C44 56 38 60 32 60 C26 60 20 56 20 48 C20 40 29 36 32 28 Z", 0xFFFFF3A0, 0xFFFF9A1F, null, 0f, 1f),
                path("M32 44 C34 48 38 49 38 53 C38 57 35 59 32 59 C29 59 26 57 26 53 C26 49 30 48 32 44 Z", 0xFFFFFFFF, 0xFFFFE27A, null, 0f, 1f),
            ),
        ),
        AvatarArt(
            key = "\uD83C\uDF34",
            name = "Palm",
            layers =
            listOf(
                oval(32f, 58f, 22f, 4f, 0xFFFFE08A, 0xFFE8B04A, 0xFF6B4210, 2f, 1f),
                path("M28 58 Q34 40 30 22 L36 22 Q40 40 38 58 Z", 0xFFD9A05A, 0xFF8D5A2A, 0xFF3A2008, 2.5f, 1f),
                path("M33 22 C20 10 8 16 6 26 C16 18 24 20 33 22 Z", 0xFF5BE07A, 0xFF16A34A, 0xFF073D1C, 2.5f, 1f),
                path("M33 22 C46 10 58 16 60 26 C50 18 42 20 33 22 Z", 0xFF5BE07A, 0xFF16A34A, 0xFF073D1C, 2.5f, 1f),
                path("M33 22 C26 8 34 2 42 6 C36 8 34 14 33 22 Z", 0xFF7AF09A, 0xFF1FB856, 0xFF073D1C, 2.5f, 1f),
                path("M33 22 C24 24 16 32 16 40 C22 30 28 28 33 22 Z", 0xFF5BE07A, 0xFF16A34A, 0xFF073D1C, 2.5f, 1f),
                oval(34f, 25f, 3.5f, 3.5f, 0xFFA56A35, 0xFF5A3416, 0xFF2A1608, 1.5f, 1f),
                oval(30f, 26f, 3.2f, 3.2f, 0xFFA56A35, 0xFF5A3416, 0xFF2A1608, 1.5f, 1f),
            ),
        ),
        AvatarArt(
            key = "\uD83D\uDC31",
            name = "Cat",
            layers =
            listOf(
                path("M10 30 L10 8 L26 18 Q32 16 38 18 L54 8 L54 30 Q58 42 50 52 Q42 60 32 60 Q22 60 14 52 Q6 42 10 30 Z", 0xFF9A7BFF, 0xFF4A2FA8, 0xFF1A0F45, 3f, 1f),
                path("M14 12 L22 17 L14 24 Z M50 12 L42 17 L50 24 Z", 0xFFFFB3D9, 0xFFFF6FB0, null, 0f, 1f),
                oval(22f, 36f, 6f, 7f, 0xFFFFE97A, 0xFFFFC21F, 0xFF1A0F45, 2f, 1f),
                oval(42f, 36f, 6f, 7f, 0xFFFFE97A, 0xFFFFC21F, 0xFF1A0F45, 2f, 1f),
                oval(22f, 37f, 2.2f, 5f, 0xFF1A0F45, 0xFF1A0F45, null, 0f, 1f),
                oval(42f, 37f, 2.2f, 5f, 0xFF1A0F45, 0xFF1A0F45, null, 0f, 1f),
                path("M29 45 L35 45 L32 49 Z", 0xFFFF8FC0, 0xFFFF5AA0, 0xFF1A0F45, 1.5f, 1f),
                path("M32 49 Q28 54 24 52 M32 49 Q36 54 40 52", null, null, 0xFF1A0F45, 1.8f, 1f),
                path("M8 44 L18 46 M8 50 L18 49 M56 44 L46 46 M56 50 L46 49", null, null, 0xFFE8DEFF, 1.6f, 1f),
                path("M50 47 Q50.66 49.34 53 50 Q50.66 50.66 50 53 Q49.34 50.66 47 50 Q49.34 49.34 50 47 Z", 0xFFFFFFFF, 0xFFFFFFFF, null, 0f, 1f),
            ),
        ),
        AvatarArt(
            key = "\uD83E\uDD8A",
            name = "Fox",
            layers =
            listOf(
                path("M6 10 L22 20 Q32 17 42 20 L58 10 Q60 34 50 48 Q42 60 32 60 Q22 60 14 48 Q4 34 6 10 Z", 0xFFFFA24A, 0xFFE8531A, 0xFF4D1A05, 3f, 1f),
                path("M12 16 L20 21 L13 30 Z M52 16 L44 21 L51 30 Z", 0xFF3A1A10, 0xFF1A0A05, null, 0f, 1f),
                path("M8 38 Q20 40 32 52 Q44 40 56 38 Q52 54 38 58 Q32 61 26 58 Q12 54 8 38 Z", 0xFFFFFFFF, 0xFFFFE9D4, null, 0f, 1f),
                oval(22f, 34f, 3f, 4f, 0xFF2A0F05, 0xFF2A0F05, null, 0f, 1f),
                oval(42f, 34f, 3f, 4f, 0xFF2A0F05, 0xFF2A0F05, null, 0f, 1f),
                oval(23f, 33f, 1f, 1.2f, 0xFFFFFFFF, 0xFFFFFFFF, null, 0f, 1f),
                oval(43f, 33f, 1f, 1.2f, 0xFFFFFFFF, 0xFFFFFFFF, null, 0f, 1f),
                oval(32f, 52f, 4f, 3.2f, 0xFF2A0F05, 0xFF2A0F05, null, 0f, 1f),
                path("M52 4 Q52.88 7.12 56 8 Q52.88 8.88 52 12 Q51.12 8.88 48 8 Q51.12 7.12 52 4 Z", 0xFFFFFFFF, 0xFFFFFFFF, null, 0f, 1f),
            ),
        ),
        AvatarArt(
            key = "\uD83C\uDF00",
            name = "Swirl Orb",
            layers =
            listOf(
                oval(32f, 32f, 25f, 25f, 0xFF7BE9FF, 0xFF1B7FD6, 0xFF0B3A6E, 3f, 1f),
                path("M32 17 C44 17 49 30 41 37 C34 43 24 38 26 31 C27 26 34 26 36 30", null, null, 0xFFFFFFFF, 4f, 1f),
                path("M17 26 Q20 19 27 16", null, null, 0xFFFFFFFF, 2.2f, 0.7f),
                path("M50 8 Q50.88 11.12 54 12 Q50.88 12.88 50 16 Q49.12 12.88 46 12 Q49.12 11.12 50 8 Z", 0xFFFFFFFF, 0xFFFFFFFF, null, 0f, 1f),
            ),
        ),
        AvatarArt(
            key = "\uD83C\uDF1F",
            name = "Star Shard",
            layers =
            listOf(
                path("M32 3 Q34.5 29.5 61 32 Q34.5 34.5 32 61 Q29.5 34.5 3 32 Q29.5 29.5 32 3 Z", 0xFFFFFFFF, 0xFF8F9BFF, 0xFF2A2F7A, 2.5f, 1f),
                oval(32f, 32f, 6f, 6f, 0xFFFFF3B0, 0xFFFFC83A, null, 0f, 1f),
                path("M50 8 Q50.88 11.12 54 12 Q50.88 12.88 50 16 Q49.12 12.88 46 12 Q49.12 11.12 50 8 Z", 0xFFFFFFFF, 0xFFFFFFFF, null, 0f, 1f),
            ),
        ),
        AvatarArt(
            key = "\uD83E\uDEBD",
            name = "Wings",
            layers =
            listOf(
                path("M30 54 C14 50 6 32 9 9 C22 15 30 28 30 54 Z", 0xFFE3D9FF, 0xFF8F7AE0, 0xFF3A2A7A, 2.5f, 1f),
                path("M34 54 C50 50 58 32 55 9 C42 15 34 28 34 54 Z", 0xFFE3D9FF, 0xFF8F7AE0, 0xFF3A2A7A, 2.5f, 1f),
                path("M26 46 C20 38 16 28 13 17 M38 46 C44 38 48 28 51 17", null, null, 0xFF6A55C8, 1.6f, 0.8f),
            ),
        ),
        AvatarArt(
            key = "\uD83E\uDDCA",
            name = "Crystal Cube",
            layers =
            listOf(
                path("M32 7 L54 19 L32 31 L10 19 Z", 0xFFB5F3FF, 0xFF5CCBF7, 0xFF0B3A6E, 2.5f, 1f),
                path("M10 19 L32 31 L32 58 L10 46 Z", 0xFF45B9F2, 0xFF1B80C8, 0xFF0B3A6E, 2.5f, 1f),
                path("M54 19 L32 31 L32 58 L54 46 Z", 0xFF2397E0, 0xFF0F5FA8, 0xFF0B3A6E, 2.5f, 1f),
                path("M50 4 Q50.88 7.12 54 8 Q50.88 8.88 50 12 Q49.12 8.88 46 8 Q49.12 7.12 50 4 Z", 0xFFFFFFFF, 0xFFFFFFFF, null, 0f, 1f),
            ),
        ),
        AvatarArt(
            key = "\u26CF",
            name = "Pickaxe",
            layers =
            listOf(
                path("M12 56 L42 26", null, null, 0xFF4A2A10, 8f, 1f),
                path("M12 56 L42 26", null, null, 0xFFC98A4B, 4.5f, 1f),
                path("M24 12 Q52 8 56 38", null, null, 0xFF0B3A6E, 10f, 1f),
                path("M24 12 Q52 8 56 38", null, null, 0xFF58C8F5, 6f, 1f),
                path("M52 46 Q52.88 49.12 56 50 Q52.88 50.88 52 54 Q51.12 50.88 48 50 Q51.12 49.12 52 46 Z", 0xFFFFFFFF, 0xFFFFFFFF, null, 0f, 1f),
            ),
        ),
        AvatarArt(
            key = "\uD83D\uDDE1",
            name = "Sword",
            layers =
            listOf(
                path("M26 38 L54 6 L58 10 L30 42 Z", 0xFFC4F2FF, 0xFF3FA9F5, 0xFF0B3A6E, 2.5f, 1f),
                path("M28 40 L13 55", null, null, 0xFF4A2A10, 7f, 1f),
                path("M28 40 L13 55", null, null, 0xFF8D5A2A, 3.5f, 1f),
                path("M20 32 L36 48", null, null, 0xFF4A3005, 7f, 1f),
                path("M20 32 L36 48", null, null, 0xFFFFCF3F, 4f, 1f),
                oval(11f, 57f, 4f, 4f, 0xFFFFE58A, 0xFFE0A41D, 0xFF4A3005, 1.5f, 1f),
            ),
        ),
        AvatarArt(
            key = "\uD83D\uDCD6",
            name = "Spellbook",
            layers =
            listOf(
                path("M14 8 L48 8 Q52 8 52 12 L52 52 Q52 56 48 56 L14 56 Q10 56 10 52 L10 12 Q10 8 14 8 Z", 0xFF9B6CFA, 0xFF4C1D95, 0xFF1E0A45, 3f, 1f),
                path("M14 52 L50 52", null, null, 0xFFFFF1D6, 3f, 1f),
                path("M17 9 L17 55", null, null, 0xFF2E1065, 1.6f, 1f),
                path("M33 20 L40 31 L33 42 L26 31 Z", 0xFFEBDDFF, 0xFF9333EA, 0xFF1E0A45, 1.6f, 1f),
                path("M52 3 Q52.88 6.12 56 7 Q52.88 7.88 52 11 Q51.12 7.88 48 7 Q51.12 6.12 52 3 Z", 0xFFFFFFFF, 0xFFFFFFFF, null, 0f, 1f),
            ),
        ),
        AvatarArt(
            key = "\uD83D\uDC80",
            name = "Skull",
            layers =
            listOf(
                path("M32 6 C16 6 10 18 12 30 C13 36 17 38 20 40 L20 50 Q20 54 24 54 L40 54 Q44 54 44 50 L44 40 C47 38 51 36 52 30 C54 18 48 6 32 6 Z", 0xFFFFFFFF, 0xFFD3D3E6, 0xFF2A2A44, 3f, 1f),
                oval(23f, 30f, 5.5f, 6.5f, 0xFF1A1A2E, 0xFF1A1A2E, null, 0f, 1f),
                oval(41f, 30f, 5.5f, 6.5f, 0xFF1A1A2E, 0xFF1A1A2E, null, 0f, 1f),
                path("M32 38 L29 44 L35 44 Z", 0xFF1A1A2E, 0xFF1A1A2E, null, 0f, 1f),
                path("M26 54 L26 48 M32 54 L32 48 M38 54 L38 48", null, null, 0xFF2A2A44, 1.6f, 1f),
            ),
        ),
        AvatarArt(
            key = "\uD83D\uDFE2",
            name = "Slime",
            layers =
            listOf(
                path("M8 46 C8 28 20 14 32 14 C44 14 56 28 56 46 C56 54 48 58 32 58 C16 58 8 54 8 46 Z", 0xFF98F572, 0xFF2FB83A, 0xFF0F4A18, 3f, 1f),
                oval(23f, 38f, 3f, 4f, 0xFF0F2A10, 0xFF0F2A10, null, 0f, 1f),
                oval(41f, 38f, 3f, 4f, 0xFF0F2A10, 0xFF0F2A10, null, 0f, 1f),
                path("M25 47 Q32 53 39 47", null, null, 0xFF0F2A10, 2f, 1f),
                path("M16 30 Q19 22 26 19", null, null, 0xFFFFFFFF, 2.4f, 0.7f),
            ),
        ),
        AvatarArt(
            key = "\uD83D\uDEE1",
            name = "Storm Shield",
            layers =
            listOf(
                oval(32f, 32f, 26f, 26f, 0xFFFF7A52, 0xFFB3261E, 0xFF4A0A0A, 3f, 1f),
                oval(32f, 32f, 18f, 18f, 0xFFFFF4E0, 0xFFF0D9A8, 0xFF4A0A0A, 2f, 1f),
                path("M35 17 L24 35 L31 35 L28 48 L40 29 L33 29 Z", 0xFFFFE23A, 0xFFFF9A1F, 0xFF5A3A05, 1.8f, 1f),
            ),
        ),
    )
}

private val ARTS_BY_KEY: Map<String, AvatarArt> by lazy { AVATAR_ARTS.associateBy { it.key } }

/** Ikon untuk [face] (emoji kunci), atau null bila bukan salah satu pilihan (mis. emoji dari versi lain). */
internal fun avatarArtFor(face: String?): AvatarArt? = face?.let { ARTS_BY_KEY[it] }

/** Menggambar satu ikon persegi sebesar [size]. */
@Composable
internal fun AvatarArtIcon(
    art: AvatarArt,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension / 64f
        scale(s, s, pivot = Offset.Zero) {
            art.layers.forEach { l ->
                val top = l.top
                val bottom = l.bottom
                if (top != null) {
                    val brush =
                        if (bottom == null || bottom == top) {
                            SolidColor(top)
                        } else {
                            Brush.verticalGradient(listOf(top, bottom), startY = l.y0, endY = l.y1)
                        }
                    drawPath(l.path, brush, alpha = l.alpha)
                }
                val stroke = l.stroke
                if (stroke != null && l.strokeWidth > 0f) {
                    drawPath(l.path, stroke, alpha = l.alpha, style = Stroke(width = l.strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
        }
    }
}

/** Isi avatar bulat/kartu: ikon bila dikenal, selain itu teks (emoji asing atau inisial). */
@Composable
internal fun AvatarFace(
    face: String?,
    fallbackText: String,
    size: Dp,
    textColor: Color,
    textStyle: androidx.compose.ui.text.TextStyle,
) {
    val art = avatarArtFor(face)
    if (art != null) AvatarArtIcon(art, size) else BasicText(face ?: fallbackText, style = textStyle.copy(color = textColor))
}

/**
 * Pemilih avatar bergaya kartu emblem: kisi 5 kolom, ubin gelap membulat, tanda centang dan bingkai aksen
 * pada yang dipilih. Ubin pertama (null) = inisial nama. Di bawahnya nama ikon pilihan.
 */
@Composable
internal fun FaceGrid(
    name: String,
    face: String?,
    onFace: (String?) -> Unit,
) {
    val c = MvTheme.colors
    val tileShape = RoundedCornerShape(14.dp)
    val options: List<AvatarArt?> = listOf(null) + AVATAR_ARTS
    val selectedArt = avatarArtFor(face)
    val allRows = options.chunked(COLUMNS)
    // Awalnya satu baris saja; "Lihat semua" membuka seluruh pilihan ikon.
    var showAll by remember { mutableStateOf(false) }
    val gridMotion = MvTheme.motion
    Column(
        Modifier
            .fillMaxWidth()
            .then(if (gridMotion.reduce) Modifier else Modifier.animateContentSize(tween(gridMotion.ms(gridMotion.standardMs), easing = gridMotion.standard))),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        (if (showAll) allRows else allRows.take(1)).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { art ->
                    val selected = if (art == null) face == null else face == art.key
                    val motion = MvTheme.motion
                    val source = remember { MutableInteractionSource() }
                    // Pilihan berpindah dengan halus: latar + bingkai memudar, ikon "membal" sedikit, centang muncul membesar.
                    val bg by animateColorAsState(
                        if (selected) c.accent.copy(alpha = 0.16f) else c.veil(0.08f),
                        tween(motion.ms(motion.standardMs), easing = motion.standard),
                        label = "face-bg",
                    )
                    val ring by animateColorAsState(
                        if (selected) c.accent else Color.Transparent,
                        tween(motion.ms(motion.standardMs), easing = motion.standard),
                        label = "face-ring",
                    )
                    val iconScale by animateFloatAsState(
                        if (selected) 1.14f else 1f,
                        if (motion.reduce) snap() else spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
                        label = "face-icon",
                    )
                    Box(
                        Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .mvPressScale(source, 0.92f)
                            .clip(tileShape)
                            .background(bg)
                            .border(2.dp, ring, tileShape)
                            .clickable(interactionSource = source, indication = LocalIndication.current, role = Role.RadioButton, onClick = { onFace(art?.key) })
                            .semantics { this.selected = selected },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (art == null) {
                            BasicText(initialsOf(name), style = MvTheme.type.sectionTitle.copy(color = c.ink))
                        } else {
                            AvatarArtIcon(
                                art,
                                38.dp,
                                Modifier.graphicsLayer {
                                    scaleX = iconScale
                                    scaleY = iconScale
                                },
                            )
                        }
                        FaceCheckBadge(selected, Modifier.align(Alignment.TopEnd), motion)
                    }
                }
                // Baris terakhir yang pendek: sisa kolom diisi kosong supaya ubin tetap selebar baris penuh.
                repeat(COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        if (selectedArt != null) {
            BasicText(selectedArt.name, style = MvTheme.type.bodyMedium.copy(color = c.ink))
        }
        BasicText(
            stringResource(if (showAll) R.string.together_face_less else R.string.together_face_all),
            style = MvTheme.type.bodyMedium.copy(color = c.accent),
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button) { showAll = !showAll }
                .padding(vertical = 6.dp, horizontal = 4.dp),
        )
    }
}

/**
 * Centang kecil di pojok ubin terpilih. Sengaja fungsi tingkat-atas (di luar lambda Row/Column) supaya
 * AnimatedVisibility tidak terikat ke RowScope/ColumnScope luar -> hindari DSL_SCOPE_VIOLATION.
 */
@Composable
private fun FaceCheckBadge(selected: Boolean, modifier: Modifier, motion: MvMotion) {
    val c = MvTheme.colors
    AnimatedVisibility(
        visible = selected,
        modifier = modifier,
        enter = fadeIn(tween(motion.ms(motion.quickMs))) + scaleIn(if (motion.reduce) snap() else spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium), initialScale = 0.3f),
        exit = fadeOut(tween(motion.ms(motion.quickMs))) + scaleOut(tween(motion.ms(motion.quickMs)), targetScale = 0.3f),
    ) {
        Box(
            Modifier
                .padding(4.dp)
                .size(16.dp)
                .clip(CircleShape)
                .background(c.accent),
            contentAlignment = Alignment.Center,
        ) {
            MvIcon(MvIcons.Check, contentDescription = null, tint = c.onAccent, size = 11.dp)
        }
    }
}

private const val COLUMNS = 5
