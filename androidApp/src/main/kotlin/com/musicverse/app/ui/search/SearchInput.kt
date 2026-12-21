package com.musicverse.app.ui.search

import androidx.compose.foundation.background
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import com.musicverse.app.designsystem.mvIn
import com.musicverse.app.designsystem.mvSwap
import androidx.compose.foundation.clickable
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvChip
import com.musicverse.app.designsystem.MvIconButton
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvSectionHeader
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.shared.search.SearchMode
import com.musicverse.shared.search.SubmitLabel
import com.musicverse.shared.search.submitLabel

/**
 * Kolom cari + tombol kirim + chip Lagu/Artis + chip riwayat (legacy `PlaylistImportForm.tsx`). Tidak menyimpan
 * status sendiri: nilai, galat validasi, dan riwayat milik [SearchScreen]. Mengosongkan teks memanggil
 * [onValueChange] dengan teks kosong (pemanggil mereset hasil, legacy `handleReset`).
 *
 */
/** Dipecah dua supaya kolom cari bisa jadi `stickyHeader` sendiri: [Field] = kolom cari, [Rest] = tombol kirim, chip, riwayat, galat. */
enum class SearchInputPart { All, Field, Rest }

@Composable
fun SearchInput(
    value: String,
    mode: SearchMode,
    loading: Boolean,
    validationError: String?,
    history: List<String>,
    onValueChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onModeChange: (SearchMode) -> Unit,
    onPickRecent: (String) -> Unit,
    onClearHistory: () -> Unit,
    onFocusChange: (Boolean) -> Unit,
    focusRequester: androidx.compose.ui.focus.FocusRequester,
    modifier: Modifier = Modifier,
    gutter: androidx.compose.ui.unit.Dp = 16.dp,
    part: SearchInputPart = SearchInputPart.All,
    /** Hanya [SearchInputPart.Field]: kolom sudah menempel di tepi atas (melebar ke kiri dan kanan, latar hampir pekat). */
    stuck: Boolean = false,
    /** Hanya [SearchInputPart.Field]: dipanggil saat kolom disentuh (tanpa menelan sentuhan), mis. untuk menggulir ke atas. */
    onFieldTap: () -> Unit = {},
    /** Baris filter hasil; null = belum ada pencarian, jadi tidak ditampilkan. */
    filters: (@Composable () -> Unit)? = null,
) {
    val c = MvTheme.colors
    val stuckTop by animateDpAsState(if (stuck) 12.dp else 0.dp, tween(MvTheme.motion.ms(220), easing = MvTheme.motion.standard), label = "searchFieldTop")
    // Menempel: melebar sama rata ke kiri dan kanan, tetap menyisakan jarak dari tepi layar.
    val stuckSide by animateDpAsState(if (stuck) 10.dp else gutter, tween(MvTheme.motion.ms(220), easing = MvTheme.motion.standard), label = "searchFieldSide")
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val label =
        if (loading) {
            stringResource(R.string.search_loading)
        } else {
            when (submitLabel(value, mode)) {
                SubmitLabel.LoadPlaylist -> stringResource(R.string.search_submit_playlist)
                SubmitLabel.LoadTrack -> stringResource(R.string.search_submit_track)
                SubmitLabel.SearchArtist -> stringResource(R.string.search_submit_artist)
                SubmitLabel.SearchPodcast -> stringResource(R.string.search_submit_podcast)
                SubmitLabel.SearchTrack -> stringResource(R.string.search_submit_song)
            }
        }
    val columnModifier =
        when (part) {
            SearchInputPart.Field ->
                Modifier
                    .fillMaxWidth()
                    .then(modifier)
                    .padding(start = stuckSide, end = stuckSide, top = stuckTop, bottom = 8.dp)
            else -> modifier.fillMaxWidth().padding(horizontal = gutter)
        }
    Column(columnModifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (part != SearchInputPart.Rest) Row(
            Modifier
                .fillMaxWidth()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        onFieldTap()
                    }
                }
                .heightIn(min = 48.dp)
                .mvSurface(MvSurfaceRole.Raised, MvTheme.shapes.control, solid = true)
                .padding(start = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MvIcon(MvIcons.Search, contentDescription = null, tint = c.inkMuted, size = MvTheme.dims.iconLarge)
            Box(Modifier.weight(1f)) {
                if (value.isEmpty()) {
                    BasicText(
                        text =
                            stringResource(
                                when (mode) {
                                    SearchMode.Artist -> R.string.search_hint_artist
                                    SearchMode.Podcast -> R.string.search_hint_podcast
                                    SearchMode.Track -> R.string.search_hint_track
                                },
                            ),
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
                    keyboardOptions =
                        KeyboardOptions(capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester).onFocusChanged { onFocusChange(it.isFocused) },
                )
            }
            // Satu anak tetap (tempel <-> hapus) supaya jarak Row tidak berubah; ikon bertukar dengan memudar.
            val swap = mvSwap()
            androidx.compose.animation.AnimatedContent(
                targetState = value.isEmpty(),
                transitionSpec = { swap },
                label = "search-trailing",
            ) { empty ->
                if (empty) {
                    MvIconButton(
                        icon = SearchIcons.Clipboard,
                        contentDescription = stringResource(R.string.search_paste),
                        onClick = { clipboard.getText()?.text?.let { if (it.isNotBlank()) onValueChange(it) } },
                    )
                } else {
                    MvIconButton(
                        icon = MvIcons.Close,
                        contentDescription = stringResource(R.string.search_clear),
                        onClick = { onValueChange("") },
                    )
                }
            }
        }
        if (part != SearchInputPart.Field) {
        MvButton(
            text = label,
            onClick = onSubmit,
            enabled = !loading,
            loading = loading,
            large = true,
            modifier = Modifier.fillMaxWidth(),
        )
        filters?.invoke()
        if (value.isEmpty() && history.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(top = 12.dp).mvIn(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MvSectionHeader(stringResource(R.string.search_history_title))
                MvChip(stringResource(R.string.search_history_clear), selected = false, onClick = onClearHistory)
            }
            LazyRow(modifier = Modifier.mvIn(1), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(history, contentType = { "SearchInput:items:203" }, key = { it }) { text ->
                    MvChip(text, selected = false, onClick = { onPickRecent(text) })
                }
            }
        }
        if (validationError != null) {
            BasicText(
                validationError,
                style = MvTheme.type.body.copy(color = c.danger),
                modifier = Modifier.mvIn().semantics { liveRegion = LiveRegionMode.Assertive },
            )
        }
        }
    }
}
