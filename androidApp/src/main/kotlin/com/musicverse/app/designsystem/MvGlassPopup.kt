package com.musicverse.app.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * true = popup (konfirmasi / pemberitahuan) tampil sebagai liquid glass bertema, bukan kartu solid. Dinyalakan untuk
 * semua halaman Pengaturan di `AppRoot`; halaman lain tetap memakai kartu biasa.
 */
val LocalMvGlassPopups = staticCompositionLocalOf { false }

/**
 * Permukaan kartu popup. Mode kaca: dasar warna latar tema (pekat, supaya teks tetap terbaca di atas scrim dialog)
 * + [mvLiquidGlass] (tint aksen, kilau, tepi bergradasi). Mode biasa: kartu melayang seperti sebelumnya.
 */
@Composable
fun Modifier.mvPopupSurface(shape: Shape): Modifier =
    if (LocalMvGlassPopups.current) {
        val c = MvTheme.colors
        val page = if (supportsBlur) LocalMvPageBackdrop.current else null
        this
            .then(if (page != null) Modifier.mvBackdropBlur(page, shape) else Modifier)
            .background(c.bg.copy(alpha = if (page != null) GLASS_TINT_RAISED else 0.94f), shape)
            .background(Brush.verticalGradient(listOf(c.accent.copy(alpha = 0.10f), c.bg.copy(alpha = 0f))), shape)
            .mvLiquidGlass(shape)
    } else {
        this.mvSurface(MvSurfaceRole.Card, shape, floating = true)
    }

/**
 * Tombol di popup. Mode kaca: kapsul liquid glass (Primary = teks aksen tebal + tint lebih kuat, Danger = teks merah,
 * Secondary = teks ink). Mode biasa: [MvButton] seperti sebelumnya.
 */
@Composable
fun MvPopupButton(
    text: String,
    onClick: () -> Unit,
    variant: MvButtonVariant,
    modifier: Modifier = Modifier,
) {
    if (!LocalMvGlassPopups.current) {
        MvButton(text = text, onClick = onClick, variant = variant, modifier = modifier)
        return
    }
    val c = MvTheme.colors
    val source = remember { MutableInteractionSource() }
    val color =
        when (variant) {
            MvButtonVariant.Primary -> c.accent
            MvButtonVariant.Danger -> c.danger
            MvButtonVariant.Secondary -> c.ink
        }
    Box(
        modifier
            .heightIn(min = maxOf(44.dp, MvTheme.dims.touch))
            .mvPressScale(source)
            .then(
                if (variant == MvButtonVariant.Secondary) {
                    Modifier
                } else {
                    Modifier.background(color.copy(alpha = 0.16f), CircleShape)
                },
            )
            .mvLiquidGlass(CircleShape)
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text,
            style = MvTheme.type.button.copy(color = color, fontWeight = if (variant == MvButtonVariant.Secondary) FontWeight.Medium else FontWeight.SemiBold),
            maxLines = 1,
        )
    }
}
