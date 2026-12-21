package com.musicverse.app.shell

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import com.musicverse.app.designsystem.mvIconFx
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIconButton
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvClickable
import com.musicverse.app.designsystem.mvFocusRing
import com.musicverse.app.designsystem.mvPressScale
import com.musicverse.shared.navigation.ShellMetrics

/**
 * Tombol kembali menempel (legacy `.back-glass`, 03 §5/§9.9): pil `bg` 90% TANPA blur (sengaja, demi gulir),
 * panah 16 dp + label. Dipakai halaman dalam (Riwayat, detail playlist, sub-pengaturan) bersama
 * `MvNavController.up()`. Tinggi min. = target sentuh (legacy ±32 px, K1). "Menempel" di atas daftar (sticky) =
 * urusan layar yang memakainya.
 */
@Composable
fun MvBackGlass(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    val source = remember { MutableInteractionSource() }
    val shape = MvTheme.shapes.control
    val description = stringResource(R.string.nav_back_to, label)
    var tick by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
    Row(
        modifier =
            modifier
                .heightIn(min = MvTheme.dims.touch)
                .mvPressScale(source)
                .mvFocusRing(source, shape)
                .clip(shape)
                .background(c.bg.copy(alpha = 0.9f), shape)
                .mvClickable(source) {
                    tick++
                    onClick()
                }
                .semantics { contentDescription = description }
                .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        MvIcon(ShellIcons.ArrowLeft, contentDescription = null, modifier = Modifier.mvIconFx(com.musicverse.app.designsystem.MvIconFx.Back, tick), tint = c.ink, size = MvTheme.dims.iconSmall)
        BasicText(text = label, style = MvTheme.type.bodyMedium.copy(color = c.ink), maxLines = 1)
    }
}
