package id.my.aurely.app.ui.settings

import id.my.aurely.app.designsystem.mvContainerSource
import id.my.aurely.app.designsystem.mvAnimatedFloat
import androidx.compose.foundation.layout.Box
import id.my.aurely.app.designsystem.mvIn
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
import id.my.aurely.shared.sync.SyncProvider
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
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
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.MvSettingsGroup
import id.my.aurely.app.designsystem.MvIcon
import id.my.aurely.app.designsystem.MvIcons
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.designsystem.mvSurface
import id.my.aurely.app.designsystem.MvSurfaceRole
import id.my.aurely.app.designsystem.mvFocusRing
import id.my.aurely.app.designsystem.mvPressScale
import id.my.aurely.app.shell.ShellIcons
import id.my.aurely.app.shell.titleRes
import id.my.aurely.app.ui.home.HomeIcons
import id.my.aurely.shared.navigation.SettingsSection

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

// Supaya kembali dari Cek pembaruan mendarat di halaman Tentang lagi.
private var returnToAbout = false

internal var openMyProfileRequest by androidx.compose.runtime.mutableStateOf(false)

@Composable
fun SettingsHubScreen(
    contentPadding: PaddingValues,
    onOpen: (SettingsSection) -> Unit,
    modifier: Modifier = Modifier,
    accounts: List<AccountRow> = emptyList(),
    accountModel: AccountSyncModel? = null,
    onManageProvider: ((SyncProvider) -> Unit)? = null,
) {
    val c = MvTheme.colors
    var flowFor by remember { mutableStateOf<SyncProvider?>(null) }
    var showAccountPage by remember { mutableStateOf(false) }
    var showMyProfile by remember { mutableStateOf(false) }
    var showFeedback by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(openMyProfileRequest) {
        if (openMyProfileRequest) {
            openMyProfileRequest = false
            showMyProfile = true
        }
    }
    var showAbout by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(returnToAbout.also { returnToAbout = false }) }
    var showAdmin by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val adminUid = id.my.aurely.app.feedback.AdminApi.myUid
    var isAdmin by remember(adminUid) { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(adminUid) { isAdmin = adminUid != null && id.my.aurely.app.feedback.AdminApi.isAdmin() }
    var cardAnimating by remember { mutableStateOf(false) }
    val hubContext = androidx.compose.ui.platform.LocalContext.current
    val authModel = remember(hubContext) { (hubContext.applicationContext as? id.my.aurely.app.AurelyApp)?.accountAuthModel }
    if (showAccountPage && authModel != null) {
        AccountScreen(model = authModel, contentPadding = contentPadding, onUp = { showAccountPage = false }, modifier = modifier)
        return
    }
    if (showFeedback) {
        FeedbackScreen(contentPadding = contentPadding, onUp = { showFeedback = false }, modifier = modifier)
        return
    }
    if (showAbout) {
        AboutScreen(
            contentPadding = contentPadding,
            onUp = { showAbout = false },
            onCheckUpdate = {
                returnToAbout = true
                onOpen(SettingsSection.Update)
            },
            modifier = modifier,
        )
        return
    }
    if (showAdmin) {
        AdminScreen(contentPadding = contentPadding, onUp = { showAdmin = false }, modifier = modifier)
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
        val me = id.my.aurely.app.ui.image.rememberDisplayProfile()
        id.my.aurely.app.ui.image.IdentityCard(
            name = me?.name.orEmpty(),
            photoUrl = me?.photoUrl,
            localUri = me?.localAvatar,
            onEdit = null,
            onOpen = { showMyProfile = true },
            onAnimatingChange = { cardAnimating = it },
        )
        if (showMyProfile) {
            val myName = me?.name.orEmpty()
            val myFid by id.my.aurely.app.roles.Roles.myFid.collectAsState()
            id.my.aurely.app.ui.together.ProfileSheet(
                fid = myFid,
                name = myName,
                photoUrl = me?.photoUrl,
                localUri = me?.localAvatar,
                face = null,
                profile = id.my.aurely.app.ui.together.rememberOwnProfile(myName, me?.photoUrl),
                loading = false,
                canBlock = false,
                onBlock = {},
                onEdit = { if (authModel != null) showAccountPage = true else onOpen(SettingsSection.Accounts) },
                onDismiss = { showMyProfile = false },
                friendAction = { id.my.aurely.app.ui.friends.MyFriendProfile() },
            )
        }
        val music = listOf(SettingsSection.Downloads, SettingsSection.Playback, SettingsSection.Playlist, SettingsSection.Equalizer)
        val (musicRows, appRows) = Categories.partition { it.section in music }
        MvSettingsGroup(Modifier.mvIn(2), stringResource(R.string.settings_group_music)) { musicRows.forEach { HubRow(it, onOpen) } }
        MvSettingsGroup(Modifier.mvIn(3), stringResource(R.string.settings_group_app)) { appRows.forEach { HubRow(it, onOpen) } }
        AccountCardsSection(
            rows = accounts,
            onOpenProvider = { p -> if (accountModel != null) flowFor = p else onOpen(SettingsSection.Accounts) },
            modifier = Modifier.mvIn(4),
        )
        MvSettingsGroup(Modifier.mvIn(5), stringResource(R.string.settings_group_about)) {
            FeedbackRow(R.string.about_title, R.string.about_hint) { showAbout = true }
            if (id.my.aurely.app.feedback.FeedbackApi.available) {
                FeedbackRow(R.string.official_chat_title, R.string.official_chat_hint) { id.my.aurely.app.feedback.OfficialChatApi.open.value = true }
                FeedbackRow(R.string.feedback_title, R.string.feedback_hint) { showFeedback = true }
            }
            if (isAdmin) FeedbackRow(R.string.admin_title, R.string.admin_hint) { showAdmin = true }
            Legal.forEach { HubRow(it, onOpen) }
        }
    }
}

@Composable
internal fun AurelyAccountEntry(
    profile: id.my.aurely.app.ui.image.AccountProfileUi?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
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
            id.my.aurely.app.ui.image.ProfileAvatar(
                photoUrl = profile.photoUrl,
                name = profile.name,
                size = avatarSize,
                description = stringResource(R.string.acct_profile_photo),
                localUri = profile.localAvatar,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (profile.loading) {
                    id.my.aurely.app.designsystem.MvSpinner(color = c.inkMuted, size = 18.dp)
                } else BasicText(
                    profile.name,
                    style = MvTheme.type.button.copy(color = c.ink),
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
                if (profile.userId == id.my.aurely.app.ui.image.GUEST_AVATAR_ID) {
                    BasicText(stringResource(R.string.guest_card_hint), style = MvTheme.type.caption.copy(color = c.inkMuted))
                }
                if (!profile.loading && !profile.email.isNullOrBlank()) {
                    FitOneLineText(profile.email, MvTheme.type.caption.copy(color = c.inkMuted))
                }
            }
        } else {
            Box(
                Modifier.size(avatarSize).clip(androidx.compose.foundation.shape.CircleShape)
                    .background(c.accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                id.my.aurely.app.designsystem.Bloub(
                    id.my.aurely.app.designsystem.BloubMood.Idle,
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
private fun FeedbackRow(
    title: Int,
    hint: Int,
    onClick: () -> Unit,
) {
    val c = MvTheme.colors
    val source = remember { MutableInteractionSource() }
    val shape = MvTheme.shapes.surface
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .mvPressScale(source)
                .heightIn(min = MvTheme.dims.touch)
                .clip(shape)
                .mvFocusRing(source, shape)
                .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MvIcon(SettingsIcons.FileText, contentDescription = null, tint = c.ink, size = MvTheme.dims.icon)
        Column(Modifier.weight(1f)) {
            BasicText(stringResource(title), style = MvTheme.type.button.copy(color = c.ink))
            BasicText(
                stringResource(hint),
                style = MvTheme.type.caption.copy(color = c.inkMuted),
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
        MvIcon(MvIcons.ChevronRight, contentDescription = null, tint = c.inkMuted, size = MvTheme.dims.icon)
    }
}

@Composable
private fun HubRow(
    entry: HubEntry,
    onOpen: (SettingsSection) -> Unit,
) {
    val c = MvTheme.colors
    val ready = entry.section in ImplementedSections
    val source = remember { MutableInteractionSource() }
    val shape = MvTheme.shapes.surface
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
            BasicText(stringResource(entry.section.titleRes()), style = MvTheme.type.button.copy(color = c.ink))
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
