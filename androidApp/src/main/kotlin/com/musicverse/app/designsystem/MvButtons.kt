package com.musicverse.app.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class MvButtonVariant { Primary, Secondary, Danger }

/**
 * Tombol pil (legacy `btn-primary/secondary/danger`, 03 §7): tinggi minimal = target sentuh, `px-5`, teks 14 sp
 * semibold, tekan skala 0,97, nonaktif 50%. [large] = tombol utama formulir (`h-12 px-6 text-base`).
 */
@Composable
fun MvButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: MvButtonVariant = MvButtonVariant.Primary,
    enabled: Boolean = true,
    large: Boolean = false,
    leadingIcon: ImageVector? = null,
    /** Ganti tinggi minimum (legacy `h-10` = 40 dp di halaman Pembaruan); null = target sentuh. */
    minHeight: Dp? = null,
    /** Ganti jarak kiri-kanan (legacy `px-4` = 16 dp di tombol `h-9`); null = `px-5` (`px-6` bila [large]). */
    horizontalPadding: Dp? = null,
    /** true = spinner menggantikan ikon, tombol tidak bisa diketuk, tapi tidak diredupkan (beda dengan [enabled] = false). */
    loading: Boolean = false,
) {
    val c = MvTheme.colors
    val source = remember { MutableInteractionSource() }
    val container: Color
    val content: Color
    when (variant) {
        MvButtonVariant.Primary -> {
            container = c.accent
            content = c.onAccent
        }
        MvButtonVariant.Secondary -> {
            container = c.raised
            content = c.ink
        }
        MvButtonVariant.Danger -> {
            container = c.danger
            content = c.onDanger
        }
    }
    val height = minHeight ?: if (large) maxOf(MvTheme.dims.buttonHeightLarge, MvTheme.dims.touch) else MvTheme.dims.touch
    val shape = MvTheme.shapes.control
    Row(
        modifier =
            modifier
                .alpha(mvAnimatedFloat(if (enabled) 1f else 0.5f).value)
                .mvPressScale(source)
                .heightIn(min = height)
                .clip(shape)
                .background(container, shape)
                .mvGlassFinish(shape, 0.8f)
                .mvFocusRing(source, shape, onAccentSurface = variant != MvButtonVariant.Secondary)
                .mvClickable(source, enabled && !loading, onClick)
                .padding(horizontal = horizontalPadding ?: if (large) 24.dp else 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading) {
            MvSpinner(color = content, size = 18.dp)
        } else if (leadingIcon != null) {
            MvIcon(leadingIcon, contentDescription = null, tint = content, size = MvTheme.dims.icon)
        }
        BasicText(text, style = (if (large) MvTheme.type.buttonLarge else MvTheme.type.button).copy(color = content))
    }
}

/**
 * Pil teks kecil (legacy `rounded-full px-3 py-1.5 text-xs`): tombol toolbar antrean Unduhan (`bg-card`, semibold) dan
 * "Cari manual" (`bg-raised`, medium). Tinggi 28 dp (teks 16 + 2 x 6), ikon 14 dp, jarak ikon-teks 6 dp. Sengaja di bawah
 * target sentuh 44 dp karena mengikuti legacy.
 */
@Composable
fun MvPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    container: Color = MvTheme.colors.card,
    weight: FontWeight = FontWeight.SemiBold,
    leadingIcon: ImageVector? = null,
    /** true = titik memuat menggantikan ikon, pil tidak bisa diketuk (tidak diredupkan). */
    loading: Boolean = false,
) {
    val c = MvTheme.colors
    val source = remember { MutableInteractionSource() }
    val shape = MvTheme.shapes.control
    Row(
        modifier =
            modifier
                .clip(shape)
                .background(container, shape)
                .mvGlassFinish(shape, 0.8f)
                .mvFocusRing(source, shape)
                .mvClickable(source, !loading, onClick)
                .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading) {
            MvSpinner(color = c.ink, size = 14.dp)
        } else if (leadingIcon != null) {
            MvIcon(leadingIcon, contentDescription = null, tint = c.ink, size = 14.dp)
        }
        BasicText(text, style = MvTheme.type.caption.copy(color = c.ink, fontWeight = weight))
    }
}

/** Tombol ikon bulat (legacy `icon-btn`): selebar target sentuh, ikon 24 dp, [contentDescription] wajib. */
@Composable
fun MvIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = MvTheme.colors.inkMuted,
    boxSize: Dp = MvTheme.dims.touch,
    iconSize: Dp = MvTheme.dims.iconLarge,
    /** Gerak khas ikon saat diketuk (lihat [MvIconFx]). */
    fx: MvIconFx? = null,
    /** true = titik memuat menggantikan ikon, tombol tidak bisa diketuk tapi tidak diredupkan. */
    loading: Boolean = false,
) {
    val source = remember { MutableInteractionSource() }
    val shape = MvTheme.shapes.control
    var tick by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    Box(
        modifier =
            modifier
                .alpha(mvAnimatedFloat(if (enabled || loading) 1f else 0.4f).value)
                .mvPressScale(source, pressedScale = 0.9f)
                .size(boxSize)
                .clip(shape)
                .mvFocusRing(source, shape)
                .mvClickable(source, enabled && !loading) {
                    tick++
                    onClick()
                },
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            MvSpinner(color = tint, size = iconSize)
        } else {
            MvIcon(icon, contentDescription, modifier = Modifier.mvIconFx(fx ?: mvAutoFx(icon), tick), tint = tint, size = iconSize)
        }
    }
}

/**
 * Aksi bulat (legacy `RoundAction`): 44 dp `raised` ikon 20; [primary] = 56 dp aksen ikon 24. [danger] mewarnai ikon
 * hanya saat ditekan (legacy: saat hover; layar sentuh tidak punya hover, D19-5).
 */
@Composable
fun MvRoundAction(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = false,
    danger: Boolean = false,
    /** Warna ikon tetap (mis. aksen untuk playlist tersemat); null = aturan bawaan. */
    tint: Color? = null,
    /** Ikon berputar selama true (proses berjalan, mis. segarkan playlist); selesai = putaran dituntaskan. */
    spinning: Boolean = false,
    /** Gerak ikon saat diketuk; null = otomatis menurut ikon ([mvAutoFx]). */
    fx: MvIconFx? = null,
    /** true = titik memuat menggantikan ikon, tombol tidak bisa diketuk tapi tidak diredupkan. */
    loading: Boolean = false,
) {
    val c = MvTheme.colors
    val source = remember { MutableInteractionSource() }
    var tick by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val pressed by source.collectIsPressedAsState()
    val shape = MvTheme.shapes.control
    val size = if (primary) MvTheme.dims.roundActionPrimary else MvTheme.dims.touch
    val iconTint =
        when {
            tint != null -> tint
            primary -> c.onAccent
            danger && pressed -> c.danger
            else -> c.ink
        }
    Box(
        modifier =
            modifier
                .alpha(mvAnimatedFloat(if (enabled || loading) 1f else 0.4f).value)
                .mvPressScale(source, pressedScale = 0.95f)
                .size(size)
                .clip(shape)
                .background(mvAnimatedColor(if (primary) c.accent else c.raised).value, shape)
                .mvGlassFinish(shape, 0.8f)
                .mvFocusRing(source, shape, onAccentSurface = primary)
                .mvClickable(source, enabled && !loading) {
                    tick++
                    onClick()
                },
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            MvSpinner(color = iconTint, size = if (primary) MvTheme.dims.iconLarge else MvTheme.dims.icon)
        } else {
            MvIcon(
                icon,
                contentDescription,
                modifier = Modifier.mvIconFx(fx ?: mvAutoFx(icon), tick).mvSpin(spinning),
                tint = iconTint,
                size = if (primary) MvTheme.dims.iconLarge else MvTheme.dims.icon,
            )
        }
    }
}

/**
 * Chip/tab (legacy `Chip`): pil setinggi 40 dp, `px-4`, teks 14 sp medium; aktif = aksen, lain = raised. Area sentuh
 * diperluas ke target sentuh penuh tanpa mengubah tinggi visual. Semantik `selected` untuk TalkBack (padanan
 * `aria-pressed` legacy).
 */
@Composable
fun MvChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Tinggi gambar chip (bawaan 40; legacy `h-9` di Equalizer = 36). Target sentuh tetap [MvDims.touch]. */
    height: Dp = MvTheme.dims.chipHeight,
) {
    val c = MvTheme.colors
    val source = remember { MutableInteractionSource() }
    val shape = MvTheme.shapes.control
    Box(
        modifier =
            modifier
                .heightIn(min = MvTheme.dims.touch)
                .clip(shape)
                .semantics { this.selected = selected }
                .mvClickable(source, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .mvPressScale(source)
                    .heightIn(min = height)
                    .clip(shape)
                    .background(mvAnimatedColor(if (selected) c.accent else c.raised).value, shape)
                    .mvGlassFinish(shape, 0.8f)
                    .mvFocusRing(source, shape, onAccentSurface = selected)
                    .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(text, style = MvTheme.type.bodyMedium.copy(color = mvAnimatedColor(if (selected) c.onAccent else c.ink).value))
        }
    }
}
