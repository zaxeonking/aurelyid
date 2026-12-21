package com.musicverse.app.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvAnimatedColor
import com.musicverse.app.designsystem.mvClickable
import com.musicverse.app.designsystem.mvFocusRing
import com.musicverse.shared.navigation.AppRoute
import com.musicverse.shared.navigation.ShellMetrics
import com.musicverse.shared.navigation.SidebarTarget
import com.musicverse.shared.navigation.TopLevelTab
import com.musicverse.shared.navigation.sidebarActive

/**
 * Rail navigasi tablet (`ShellLayout.Rail`, 600..1023 dp): menggantikan bottom nav HP yang tadinya hanya direntangkan.
 * Lebar [ShellMetrics.RAIL_WIDTH_DP]; tiap butir = ikon dalam pil + label kecil di bawahnya; aktif = pil aksen lembut + teks
 * aksen. Isi sama dengan [MvSidebar]: empat tab lalu pintasan (Riwayat, Rekap, Tema, Pengaturan), digulir bila layar pendek.
 */
@Composable
fun MvNavRail(
    tabs: List<TopLevelTab>,
    top: AppRoute,
    selectedTab: TopLevelTab,
    onSelectTab: (TopLevelTab) -> Unit,
    onNavigate: (AppRoute) -> Unit,
    modifier: Modifier = Modifier,
    showSettings: Boolean = true,
) {
    val c = MvTheme.colors
    val shortcuts = if (showSettings) SidebarShortcuts else SidebarShortcuts.filterNot { it.route is AppRoute.Settings }
    val active = sidebarActive(top, selectedTab, shortcuts.map { it.route })
    Column(
        modifier =
            modifier
                .width(ShellMetrics.RAIL_WIDTH_DP.dp)
                .fillMaxHeight()
                .background(c.bg)
                .drawBehind {
                    drawLine(c.line, Offset(size.width - 0.5f, 0f), Offset(size.width - 0.5f, size.height), 1.dp.toPx())
                }.windowInsetsPadding(WindowInsets.systemBars)
                .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        RailLogo(onClick = { onNavigate(AppRoute.Home) })
        Spacer(Modifier.height(12.dp))
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (tab in tabs) {
                RailItem(
                    icon = tab.icon(),
                    label = stringResource(tab.labelRes()),
                    active = active == SidebarTarget.Tab(tab),
                    onClick = { onSelectTab(tab) },
                )
            }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.width(32.dp).height(1.dp).background(c.line))
            Spacer(Modifier.height(8.dp))
            for (shortcut in shortcuts) {
                RailItem(
                    icon = shortcut.icon,
                    label = stringResource(shortcut.label),
                    active = active == SidebarTarget.Shortcut(shortcut.route),
                    onClick = { onNavigate(shortcut.route) },
                )
            }
        }
    }
}

@Composable
private fun RailLogo(onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Box(
        modifier =
            Modifier
                .size(48.dp)
                .clip(MvTheme.shapes.thumb)
                .mvFocusRing(source, MvTheme.shapes.thumb)
                .mvClickable(source, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        MvIcon(MvIcons.Music, contentDescription = null, tint = MvTheme.colors.accent, size = MvTheme.dims.iconLarge)
    }
}

@Composable
private fun RailItem(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val c = MvTheme.colors
    val source = remember { MutableInteractionSource() }
    val tint = mvAnimatedColor(if (active) c.accent else c.inkMuted).value
    val pill = mvAnimatedColor(if (active) c.accent.copy(alpha = 0.14f) else c.accent.copy(alpha = 0f)).value
    val shape = MvTheme.shapes.thumb
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
                .clip(shape)
                .mvFocusRing(source, shape)
                .mvClickable(source, onClick = onClick)
                .padding(vertical = 4.dp)
                .semantics { selected = active },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            Modifier.size(width = 56.dp, height = 32.dp).background(pill, MvTheme.shapes.control),
            contentAlignment = Alignment.Center,
        ) {
            MvIcon(icon, contentDescription = null, tint = tint)
        }
        BasicText(
            text = label,
            style =
                MvTheme.type.caption.copy(
                    color = tint,
                    fontSize = 11.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    textAlign = TextAlign.Center,
                ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
