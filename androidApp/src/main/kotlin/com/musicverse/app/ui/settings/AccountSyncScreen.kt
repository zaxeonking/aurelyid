package com.musicverse.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvChip
import com.musicverse.app.designsystem.MvSettingSwitchRow
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.designsystem.MvNoticePopup
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvIn
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.shell.ShellIcons
import com.musicverse.shared.sync.SyncIntervalChoicesHours
import com.musicverse.shared.sync.SyncProvider
import java.text.DateFormat
import java.util.Date

/**
 * Layar `/settings/accounts`: login Spotify / YouTube Music, "Sinkron sekarang", dan sinkron periodik.
 * Login dibuka sebagai tampilan penuh [WebLoginScreen] DI DALAM layar ini (tanpa rute baru); tombol kembali sistem
 * menutupnya dulu. Spotify hanya lewat satu tombol Connect (jalur web).
 */
@Composable
fun AccountSyncScreen(
    model: AccountSyncModel,
    authModel: AccountAuthModel,
    contentPadding: PaddingValues,
    onUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ui by model.ui.collectAsState()
    val authUi by authModel.ui.collectAsState()
    var loginFor by remember { mutableStateOf<SyncProvider?>(null) }
    var spotifyWeb by remember { mutableStateOf(false) }
    var showAccountPage by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { model.refresh() }

    if (showAccountPage) {
        AccountScreen(model = authModel, contentPadding = contentPadding, onUp = { showAccountPage = false }, modifier = modifier)
        return
    }

    val provider = loginFor
    if (provider != null) {
        WebLoginScreen(
            provider = provider,
            spotify = null,
            spotifyWeb = spotifyWeb,
            contentPadding = contentPadding,
            onSpotifyCode = { _, _ -> loginFor = null },
            onSpotifyWebToken = { payload ->
                loginFor = null
                spotifyWeb = false
                model.completeSpotifyWebLogin(payload)
            },
            onYoutubeCookie = { cookie ->
                loginFor = null
                model.completeYoutubeLogin(cookie)
            },
            onAppleCookie = { cookie ->
                loginFor = null
                model.completeAppleLogin(cookie)
            },
            onFailed = {
                loginFor = null
                spotifyWeb = false
                model.loginFailed(provider)
            },
            onCancel = {
                loginFor = null
                spotifyWeb = false
            },
            modifier = modifier,
        )
        return
    }

    val c = MvTheme.colors
    val start = contentPadding.calculateStartPadding(LayoutDirection.Ltr)
    val end = contentPadding.calculateEndPadding(LayoutDirection.Ltr)
    val scroll = rememberScrollState()
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(
                    start = start,
                    end = end,
                    top = contentPadding.calculateTopPadding() + 8.dp,
                    bottom = contentPadding.calculateBottomPadding() + 32.dp,
                ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingsHeader(stringResource(R.string.nav_settings), onUp, stringResource(R.string.settings_section_accounts), scroll = scroll)

        // Profil/masuk Google dipindah ke halaman Akun sendiri; di sini hanya pintu masuknya.
        MusicVerseAccountEntry(
            profile = com.musicverse.app.ui.image.rememberAccountProfile(),
            onClick = { showAccountPage = true },
            modifier = Modifier.mvIn(1),
        )
        // Pesan hasil masuk/keluar tetap tampil di layar ini.
        MvNoticePopup(
            value = authUi.message,
            ok = { authUi.messageOk },
            text = { it },
            onDismiss = authModel::consumeMessage,
        )

        MvNoticePopup(
            value = ui.message,
            ok = { it.isSuccess() },
            text = { accountMessageText(it) },
            onDismiss = model::consumeMessage,
        )

        if (!ui.loaded) {
            Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center) {
                com.musicverse.app.designsystem.MvLoadingDots()
            }
        } else {
            // --- Spotify ---
            val spotifyRow = ui.rows.firstOrNull { it.provider == SyncProvider.Spotify }
            ProviderCard(
                modifier = Modifier.mvIn(1),
                provider = SyncProvider.Spotify,
                name = stringResource(R.string.account_sync_spotify),
                row = spotifyRow,
                signInLabel = R.string.settings_account_connect,
                onSignIn = {
                    spotifyWeb = true
                    loginFor = SyncProvider.Spotify
                },
                onSignOut = { model.signOut(SyncProvider.Spotify) },
            )

            // --- YouTube Music ---
            ProviderCard(
                modifier = Modifier.mvIn(3),
                provider = SyncProvider.YoutubeMusic,
                name = stringResource(R.string.account_sync_ytm),
                row = ui.rows.firstOrNull { it.provider == SyncProvider.YoutubeMusic },
                onSignIn = { loginFor = SyncProvider.YoutubeMusic },
                onSignOut = { model.signOut(SyncProvider.YoutubeMusic) },
            )

            // --- Apple Music ---
            ProviderCard(
                modifier = Modifier.mvIn(4),
                provider = SyncProvider.AppleMusic,
                name = stringResource(R.string.account_sync_apple),
                row = ui.rows.firstOrNull { it.provider == SyncProvider.AppleMusic },
                onSignIn = { loginFor = SyncProvider.AppleMusic },
                onSignOut = { model.signOut(SyncProvider.AppleMusic) },
            )

            // --- Sinkron ---
            BasicText(
                if (ui.linkCount == 0) stringResource(R.string.account_sync_links_none) else stringResource(R.string.account_sync_links, ui.linkCount),
                style = MvTheme.type.caption.copy(color = c.inkMuted),
                modifier = Modifier.mvIn(5).padding(horizontal = 4.dp),
            )
            MvButton(
                text = stringResource(if (ui.syncing) R.string.account_sync_syncing else R.string.account_sync_now),
                onClick = model::syncNow,
                enabled = !ui.syncing,
                loading = ui.syncing,
                modifier = Modifier.mvIn(6).fillMaxWidth(),
                leadingIcon = ShellIcons.Download,
            )
            BasicText(
                lastRunText(ui.lastRunAtMs),
                style = MvTheme.type.caption.copy(color = c.inkMuted),
                modifier = Modifier.mvIn(7).padding(horizontal = 4.dp),
            )

            // --- Periodik ---
            MvSettingSwitchRow(
                modifier = Modifier.mvIn(8),
                checked = ui.prefs.periodic,
                onCheckedChange = model::setPeriodic,
                icon = SettingsIcons.RefreshCw,
                label = stringResource(R.string.account_sync_periodic),
                hint = stringResource(R.string.account_sync_periodic_hint),
            )
            if (ui.prefs.periodic) {
                Row(
                    modifier = Modifier.mvIn(9).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SyncIntervalChoicesHours.forEach { h ->
                        MvChip(
                            text = stringResource(R.string.account_sync_interval_hours, h),
                            selected = ui.prefs.intervalHours == h,
                            onClick = { model.setIntervalHours(h) },
                        )
                    }
                }
                MvSettingSwitchRow(
                    modifier = Modifier.mvIn(10),
                    checked = ui.prefs.wifiOnly,
                    onCheckedChange = model::setWifiOnly,
                    icon = SettingsIcons.Wifi,
                    label = stringResource(R.string.account_sync_wifi_only),
                    hint = stringResource(R.string.account_sync_wifi_only_hint),
                )
            }
        }
    }
}

@Composable
private fun ProviderCard(
    provider: SyncProvider,
    name: String,
    row: AccountRow?,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
    signInLabel: Int = R.string.account_sync_sign_in,
) {
    val c = MvTheme.colors
    val signedIn = row?.signedIn == true
    val needs = row?.needsLogin == true
    val active = signedIn && !needs
    // Nama akun layanan (kalau sudah terbaca) menggantikan tulisan "Signed in".
    val who = if (active) row?.name?.takeIf { it.isNotBlank() } else null
    Row(
        modifier = modifier.fillMaxWidth().mvSurface(MvSurfaceRole.Card, MvTheme.shapes.surface).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ProviderAvatar(provider, if (active) row?.avatarUrl else null, 44.dp)
        Column(Modifier.weight(1f)) {
            BasicText(name, style = MvTheme.type.button.copy(color = c.ink))
            BasicText(
                who
                    ?: stringResource(
                        when {
                            needs -> R.string.account_sync_needs_login
                            signedIn -> R.string.account_sync_signed_in
                            else -> R.string.account_sync_signed_out
                        },
                    ),
                style = MvTheme.type.caption.copy(color = if (needs) c.danger else c.inkMuted),
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
        if (signedIn && !needs) {
            MvButton(stringResource(R.string.account_sync_sign_out), onSignOut, variant = MvButtonVariant.Secondary)
        } else {
            MvButton(stringResource(if (needs) R.string.account_sync_sign_in_again else signInLabel), onSignIn)
        }
    }
}

@Composable
private fun lastRunText(ms: Long?): String {
    if (ms == null) return stringResource(R.string.account_sync_never)
    val text = remember(ms) { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ms)) }
    return stringResource(R.string.account_sync_last_run, text)
}

@Composable
private fun providerName(p: SyncProvider): String = stringResource(providerNameRes(p))

@Composable
private fun accountMessageText(m: AccountMessage): String =
    when (m) {
        is AccountMessage.SignedIn -> stringResource(R.string.account_sync_msg_signed_in, providerName(m.provider))
        is AccountMessage.SignedOut -> stringResource(R.string.account_sync_msg_signed_out, providerName(m.provider))
        is AccountMessage.LoginFailed -> stringResource(R.string.account_sync_msg_login_failed, providerName(m.provider))
        AccountMessage.BadClientId -> stringResource(R.string.account_sync_msg_bad_client_id)
        AccountMessage.ClientIdSaved -> stringResource(R.string.account_sync_msg_client_id_saved)
        AccountMessage.NothingLinked -> stringResource(R.string.account_sync_msg_nothing_linked)
        is AccountMessage.Synced -> {
            val head = stringResource(R.string.account_sync_msg_synced, m.addedToLocal, m.addedToRemote)
            // Beberapa layanan sekaligus: pakai kata umum "layanan" di alasan.
            com.musicverse.app.ui.library.withSkipDetail(head, com.musicverse.app.ui.library.skipSummary(m.skipped, null))
        }
        is AccountMessage.SyncNeedsLogin -> {
            // `map` inline (boleh memanggil @Composable); `joinToString` bukan inline, jadi dipisah.
            val names = m.providers.map { providerName(it) }
            stringResource(R.string.account_sync_msg_needs_login, names.joinToString(", "))
        }
        AccountMessage.SyncNetwork -> stringResource(R.string.account_sync_msg_network)
        AccountMessage.SyncFailed -> stringResource(R.string.account_sync_msg_failed)
    }


private fun AccountMessage.isSuccess(): Boolean =
    when (this) {
        is AccountMessage.SignedIn, is AccountMessage.SignedOut, AccountMessage.ClientIdSaved,
        AccountMessage.NothingLinked, is AccountMessage.Synced,
        -> true
        else -> false
    }
