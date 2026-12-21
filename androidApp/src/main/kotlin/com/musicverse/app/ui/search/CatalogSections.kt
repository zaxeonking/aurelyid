package com.musicverse.app.ui.search

import com.musicverse.app.designsystem.MvChip
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvCoverArt
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.ui.image.CoverImage
import com.musicverse.shared.search.CatalogItem
import com.musicverse.shared.search.CatalogKind

enum class ResultFilter(val label: Int, val kind: CatalogKind? = null) {
    All(R.string.search_filter_all),
    Music(R.string.search_filter_music),
    Video(R.string.search_filter_video, CatalogKind.Video),
    Album(R.string.search_filter_album, CatalogKind.Album),
    Artist(R.string.search_filter_artist, CatalogKind.Artist),

    /** Tanpa [kind]: bukan bagian katalog, mengetuknya pindah ke mode Podcast (lihat [catalogChips]). */
    Podcast(R.string.search_filter_podcast),
}

class CatalogState {
    var filter by mutableStateOf(ResultFilter.All)

    /** Belum ada entri = masih memuat. */
    val results = mutableStateMapOf<CatalogKind, List<CatalogItem>>()
}

/** [query] null = hasil yang tampil bukan pencarian judul (mis. tautan), jadi tanpa chip. */
@Composable
fun rememberCatalog(model: SearchModel, query: String?): CatalogState {
    val state = remember(query) { CatalogState() }
    CatalogKind.entries.forEach { kind ->
        val wanted = state.filter == ResultFilter.All || state.filter.kind == kind
        LaunchedEffect(state, kind, wanted) {
            if (query != null && wanted && state.results[kind].isNullOrEmpty()) state.results[kind] = model.catalog(query, kind)
        }
    }
    return state
}

@Composable
fun CatalogChips(selected: ResultFilter, onSelect: (ResultFilter) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ResultFilter.entries.forEach { filter ->
            MvChip(stringResource(filter.label), selected = filter == selected, onClick = { onSelect(filter) })
        }
    }
}

/** Di "Semua": tiga teratas per bagian. Di chip Video/Album/Artis: semua hasil bagian itu. */
fun LazyListScope.catalogSections(
    state: CatalogState,
    gutter: androidx.compose.ui.unit.Dp,
    onOpen: (CatalogKind, CatalogItem) -> Unit,
) {
    ResultFilter.entries.forEach { section ->
        val kind = section.kind ?: return@forEach
        val all = state.filter == ResultFilter.All
        if (!all && state.filter != section) return@forEach
        val found = state.results[kind]
        if (all && found.isNullOrEmpty()) return@forEach
        item(key = "catalog-title-$kind") {
            val text = when {
                found == null -> R.string.search_filter_loading
                found.isEmpty() -> R.string.search_filter_empty
                else -> section.label
            }
            BasicText(
                stringResource(text),
                style = MvTheme.type.bodyMedium.copy(color = MvTheme.colors.ink),
                modifier = Modifier.padding(horizontal = gutter).padding(top = 16.dp, bottom = 4.dp),
            )
        }
        items(found.orEmpty().take(if (all) 3 else 20), key = { "catalog-$kind-${it.id}" }) { item ->
            Row(
                Modifier.fillMaxWidth().clickable { onOpen(kind, item) }.padding(horizontal = gutter, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MvCoverArt(size = 48.dp, round = kind == CatalogKind.Artist) { CoverImage(item.cover, item.id) }
                Column(Modifier.weight(1f)) {
                    BasicText(item.title, style = MvTheme.type.bodyMedium.copy(color = MvTheme.colors.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    BasicText(item.subtitle, style = MvTheme.type.caption.copy(color = MvTheme.colors.inkMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
