package com.musicverse.app.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LongState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.musicverse.app.playback.PlaybackHost
import com.musicverse.shared.domain.player.PlaybackStatus
import com.musicverse.shared.domain.player.UserAction
import kotlinx.coroutines.delay

/**
 * Yang dibutuhkan mini player global dari pemutar (satu lagu aktif). Nilai murni, tanpa tipe domain.
 *
 * [positionMs]/[durationMs] SENGAJA dibaca dari [LongState] saat diakses, bukan disalin ke field: posisi berubah tiap 250 ms,
 * dan bila ikut sebagai nilai (data class), seluruh akar aplikasi (shell, halaman, overlay) dikomposisi ulang 4x per detik
 * selama lagu diputar (gulir dan transisi halaman jadi patah-patah). Kini hanya komposable yang benar-benar menampilkan
 * posisi (seek bar mini/penuh/ambient) yang ikut berubah. `equals` mengabaikan posisi/durasi dengan alasan yang sama.
 */
@Stable
class ShellPlayerUi(
    val title: String,
    val artist: String,
    val isPlaying: Boolean,
    val isLoading: Boolean,
    private val positionState: LongState,
    private val durationState: LongState,
    val coverUrl: String?,
    /** `Paused`/`Ended`: gelembung menampilkan ikon putar di lubang piringan. */
    val isPaused: Boolean = false,
    /** `Error`: cincin progres gelembung berwarna bahaya. */
    val isError: Boolean = false,
    val audioFormatBadge: String? = null,
) {
    val positionMs: Long get() = positionState.longValue
    val durationMs: Long get() = durationState.longValue

    override fun equals(other: Any?): Boolean =
        other is ShellPlayerUi &&
            title == other.title &&
            artist == other.artist &&
            isPlaying == other.isPlaying &&
            isLoading == other.isLoading &&
            coverUrl == other.coverUrl &&
            isPaused == other.isPaused &&
            isError == other.isError &&
            audioFormatBadge == other.audioFormatBadge

    override fun hashCode(): Int {
        var h = title.hashCode()
        h = 31 * h + artist.hashCode()
        h = 31 * h + isPlaying.hashCode()
        h = 31 * h + isLoading.hashCode()
        h = 31 * h + (coverUrl?.hashCode() ?: 0)
        h = 31 * h + isPaused.hashCode()
        h = 31 * h + isError.hashCode()
        h = 31 * h + (audioFormatBadge?.hashCode() ?: 0)
        return h
    }
}

@Immutable
class ShellPlayerActions(
    val onPlayPause: () -> Unit,
    val onNext: () -> Unit,
    val onSeek: (Long) -> Unit,
    val onPrevious: () -> Unit = {},
    /** Tutup musik (kartu mini diseret ke bawah): pemutar dikosongkan, sesi dihapus (`UserAction.Stop`). */
    val onStop: () -> Unit = {},
)

/** Selang pembacaan posisi saat memutar. 250 ms cukup untuk seek bar tanpa memaksa komposisi ulang tiap frame. */
private const val POSITION_POLL_MS = 250L

/**
 * Menghubungkan [PlaybackHost] ke [ShellPlayerUi]. Snapshot (lagu/status) dari `StateFlow`; posisi dibaca dari
 * `MachineState` (bukan aliran) setiap [POSITION_POLL_MS] HANYA saat status aktif, dan sekali saat berhenti/jeda/ganti
 * lagu. `null` = tidak ada lagu, jadi mini player tidak tampil. Jangan membaca posisi di komposisi: itu bukan state.
 */
@Composable
fun rememberShellPlayer(host: PlaybackHost): Pair<ShellPlayerUi?, ShellPlayerActions> {
    val snapshot by host.snapshot.collectAsState()
    val playback = snapshot.state
    val track = playback.currentTrack
    val status = playback.status

    val positionState = remember { mutableLongStateOf(0L) }
    val durationState = remember { mutableLongStateOf(0L) }
    var positionMs by positionState
    var durationMs by durationState

    LaunchedEffect(track?.id, status) {
        while (true) {
            val machine = host.state
            positionMs = (machine.positionSeconds * 1000.0).toLong().coerceAtLeast(0L)
            durationMs = ((machine.durationSeconds ?: track?.durationSeconds?.toDouble() ?: 0.0) * 1000.0)
                .toLong().coerceAtLeast(0L)
            if (!status.isActive) break
            delay(POSITION_POLL_MS)
        }
    }

    val actions =
        remember(host) {
            ShellPlayerActions(
                onPlayPause = { host.dispatch(UserAction.TogglePlayPause) },
                // Arah geser sampul saat lagu berganti ([CoverSlide]): dipasang di sini supaya tombol mini player, pemutar penuh,
                // dan geser sampul semuanya searah. Sebelumnya (<= 3 dtk) benar-benar pindah lagu; sesudahnya hanya mengulang.
                onNext = {
                    com.musicverse.app.ui.player.CoverSlide.markNext()
                    host.dispatch(UserAction.Next)
                },
                onPrevious = {
                    if (positionState.longValue <= 3_000L) com.musicverse.app.ui.player.CoverSlide.markPrevious()
                    host.dispatch(UserAction.Previous)
                },
                onStop = { host.requestStop() },
                onSeek = { ms ->
                    positionMs = ms
                    host.dispatch(UserAction.Seek(ms / 1000.0))
                },
            )
        }

    val ui =
        track?.let {
            ShellPlayerUi(
                title = it.title,
                artist = it.artistText,
                isPlaying = status == PlaybackStatus.Playing || status == PlaybackStatus.Buffering,
                isLoading = status == PlaybackStatus.Resolving || status == PlaybackStatus.Loading,
                positionState = positionState,
                durationState = durationState,
                coverUrl = it.coverUrl,
                isPaused = status == PlaybackStatus.Paused || status == PlaybackStatus.Ended,
                isError = status == PlaybackStatus.Error,
                audioFormatBadge = playback.resolvedAudio?.let { com.musicverse.app.ui.player.audioFormatBadge(it.formatMime, it.bitrate) },
            )
        }
    return ui to actions
}
