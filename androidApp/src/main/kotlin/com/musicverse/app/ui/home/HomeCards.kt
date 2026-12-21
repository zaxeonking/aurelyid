package com.musicverse.app.ui.home

import com.musicverse.app.designsystem.mvPressScale
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicverse.app.designsystem.MvCoverArt
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvClickable
import com.musicverse.app.designsystem.mvCombinedClickable
import com.musicverse.app.designsystem.mvFocusRing

private val ShelfWidth = 152.dp // 9,5rem
private val White75 = Color.White.copy(alpha = 0.75f)
private val White80 = Color.White.copy(alpha = 0.80f)

/**
 * Kartu rak persegi/artis Beranda (03 §9.3): lebar 9,5rem (152 dp; varian `sm:` 11rem belum), sampul `rounded-3xl`
 * + bayangan `shadow-lg black/40`, saat ditekan sampul membesar 1,05 (hilang bila kurangi-gerakan), judul
 * `font-display` 0,95rem bold maks. 2 baris, subjudul `text-sm` muted 1 baris. [round] = kartu artis: sampul bulat,
 * teks di tengah. Isi sampul lewat [image] (pemuatan gambar = Fase 21).
 */
@Composable
fun MvShelfCard(
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    round: Boolean = false,
    /** Tahan lama (menu lagu); null = tidak ditangkap. */
    onLongClick: (() -> Unit)? = null,
    image: (@Composable BoxScope.() -> Unit)? = null,
) {
    val c = MvTheme.colors
    val motion = MvTheme.motion
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 1.05f else 1f,
        animationSpec = tween(durationMillis = motion.ms(200), easing = motion.standard),
        label = "shelfCover",
    )
    val shape = if (round) MvTheme.shapes.control else MvTheme.shapes.card
    val shadow = Color.Black.copy(alpha = 0.4f)
    val align = if (round) TextAlign.Center else TextAlign.Start
    Column(
        modifier =
            modifier
                .width(ShelfWidth)
                .mvFocusRing(source, MvTheme.shapes.thumb)
                .then(
                    if (onLongClick != null) Modifier.mvCombinedClickable(source, true, onLongClick, onClick) else Modifier.mvClickable(source, true, onClick),
                ).semantics(mergeDescendants = true) { },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MvCoverArt(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .shadow(3.dp, shape, ambientColor = shadow, spotColor = shadow),
            shape = shape,
            image = image,
        )
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BasicText(
                title,
                style = MvTheme.type.cardTitle.copy(color = c.ink, textAlign = align),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
            if (subtitle != null) {
                BasicText(
                    subtitle,
                    style = MvTheme.type.body.copy(color = c.inkMuted, textAlign = align),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/**
 * Kartu playlist besar (hero) dan kecil: sampul penuh, gradien bawah `black/85` ke atas `black/15`, judul
 * `font-display` 1,55rem (hero) / 0,98rem, subjudul putih 75%, tombol putar coral di sudut kanan-bawah. Teks selalu
 * putih (di atas gambar), tidak mengikuti tema. Rasio 16/10 (hero) atau 1/1 **[?]** (tidak terbaca di legacy).
 */
@Composable
fun MvHeroPlaylistCard(
    title: String,
    subtitle: String?,
    playLabel: String,
    onClick: () -> Unit,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
    hero: Boolean = true,
    image: (@Composable BoxScope.() -> Unit)? = null,
) {
    val c = MvTheme.colors
    val source = remember { MutableInteractionSource() }
    val shape = MvTheme.shapes.card
    val shadow = Color.Black.copy(alpha = 0.4f)
    val titleStyle =
        if (hero) {
            MvTheme.type.cardTitle.copy(fontSize = 24.8.sp, fontWeight = FontWeight.ExtraBold)
        } else {
            MvTheme.type.cardTitle.copy(fontSize = 15.7.sp)
        }
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .aspectRatio(if (hero) 16f / 10f else 1f)
                .mvPressScale(source, pressedScale = 0.97f)
                .shadow(3.dp, shape, ambientColor = shadow, spotColor = shadow)
                .clip(shape)
                .mvFocusRing(source, shape)
                .mvClickable(source, true, onClick)
                .semantics(mergeDescendants = true) { },
    ) {
        MvCoverArt(modifier = Modifier.fillMaxSize(), shape = shape, image = image)
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.15f), Color.Black.copy(alpha = 0.85f)),
                    ),
                ),
        )
        Column(
            Modifier.align(Alignment.BottomStart).padding(start = 16.dp, end = 72.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            BasicText(
                title,
                style = titleStyle.copy(color = Color.White),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                BasicText(
                    subtitle,
                    style = MvTheme.type.body.copy(color = White75),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        val playSource = remember { MutableInteractionSource() }
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(12.dp)
                .size(maxOf(48.dp, MvTheme.dims.touch))
                .clip(MvTheme.shapes.control)
                .background(c.coral, MvTheme.shapes.control)
                .mvFocusRing(playSource, MvTheme.shapes.control)
                .mvClickable(playSource, true, onPlay)
                .semantics { contentDescription = playLabel },
            contentAlignment = Alignment.Center,
        ) {
            MvIcon(MvIcons.Play, contentDescription = null, tint = c.onCoral, size = MvTheme.dims.iconLarge)
        }
    }
}

/**
 * Ubin suasana (`HomeMood`): tinggi 5,25rem (84 dp), radius daun `1.4rem 0.6rem` (tetap, D19-4), gradien warna
 * [startColor] ke [endColor], gradien bawah `black/30`, judul `font-display` 1,2rem extrabold putih, subjudul 12 sp
 * putih 80% maks. 70% lebar, ilustrasi [art] di kanan-bawah (opasitas 90%). [height] null = ukuran dari [modifier]
 * (kotak tinggi 2 baris di grid Beranda, 21.4b). Grid 6x3-nya = `HomeMoods.kt`.
 */
@Composable
fun MvMoodTile(
    title: String,
    subtitle: String?,
    startColor: Color,
    endColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp? = 84.dp,
    art: (@Composable BoxScope.() -> Unit)? = null,
) {
    val source = remember { MutableInteractionSource() }
    val shape = MvTheme.shapes.leaf(22.4.dp, 9.6.dp)
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .then(if (height != null) Modifier.height(height) else Modifier)
                .mvPressScale(source, pressedScale = 0.97f)
                .clip(shape)
                .background(Brush.linearGradient(listOf(startColor, endColor)), shape)
                .mvFocusRing(source, shape)
                .mvClickable(source, true, onClick)
                .semantics(mergeDescendants = true) { },
    ) {
        if (art != null) {
            Box(Modifier.align(Alignment.BottomEnd).alpha(0.9f)) { art() }
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.30f))),
                ),
        )
        Column(Modifier.padding(12.dp).fillMaxWidth(0.7f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BasicText(
                title,
                style =
                    MvTheme.type.cardTitle.copy(
                        fontSize = 19.2.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                    ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                BasicText(
                    subtitle,
                    style = MvTheme.type.caption.copy(color = White80),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
