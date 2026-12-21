package com.musicverse.app.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvSectionHeader
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvItem
import com.musicverse.shared.domain.lyrics.LyricHit
import com.musicverse.shared.domain.track.formatDuration

/**
 * "Dari lirik": lagu yang potongan liriknya cocok dengan kata kunci (fitur baru). Hanya mencari lirik yang pernah
 * dibuka di perangkat ini atau sudah diisi otomatis saat mengisi daya. Ketuk = putar lagunya, mulai sedikit sebelum
 * baris yang cocok (lirik bertanda waktu); lirik biasa tanpa waktu = putar dari awal. Kosong = tidak ada bagian sama sekali.
 */
fun LazyListScope.lyricHitItems(
    hits: List<LyricHit>,
    env: SearchEnv,
) {
    if (hits.isEmpty()) return
    item(key = "lyric-hits-header") {
        androidx.compose.foundation.layout.Box(mvItem().padding(horizontal = env.gutter)) {
            MvSectionHeader(stringResource(R.string.lyric_search_title), subtitle = stringResource(R.string.lyric_search_subtitle))
        }
    }
    hits.forEachIndexed { i, hit ->
        item(key = "lyric-hit-${hit.track.id.value}-$i") {
            androidx.compose.foundation.layout.Box(mvItem()) { LyricHitRow(hit, env.gutter) { playLyricHit(hit, env) } }
        }
    }
}

private fun playLyricHit(
    hit: LyricHit,
    env: SearchEnv,
) {
    val at = hit.atSeconds
    if (at == null) env.playTracks(listOf(hit.track), 0) else env.playTrackAt(hit.track, at)
}

@Composable
private fun LyricHitRow(
    hit: LyricHit,
    gutter: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
) {
    val c = MvTheme.colors
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = gutter, vertical = 10.dp)) {
        BasicText(hit.track.title, style = MvTheme.type.bodyMedium.copy(color = c.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
        BasicText(hit.track.artistText, style = MvTheme.type.caption.copy(color = c.inkMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
        val at = hit.atSeconds?.let { " · " + formatDuration(it) }.orEmpty()
        BasicText("“${hit.line}”$at", style = MvTheme.type.caption.copy(color = c.inkMuted), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
