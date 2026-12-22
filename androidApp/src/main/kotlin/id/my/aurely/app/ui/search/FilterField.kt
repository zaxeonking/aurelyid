package id.my.aurely.app.ui.search

import androidx.compose.foundation.background
import id.my.aurely.app.designsystem.MvFade
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.MvIcon
import id.my.aurely.app.designsystem.MvIconButton
import id.my.aurely.app.designsystem.MvIcons
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.designsystem.mvSurface
import id.my.aurely.app.designsystem.MvSurfaceRole

/** Kolom saring daftar (legacy kolom `all-songs-filter`): pil `raised`, ikon cari, tombol hapus saat berisi. */
@Composable
fun FilterField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    /** Bila diisi, kolom bisa difokuskan dari luar (mis. otomatis fokus + papan ketik saat tombol cari diketuk). */
    focusRequester: FocusRequester? = null,
    /** Bentuk kolom; bawaan pil. Halaman yang menghindari pil (Pustaka remote) memberi sudut persegi membulat. */
    shape: androidx.compose.ui.graphics.Shape = MvTheme.shapes.control,
) {
    val c = MvTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .mvSurface(MvSurfaceRole.Raised, shape, solid = true)
            .padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        MvIcon(MvIcons.Search, contentDescription = null, tint = c.inkMuted, size = MvTheme.dims.iconLarge)
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) {
                BasicText(
                    placeholder,
                    style = MvTheme.type.rowTitle.copy(color = c.inkFaint),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MvTheme.type.rowTitle.copy(color = c.ink),
                cursorBrush = SolidColor(c.accent),
                modifier = Modifier.fillMaxWidth().then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
            )
        }
        MvFade(value.isNotEmpty()) {
            MvIconButton(
                icon = MvIcons.Close,
                contentDescription = stringResource(R.string.search_filter_clear),
                onClick = { onValueChange("") },
            )
        }
    }
}
