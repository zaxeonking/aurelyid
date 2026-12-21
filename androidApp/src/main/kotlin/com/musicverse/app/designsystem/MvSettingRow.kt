package com.musicverse.app.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/**
 * Baris pengaturan dengan saklar (padanan `SettingSwitch` legacy: ikon, label, petunjuk, saklar di kanan). Seluruh
 * baris yang bisa diketuk dan dibaca TalkBack sebagai satu saklar (`Role.Switch`); label + petunjuk jadi satu
 * deskripsi. Hanya memakai token tema, tanpa material3. Dicocokkan baris per baris dengan `SettingSwitch.tsx` (kartu `bg-card`, `rounded-lg`, ikon 16 dp aksen saat aktif).
 */
@Composable
fun MvSettingSwitchRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    icon: ImageVector,
    label: String,
    hint: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val c = MvTheme.colors
    val source = remember { MutableInteractionSource() }
    val shape = MvTheme.shapes.surface // legacy SettingSwitch: rounded-lg
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .mvPressScale(source)
                .heightIn(min = MvTheme.dims.touch)
                .clip(shape)
                .then(if (LocalMvGrouped.current) Modifier else Modifier.mvSurface(MvSurfaceRole.Card, shape))
                .mvFocusRing(source, shape)
                .toggleable(
                    value = checked,
                    interactionSource = source,
                    indication = null,
                    enabled = enabled,
                    role = Role.Switch,
                    onValueChange = onCheckedChange,
                ).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MvIcon(icon, contentDescription = null, tint = mvAnimatedColor(if (checked) c.accent else c.inkMuted).value, size = MvTheme.dims.iconSmall)
        Column(Modifier.weight(1f)) {
            BasicText(label, style = MvTheme.type.body.copy(color = c.ink))
            BasicText(hint, style = MvTheme.type.caption.copy(color = c.inkMuted))
        }
        MvSwitchVisual(checked)
    }
}

/**
 * Gambar saklar saja (tanpa input): lintasan 40x24, kenop 20. Warna berpindah lewat [MvMotion.ms]; kenop meluncur
 * dengan pegas (sedikit membal di ujung); pada kurangi-gerakan langsung pindah.
 */
@Composable
internal fun MvSwitchVisual(checked: Boolean) {
    val c = MvTheme.colors
    val motion = MvTheme.motion
    val track = animateColorAsState(if (checked) c.accent else c.veil(0.18f), tween(motion.ms(180)), label = "switchTrack")
    val thumb = animateColorAsState(if (checked) c.onAccent else c.ink, tween(motion.ms(180)), label = "switchThumb")
    val x =
        animateDpAsState(
            targetValue = if (checked) 18.dp else 2.dp,
            animationSpec =
                if (motion.reduce) {
                    tween(0)
                } else {
                    spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow)
                },
            label = "switchThumbX",
        )
    Box(
        Modifier
            .size(width = 40.dp, height = 24.dp)
            .clip(CircleShape)
            .background(track.value, CircleShape),
    ) {
        Box(
            Modifier
                .offset(x = x.value, y = 2.dp)
                .size(20.dp)
                .background(thumb.value, CircleShape),
        )
    }
}
