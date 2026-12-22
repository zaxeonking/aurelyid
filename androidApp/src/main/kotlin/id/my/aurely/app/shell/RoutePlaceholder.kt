package id.my.aurely.app.shell

import id.my.aurely.app.designsystem.pinOnScroll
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
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.MvButton
import id.my.aurely.app.designsystem.MvButtonVariant
import id.my.aurely.app.designsystem.MvEmptyState
import id.my.aurely.app.designsystem.MvIcons
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.shared.navigation.AppRoute
import id.my.aurely.shared.navigation.SearchView
import id.my.aurely.shared.navigation.SettingsSection
import id.my.aurely.shared.navigation.parentOf
import id.my.aurely.shared.navigation.path
import id.my.aurely.shared.navigation.tabOf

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
