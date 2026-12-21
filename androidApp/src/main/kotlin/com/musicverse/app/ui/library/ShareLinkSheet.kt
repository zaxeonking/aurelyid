package com.musicverse.app.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvCoverArt
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvSpinner
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvClickable
import com.musicverse.app.designsystem.mvPressScale
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.ui.image.CoverImage

/**
 * Isi sheet "Bagikan tautan" (menu kartu playlist dan menu ⋯ halaman playlist). Tiga fase dalam satu bentuk:
 *  1. Pratinjau: kipas tiga sampul + judul, catatan (lagu perangkat tak ikut / terpotong), tombol "Buat tautan".
 *  2. Membuat: pemutar kecil, tombol dikunci.
 *  3. Aktif: kapsul tautan + Salin, tiga tombol bulat (Kirim, WhatsApp, Pesan).
 * Tidak ada tombol "Matikan tautan": tautan hidup selama playlistnya ada (hapus playlist = data bagikannya ikut
 * terhapus di database) dan kedaluwarsa sendiri setelah 30 hari.
 * Sengaja BUKAN kartu miring di atas kertas: pratinjaunya tegak dan berwarna aksen tema.
 */
@Composable
fun ShareLinkSheet(
    model: ShareLinkModel,
    onClose: () -> Unit,
) {
    val ui by model.ui.collectAsState()
    val context = LocalContext.current
    val c = MvTheme.colors

    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SharePosterPreview(ui) {
            CoverFan(
                title = ui.title,
                count = ui.trackCount,
                covers = ui.covers,
                live = ui.phase == SharePhase.Ready,
                subtitle = ui.subtitle,
                single = ui.song,
            )
        }
        val prepared = ui.prepared
        val link = ui.link
        when {
            prepared == null ->
                Note(stringResource(if (ui.song) R.string.sharelink_song_local else R.string.sharelink_empty), danger = false)

            ui.phase == SharePhase.Ready && link != null -> {
                val message =
                    if (ui.song && !ui.subtitle.isNullOrBlank()) {
                        context.getString(R.string.sharelink_song_message, ui.title, ui.subtitle, link.webUrl)
                    } else {
                        context.getString(R.string.sharelink_message, ui.title, link.webUrl)
                    }
                LinkChip(
                    display = link.webUrl.removePrefix("https://"),
                    onCopy = { copyLink(context, link.webUrl) },
                )
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    ActionTile(stringResource(R.string.sharelink_whatsapp), ShareLinkIcons.WhatsApp) { sendLinkWhatsApp(context, message) }
                    ActionTile(stringResource(R.string.sharelink_telegram), ShareLinkIcons.Telegram) { sendLinkTelegram(context, message) }
                    ActionTile(stringResource(R.string.sharelink_discord), ShareLinkIcons.Discord) { sendLinkDiscord(context, message) }
                    ActionTile(stringResource(R.string.sharelink_messenger), ShareLinkIcons.Messenger) { sendLinkMessenger(context, message) }
                    ActionTile(stringResource(R.string.sharelink_gmail), ShareLinkIcons.Gmail) { sendLinkGmail(context, message) }
                    ActionTile(stringResource(R.string.sharelink_sms), ShareLinkIcons.Mail) { sendLinkSms(context, message) }
                    ActionTile(stringResource(R.string.sharelink_send), ShareLinkIcons.Send) { sendLinkText(context, message) }
                }
                if (ui.gone) Note(stringResource(R.string.sharelink_regenerated), danger = false)
                ui.error?.let { Note(errorText(it, ui.accountMode), danger = true) }
                if (ui.confirmRevoke) {
                    Note(stringResource(R.string.sharelink_revoke_confirm), danger = false)
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MvButton(
                            text = stringResource(R.string.plmenu_cancel),
                            onClick = model::cancelRevoke,
                            variant = MvButtonVariant.Secondary,
                            modifier = Modifier.weight(1f),
                        )
                        MvButton(
                            text = stringResource(R.string.sharelink_revoke_yes),
                            onClick = model::revoke,
                            variant = MvButtonVariant.Danger,
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else {
                    MvButton(
                        text = stringResource(R.string.sharelink_revoke),
                        onClick = model::askRevoke,
                        variant = MvButtonVariant.Danger,
                        loading = ui.revoking,
                        enabled = !ui.revoking,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    )
                }
            }

            else -> {
                if (ui.revoked) Note(stringResource(R.string.sharelink_revoke_done), danger = false)
                if (prepared.skippedLocal > 0) Note(stringResource(R.string.sharelink_skipped_local, prepared.skippedLocal), danger = false)
                if (prepared.truncated) Note(stringResource(R.string.sharelink_truncated, prepared.playlist.tracks.size), danger = false)
                if (ui.gone) Note(stringResource(R.string.sharelink_gone), danger = false)
                ui.error?.let { Note(errorText(it, ui.accountMode), danger = true) }
                Note(
                    stringResource(
                        when {
                            ui.accountMode && ui.song -> R.string.sharelink_song_note_account
                            ui.accountMode -> R.string.sharelink_note_account
                            ui.song -> R.string.sharelink_song_note
                            else -> R.string.sharelink_note
                        },
                    ),
                    danger = false,
                )
                if (ui.phase == SharePhase.Creating || ui.phase == SharePhase.Updating) {
                    Row(
                        Modifier.fillMaxWidth().height(48.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MvSpinner(color = c.accent, size = 20.dp)
                        BasicText(
                            stringResource(if (ui.phase == SharePhase.Updating) R.string.sharelink_updating else R.string.sharelink_creating),
                            style = MvTheme.type.bodyMedium.copy(color = c.inkMuted),
                            modifier = Modifier.padding(start = 12.dp),
                        )
                    }
                } else {
                    MvButton(
                        text = stringResource(if (ui.error != null) R.string.sharelink_retry else R.string.sharelink_create),
                        onClick = model::create,
                        large = true,
                        leadingIcon = ShareLinkIcons.Link,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    )
                }
            }
        }
        MvButton(
            text = stringResource(R.string.plmenu_cancel),
            onClick = onClose,
            variant = MvButtonVariant.Secondary,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        )
    }
}

@Composable
private fun errorText(
    error: ShareLinkError,
    accountMode: Boolean,
): String =
    stringResource(
        when (error) {
            ShareLinkError.RateLimited -> R.string.sharelink_err_rate
            ShareLinkError.TooLarge -> R.string.sharelink_err_large
            ShareLinkError.Busy -> R.string.sharelink_err_busy
            ShareLinkError.Unsupported -> R.string.sharelink_err_unsupported
            ShareLinkError.Offline -> R.string.sharelink_err_offline
            ShareLinkError.Timeout -> R.string.sharelink_err_timeout
            ShareLinkError.ServerNotReady -> R.string.sharelink_err_not_ready
            ShareLinkError.KeyRejected -> if (accountMode) R.string.sharelink_err_rules else R.string.sharelink_err_key
            ShareLinkError.ServerDown -> R.string.sharelink_err_down
            ShareLinkError.Generic -> R.string.sharelink_err_generic
        },
    )

@Composable
private fun Note(
    text: String,
    danger: Boolean,
) {
    val c = MvTheme.colors
    BasicText(
        text = text,
        style = MvTheme.type.caption.copy(color = if (danger) c.danger else c.inkMuted),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    )
}

/**
 * Pratinjau: tiga sampul bertumpuk seperti sleeve piringan (kiri dan kanan sedikit miring, depan tegak) di atas
 * gradien aksen tema, judul dan jumlah lagu di bawahnya. Sampul kosong memakai gradien cadangan aplikasi.
 */
@Composable
internal fun CoverFan(
    title: String,
    count: Int,
    covers: List<String>,
    live: Boolean,
    /** Pengganti jumlah lagu di baris kecil (artis untuk lagu tunggal). */
    subtitle: String? = null,
    /** Lagu tunggal: hanya satu sampul tegak di tengah (tanpa dua sampul samping). */
    single: Boolean = false,
) {
    val c = MvTheme.colors
    val shape = MvTheme.shapes.card
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(c.accent, c.accentDeep)))
            .padding(top = 22.dp, bottom = 16.dp, start = 16.dp, end = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().height(132.dp), contentAlignment = Alignment.Center) {
            if (!single) {
                Sleeve(covers.getOrNull(1), "$title-b", rotation = -9f, dx = (-64).dp, size = 104.dp)
                Sleeve(covers.getOrNull(2), "$title-c", rotation = 9f, dx = 64.dp, size = 104.dp)
            }
            Sleeve(covers.getOrNull(0), title, rotation = 0f, dx = 0.dp, size = 124.dp)
        }
        BasicText(
            text = title,
            style = MvTheme.type.cardTitle.copy(color = c.onAccent, textAlign = TextAlign.Center),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
        )
        Row(
            Modifier.padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (live) Box(Modifier.size(8.dp).clip(CircleShape).background(c.onAccent))
            val line = subtitle ?: stringResource(R.string.library_track_count, count)
            BasicText(
                text = if (live) stringResource(R.string.sharelink_live) + "  " + line else line,
                style = MvTheme.type.caption.copy(color = c.onAccent.copy(alpha = 0.85f)),
            )
        }
    }
}

@Composable
private fun Sleeve(
    url: String?,
    seed: String,
    rotation: Float,
    dx: Dp,
    size: Dp,
) {
    Box(
        Modifier
            .offset(x = dx)
            .graphicsLayer {
                rotationZ = rotation
                shadowElevation = 14.dp.toPx()
                shape = RoundedCornerShape(14.dp)
                clip = true
            },
    ) {
        MvCoverArt(size = size, shape = RoundedCornerShape(14.dp)) { CoverImage(url, seed) }
    }
}

/** Kapsul tautan: ikon, alamat (terpotong di tengah layar sempit), dan tombol Salin. */
@Composable
private fun LinkChip(
    display: String,
    onCopy: () -> Unit,
) {
    val c = MvTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(MvTheme.shapes.control)
            .mvSurface(MvSurfaceRole.Raised, MvTheme.shapes.control)
            .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MvIcon(ShareLinkIcons.Link, contentDescription = null, tint = c.inkMuted, size = MvTheme.dims.icon)
        BasicText(
            text = display,
            style = MvTheme.type.body.copy(color = c.ink),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        MvButton(
            text = stringResource(R.string.sharelink_copy),
            onClick = onCopy,
            minHeight = 36.dp,
            horizontalPadding = 16.dp,
        )
    }
}

/** Tombol bulat 56 dp dengan label di bawahnya. */
@Composable
private fun ActionTile(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    val c = MvTheme.colors
    val source = remember { MutableInteractionSource() }
    Column(
        Modifier
            .mvPressScale(source, pressedScale = 0.94f)
            .clip(MvTheme.shapes.rowLarge)
            .mvClickable(source, true, onClick)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier.size(MvTheme.dims.roundActionPrimary).clip(CircleShape).mvSurface(MvSurfaceRole.Raised, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            MvIcon(icon, contentDescription = null, tint = c.ink, size = MvTheme.dims.iconLarge)
        }
        BasicText(label, style = MvTheme.type.caption.copy(color = c.inkMuted), maxLines = 1)
    }
}
