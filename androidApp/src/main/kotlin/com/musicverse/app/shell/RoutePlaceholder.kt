package com.musicverse.app.shell

import com.musicverse.app.designsystem.pinOnScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvEmptyState
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.shared.navigation.AppRoute
import com.musicverse.shared.navigation.SearchView
import com.musicverse.shared.navigation.SettingsSection
import com.musicverse.shared.navigation.parentOf
import com.musicverse.shared.navigation.path
import com.musicverse.shared.navigation.tabOf

/**
 * Isi sementara tiap rute sampai layar aslinya dipindahkan (Home/Search/Browse = Fase 21, Library/Playlist/Riwayat =
 * Fase 22, Pemutar = 23, Unduhan/Pengaturan = 24). Menampilkan judul, jalur rute, tombol kembali ke induk, dan
 * tombol pintasan untuk menguji tumpukan navigasi di perangkat. Hapus per rute saat layarnya masuk.
 */
@Composable
fun RoutePlaceholder(
    route: AppRoute,
    contentPadding: PaddingValues,
    onUp: () -> Unit,
    onNavigate: (AppRoute) -> Unit,
    modifier: Modifier = Modifier,
) {
    val parent = parentOf(route)
    val isTabRoot = tabOf(route)?.root == route
    val scroll = rememberScrollState()
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (parent != null && !isTabRoot) {
            MvBackGlass(label = stringResource(parent.titleRes()), onClick = onUp, modifier = Modifier.pinOnScroll(scroll))
        }
        BasicText(
            text = stringResource(route.titleRes()),
            style = MvTheme.type.pageTitle.copy(color = MvTheme.colors.ink),
        )
        BasicText(
            text = route.path,
            style = MvTheme.type.caption.copy(color = MvTheme.colors.inkFaint),
        )
        MvEmptyState(
            icon = MvIcons.Music,
            title = stringResource(R.string.placeholder_title),
            description = stringResource(R.string.placeholder_description),
        )
        for ((label, target) in shortcuts) {
            MvButton(
                text = label,
                onClick = { onNavigate(target) },
                variant = MvButtonVariant.Secondary,
            )
        }
    }
}

private val shortcuts: List<Pair<String, AppRoute>> =
    listOf(
        "History" to AppRoute.History,
        "Listening recap" to AppRoute.Recap,
        "Settings > Theme" to AppRoute.Settings(SettingsSection.Theme),
        "My playlists (my-liked)" to AppRoute.MyPlaylist("my-liked"),
        "Browse > mood" to AppRoute.Search(SearchView.Mood, "chill"),
        "Artists & Albums" to AppRoute.Browse,
    )
