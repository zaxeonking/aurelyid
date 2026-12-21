package com.musicverse.app.ui.settings

import com.musicverse.app.designsystem.mvContainerSource
import com.musicverse.app.designsystem.mvAnimatedFloat
import androidx.compose.foundation.layout.Box
import com.musicverse.app.designsystem.mvIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import com.musicverse.shared.sync.SyncProvider
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvSettingsGroup
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.designsystem.mvFocusRing
import com.musicverse.app.designsystem.mvPressScale
import com.musicverse.app.shell.ShellIcons
import com.musicverse.app.shell.titleRes
import com.musicverse.app.ui.home.HomeIcons
import com.musicverse.shared.navigation.SettingsSection

/**
 * Bagian Pengaturan yang layarnya SUDAH ada. Bagian lain tetap tampil (urutan legacy) tetapi redup dan tidak bisa
 * diketuk, supaya tidak ada baris yang tampak aktif namun hanya membuka placeholder. Tambahkan bagian ke sini saat
 * layarnya masuk.
 */
private val ImplementedSections: Set<SettingsSection> = setOf(
        SettingsSection.Downloads,
        SettingsSection.Playback,
        SettingsSection.Playlist,
        SettingsSection.Accounts,
        SettingsSection.Theme,
        SettingsSection.Equalizer,
        SettingsSection.Backup,
        SettingsSection.Update,
        SettingsSection.Privacy,
        SettingsSection.Terms,
    )

private class HubEntry(
    val section: SettingsSection,
    val icon: ImageVector,
    val hint: Int,
)

/** Urutan dan ikon = `SettingsPage.tsx` legacy (`CATEGORIES`). */
private val Categories =
    listOf(
        HubEntry(SettingsSection.Downloads, ShellIcons.Download, R.string.settings_hint_downloads),
        HubEntry(SettingsSection.Playback, MvIcons.Play, R.string.settings_hint_playback),
        HubEntry(SettingsSection.Playlist, ShellIcons.ListMusic, R.string.settings_hint_playlist),
        HubEntry(SettingsSection.Accounts, SettingsIcons.CheckCircle, R.string.settings_hint_accounts),
        HubEntry(SettingsSection.Theme, ShellIcons.Palette, R.string.settings_hint_theme),
        HubEntry(SettingsSection.Equalizer, HomeIcons.AudioLines, R.string.settings_hint_equalizer),
        HubEntry(SettingsSection.Backup, SettingsIcons.HardDrive, R.string.settings_hint_backup),
        HubEntry(SettingsSection.Update, SettingsIcons.RefreshCw, R.string.settings_hint_update),
    )

private val Legal =
    listOf(
        HubEntry(SettingsSection.Privacy, SettingsIcons.ShieldCheck, R.string.settings_hint_privacy),
        HubEntry(SettingsSection.Terms, SettingsIcons.FileText, R.string.settings_hint_terms),
    )

/**
 * Halaman induk `/settings` (legacy `SettingsPage`): daftar kategori + kelompok "Tentang". Tombol "Tutorial" legacy
 * BELUM ada (tutorial belum dipindahkan), jadi sengaja tidak ditampilkan.
 */
@Composable
fun SettingsHubScreen(
    contentPadding: PaddingValues,
    onOpen: (SettingsSection) -> Unit,
    modifier: Modifier = Modifier,
    /** Status akun untuk kartu "Account"; kosong = kartu tampil sebagai belum masuk. */
    accounts: List<AccountRow> = emptyList(),
    /** Dipakai kartu akun untuk login web langsung; null = kartu hanya membuka layar Akun. */
    accountModel: AccountSyncModel? = null,
    /** Tombol Manage di layar akun terhubung: buka Pustaka > Spotify / YouTube Music. */
    onManageProvider: ((SyncProvider) -> Unit)? = null,
) {
    val c = MvTheme.colors
    var flowFor by remember { mutableStateOf<SyncProvider?>(null) }
    var showAccountPage by remember { mutableStateOf(false) }
    var showMyProfile by remember { mutableStateOf(false) }
    var cardAnimating by remember { mutableStateOf(false) }
    val hubContext = androidx.compose.ui.platform.LocalContext.current
    val authModel = remember(hubContext) { (hubContext.applicationContext as? com.musicverse.app.MusicVerseApp)?.accountAuthModel }
    if (showAccountPage && authModel != null) {
        AccountScreen(model = authModel, contentPadding = contentPadding, onUp = { showAccountPage = false }, modifier = modifier)
        return
    }
    val flowProvider = flowFor
    if (flowProvider != null && accountModel != null) {
        ProviderAccountFlow(
            provider = flowProvider,
            row = accounts.firstOrNull { it.provider == flowProvider },
            model = accountModel,
            contentPadding = contentPadding,
            onClose = { flowFor = null },
            modifier = modifier,
            onManage = onManageProvider,
        )
        return
    }
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState(), enabled = !cardAnimating)
                .padding(
                    start = contentPadding.calculateStartPadding(LayoutDirection.Ltr),
                    end = contentPadding.calculateEndPadding(LayoutDirection.Ltr),
                    top = contentPadding.calculateTopPadding() + 8.dp,
                    bottom = contentPadding.calculateBottomPadding() + 32.dp,
                ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        BasicText(
            stringResource(R.string.nav_settings),
            style = MvTheme.type.settingsTitle.copy(color = c.ink),
            modifier = Modifier.mvIn(0).padding(bottom = 4.dp).semantics { heading() },
        )
        val me = com.musicverse.app.ui.image.rememberDisplayProfile()
        com.musicverse.app.ui.image.IdentityCard(
            name = me?.name.orEmpty(),
            photoUrl = me?.photoUrl,
            localUri = me?.localAvatar,
            // Ketuk kartu = profil lengkap dulu; ikon pensil ada di kartu di dalam profil itu (lihat di bawah).
            onEdit = null,
            onOpen = { showMyProfile = true },
            onAnimatingChange = { cardAnimating = it },
        )
        if (showMyProfile) {
            val myName = me?.name.orEmpty()
            com.musicverse.app.ui.together.ProfileSheet(
                name = myName,
                photoUrl = me?.photoUrl,
                localUri = me?.localAvatar,
                face = null,
                profile = com.musicverse.app.ui.together.rememberOwnProfile(myName, me?.photoUrl),
                loading = false,
                canBlock = false,
                onBlock = {},
                onEdit = { if (authModel != null) showAccountPage = true else onOpen(SettingsSection.Accounts) },
                onDismiss = { showMyProfile = false },
            )
        }
        val music = listOf(SettingsSection.Downloads, SettingsSection.Playback, SettingsSection.Playlist, SettingsSection.Equalizer)
        val (musicRows, appRows) = Categories.partition { it.section in music }
        MvSettingsGroup(Modifier.mvIn(2), stringResource(R.string.settings_group_music)) { musicRows.forEach { HubRow(it, onOpen) } }
        MvSettingsGroup(Modifier.mvIn(3), stringResource(R.string.settings_group_app)) { appRows.forEach { HubRow(it, onOpen) } }
        // Kartu akun tepat setelah baris Pembaruan (baris terakhir Categories), sebelum grup "Tentang".
        AccountCardsSection(
            rows = accounts,
            onOpenProvider = { p -> if (accountModel != null) flowFor = p else onOpen(SettingsSection.Accounts) },
            modifier = Modifier.mvIn(4),
        )
        MvSettingsGroup(Modifier.mvIn(5), stringResource(R.string.settings_group_about)) { Legal.forEach { HubRow(it, onOpen) } }
    }
}

/** Kartu akun (foto + nama + email, atau ajakan masuk). Dipakai Pengaturan dan laci menu Beranda. */
@Composable
internal fun MusicVerseAccountEntry(
    profile: com.musicverse.app.ui.image.AccountProfileUi?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** true = versi ringkas untuk laci menu (foto 40 dp, padding kecil) supaya email tidak terpotong. */
    compact: Boolean = false,
) {
    val c = MvTheme.colors
    val shape = MvTheme.shapes.surface
    val source = remember { MutableInteractionSource() }
    val avatarSize = if (compact) 40.dp else 56.dp
    Row(
        modifier = modifier
            .fillMaxWidth()
            .mvSurface(MvSurfaceRole.Card, shape)
            .clip(shape)
            .mvPressScale(source)
            .mvFocusRing(source, shape)
            .clickable(
                interactionSource = source,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = if (compact) 12.dp else 16.dp, vertical = if (compact) 10.dp else 16.dp),
        horizontalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (profile != null) {
            com.musicverse.app.ui.image.ProfileAvatar(
                photoUrl = profile.photoUrl,
                name = profile.name,
                size = avatarSize,
                description = stringResource(R.string.acct_profile_photo),
                localUri = profile.localAvatar,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (profile.loading) {
                    com.musicverse.app.designsystem.MvSpinner(color = c.inkMuted, size = 18.dp)
                } else BasicText(
                    profile.name,
                    style = MvTheme.type.button.copy(color = c.ink),
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
                if (profile.userId == com.musicverse.app.ui.image.GUEST_AVATAR_ID) {
                    BasicText(stringResource(R.string.guest_card_hint), style = MvTheme.type.caption.copy(color = c.inkMuted))
                }
                if (!profile.loading && !profile.email.isNullOrBlank()) {
                    FitOneLineText(profile.email, MvTheme.type.caption.copy(color = c.inkMuted))
                }
            }
        } else {
            // Profil bawaan MusicVerse = logo aplikasi di dalam lingkaran aksen lembut.
            Box(
                Modifier.size(avatarSize).clip(androidx.compose.foundation.shape.CircleShape)
                    .background(c.accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                // Bloub menggantikan logo di kartu tamu; tidak menangkap ketukan (seluruh kartu = masuk/daftar).
                com.musicverse.app.designsystem.Bloub(
                    com.musicverse.app.designsystem.BloubMood.Idle,
                    size = if (compact) 32.dp else 48.dp,
                    body = c.accent,
                    eye = androidx.compose.ui.graphics.lerp(c.card, c.accent, 0.14f),
                    playful = true,
                    tappable = false,
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                BasicText("Sign-in / Sign-up", style = MvTheme.type.button.copy(color = c.ink))
                BasicText("with Google", style = MvTheme.type.caption.copy(color = c.inkMuted))
            }
        }
        MvIcon(MvIcons.ChevronRight, contentDescription = null, tint = c.inkMuted, size = if (compact) 18.dp else 20.dp)
    }
}

/** Satu baris: font mengecil bertahap (sampai 9 sp) bila teks tidak muat, supaya email panjang tidak terpotong "…". */
@Composable
private fun FitOneLineText(
    text: String,
    style: androidx.compose.ui.text.TextStyle,
    modifier: Modifier = Modifier,
) {
    var size by remember(text, style.fontSize) { androidx.compose.runtime.mutableStateOf(style.fontSize) }
    BasicText(
        text,
        modifier = modifier,
        style = style.copy(fontSize = size, lineHeight = androidx.compose.ui.unit.TextUnit.Unspecified),
        maxLines = 1,
        softWrap = false,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        onTextLayout = { r ->
            if (r.hasVisualOverflow && size.value > 9f) size = (size.value * 0.93f).coerceAtLeast(9f).sp
        },
    )
}

@Composable
private fun HubRow(
    entry: HubEntry,
    onOpen: (SettingsSection) -> Unit,
) {
    val c = MvTheme.colors
    val ready = entry.section in ImplementedSections
    val source = remember { MutableInteractionSource() }
    val shape = MvTheme.shapes.surface // legacy rounded-lg
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .mvContainerSource("settings-${entry.section.key}", cornerRadius = 8.dp)
                .alpha(mvAnimatedFloat(if (ready) 1f else 0.5f).value)
                .mvPressScale(source)
                .heightIn(min = MvTheme.dims.touch)
                .clip(shape)
                .mvFocusRing(source, shape)
                .clickable(
                    interactionSource = source,
                    indication = null,
                    enabled = ready,
                    role = Role.Button,
                    onClick = { onOpen(entry.section) },
                ).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MvIcon(entry.icon, contentDescription = null, tint = c.ink, size = MvTheme.dims.icon)
        Column(Modifier.weight(1f)) {
            BasicText(stringResource(entry.section.titleRes()), style = MvTheme.type.button.copy(color = c.ink)) // text-sm font-semibold
            BasicText(
                stringResource(if (ready) entry.hint else R.string.settings_hint_unavailable),
                style = MvTheme.type.caption.copy(color = c.inkMuted),
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
        if (ready) MvIcon(MvIcons.ChevronRight, contentDescription = null, tint = c.inkMuted, size = MvTheme.dims.icon)
    }
}
