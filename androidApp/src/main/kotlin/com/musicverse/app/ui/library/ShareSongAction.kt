package com.musicverse.app.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvSheetAction
import com.musicverse.shared.domain.track.Track

/**
 * Entri "Bagikan tautan lagu" untuk menu lagu mana pun (Cari, Playlist saya, Beranda/Riwayat/Rekap lewat menu umum).
 * Membuka sheet bagikan yang sama dengan playlist, berisi satu lagu ([ShareLinkModel.openSong]). Lagu berkas perangkat
 * (`local:`) tidak punya apa-apa yang bisa dibuka orang lain, jadi entrinya abu-abu.
 */
@Composable
internal fun ShareSongAction(
    track: Track,
    share: (Track) -> Unit,
    dismiss: () -> Unit,
) {
    val shareable = track.externalUrl?.startsWith("local:") != true
    MvSheetAction(
        label = stringResource(R.string.menu_share_song),
        hint = stringResource(if (shareable) R.string.menu_share_song_hint else R.string.menu_share_song_local),
        icon = ShareLinkIcons.Link,
        enabled = shareable,
        onClick = {
            dismiss()
            share(track)
        },
    )
}
