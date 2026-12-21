package com.musicverse.app.ui.downloads

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvPlayingBars
import com.musicverse.app.designsystem.MvSpinner
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.shared.domain.player.PlaybackStatus
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.home.RowActivity
import com.musicverse.shared.home.rowActivityOf
import com.musicverse.shared.search.makeSongMatcher
import com.musicverse.shared.search.songRef

/**
 * Lagu yang sedang diputar, untuk menandai barisnya di layar Unduhan (sama dengan Playlist saya): judul beraksen, bar
 * equalizer di atas sampul, tombol putar berubah jadi jeda. [toggle] = jeda/lanjut. Pencocokan lewat `makeSongMatcher`,
 * jadi lagu yang sama tetap terbaca walau diputar dari layar lain (id/tautan/judul+artis).
 */
class DownloadsNowPlaying(
    val track: Track?,
    val status: PlaybackStatus,
    val toggle: () -> Unit,
) {
    val activity: RowActivity = rowActivityOf(status)

    /** Pencocok untuk satu daftar baris; false untuk semua bila tidak ada lagu aktif. */
    fun matcher(list: List<Track>): (Track) -> Boolean {
        val match = makeSongMatcher(list.map { it.songRef() }, track?.songRef())
        return { t -> activity != RowActivity.None && match(t.songRef()) }
    }

    /** Sedang memutar/jeda/memuat: ketuk baris atau tombol putar = jeda/lanjut, bukan memutar ulang dari awal. */
    val isLive: Boolean get() = activity == RowActivity.Playing || activity == RowActivity.Paused || activity == RowActivity.Loading

    companion object {
        val None = DownloadsNowPlaying(null, PlaybackStatus.Idle) {}
    }
}

/** Lapisan gelap + bar equalizer/spinner di atas sampul baris yang sedang diputar. */
@Composable
internal fun NowPlayingCoverOverlay(
    activity: RowActivity,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier.clip(MvTheme.shapes.thumb).background(Color.Black.copy(alpha = 0.4f)),
        contentAlignment = Alignment.Center,
    ) {
        when (activity) {
            RowActivity.Playing, RowActivity.Paused -> MvPlayingBars(playing = activity == RowActivity.Playing, color = Color.White)
            RowActivity.Loading -> MvSpinner(color = Color.White, size = 20.dp)
            else -> MvIcon(MvIcons.Play, contentDescription = null, tint = Color.White, size = 20.dp)
        }
    }
}
