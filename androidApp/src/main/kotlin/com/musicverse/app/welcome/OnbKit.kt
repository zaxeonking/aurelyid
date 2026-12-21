package com.musicverse.app.welcome

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.musicverse.app.designsystem.LocalMvColors
import com.musicverse.app.designsystem.MvColors
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.shared.designsystem.SurfaceStyle

internal val OnbCardShape = RoundedCornerShape(24.dp)

/** Palet onboarding: selalu gelap netral; aksen tetap milik tema pengguna. */
@Composable
internal fun OnbTheme(content: @Composable () -> Unit) {
    val base = MvTheme.colors
    val colors =
        remember(base) {
            MvColors(
                bg = Color(0xFF1C1C1C),
                card = Color(0xFF2C2C2C),
                raised = Color(0xFF353535),
                raisedHover = Color(0xFF404040),
                ink = Color.White,
                inkMuted = Color(0xFFBDBDBD),
                inkFaint = Color(0xFF8C8C8C),
                veilBase = Color.White,
                accent = base.accent,
                accentSoft = base.accentSoft,
                accentDeep = base.accentDeep,
                onAccent = base.onAccent,
                danger = base.danger,
                onDanger = base.onDanger,
                coral = base.coral,
                onCoral = base.onCoral,
                isDark = true,
                surface = SurfaceStyle.Solid,
            )
        }
    CompositionLocalProvider(LocalMvColors provides colors, content = content)
}

/** Kartu pilihan tegak: ikon besar di atas judul. Seluruh kartu bisa diketuk dan memantul. */
@Composable
internal fun OnbOption(
    icon: ImageVector,
    title: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val c = MvTheme.colors
    Column(
        modifier =
            modifier
                .pressBounce()
                .clip(OnbCardShape)
                .background(c.card)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(60.dp).clip(CircleShape).background(c.accent), contentAlignment = Alignment.Center) {
            MvIcon(icon, contentDescription = null, tint = c.onAccent, size = 30.dp)
        }
        BasicText(title, style = MvTheme.type.rowTitle.copy(color = c.ink, textAlign = TextAlign.Center))
    }
}
