package com.musicverse.app.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.musicverse.app.R
import com.musicverse.shared.sync.SkipReason
import com.musicverse.shared.sync.SkippedTrack
import com.musicverse.shared.sync.SyncProvider
import com.musicverse.shared.sync.groupedByReason

/** Maks. judul yang disebut per alasan; sisanya diringkas "dan N lainnya". */
private const val NAMES_PER_REASON = 3

/**
 * Rincian lagu yang dilewati beserta ALASANNYA, satu baris per alasan:
 * `• Tidak ada hasil di Apple Music (2): Judul – Artis; Judul – Artis`. Null bila tidak ada yang perlu ditampilkan.
 *
 * [provider] = layanan yang disinkron (nama dipakai di alasan "tidak ketemu di ..."); null = beberapa layanan sekaligus,
 * dipakai kata umum "layanan". [hide] = alasan yang normal pada konteksnya dan tidak perlu disebut (mis. "sudah ada"
 * pada sinkron ulang yang hasilnya "sudah yang terbaru").
 */
@Composable
internal fun skipSummary(
    skipped: List<SkippedTrack>,
    provider: SyncProvider?,
    hide: Set<SkipReason> = emptySet(),
): String? {
    val shown = skipped.filter { it.reason !in hide }
    if (shown.isEmpty()) return null
    val service =
        if (provider != null) {
            stringResource(com.musicverse.app.ui.settings.providerNameRes(provider))
        } else {
            stringResource(R.string.skip_service_generic)
        }
    val lines = ArrayList<String>()
    lines += stringResource(R.string.skip_header, shown.size)
    for ((reason, items) in shown.groupedByReason()) {
        val label = stringResource(reasonRes(reason), service)
        val names = items.filter { it.title.isNotBlank() }
        if (names.isEmpty()) {
            lines += stringResource(R.string.skip_line_plain, label, items.size)
        } else {
            val sample = names.take(NAMES_PER_REASON).joinToString("; ") { if (it.artist.isBlank()) it.title else "${it.title} – ${it.artist}" }
            val rest = items.size - NAMES_PER_REASON.coerceAtMost(names.size)
            val tail = if (rest > 0) "$sample; ${stringResource(R.string.skip_more, rest)}" else sample
            lines += stringResource(R.string.skip_line, label, items.size, tail)
        }
    }
    return lines.joinToString("\n")
}

private fun reasonRes(reason: SkipReason): Int =
    when (reason) {
        SkipReason.PlaylistFull -> R.string.skip_reason_full
        SkipReason.SearchFailed -> R.string.skip_reason_search_failed
        SkipReason.NoSearchResult -> R.string.skip_reason_no_result
        SkipReason.LowMatch -> R.string.skip_reason_low_match
        SkipReason.RemovedHere -> R.string.skip_reason_removed_here
        SkipReason.RemovedThere -> R.string.skip_reason_removed_there
        SkipReason.DuplicateInList -> R.string.skip_reason_duplicate
        SkipReason.AlreadyInPlaylist -> R.string.skip_reason_already
        SkipReason.NoTitle -> R.string.skip_reason_no_title
        SkipReason.Unreadable -> R.string.skip_reason_unreadable
    }

/** Gabungkan pesan utama dengan rincian lewatan (bila ada) menjadi satu teks bertingkat. */
internal fun withSkipDetail(
    message: String,
    detail: String?,
): String = if (detail == null) message else message + "\n" + detail
