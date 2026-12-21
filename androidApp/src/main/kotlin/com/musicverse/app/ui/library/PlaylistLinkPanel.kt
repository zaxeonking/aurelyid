package com.musicverse.app.ui.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvSheetAction
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.ui.settings.SettingsIcons
import com.musicverse.shared.sync.SyncProvider

@Composable
private fun providerName(provider: SyncProvider): String =
    stringResource(com.musicverse.app.ui.settings.providerNameRes(provider))

/**
 * Isi menu kartu playlist > "Tautkan ke Spotify/YouTube Music". Per layanan: belum masuk = tombol ke Pengaturan > Akun
 * & sinkron; sudah masuk dan belum tertaut = "Buat playlist baru" atau "Tautkan ke playlist yang ada"; sudah tertaut
 * = nama playlist remote dan "Lepas tautan" (hanya menghapus tautan, tidak menghapus playlist di mana pun).
 * Sinkron pertama berjalan otomatis saat tautan dibuat; sinkron berikutnya lewat "Sinkron sekarang" atau Worker.
 */
@Composable
internal fun PlaylistLinkPanel(
    links: PlaylistLinkModel,
    playlistId: String,
    onOpenAccounts: () -> Unit,
    onBack: () -> Unit,
) {
    LaunchedEffect(playlistId) { links.open(playlistId) }
    val ui by links.ui.collectAsState()
    val c = MvTheme.colors
    val picker = ui.picker
    // Satu flag `busy` untuk semua aksi: catat baris yang terakhir diketuk supaya titik memuat hanya di baris itu.
    var active by remember { mutableStateOf("") }

    Column(Modifier.fillMaxWidth()) {
        MvSheetAction(
            label = stringResource(R.string.plink_back),
            enabled = !ui.busy,
            onClick = { if (picker != null) links.cancelPick() else onBack() },
        )
        if (picker != null) {
            Caption(stringResource(R.string.plink_pick_title, providerName(picker.provider)))
            val refs = picker.refs
            when {
                refs == null -> Caption(stringResource(R.string.plink_loading))
                refs.isEmpty() -> Caption(stringResource(R.string.plink_pick_empty, providerName(picker.provider)))
                else ->
                    refs.forEach { ref ->
                        MvSheetAction(
                            label = ref.name,
                            hint = ref.trackCount?.let { stringResource(R.string.library_track_count, it) },
                            keepHint = true,
                            icon = SettingsIcons.RefreshCw,
                            enabled = !ui.busy,
                            loading = ui.busy && active == "link:${ref.id}",
                            onClick = {
                                active = "link:${ref.id}"
                                links.linkExisting(picker.provider, ref)
                            },
                        )
                    }
            }
        } else {
            if (ui.rows.any { it.link != null }) {
                MvSheetAction(
                    label = stringResource(R.string.plink_sync_now),
                    hint = stringResource(R.string.plink_sync_now_hint),
                    keepHint = true,
                    icon = SettingsIcons.RefreshCw,
                    enabled = !ui.busy,
                    loading = ui.busy && active == "sync",
                    onClick = {
                        active = "sync"
                        links.syncNow()
                    },
                )
            }
            ui.rows.forEach { row ->
                val name = providerName(row.provider)
                Caption(name)
                val link = row.link
                when {
                    link != null -> {
                        Caption(stringResource(R.string.plink_linked_to, link.remoteName))
                        MvSheetAction(
                            label = stringResource(R.string.plink_unlink),
                            hint = stringResource(R.string.plink_unlink_hint),
                            keepHint = true,
                            icon = MvIcons.Trash,
                            danger = true,
                            enabled = !ui.busy,
                            loading = ui.busy && active == "unlink:${row.provider}",
                            onClick = {
                                active = "unlink:${row.provider}"
                                links.unlink(row.provider)
                            },
                        )
                    }
                    !row.signedIn ->
                        MvSheetAction(
                            label = stringResource(R.string.plink_sign_in_first, name),
                            hint = stringResource(R.string.plink_sign_in_hint),
                            keepHint = true,
                            icon = SettingsIcons.RefreshCw,
                            onClick = onOpenAccounts,
                        )
                    else -> {
                        MvSheetAction(
                            label = stringResource(R.string.plink_create_new, name),
                            hint = stringResource(R.string.plink_create_new_hint),
                            keepHint = true,
                            icon = SettingsIcons.RefreshCw,
                            enabled = !ui.busy,
                            loading = ui.busy && active == "new:${row.provider}",
                            onClick = {
                                active = "new:${row.provider}"
                                links.exportNew(row.provider)
                            },
                        )
                        MvSheetAction(
                            label = stringResource(R.string.plink_link_existing, name),
                            hint = stringResource(R.string.plink_link_existing_hint),
                            keepHint = true,
                            icon = SettingsIcons.RefreshCw,
                            enabled = !ui.busy,
                            onClick = { links.startPick(row.provider) },
                        )
                    }
                }
            }
        }
        if (ui.busy && !(picker != null && picker.refs == null)) Caption(stringResource(R.string.plink_working))
        ui.message?.let { msg ->
            val error = msg !is PlaylistLinkMessage.Linked && msg !is PlaylistLinkMessage.Unlinked && msg !is PlaylistLinkMessage.Synced
            BasicText(
                text = linkMessageText(msg),
                style = MvTheme.type.caption.copy(color = if (error) c.danger else c.ink),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun Caption(text: String) {
    BasicText(
        text = text,
        style = MvTheme.type.caption.copy(color = MvTheme.colors.inkMuted),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    )
}

@Composable
private fun linkMessageText(message: PlaylistLinkMessage): String =
    when (message) {
        is PlaylistLinkMessage.Linked -> {
            val base =
                stringResource(
                    R.string.plink_msg_linked,
                    providerName(message.provider),
                    message.report.addedToLocal,
                    message.report.addedToRemote,
                )
            val head =
                if (message.report.unmatched > 0) {
                    base + " " + stringResource(R.string.plink_msg_unmatched, message.report.unmatched, providerName(message.provider))
                } else {
                    base
                }
            withSkipDetail(head, skipSummary(message.report.skipped, message.provider))
        }
        is PlaylistLinkMessage.Unlinked -> stringResource(R.string.plink_msg_unlinked, providerName(message.provider))
        is PlaylistLinkMessage.Synced -> {
            val head =
                if (message.report.addedToRemote == 0 && message.report.addedToLocal == 0) {
                    stringResource(R.string.plink_msg_uptodate)
                } else {
                    stringResource(R.string.plink_msg_synced, message.report.addedToRemote, message.report.addedToLocal)
                }
            // Beberapa layanan sekaligus: nama layanan tidak diketahui per lagu, jadi pakai kata umum.
            withSkipDetail(head, skipSummary(message.report.skipped, null))
        }
        is PlaylistLinkMessage.NeedsLogin -> stringResource(R.string.plink_msg_needs_login, providerName(message.provider))
        PlaylistLinkMessage.AlreadyLinked -> stringResource(R.string.plink_msg_already)
        PlaylistLinkMessage.Network -> stringResource(R.string.plink_msg_network)
        is PlaylistLinkMessage.Failed ->
            message.detail?.let { stringResource(R.string.plink_msg_failed_detail, stringResource(R.string.plink_msg_failed), it) }
                ?: stringResource(R.string.plink_msg_failed)
    }
