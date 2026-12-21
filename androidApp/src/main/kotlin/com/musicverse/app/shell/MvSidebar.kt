package com.musicverse.app.shell

import androidx.compose.foundation.background
import com.musicverse.app.designsystem.MvFade
import com.musicverse.app.designsystem.mvAnimatedColor
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvClickable
import com.musicverse.app.designsystem.mvFocusRing
import com.musicverse.shared.navigation.AppRoute
import com.musicverse.shared.navigation.ShellMetrics
import com.musicverse.shared.navigation.SidebarTarget
import com.musicverse.shared.navigation.TopLevelTab
import com.musicverse.shared.navigation.sidebarActive

/**
 * Sidebar layar lebar (legacy `Sidebar`, >= `lg`; 03 §9.5): lebar 17 rem, garis kanan, latar `bg`; logo; butir
 * `h-11 gap-4 rounded-md px-3`, aktif = `bg-card` + teks aksen semibold + batang aksen 4 dp di kiri.
 *
 * Isi: empat tab, lalu pintasan (Riwayat, Rekap dengar, Tema, Pengaturan; di HP ada di menu samping `HomeMenuDrawer`).
 * [playlists] = slot daftar "Playlist kamu" (thumbnail 40) yang diisi Fase 22. Tombol "Tutorial" legacy belum ada
 * (tur = fase lain).
 */
@Composable
fun MvSidebar(
    tabs: List<TopLevelTab>,
    top: AppRoute,
    selectedTab: TopLevelTab,
    onSelectTab: (TopLevelTab) -> Unit,
    onNavigate: (AppRoute) -> Unit,
    modifier: Modifier = Modifier,
    showSettings: Boolean = true,
    playlists: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val c = MvTheme.colors
    val shortcuts = if (showSettings) SidebarShortcuts else SidebarShortcuts.filterNot { it.route is AppRoute.Settings }
    val active = sidebarActive(top, selectedTab, shortcuts.map { it.route })
    Column(
        modifier =
            modifier
                .width(ShellMetrics.SIDEBAR_WIDTH_DP.dp)
                .fillMaxHeight()
                .background(c.bg)
                .drawBehind {
                    drawLine(c.line, Offset(size.width - 0.5f, 0f), Offset(size.width - 0.5f, size.height), 1.dp.toPx())
                }.windowInsetsPadding(WindowInsets.systemBars)
                .padding(horizontal = 12.dp, vertical = 16.dp),
    ) {
        SidebarLogo(onClick = { onNavigate(AppRoute.Home) })
        Spacer(Modifier.height(16.dp))
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for (tab in tabs) {
                SidebarItem(
                    icon = tab.icon(),
                    label = stringResource(tab.labelRes()),
                    active = active == SidebarTarget.Tab(tab),
                    onClick = { onSelectTab(tab) },
                )
            }
            Spacer(Modifier.height(8.dp))
            for (shortcut in shortcuts) {
                SidebarItem(
                    icon = shortcut.icon,
                    label = stringResource(shortcut.label),
                    active = active == SidebarTarget.Shortcut(shortcut.route),
                    onClick = { onNavigate(shortcut.route) },
                )
            }
            playlists?.let {
                Spacer(Modifier.height(8.dp))
                it()
            }
        }
    }
}

/** Logo sementara: ikon not + nama. `LogoMark` legacy (SVG) belum dipindahkan (sumbernya **[?]**, 03 §12). */
@Composable
private fun SidebarLogo(onClick: () -> Unit) {
    val source = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Row(
        modifier =
            Modifier
                .padding(horizontal = 12.dp)
                .height(40.dp)
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                .mvClickable(source, true, onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MvIcon(MvIcons.Music, contentDescription = null, tint = MvTheme.colors.accent, size = MvTheme.dims.iconLarge)
        BasicText(
            text = stringResource(R.string.app_name),
            style = MvTheme.type.sectionTitle.copy(color = MvTheme.colors.ink),
            maxLines = 1,
        )
    }
}

@Composable
private fun SidebarItem(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val c = MvTheme.colors
    val source = remember { MutableInteractionSource() }
    val shape = MvTheme.shapes.thumb
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(maxOf(44.dp, MvTheme.dims.touch))
                .clip(shape)
                .mvFocusRing(source, shape)
                .background(mvAnimatedColor(if (active) c.card else c.card.copy(alpha = 0f)).value, shape)
                .mvClickable(source, onClick = onClick)
                .semantics { selected = active },
    ) {
        MvFade(active, Modifier.align(Alignment.CenterStart).fillMaxHeight()) {
            Box(
                Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(c.accent),
            )
        }
        Row(
            modifier = Modifier.align(Alignment.CenterStart).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            MvIcon(icon, contentDescription = null, tint = mvAnimatedColor(if (active) c.accent else c.inkMuted).value)
            BasicText(
                text = label,
                style =
                    MvTheme.type.bodyMedium.copy(
                        color = mvAnimatedColor(if (active) c.accent else c.inkMuted).value,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
