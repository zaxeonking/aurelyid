package com.musicverse.app.ui.recap

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvCoverArt
import com.musicverse.app.designsystem.MvSectionHeader
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.MvTrackRow
import com.musicverse.app.ui.image.CoverImage
import com.musicverse.shared.domain.player.sleep.SleepStats
import com.musicverse.shared.domain.player.sleep.formatClockMinute
import com.musicverse.shared.history.DiscoverySaveResult
import com.musicverse.shared.history.TopTrack
import kotlinx.coroutines.launch

/**
 * "Baru kutemukan bulan ini": lagu yang pertama kali diputar sejak awal bulan (tidak tergantung rentang yang dipilih
 * di Rekap). Putar semua, atau simpan jadi playlist bernama bulan itu; menyimpan lagi di bulan yang sama hanya
 * menambah lagu yang belum ada.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NewDiscoveriesCard(
    discoveries: List<TopTrack>,
    monthLabel: String,
    actions: RecapActions,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<DiscoverySaveResult?>(null) }
    var saving by remember { mutableStateOf(false) }
    val playlistName = stringResource(R.string.recap_discover_playlist_name, monthLabel)
    val tracks = remember(discoveries) { discoveries.map { it.track } }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MvSectionHeader(stringResource(R.string.recap_discover_title))
        RecapCard {
            BasicText(
                stringResource(R.string.recap_discover_body, discoveries.size, monthLabel),
                style = MvTheme.type.caption.copy(color = c.inkMuted),
            )
            discoveries.take(3).forEach { d ->
                MvTrackRow(
                    title = d.track.title,
                    artist = d.track.artistText,
                    onClick = { actions.playTracks(tracks, tracks.indexOf(d.track).coerceAtLeast(0)) },
                    cover = {
                        MvCoverArt(size = MvTheme.dims.coverRow) {
                            CoverImage(d.track.coverUrl, d.track.id.value, title = d.track.title, artist = d.track.artistText)
                        }
                    },
                )
            }
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MvButton(text = stringResource(R.string.recap_discover_play), onClick = { actions.playTracks(tracks, 0) })
                MvButton(
                    text = stringResource(R.string.recap_discover_save),
                    onClick = {
                        if (!saving) {
                            saving = true
                            scope.launch {
                                status = actions.saveDiscoveries(playlistName, tracks)
                                saving = false
                            }
                        }
                    },
                    variant = MvButtonVariant.Secondary,
                    loading = saving,
                )
            }
            val line =
                when (val s = status) {
                    is DiscoverySaveResult.Created -> stringResource(R.string.recap_discover_created, s.count)
                    is DiscoverySaveResult.Updated -> stringResource(R.string.recap_discover_updated, s.added)
                    DiscoverySaveResult.UpToDate -> stringResource(R.string.recap_discover_uptodate)
                    DiscoverySaveResult.Failed -> stringResource(R.string.recap_discover_failed)
                    null -> null
                }
            if (line != null) BasicText(line, style = MvTheme.type.caption.copy(color = c.accent))
        }
    }
}

/**
 * Pelacak jam tidur: jam tidur biasa (median saat sleep timer habis pada malam hari), rentangnya, rata-rata timer,
 * dan lagu yang paling sering menemani. Hanya muncul setelah beberapa malam tercatat.
 */
@Composable
internal fun SleepTrackerCard(
    stats: SleepStats,
    actions: RecapActions,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MvSectionHeader(stringResource(R.string.recap_sleep_title))
        RecapCard {
            BasicText(
                stringResource(R.string.recap_sleep_typical, formatClockMinute(stats.typicalMinute)),
                style = MvTheme.type.bodyMedium.copy(color = c.ink),
            )
            BasicText(
                stringResource(
                    R.string.recap_sleep_range,
                    formatClockMinute(stats.earlyMinute),
                    formatClockMinute(stats.lateMinute),
                    stats.nights,
                ),
                style = MvTheme.type.caption.copy(color = c.inkMuted),
            )
            stats.avgTimerMinutes?.let {
                BasicText(stringResource(R.string.recap_sleep_timer_avg, it), style = MvTheme.type.caption.copy(color = c.inkMuted))
            }
            if (stats.companions.isNotEmpty()) {
                BasicText(stringResource(R.string.recap_sleep_companions), style = MvTheme.type.bodyMedium.copy(color = c.ink))
                stats.companions.forEach { comp ->
                    MvTrackRow(
                        title = comp.track.title,
                        artist = comp.track.artistText,
                        onClick = { actions.playTracks(listOf(comp.track), 0) },
                        cover = {
                            MvCoverArt(size = MvTheme.dims.coverRow) {
                                CoverImage(comp.track.coverUrl, comp.track.id.value, title = comp.track.title, artist = comp.track.artistText)
                            }
                        },
                        trailing = {
                            BasicText(stringResource(R.string.recap_sleep_times, comp.count), style = MvTheme.type.caption.copy(color = c.inkMuted))
                        },
                    )
                }
            }
            BasicText(stringResource(R.string.recap_sleep_note), style = MvTheme.type.caption.copy(color = c.inkMuted))
        }
    }
}
