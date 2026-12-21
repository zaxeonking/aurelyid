package com.musicverse.app.ui.search

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvSpinner
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvClickable
import com.musicverse.app.designsystem.mvFocusRing
import com.musicverse.app.designsystem.mvPressScale
import com.musicverse.app.ui.image.CoverImage
import com.musicverse.app.ui.image.drawMoodMotif
import com.musicverse.shared.home.MoodShape

/**
 * Ubin jelajah tab Cari (legacy `BrowseTile.tsx`): gradien 135 derajat, judul kiri atas (maks. 62%/65% lebar),
 * hiasan miring di pojok kanan bawah. Pojok: [busy] = pemuat; [icon] tanpa [imageUrl] = ikon besar 30% miring 12
 * derajat; selain itu kotak kecil miring 22 derajat berisi [imageUrl] (genre) atau hiasan [shape] (suasana).
 * [wide] = lebar penuh dan lebih tinggi ("Kejutkan aku"; pemanggil memberinya `fillMaxWidth`).
 */
@Composable
fun BrowseTile(
    title: String,
    from: Color,
    to: Color,
    shape: MoodShape?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    wide: Boolean = false,
    busy: Boolean = false,
    icon: ImageVector? = null,
    imageUrl: String? = null,
    imageSeed: String = title,
) {
    val source = remember { MutableInteractionSource() }
    val tileShape = MvTheme.shapes.rowLarge // `rounded-xl` = 12 dp x pengali sudut
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(if (wide) 112.dp else 96.dp)
                .mvPressScale(source)
                .clip(tileShape)
                .background(Brush.linearGradient(listOf(from, to)), tileShape)
                .mvFocusRing(source, tileShape, onAccentSurface = true)
                .mvClickable(source, enabled = !busy, onClick = onClick)
                .semantics(mergeDescendants = true) { },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.25f)))),
        )
        when {
            busy ->
                MvSpinner(
                    color = Color.White.copy(alpha = 0.8f),
                    size = 24.dp,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp),
                )
            icon != null && imageUrl == null ->
                MvIcon(
                    icon,
                    contentDescription = null,
                    tint = Color.White,
                    size = if (wide) 96.dp else 64.dp,
                    modifier =
                        Modifier
                            .align(Alignment.BottomEnd)
                            .offset(x = 4.dp, y = 8.dp)
                            .rotate(12f)
                            .alpha(0.30f),
                )
            else ->
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 12.dp, y = 12.dp)
                        .width(if (wide) 96.dp else 72.dp)
                        .rotate(22f)
                        .shadow(3.dp, MvTheme.shapes.thumb)
                        .clip(MvTheme.shapes.thumb)
                        .background(Brush.linearGradient(listOf(to, from)))
                        .size(if (wide) 96.dp else 72.dp),
                ) {
                    if (imageUrl != null) {
                        CoverImage(imageUrl, imageSeed)
                    } else if (shape != null) {
                        Canvas(Modifier.fillMaxSize()) { drawMoodMotif(shape) }
                    }
                }
        }
        BasicText(
            text = title,
            style =
                MvTheme.type.cardTitle.copy(
                    fontSize = if (wide) 20.sp else 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(12.dp).fillMaxWidth(if (wide) 0.65f else 0.62f),
        )
    }
}
