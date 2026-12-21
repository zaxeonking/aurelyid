package com.musicverse.app.designsystem

import androidx.compose.runtime.State
import android.os.SystemClock
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.musicverse.app.R

/**
 * Kepala bagian. Dua gaya legacy memang ada (03 §13.4): [withAccentLine] = gaya Beranda (1,6rem, garis coral 36x3,
 * subjudul); tanpa itu = `SectionHeader` umum (20 sp bold). Ditandai `heading` untuk TalkBack.
 */
@Composable
fun MvSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    withAccentLine: Boolean = false,
) {
    val c = MvTheme.colors
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BasicText(
            text = title,
            style = (if (withAccentLine) MvTheme.type.homeSection else MvTheme.type.sectionTitle).copy(color = c.ink),
            modifier = Modifier.semantics { heading() },
        )
        if (withAccentLine) {
            Box(Modifier.width(36.dp).height(3.dp).clip(MvTheme.shapes.control).background(c.coral))
        }
        if (subtitle != null) BasicText(subtitle, style = MvTheme.type.body.copy(color = c.inkMuted))
    }
}

/**
 * Sampul persegi (legacy `CoverArt`): latar `raised`, sudut thumbnail (atau bulat untuk artis). Pemuatan gambar
 * (Coil, pudar-silang 500 ms) belum ada di 19.x: pemakai mengisi [image]. Tanpa [image], ikon nada tampil sebagai
 * sampul cadangan. [contentDescription] `null` = dekoratif (baris sudah punya teks judul).
 */
@Composable
fun MvCoverArt(
    modifier: Modifier = Modifier,
    size: Dp? = null,
    round: Boolean = false,
    contentDescription: String? = null,
    shape: Shape = if (round) MvTheme.shapes.control else MvTheme.shapes.thumb,
    image: (@Composable BoxScope.() -> Unit)? = null,
) {
    val c = MvTheme.colors
    val semantics =
        if (contentDescription == null) {
            Modifier.clearAndSetSemantics { }
        } else {
            Modifier.semantics { this.contentDescription = contentDescription }
        }
    val sized = if (size != null) Modifier.size(size) else Modifier
    Box(
        modifier = modifier.then(sized).aspectRatio(1f).clip(shape).background(c.raised).then(semantics),
        contentAlignment = Alignment.Center,
    ) {
        if (image != null) {
            image()
        } else {
            MvIcon(MvIcons.Music, contentDescription = null, tint = c.inkFaint, size = MvTheme.dims.iconLarge)
        }
    }
}

/**
 * Kerangka pemuatan (legacy `.skeleton`): `raised` dengan kilau veil 5% yang bergeser 1,6 dtk. Kurangi-gerakan = diam.
 *
 * Fase kilau diambil dari jam bersama (bukan dari awal tiap kerangka), jadi semua kerangka di layar berkilau serempak
 * seperti satu sapuan, bukan berkedip sendiri-sendiri. Nilai animasi hanya dibaca di tahap gambar, sehingga tiap frame
 * hanya menggambar ulang, tidak menyusun ulang komposisi.
 */
@Composable
fun MvSkeleton(modifier: Modifier = Modifier, shape: Shape = MvTheme.shapes.thumb) {
    val c = MvTheme.colors
    val reduce = MvTheme.motion.reduce
    val tick: State<Float>? =
        if (reduce) {
            null
        } else {
            rememberInfiniteTransition(label = "shimmer").animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(SHIMMER_MS, easing = LinearEasing), RepeatMode.Restart),
                label = "shimmerPhase",
            )
        }
    Box(
        modifier =
            modifier
                .clip(shape)
                .drawBehind {
                    drawRect(c.raised)
                    // Membaca `tick` di sini mendaftarkan penggambaran ulang tiap frame; fasenya sendiri dari jam bersama.
                    val phase =
                        if (tick == null) {
                            0.5f
                        } else {
                            tick.value
                            (SystemClock.uptimeMillis() % SHIMMER_MS).toFloat() / SHIMMER_MS
                        }
                    val w = size.width
                    val x = w * (phase * 2f - 0.5f)
                    drawRect(
                        Brush.horizontalGradient(
                            colors = listOf(Color.Transparent, c.veil(0.05f), Color.Transparent),
                            startX = x - w / 2f,
                            endX = x + w / 2f,
                        ),
                    )
                }
                .clearAndSetSemantics { },
    )
}

private const val SHIMMER_MS = 1600

/**
 * Status kosong/galat (legacy `EmptyState`, 03 §9.7): kartu `px-6 py-14` (ringkas `py-8`), ikon 40 (ringkas 32),
 * judul, keterangan, aksi opsional. [isError] = ikon `danger` dan diumumkan TalkBack segera (padanan `role="alert"`).
 */
@Composable
@Suppress("UNUSED_PARAMETER")
fun MvEmptyState(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    isError: Boolean = false,
    compact: Boolean = false,
    action: (@Composable () -> Unit)? = null,
) {
    val c = MvTheme.colors
    val live = if (isError) Modifier.semantics { liveRegion = LiveRegionMode.Assertive } else Modifier
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .then(live)
                .mvSurface(MvSurfaceRole.Card, MvTheme.shapes.surface)
                .padding(horizontal = 24.dp, vertical = if (compact) 32.dp else 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Legacy: ikon mb-4 (ringkas mb-3), deskripsi mt-1, aksi mt-6 (ringkas mt-4).
        // Bloub menggantikan ikon: galat = tanda seru, selainnya awan berkedip. [icon] dipertahankan supaya pemanggil
        // tidak perlu diubah (tidak dipakai lagi; kembalikan MvIcon bila ingin ikon per layar).
        Bloub(
            mood = if (isError) BloubMood.Alert else BloubMood.Idle,
            size = if (compact) 56.dp else 72.dp,
            body = if (isError) c.danger else c.accent,
            eye = c.card,
            playful = !isError,
        )
        Spacer(Modifier.height(if (compact) 12.dp else 16.dp))
        BasicText(title, style = MvTheme.type.emptyTitle.copy(color = c.ink, textAlign = TextAlign.Center))
        if (description != null) {
            Spacer(Modifier.height(4.dp))
            BasicText(description, style = MvTheme.type.body.copy(color = c.inkMuted, textAlign = TextAlign.Center))
        }
        if (action != null) {
            Box(Modifier.padding(top = if (compact) 16.dp else 24.dp)) { action() }
        }
    }
}

/** Lingkaran centang kecil di depan judul: tanda lagu ini sudah ada di salah satu Playlist saya (legacy `CheckCircle2`). */
@Composable
fun MvSavedMark(modifier: Modifier = Modifier) {
    MvIcon(MvIcons.CheckCircle, contentDescription = null, modifier = modifier, tint = MvTheme.colors.accent, size = 16.dp)
}

/** Baris "Sudah ada di <playlist>": ikon daftar-musik + teks aksen kecil (legacy `ListMusic` + `text-xs`). */
@Composable
fun MvSavedInLine(
    text: String,
    modifier: Modifier = Modifier,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        MvIcon(MvIcons.ListMusic, contentDescription = null, tint = MvTheme.colors.accent, size = 14.dp)
        BasicText(
            text = text,
            style = MvTheme.type.caption.copy(color = MvTheme.colors.accent),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}


/**
 * Baris lagu (gabungan `playlist/TrackRow` dan baris Beranda, 03 §9.4). Status: [active] = judul beraksen (sedang
 * diputar); [selected] = latar `raised` + garis aksen 3 dp di kiri; [failed] = " · Gagal diputar" `danger`.
 * Sampul ([cover]) dan aksi ([trailing]) adalah slot. Seluruh baris = satu target sentuh; [trailing] punya sendiri.
 */
@Composable
fun MvTrackRow(
    title: String,
    artist: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    rank: Int? = null,
    durationText: String? = null,
    active: Boolean = false,
    selected: Boolean = false,
    failed: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    /** Teks "Sudah ada di <playlist>" (dari `rememberTrackPlaylistLabel`); null = lagu belum ada di playlist mana pun. */
    savedIn: String? = null,
    cover: @Composable () -> Unit = { MvCoverArt(size = MvTheme.dims.coverRow) },
    trailing: (@Composable () -> Unit)? = null,
) {
    val c = MvTheme.colors
    val source = remember { MutableInteractionSource() }
    val shape = MvTheme.shapes.row
    val failedText = stringResource(R.string.ds_track_failed)
    val nowPlaying = stringResource(R.string.ds_track_now_playing)
    val state =
        when {
            failed -> failedText
            active -> nowPlaying
            else -> null
        }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .mvPressScale(source, pressedScale = 0.985f)
                .clip(shape)
                .then(if (selected) Modifier.mvSurface(MvSurfaceRole.Raised, shape).mvNowBar(c.accent) else Modifier)
                .mvFocusRing(source, shape)
                .then(if (onLongClick == null) Modifier.mvClickable(source, onClick = onClick) else Modifier.mvCombinedClickable(source, onLongClick = onLongClick, onClick = onClick))
                .semantics { if (state != null) stateDescription = state }
                .heightIn(min = MvTheme.dims.touch)
                .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (rank != null) {
            BasicText(
                text = rank.toString(),
                style =
                    MvTheme.type.rank.copy(
                        color = if (rank in 1..3) c.coral else c.inkFaint,
                        textAlign = TextAlign.Center,
                    ),
                modifier = Modifier.width(24.dp),
            )
        }
        if (savedIn != null) Box(Modifier.alpha(0.7f)) { cover() } else cover()
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (savedIn != null) MvSavedMark()
                MvMarqueeText(
                    text = title,
                    style = MvTheme.type.rowTitle.copy(color = if (active) c.accent else c.ink),
                    active = active || selected,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            Row {
                BasicText(
                    text = artist,
                    style = MvTheme.type.body.copy(color = c.inkMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (failed) BasicText(" · $failedText", style = MvTheme.type.body.copy(color = c.danger), maxLines = 1)
            }
            if (savedIn != null) MvSavedInLine(savedIn)
        }
        if (durationText != null) {
            BasicText(durationText, style = MvTheme.type.tabular.copy(color = c.inkMuted))
        }
        if (trailing != null) trailing()
    }
}
