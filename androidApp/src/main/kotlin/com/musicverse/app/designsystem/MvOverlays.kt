package com.musicverse.app.designsystem

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog

/**
 * Permukaan bottom sheet (legacy: `rounded-t-2xl bg-card`, pegangan 40x4, 03 §9.6). Hanya TAMPILAN
 * isi sheet; scrim, tutup, animasi `sheet-up`, dan penempatan ada di `MvOverlayHost` (irisan 19.5).
 */
@Composable
fun MvSheetSurface(
    modifier: Modifier = Modifier,
    showHandle: Boolean = true,
    shape: Shape = MvTheme.shapes.sheet,
    bottomPadding: Dp = 8.dp,
    content: @Composable () -> Unit,
) {
    val c = MvTheme.colors
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(shape)
                .mvSurface(MvSurfaceRole.Card, shape, floating = true)
                .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = bottomPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (showHandle) {
            Box(
                Modifier
                    .padding(bottom = 8.dp)
                    .width(40.dp)
                    .height(4.dp)
                    .clip(MvTheme.shapes.control)
                    .background(c.veil(0.25f)),
            )
        }
        content()
    }
}

/**
 * Baris aksi di sheet: pil gelap datar berjarak, ikon + label saja. [hint] hanya tampil bila [keepHint] (isinya informasi,
 * bukan penjelasan) atau barisnya nonaktif (alasan). [selected] = centang di kanan.
 * [danger] = teks dan ikon `danger`; nonaktif 40%.
 */
@Composable
fun MvSheetAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    hint: String? = null,
    danger: Boolean = false,
    enabled: Boolean = true,
    keepHint: Boolean = false,
    selected: Boolean = false,
    selectedState: Boolean? = null,
    /** Badge status: titik berwarna di kiri dan teks [status] di kanan (menggantikan centang). */
    dot: androidx.compose.ui.graphics.Color? = null,
    status: String? = null,
    /** true = titik memuat di kanan, baris tidak bisa diketuk tapi tidak diredupkan (beda dengan [enabled] = false). */
    loading: Boolean = false,
) {
    val c = MvTheme.colors
    val source = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(16.dp)
    val color = if (danger) c.danger else c.ink
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(vertical = 3.dp)
                .alpha(mvAnimatedFloat(if (enabled || loading) 1f else 0.4f).value)
                .mvPressScale(source, pressedScale = 0.985f)
                .heightIn(min = maxOf(48.dp, MvTheme.dims.touch))
                .clip(shape)
                .background(c.veil(0.06f))
                .mvFocusRing(source, shape)
                .mvClickable(source, enabled && !loading, onClick)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) MvIcon(icon, contentDescription = null, tint = color, size = MvTheme.dims.icon)
        if (dot != null) Box(Modifier.size(8.dp).clip(RoundedCornerShape(50)).background(dot))
        Column(modifier = Modifier.weight(1f)) {
            BasicText(label, style = MvTheme.type.bodyMedium.copy(color = color))
            if (hint != null && (keepHint || !enabled)) BasicText(hint, style = MvTheme.type.caption.copy(color = c.inkMuted))
        }
        if (loading) {
            MvLoadingDots(dot = 5.dp, gap = 4.dp, color = color)
            return@Row
        }
        if (status != null) {
            BasicText(status, style = MvTheme.type.caption.copy(color = if (selected) c.ink else c.inkMuted))
            return@Row
        }
        when (selectedState) {
            true -> MvIcon(MvIcons.Check, contentDescription = null, tint = c.accent, size = MvTheme.dims.icon)
            false -> MvIcon(MvIcons.Close, contentDescription = null, tint = c.inkMuted, size = MvTheme.dims.icon)
            null -> if (selected) MvIcon(MvIcons.Check, contentDescription = null, tint = c.accent, size = MvTheme.dims.icon)
        }
    }
}

/** Dua aksi utama di puncak menu lagu: kartu berdampingan. Taruh di dalam `Row` dan beri `Modifier.weight(1f)`. */
@Composable
fun MvSheetCard(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val c = MvTheme.colors
    val source = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier =
            modifier
                .alpha(mvAnimatedFloat(if (enabled) 1f else 0.4f).value)
                .mvPressScale(source, pressedScale = 0.97f)
                .heightIn(min = 80.dp)
                .clip(shape)
                .background(c.veil(0.09f))
                .mvFocusRing(source, shape)
                .mvClickable(source, enabled, onClick)
                .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MvIcon(icon, contentDescription = null, tint = c.accent, size = 24.dp)
        BasicText(label, style = MvTheme.type.bodyMedium.copy(color = c.ink), maxLines = 2)
    }
}

/**
 * Konfirmasi tindakan berisiko. Legacy tidak punya modal tengah-layar: ia memakai kartu inline `alertdialog`
 * (`bg-card rounded-lg p-4`, `btn-danger` + `btn-secondary` berbagi lebar, 03 §9.6). Di Compose tetap kartu
 * dengan isi yang sama, tetapi ditampilkan di jendela dialog sistem supaya fokus TalkBack/papan ketik terkurung
 * dan tombol Kembali menutupnya (padanan perilaku alertdialog).
 */
@Composable
fun MvConfirmDialog(
    title: String,
    message: String,
    confirmText: String,
    dismissText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    danger: Boolean = true,
    /** Aksi ketiga opsional (mis. "Tetap ganti"), tampil selebar penuh di bawah dua tombol utama. */
    extraText: String? = null,
    onExtra: (() -> Unit)? = null,
) {
    val c = MvTheme.colors
    Dialog(onDismissRequest = onDismiss) {
        androidx.compose.runtime.CompositionLocalProvider(LocalMvBackdrop provides null) {
        Column(
            modifier =
                modifier
                    .mvPopIn()
                    .fillMaxWidth()
                    .clip(MvTheme.shapes.surface)
                    .mvPopupSurface(MvTheme.shapes.surface)
                    .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BasicText(
                text = title,
                style = MvTheme.type.emptyTitle.copy(color = c.ink),
                modifier = Modifier.semantics { heading() },
            )
            BasicText(message, style = MvTheme.type.body.copy(color = c.inkMuted))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MvPopupButton(
                    text = dismissText,
                    onClick = onDismiss,
                    variant = MvButtonVariant.Secondary,
                    modifier = Modifier.weight(1f),
                )
                MvPopupButton(
                    text = confirmText,
                    onClick = onConfirm,
                    variant = if (danger) MvButtonVariant.Danger else MvButtonVariant.Primary,
                    modifier = Modifier.weight(1f),
                )
            }
            if (extraText != null && onExtra != null) {
                MvPopupButton(
                    text = extraText,
                    onClick = onExtra,
                    variant = MvButtonVariant.Secondary,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
            }
    }
}
