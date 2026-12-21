package com.musicverse.app.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvClickable

/** Ukuran kotak sentuh ikon di bilah pilih: 44 dp supaya 5 ikon muat di layar 360 dp. */
internal val SelectionIconBox = 44.dp

/**
 * Baris polos bilah mode pilih: tanpa kartu/latar/bingkai, menyatu dengan halaman.
 * Dipakai bersama oleh [TrackSelectionBar] dan [PlaylistSelectionBar].
 */
@Composable
internal fun SelectionBarRow(
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = SelectionIconBox),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        content = content,
    )
}

/** Aksi berupa teks saja (tanpa pil/latar), untuk konfirmasi "Batal" / "Hapus N". */
@Composable
internal fun SelectionTextAction(
    text: String,
    onClick: () -> Unit,
    color: Color = MvTheme.colors.ink,
    modifier: Modifier = Modifier,
) {
    val source = remember { MutableInteractionSource() }
    Row(
        modifier
            .heightIn(min = SelectionIconBox)
            .mvClickable(source, true, onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(text, style = MvTheme.type.bodyMedium.copy(color = color), maxLines = 1, overflow = TextOverflow.Clip)
    }
}
