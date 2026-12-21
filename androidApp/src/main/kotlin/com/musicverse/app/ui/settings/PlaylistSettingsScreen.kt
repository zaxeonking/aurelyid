package com.musicverse.app.ui.settings

import com.musicverse.app.designsystem.mvIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvSettingSwitchRow
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.ui.library.LibraryIcons
import com.musicverse.app.ui.search.BackPill

/**
 * Layar `/settings/playlist` (legacy `PlaylistSettingsPage`, hanya APK, jadi selalu ada di Android): dua saklar,
 * "Tambah otomatis saat playlist dibuka" dan "Tanya dulu sebelum memindahkan lagu". Tombol kembali menuju hub
 * Pengaturan ([SettingsHubScreen]).
 *
 * Catatan: `confirmMove` baru berpengaruh bila jalur salin/pindah membacanya. Sheet pindah di 22.4/22.6 belum
 * memeriksa saklar ini **[?]**, jadi nilainya hanya tersimpan sampai itu dipasang.
 */
@Composable
fun PlaylistSettingsScreen(
    model: PlaylistSettingsModel,
    contentPadding: PaddingValues,
    onUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val prefs by model.prefs.collectAsState()
    val c = MvTheme.colors
    val start = contentPadding.calculateStartPadding(LayoutDirection.Ltr)
    val end = contentPadding.calculateEndPadding(LayoutDirection.Ltr)
    val scroll = rememberScrollState()
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(
                    start = start,
                    end = end,
                    top = contentPadding.calculateTopPadding() + 8.dp,
                    bottom = contentPadding.calculateBottomPadding() + 32.dp,
                ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingsHeader(stringResource(R.string.nav_settings), onUp, stringResource(R.string.settings_section_playlist), scroll = scroll)
        MvSettingSwitchRow(
            modifier = Modifier.mvIn(2),
            checked = prefs.confirmMove,
            onCheckedChange = { model.toggleConfirmMove() },
            icon = LibraryIcons.Transfer,
            label = stringResource(R.string.settings_playlist_confirm_move),
            hint = stringResource(R.string.settings_playlist_confirm_move_hint),
        )
    }
}
