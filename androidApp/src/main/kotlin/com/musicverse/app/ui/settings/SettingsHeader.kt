package com.musicverse.app.ui.settings

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.pinOnScroll
import com.musicverse.app.designsystem.unpinOnScroll
import com.musicverse.app.ui.search.BackPill

/**
 * Kepala halaman Pengaturan (legacy: tombol kembali `mb-2`, judul `text-3xl font-extrabold` tanpa `font-display`,
 * jadi DM Sans 600). [titleGap] = tambahan di bawah judul di atas jarak antaranak induk: legacy `mb-4` = 16 dp,
 * induk Compose memakai `spacedBy(12)` jadi 4 dp; halaman Tema `mb-3` = 12 dp memakai `spacedBy(8)` jadi 4 dp.
 */
@Composable
fun SettingsHeader(
    backText: String,
    onUp: () -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    titleGap: Dp = 4.dp,
    /**
     * Halaman bergulir `Column(verticalScroll)`: bila diberi, seluruh kepala menempel di atas area gulir (tombol kembali ikut
     * turun saat digulir) dan judul diberi geseran lawan supaya tetap ikut tergulir seperti biasa.
     */
    scroll: ScrollState? = null,
) {
    Column(if (scroll != null) modifier.pinOnScroll(scroll) else modifier) {
        BackPill(backText, onUp, pinned = scroll != null)
        Spacer(Modifier.height(8.dp))
        BasicText(
            title,
            style = MvTheme.type.settingsTitle.copy(color = MvTheme.colors.ink),
            modifier = (if (scroll != null) Modifier.unpinOnScroll(scroll) else Modifier).semantics { heading() },
        )
        Spacer(Modifier.height(titleGap))
    }
}
