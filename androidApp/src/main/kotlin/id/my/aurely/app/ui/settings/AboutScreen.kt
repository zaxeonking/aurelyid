package id.my.aurely.app.ui.settings

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import id.my.aurely.app.AlertPrefs
import id.my.aurely.app.BuildConfig
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.Bloub
import id.my.aurely.app.designsystem.BloubMood
import id.my.aurely.app.designsystem.MvBlockCompactTitle
import id.my.aurely.app.designsystem.MvIcon
import id.my.aurely.app.designsystem.MvIcons
import id.my.aurely.app.designsystem.MvSettingSwitchRow
import id.my.aurely.app.designsystem.MvSettingsGroup
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.designsystem.mvFocusRing
import id.my.aurely.app.designsystem.mvIn
import id.my.aurely.app.designsystem.mvPressScale
import id.my.aurely.app.designsystem.mvStrokeIcon
import id.my.aurely.app.feedback.FeedbackApi
import id.my.aurely.app.update.UpdateNotifier

private const val WEBSITE_URL = "https://aurely.my.id"
private const val SOURCE_URL = "https://github.com/zaxeonking/aurelyid"
private const val WEB_SOURCE_URL = "https://github.com/zaxeonking/aurely"
private const val LICENSE_URL = "$SOURCE_URL/blob/HEAD/LICENSE"

// Nama dan akun pembuat. Yang kosong tidak ditampilkan.
private const val MAKER_NAME = "ZIKZZZ.DEV"
private val MAKER_LINKS: List<Triple<String, String, String>> =
    listOf(
        Triple("Instagram", "@azrix.dev", "https://www.instagram.com/azrix.dev"),
        Triple("TikTok", "@azrix_xxx", "https://www.tiktok.com/@azrix_xxx"),
        Triple("Telegram", "@azrix_dev", "https://t.me/azrix_dev"),
    )

// Tempel link Saweria/Trakteer di sini. Selama kosong, tombol dukungan tidak tampil.
private const val DONATE_URL = ""

private val Globe = mvStrokeIcon(
    "Globe",
    "M3 12 C3 7 7 3 12 3 C17 3 21 7 21 12 C21 17 17 21 12 21 C7 21 3 17 3 12 Z M3 12 H21 M12 3 C6.5 8 6.5 16 12 21 M12 3 C17.5 8 17.5 16 12 21",
)
private val Code = mvStrokeIcon("Code", "M8 7 L3 12 L8 17 M16 7 L21 12 L16 17")

@Composable
internal fun AboutScreen(
    contentPadding: PaddingValues,
    onUp: () -> Unit,
    onCheckUpdate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    val uri = LocalUriHandler.current
    fun open(url: String) {
        runCatching { uri.openUri(url) }
    }
    val context = LocalContext.current
    var updateNotif by remember { mutableStateOf(AlertPrefs.updateNotif(context)) }
    var crashReport by remember { mutableStateOf(AlertPrefs.crashReport(context)) }
    var showFeedback by rememberSaveable { mutableStateOf(false) }
    if (showFeedback) {
        FeedbackScreen(contentPadding = contentPadding, onUp = { showFeedback = false }, modifier = modifier)
        return
    }
    BackHandler(onBack = onUp)
    MvBlockCompactTitle()

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = contentPadding.calculateStartPadding(LayoutDirection.Ltr),
                    end = contentPadding.calculateEndPadding(LayoutDirection.Ltr),
                    top = contentPadding.calculateTopPadding() + 8.dp,
                    bottom = contentPadding.calculateBottomPadding() + 32.dp,
                ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SettingsHeader(stringResource(R.string.nav_settings), onUp, stringResource(R.string.about_title))

        // Bloub jadi pusat halaman; bisa diketuk.
        Column(
            Modifier.mvIn(1).fillMaxWidth().padding(vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Bloub(BloubMood.Idle, size = 112.dp, body = c.accent, eye = c.bg, playful = true)
            BasicText("Aurely", style = MvTheme.type.settingsTitle.copy(color = c.ink), modifier = Modifier.padding(top = 8.dp))
            BasicText(
                stringResource(R.string.about_version, BuildConfig.VERSION_NAME),
                style = MvTheme.type.caption.copy(color = c.inkMuted),
            )
            BasicText(stringResource(R.string.about_tagline), style = MvTheme.type.body.copy(color = c.inkMuted))
        }

        MvSettingsGroup(Modifier.mvIn(2), stringResource(R.string.about_maker)) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                if (MAKER_NAME.isNotBlank()) BasicText(MAKER_NAME, style = MvTheme.type.button.copy(color = c.ink))
                BasicText(stringResource(R.string.about_maker_body), style = MvTheme.type.caption.copy(color = c.inkMuted))
            }
            MAKER_LINKS.forEach { (label, handle, url) -> AboutRow(Globe, label, handle) { open(url) } }
            if (DONATE_URL.isNotBlank()) {
                AboutRow(MvIcons.Heart, stringResource(R.string.about_support)) { open(DONATE_URL) }
            }
        }

        MvSettingsGroup(Modifier.mvIn(3)) {
            AboutRow(SettingsIcons.RefreshCw, stringResource(R.string.about_check_update), onClick = onCheckUpdate)
            if (FeedbackApi.available) {
                AboutRow(SettingsIcons.FileText, stringResource(R.string.about_report)) { showFeedback = true }
            }
        }

        MvSettingsGroup(Modifier.mvIn(4), stringResource(R.string.about_alerts)) {
            MvSettingSwitchRow(
                checked = updateNotif,
                onCheckedChange = { on ->
                    updateNotif = on
                    AlertPrefs.setUpdateNotif(context, on)
                    if (!on) UpdateNotifier(context).cancel()
                },
                icon = SettingsIcons.Bell,
                label = stringResource(R.string.about_update_notif),
                hint = stringResource(R.string.about_update_notif_hint),
            )
            MvSettingSwitchRow(
                checked = crashReport,
                onCheckedChange = { on ->
                    crashReport = on
                    AlertPrefs.setCrashReport(context, on)
                },
                icon = SettingsIcons.FileText,
                label = stringResource(R.string.about_crash_report),
                hint = stringResource(R.string.about_crash_report_hint),
            )
        }

        MvSettingsGroup(Modifier.mvIn(5)) {
            AboutRow(Globe, stringResource(R.string.about_website), "aurely.my.id") { open(WEBSITE_URL) }
            AboutRow(Code, stringResource(R.string.about_source), "GitHub") { open(SOURCE_URL) }
            AboutRow(Code, stringResource(R.string.about_source_web), "GitHub") { open(WEB_SOURCE_URL) }
            AboutRow(SettingsIcons.ShieldCheck, stringResource(R.string.about_license), "GPL-3.0") { open(LICENSE_URL) }
        }

        BasicText(
            stringResource(R.string.about_free_note),
            style = MvTheme.type.caption.copy(color = c.inkMuted),
            modifier = Modifier.mvIn(6).padding(horizontal = 16.dp),
        )
    }
}

@Composable
private fun AboutRow(
    icon: ImageVector,
    title: String,
    value: String? = null,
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
        MvIcon(icon, contentDescription = null, tint = c.ink, size = MvTheme.dims.icon)
        BasicText(title, style = MvTheme.type.button.copy(color = c.ink), modifier = Modifier.weight(1f))
        if (value != null) BasicText(value, style = MvTheme.type.caption.copy(color = c.inkMuted))
        MvIcon(MvIcons.ChevronRight, contentDescription = null, tint = c.inkMuted, size = MvTheme.dims.icon)
    }
}
