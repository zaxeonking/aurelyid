package com.musicverse.app.ui.together

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.musicverse.app.R
import com.musicverse.shared.together.TogetherRequestStatus
import com.musicverse.shared.together.TogetherSongRequest
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.LocalMvBackdrop
import com.musicverse.app.designsystem.MvPopupButton
import com.musicverse.app.designsystem.MvSettingSwitchRow
import com.musicverse.app.designsystem.MvSheetAction
import com.musicverse.app.designsystem.mvPopIn
import com.musicverse.app.designsystem.mvPopupSurface
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.shell.ShellIcons
import com.musicverse.app.together.TogetherModel
import com.musicverse.app.ui.player.PlayerIcons
import com.musicverse.shared.together.TOGETHER_ROOM_CODE_LENGTH
import com.musicverse.shared.together.TogetherController
import com.musicverse.shared.together.TogetherRole
import com.musicverse.shared.together.TogetherStatus
import com.musicverse.shared.together.TogetherSuggestion
import com.musicverse.shared.together.normalizeRoomCode

/*
 * Potongan bersama untuk halaman Dengar bareng (`TogetherScreen`): kontrol host, pesan, papan klip, toast.
 * Lembar lama (dan banner di pemutar penuh) sudah dihapus; semua tampilan kini di halaman. Belum dikompilasi.
 */

/** Kode tampil "ABC DEF" (dua kelompok); [normalizeRoomCode] menerima bentuk ini kembali. */
internal fun displayRoomCode(code: String): String {
    val up = code.uppercase()
    return if (up.length == TOGETHER_ROOM_CODE_LENGTH) up.substring(0, 3) + " " + up.substring(3) else up
}

/** Tahap E, host: saklar persetujuan, permintaan gabung, dan saran lagu dari tamu. */
@Composable
internal fun HostControls(
    model: TogetherModel,
    s: TogetherStatus.InRoom,
    suggestions: List<TogetherSuggestion>,
    requests: List<TogetherSongRequest> = emptyList(),
    autoSuggest: Boolean = false,
) {
    if (s.requests.isNotEmpty()) {
        SectionLabel(stringResource(R.string.together_requests, s.requests.size))
        s.requests.forEach { r ->
            DecisionRow(
                title = r.name,
                subtitle = null,
                acceptLabel = stringResource(R.string.together_accept),
                denyLabel = stringResource(R.string.together_deny),
                onAccept = { model.decide(r.id, true) },
                onDeny = { model.decide(r.id, false) },
            )
        }
    }
    // Permintaan lagu tamu. Auto-terima NYALA: hanya daftar (siapa meminta apa). MATI: yang menunggu persetujuan (Terima/Tolak)
    // lalu yang sudah diterima.
    val live = requests.filter { it.status != TogetherRequestStatus.Denied }
    if (autoSuggest) {
        SectionLabel(stringResource(R.string.together_songreq_title, live.size))
        if (live.isEmpty()) EmptyHint(stringResource(R.string.together_songreq_empty))
        live.asReversed().forEach { r -> SongRequestInfoRow(r.suggestion, accepted = r.status == TogetherRequestStatus.Accepted) }
    } else {
        val waiting = requests.filter { it.status == TogetherRequestStatus.Pending }
        val accepted = requests.filter { it.status == TogetherRequestStatus.Accepted }
        SectionLabel(stringResource(R.string.together_songreq_waiting, waiting.size))
        if (waiting.isEmpty()) EmptyHint(stringResource(R.string.together_songreq_empty))
        waiting.forEach { r ->
            val sg = r.suggestion
            DecisionRow(
                title = songRequestTitle(sg),
                subtitle = songRequestSubtitle(sg),
                acceptLabel = stringResource(R.string.together_add),
                denyLabel = stringResource(R.string.together_deny),
                onAccept = { model.answerSuggestion(sg.sid, true) },
                onDeny = { model.answerSuggestion(sg.sid, false) },
            )
        }
        if (accepted.isNotEmpty()) {
            SectionLabel(stringResource(R.string.together_songreq_accepted, accepted.size))
            accepted.asReversed().forEach { r -> SongRequestInfoRow(r.suggestion, accepted = true) }
        }
    }
}

/** Popup pengaturan room (host): saklar persetujuan orang baru; perubahan langsung berlaku. */
@Composable
private fun HostSettingsDialog(
    model: TogetherModel,
    s: TogetherStatus.InRoom,
    onDismiss: () -> Unit,
) {
    val c = MvTheme.colors
    Dialog(onDismissRequest = onDismiss) {
        CompositionLocalProvider(LocalMvBackdrop provides null) {
            Column(
                Modifier
                    .mvPopIn()
                    .fillMaxWidth()
                    .clip(MvTheme.shapes.surface)
                    .mvPopupSurface(MvTheme.shapes.surface)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PopupBackBar(onDismiss)
                BasicText(
                    stringResource(R.string.together_room_settings),
                    style = MvTheme.type.emptyTitle.copy(color = c.ink),
                    modifier = Modifier.semantics { heading() },
                )
                val autoJoin by model.autoApproveJoin.collectAsState()
                val autoSuggest by model.autoApproveSuggestions.collectAsState()
                MvSettingSwitchRow(
                    checked = autoJoin,
                    onCheckedChange = { model.setAutoApproveJoin(it) },
                    icon = PlayerIcons.Users,
                    label = stringResource(R.string.together_auto_join_label),
                    hint = stringResource(R.string.together_auto_join_hint),
                )
                // Tahap F: hanya host yang terverifikasi akun (centang) yang bisa menyalakan; server menolak selain itu.
                val hostIsAccount = s.members.firstOrNull { it.id == s.you }?.acct == true
                if (hostIsAccount || s.accountsOnly) {
                    MvSettingSwitchRow(
                        checked = s.accountsOnly,
                        onCheckedChange = { model.setAccountsOnly(it) },
                        icon = PlayerIcons.Users,
                        label = stringResource(R.string.together_accounts_only_label),
                        hint = stringResource(R.string.together_accounts_only_hint),
                    )
                }
                MvSettingSwitchRow(
                    checked = autoSuggest,
                    onCheckedChange = { model.setAutoApproveSuggestions(it) },
                    icon = PlayerIcons.Users,
                    label = stringResource(R.string.together_auto_suggest_label),
                    hint = stringResource(R.string.together_auto_suggest_hint),
                )
                MvSettingSwitchRow(
                    checked = s.chatEnabled,
                    onCheckedChange = { model.setChatEnabled(it) },
                    icon = PlayerIcons.Chat,
                    label = stringResource(R.string.together_chat_toggle_label),
                    hint = stringResource(R.string.together_chat_toggle_hint),
                )
                MvPopupButton(
                    text = stringResource(R.string.together_room_settings_done),
                    onClick = onDismiss,
                    variant = MvButtonVariant.Primary,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun songRequestTitle(sg: TogetherSuggestion): String =
    if (sg.tracks.size > 1) sg.label ?: sg.track.title else sg.track.title

@Composable
private fun songRequestSubtitle(sg: TogetherSuggestion): String {
    val many = sg.tracks.size > 1
    val first = if (many) stringResource(R.string.together_suggest_count, sg.tracks.size) else sg.track.artist.ifBlank { null }
    val by = stringResource(R.string.together_suggested_by, sg.fromName)
    return listOf(first, by).filterNotNull().joinToString(" · ")
}

@Composable
private fun EmptyHint(text: String) {
    BasicText(
        text,
        style = MvTheme.type.caption.copy(color = MvTheme.colors.inkMuted),
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
    )
}

/** Baris permintaan tanpa tombol (daftar saja); [accepted] menambah centang aksen di kanan. */
@Composable
private fun SongRequestInfoRow(sg: TogetherSuggestion, accepted: Boolean) {
    val c = MvTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            BasicText(songRequestTitle(sg), style = MvTheme.type.bodyMedium.copy(color = c.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(songRequestSubtitle(sg), style = MvTheme.type.caption.copy(color = c.inkMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (accepted) BasicText("✓", style = MvTheme.type.bodyMedium.copy(color = c.accent))
    }
}

@Composable
private fun SectionLabel(text: String) {
    BasicText(
        text,
        style = MvTheme.type.label.copy(color = MvTheme.colors.inkMuted),
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
    )
}

@Composable
private fun DecisionRow(
    title: String,
    subtitle: String?,
    acceptLabel: String,
    denyLabel: String,
    onAccept: () -> Unit,
    onDeny: () -> Unit,
) {
    val c = MvTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            BasicText(title, style = MvTheme.type.bodyMedium.copy(color = c.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                BasicText(subtitle, style = MvTheme.type.caption.copy(color = c.inkMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        MvButton(acceptLabel, onClick = onAccept)
        MvButton(denyLabel, onClick = onDeny, variant = MvButtonVariant.Secondary)
    }
}

// ---------------------------------------------------------------- pesan

@Composable
internal fun endedMessage(reason: String): String =
    when (reason) {
        "host_left" -> stringResource(R.string.together_ended_host_left)
        "expired" -> stringResource(R.string.together_ended_expired)
        "kicked" -> stringResource(R.string.together_ended_kicked)
        "denied" -> stringResource(R.string.together_ended_denied)
        "accounts_only" -> stringResource(R.string.together_ended_accounts_only)
        "blocked" -> stringResource(R.string.together_fail_blocked)
        TogetherController.REASON_REPLACED -> stringResource(R.string.together_ended_replaced)
        TogetherController.REASON_HOST_STOPPED -> stringResource(R.string.together_ended_host_stopped)
        else -> stringResource(R.string.together_ended_other)
    }

@Composable
internal fun failedMessage(code: String): String =
    when (code) {
        "bad_code" -> stringResource(R.string.together_fail_bad_code)
        "full" -> stringResource(R.string.together_fail_full)
        "version" -> stringResource(R.string.together_fail_version)
        "rate" -> stringResource(R.string.together_fail_rate)
        "busy" -> stringResource(R.string.together_fail_busy)
        "accounts_only" -> stringResource(R.string.together_fail_accounts_only)
        "blocked" -> stringResource(R.string.together_fail_blocked)
        TogetherController.FAIL_AUTH -> stringResource(R.string.together_fail_auth)
        TogetherController.FAIL_NETWORK -> stringResource(R.string.together_fail_network)
        TogetherController.FAIL_UNCONFIGURED -> stringResource(R.string.together_fail_unconfigured)
        TogetherController.FAIL_CAST -> stringResource(R.string.together_fail_cast)
        else -> stringResource(R.string.together_fail_other)
    }

internal fun initialsOf(name: String): String {
    val parts = name.trim().split(' ').filter { it.isNotEmpty() }
    val letters = parts.take(2).mapNotNull { p -> p.firstOrNull { it.isLetterOrDigit() } }
    return letters.joinToString("").uppercase().ifEmpty { "?" }
}

/** Kode room dari teks tempelan: seluruh teks, atau kelompok 6 karakter (boleh "ABC DEF") di dalam pesan bagikan. */
internal fun extractRoomCode(text: String): String? {
    normalizeRoomCode(text.trim())?.let { return it }
    val candidates = Regex("""[A-Za-z0-9]{3}[ -]?[A-Za-z0-9]{3}""").findAll(text).map { it.value }.toList()
    return candidates.asReversed().firstNotNullOfOrNull { normalizeRoomCode(it) }
}

internal fun readClipboard(context: Context): String? {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    val clip = clipboard.primaryClip ?: return null
    if (clip.itemCount == 0) return null
    return clip.getItemAt(0).coerceToText(context)?.toString()
}

internal fun copyToClipboard(
    context: Context,
    text: String,
) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("Aurely room", text))
}

/**
 * Tanpa tampilan: toast untuk kejadian Dengar bareng, dipasang di pemutar penuh (menggantikan banner lama).
 * Jawaban host atas saranmu.
 */
@Composable
internal fun TogetherToasts(model: TogetherModel) {
    val context = LocalContext.current
    val acceptedText = stringResource(R.string.together_suggest_accepted)
    val declinedText = stringResource(R.string.together_suggest_declined)
    LaunchedEffect(model) {
        model.suggestResults.collect { r ->
            Toast.makeText(context, String.format(if (r.accepted) acceptedText else declinedText, r.title), Toast.LENGTH_SHORT).show()
        }
    }
}

/** Satu peringatan Dengar bareng untuk baris status di bawah bar seek pemutar penuh. */
internal class TogetherNotice(
    val text: String,
    val error: Boolean,
)

/**
 * True selama kita TAMU di room: kontrol pemutar (putar/jeda, sebelumnya/berikutnya, bar progres, acak, ulang) diredupkan.
 * Aksinya juga dibuang di `PlaybackHost.dispatch`, jadi notifikasi/headset ikut terkunci.
 */
@Composable
internal fun rememberGuestLocked(): Boolean {
    val app = LocalContext.current.applicationContext as com.musicverse.app.MusicVerseApp
    val locked by app.togetherModel.guestLocked.collectAsState()
    return locked
}

/** Jumlah anggota room saat sedang di dalam room Listen Together (null = tidak di room). Untuk pil di mini player. */
@Composable
internal fun rememberTogetherListeners(): Int? {
    val app = LocalContext.current.applicationContext as com.musicverse.app.MusicVerseApp
    val status by app.togetherModel.status.collectAsState()
    return (status as? TogetherStatus.InRoom)?.members?.size
}

/** Peringatan yang sedang berlaku (null = tidak ada): tidak sinkron (tamu), lagu tidak tersedia (tamu), koneksi lemah, menyambung ulang. */
@Composable
internal fun rememberTogetherNotice(model: TogetherModel): TogetherNotice? {
    val status by model.status.collectAsState()
    val outOfSync by model.outOfSync.collectAsState()
    val unavailable by model.trackUnavailable.collectAsState()
    val outOfSyncText = stringResource(R.string.together_out_of_sync)
    val unavailableText = stringResource(R.string.together_unavailable_short)
    val weakText = stringResource(R.string.together_weak)
    val reconnectingText = stringResource(R.string.together_reconnecting)
    val s = status
    val guest = s is TogetherStatus.InRoom && s.role == TogetherRole.Guest
    return when {
        s is TogetherStatus.Reconnecting -> TogetherNotice(reconnectingText, error = false)
        s !is TogetherStatus.InRoom -> null
        guest && outOfSync -> TogetherNotice(outOfSyncText, error = true)
        guest && unavailable -> TogetherNotice(unavailableText, error = true)
        s.weakConnection -> TogetherNotice(weakText, error = true)
        else -> null
    }
}

/**
 * Baris peringatan di bawah bar seek (mengganti slot "Memuat/Dijeda" selama ada peringatan): titik penanda + teks,
 * Tinggi baris diatur pemanggil (16 dp).
 */
@Composable
internal fun TogetherNoticeLine(notice: TogetherNotice) {
    val c = MvTheme.colors
    val tone = if (notice.error) c.danger else c.inkMuted
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(tone))
        BasicText(
            notice.text,
            style = MvTheme.type.label.copy(color = tone),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 8.dp).weight(1f, fill = false),
        )
    }
}
