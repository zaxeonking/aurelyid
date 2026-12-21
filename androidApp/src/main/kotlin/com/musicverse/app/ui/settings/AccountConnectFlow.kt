package com.musicverse.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.pinOnScroll
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvConfirmDialog
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvClickable
import com.musicverse.app.designsystem.mvFocusRing
import com.musicverse.app.designsystem.mvIn
import com.musicverse.app.designsystem.mvPressScale
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.shell.ShellIcons
import com.musicverse.app.ui.search.BackPill
import com.musicverse.shared.sync.SyncProvider

/**
 * Alur akun satu penyedia (Spotify atau YouTube Music), sama untuk keduanya:
 * belum masuk -> layar **Connect** (tanda, tiga keterangan, tombol Connect) -> halaman login ([WebLoginScreen]) ->
 * layar **Connected** (tanda, baris akun dengan centang, Disconnect + konfirmasi).
 *
 * Status [row] datang dari model (hidup di scope aplikasi), jadi begitu login selesai layar ini otomatis berganti ke
 * Connected. "Sesi habis" (needsLogin) ditampilkan di layar Connected dengan tombol "Sign in again".
 * Pengaturan sinkron (Sync now, otomatis) tetap di Pengaturan > Akun & sinkron.
 */
@Composable
fun ProviderAccountFlow(
    provider: SyncProvider,
    row: AccountRow?,
    model: AccountSyncModel,
    contentPadding: PaddingValues,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    /** Buka Pustaka > Spotify / YouTube Music (daftar playlist akun); null = tombol Manage tidak tampil. */
    onManage: ((SyncProvider) -> Unit)? = null,
) {
    var login by remember(provider) { mutableStateOf(false) }
    if (login) {
        WebLoginScreen(
            provider = provider,
            spotify = null,
            spotifyWeb = true,
            contentPadding = contentPadding,
            onSpotifyCode = { _, _ -> login = false },
            onSpotifyWebToken = { payload ->
                login = false
                model.completeSpotifyWebLogin(payload)
            },
            onYoutubeCookie = { cookie ->
                login = false
                model.completeYoutubeLogin(cookie)
            },
            onAppleCookie = { cookie ->
                login = false
                model.completeAppleLogin(cookie)
            },
            onFailed = {
                login = false
                model.loginFailed(provider)
            },
            onCancel = { login = false },
            modifier = modifier,
        )
        return
    }
    // Baris null = status akun belum selesai dibaca: tunggu, jangan tampilkan layar Connect dulu.
    if (row == null) {
        AccountLoadingScreen(provider = provider, contentPadding = contentPadding, onUp = onClose, modifier = modifier)
        return
    }
    val signedIn = row.signedIn
    if (signedIn) {
        AccountConnectedScreen(
            provider = provider,
            needsLogin = row.needsLogin,
            name = row.name,
            avatarUrl = row.avatarUrl,
            contentPadding = contentPadding,
            onUp = onClose,
            onSignInAgain = { login = true },
            onDisconnect = { model.signOut(provider) },
            onManage = onManage?.let { open -> { open(provider) } },
            modifier = modifier,
        )
    } else {
        AccountIntroScreen(
            provider = provider,
            contentPadding = contentPadding,
            onUp = onClose,
            onConnect = { login = true },
            modifier = modifier,
        )
    }
}

/** Layar tunggu selagi status akun dibaca. */
@Composable
private fun AccountLoadingScreen(
    provider: SyncProvider,
    contentPadding: PaddingValues,
    onUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    val scroll = androidx.compose.foundation.rememberScrollState()
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(
                    start = contentPadding.calculateStartPadding(LayoutDirection.Ltr),
                    end = contentPadding.calculateEndPadding(LayoutDirection.Ltr),
                    top = contentPadding.calculateTopPadding() + 8.dp,
                    bottom = contentPadding.calculateBottomPadding() + 32.dp,
                ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BackPill(stringResource(providerNameRes(provider)), onUp, modifier = Modifier.align(Alignment.Start), pinned = true)
        Box(Modifier.fillMaxWidth().padding(top = 96.dp), contentAlignment = Alignment.Center) {
            com.musicverse.app.designsystem.MvLoadingDots()
        }
    }
}

/** Layar Connect: tanda besar, judul, satu kalimat, tiga keterangan, tombol Connect, catatan privasi. */
@Composable
private fun AccountIntroScreen(
    provider: SyncProvider,
    contentPadding: PaddingValues,
    onUp: () -> Unit,
    onConnect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    val name = stringResource(providerNameRes(provider))
    val scroll = androidx.compose.foundation.rememberScrollState()
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(
                    start = contentPadding.calculateStartPadding(LayoutDirection.Ltr),
                    end = contentPadding.calculateEndPadding(LayoutDirection.Ltr),
                    top = contentPadding.calculateTopPadding() + 8.dp,
                    bottom = contentPadding.calculateBottomPadding() + 32.dp,
                ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BackPill(name, onUp, modifier = Modifier.align(Alignment.Start).pinOnScroll(scroll), pinned = true)
        Box(Modifier.mvIn(0).padding(top = 16.dp)) { ProviderMark(provider, 72.dp) }
        BasicText(
            stringResource(R.string.account_connect_title, name),
            style = MvTheme.type.emptyTitle.copy(color = c.ink, textAlign = TextAlign.Center),
            modifier = Modifier.mvIn(1).semantics { heading() },
        )
        BasicText(
            stringResource(R.string.account_connect_tagline, name),
            style = MvTheme.type.body.copy(color = c.inkMuted, textAlign = TextAlign.Center),
            modifier = Modifier.mvIn(2),
        )
        Column(
            modifier = Modifier.mvIn(3).fillMaxWidth().mvSurface(MvSurfaceRole.Card, MvTheme.shapes.surface).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Feature(ShellIcons.Library, stringResource(providerFeatureRes(provider)))
            Feature(MvIcons.Check, stringResource(R.string.account_connect_feat_adds_only))
            Feature(SettingsIcons.Lock, stringResource(R.string.account_connect_feat_private))
        }
        MvButton(
            text = stringResource(R.string.settings_account_connect) + " " + name,
            onClick = onConnect,
            large = true,
            modifier = Modifier.mvIn(4).fillMaxWidth(),
        )
        BasicText(
            stringResource(providerWarningRes(provider)),
            style = MvTheme.type.caption.copy(color = c.inkMuted, textAlign = TextAlign.Center),
            modifier = Modifier.mvIn(5).padding(horizontal = 4.dp),
        )
    }
}

@Composable
private fun Feature(
    icon: ImageVector,
    text: String,
) {
    val c = MvTheme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        MvIcon(icon, contentDescription = null, tint = c.inkMuted, size = 20.dp)
        BasicText(text, style = MvTheme.type.body.copy(color = c.ink), modifier = Modifier.weight(1f))
    }
}

/** Layar Connected: tanda, nama, baris akun dengan centang hijau, tombol Disconnect (konfirmasi), catatan privasi. */
@Composable
private fun AccountConnectedScreen(
    provider: SyncProvider,
    needsLogin: Boolean,
    name: String?,
    avatarUrl: String?,
    contentPadding: PaddingValues,
    onUp: () -> Unit,
    onSignInAgain: () -> Unit,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier,
    onManage: (() -> Unit)? = null,
) {
    val c = MvTheme.colors
    val providerName = stringResource(providerNameRes(provider))
    var confirm by remember { mutableStateOf(false) }
    val scroll = androidx.compose.foundation.rememberScrollState()
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(
                    start = contentPadding.calculateStartPadding(LayoutDirection.Ltr),
                    end = contentPadding.calculateEndPadding(LayoutDirection.Ltr),
                    top = contentPadding.calculateTopPadding() + 8.dp,
                    bottom = contentPadding.calculateBottomPadding() + 32.dp,
                ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BackPill(providerName, onUp, modifier = Modifier.align(Alignment.Start).pinOnScroll(scroll), pinned = true)
        Box(Modifier.mvIn(0).padding(top = 16.dp)) { ProviderMark(provider, 72.dp) }
        BasicText(
            providerName,
            style = MvTheme.type.emptyTitle.copy(color = c.ink, textAlign = TextAlign.Center),
            modifier = Modifier.mvIn(1).semantics { heading() },
        )
        Row(
            modifier = Modifier.mvIn(2).fillMaxWidth().mvSurface(MvSurfaceRole.Card, MvTheme.shapes.surface).padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ProviderAvatar(provider, avatarUrl, 52.dp)
            Column(Modifier.weight(1f)) {
                BasicText(name ?: providerName, style = MvTheme.type.bodyMedium.copy(color = c.ink))
                BasicText(
                    stringResource(if (needsLogin) R.string.account_sync_needs_login else R.string.account_connect_connected),
                    style = MvTheme.type.caption.copy(color = if (needsLogin) c.danger else c.inkMuted),
                )
            }
            if (!needsLogin) {
                Box(
                    Modifier.size(24.dp).clip(CircleShape).background(c.accent),
                    contentAlignment = Alignment.Center,
                ) { MvIcon(MvIcons.Check, contentDescription = null, tint = c.onAccent, size = 16.dp) }
            }
        }
        if (needsLogin) {
            MvButton(
                text = stringResource(R.string.account_sync_sign_in_again),
                onClick = onSignInAgain,
                modifier = Modifier.mvIn(3).fillMaxWidth(),
            )
        }
        if (!needsLogin && onManage != null) {
            MvButton(
                text = stringResource(R.string.account_connect_manage),
                onClick = onManage,
                modifier = Modifier.mvIn(3).fillMaxWidth(),
            )
        }
        DisconnectButton(
            text = stringResource(R.string.account_connect_disconnect),
            onClick = { confirm = true },
            modifier = Modifier.mvIn(4),
        )
        BasicText(
            stringResource(R.string.account_connect_private_note),
            style = MvTheme.type.caption.copy(color = c.inkMuted, textAlign = TextAlign.Center),
            modifier = Modifier.mvIn(5).padding(horizontal = 4.dp),
        )
    }
    if (confirm) {
        MvConfirmDialog(
            title = stringResource(R.string.account_connect_disconnect_title, providerName),
            message = stringResource(R.string.account_connect_disconnect_message, providerName),
            confirmText = stringResource(R.string.account_connect_disconnect),
            dismissText = stringResource(R.string.account_sync_login_cancel),
            onConfirm = {
                confirm = false
                onDisconnect()
            },
            onDismiss = { confirm = false },
        )
    }
}

/** Tombol lebar gelap dengan teks merah (tindakan merusak tapi bukan tombol utama). */
@Composable
private fun DisconnectButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    val source = remember { MutableInteractionSource() }
    val shape = MvTheme.shapes.surface
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .mvPressScale(source)
                .heightIn(min = MvTheme.dims.touch)
                .clip(shape)
                .mvSurface(MvSurfaceRole.Raised, shape)
                .mvFocusRing(source, shape)
                .mvClickable(source, true, onClick),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(text, style = MvTheme.type.button.copy(color = c.danger))
    }
}
