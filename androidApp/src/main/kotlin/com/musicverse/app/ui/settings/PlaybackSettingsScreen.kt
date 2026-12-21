package com.musicverse.app.ui.settings

import com.musicverse.app.designsystem.MvSettingsGroup
import androidx.compose.foundation.layout.Box
import com.musicverse.app.designsystem.mvIn
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.shared.domain.player.service.MAX_NOTIFICATION_EXTRAS
import com.musicverse.shared.domain.player.service.NotificationExtra
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvSettingSwitchRow
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.ui.player.PlayerIcons
import com.musicverse.app.ui.search.BackPill

/** Layar `/settings/playback` (legacy `PlaybackSettingsPage`): putar otomatis setelah gangguan, acak cerdas, radio otomatis, lalu bagian Lirik. */
@Composable
fun PlaybackSettingsScreen(
    model: PlaybackSettingsModel,
    extrasModel: NotificationExtrasModel,
    pushModel: PushSettingsModel,
    lyricModel: LyricProviderModel,
    scrobbleModel: ScrobbleSettingsModel,
    castModel: com.musicverse.app.cast.CastSettingsModel,
    contentPadding: PaddingValues,
    onUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val prefs by model.prefs.collectAsState()
    val extras by extrasModel.extras.collectAsState()
    val c = MvTheme.colors
    val scroll = rememberScrollState()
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
    ) {
        SettingsHeader(stringResource(R.string.nav_settings), onUp, stringResource(R.string.settings_section_playback), scroll = scroll)
        MvSettingsGroup(title = stringResource(R.string.settings_section_playback_group)) {
            MvSettingSwitchRow(
                modifier = Modifier.mvIn(1),
                checked = prefs.autoResume,
                onCheckedChange = model::setAutoResume,
                icon = SettingsIcons.PhoneCall,
                label = stringResource(R.string.settings_playback_auto_resume),
                hint = stringResource(R.string.settings_playback_auto_resume_hint),
            )
            MvSettingSwitchRow(
                modifier = Modifier.mvIn(2),
                checked = prefs.smartShuffle,
                onCheckedChange = model::setSmartShuffle,
                icon = PlayerIcons.Shuffle,
                label = stringResource(R.string.settings_playback_smart_shuffle),
                hint = stringResource(R.string.settings_playback_smart_shuffle_hint),
            )
            MvSettingSwitchRow(
                modifier = Modifier.mvIn(3),
                checked = prefs.radioAuto,
                onCheckedChange = model::setRadioAuto,
                icon = SettingsIcons.Radio,
                label = stringResource(R.string.settings_playback_radio),
                hint = stringResource(R.string.settings_playback_radio_hint),
            )
            MvSettingSwitchRow(
                modifier = Modifier.mvIn(4),
                checked = prefs.skipSilence,
                onCheckedChange = model::setSkipSilence,
                icon = PlayerIcons.SkipNext,
                label = stringResource(R.string.settings_playback_skip_silence),
                hint = stringResource(R.string.settings_playback_skip_silence_hint),
            )
            MvSettingSwitchRow(
                modifier = Modifier.mvIn(5),
                checked = prefs.sponsorBlock,
                onCheckedChange = model::setSponsorBlock,
                icon = SettingsIcons.ShieldCheck,
                label = stringResource(R.string.settings_playback_sponsorblock),
                hint = stringResource(R.string.settings_playback_sponsorblock_hint),
            )
        }
        MvSettingsGroup(title = stringResource(R.string.settings_group_auto)) {
            MvSettingSwitchRow(
                modifier = Modifier.mvIn(5),
                checked = prefs.lyricIndexAuto,
                onCheckedChange = model::setLyricIndexAuto,
                icon = SettingsIcons.FileText,
                label = stringResource(R.string.settings_playback_lyric_index),
                hint = stringResource(R.string.settings_playback_lyric_index_hint),
            )
            MvSettingSwitchRow(
                modifier = Modifier.mvIn(5),
                checked = prefs.discoveryAuto,
                onCheckedChange = model::setDiscoveryAuto,
                icon = SettingsIcons.RefreshCw,
                label = stringResource(R.string.settings_playback_discovery_auto),
                hint = stringResource(R.string.settings_playback_discovery_auto_hint),
            )
        }
        NotificationExtrasSection(extrasModel, extras, Modifier.mvIn(5))
        PushSection(pushModel, Modifier.mvIn(5))
        Box(Modifier.mvIn(6)) { LyricProviderSection(lyricModel) }
        ScrobbleSection(scrobbleModel, Modifier.mvIn(7))
        CastSection(castModel, Modifier.mvIn(8))
    }
}

/** Tombol tambahan notifikasi (Mode ulang, Suka, Acak). Saat sudah [MAX_NOTIFICATION_EXTRAS] terpilih, yang lain terkunci. */
@Composable
private fun NotificationExtrasSection(
    model: NotificationExtrasModel,
    extras: List<NotificationExtra>,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    val full = extras.size >= MAX_NOTIFICATION_EXTRAS
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BasicText(
            stringResource(R.string.settings_notif_extras_title),
            style = MvTheme.type.sectionTitle.copy(color = c.ink),
            modifier = Modifier.semantics { heading() },
        )
        BasicText(
            if (full) {
                stringResource(R.string.settings_notif_extras_full, MAX_NOTIFICATION_EXTRAS)
            } else {
                stringResource(R.string.settings_notif_extras_hint, MAX_NOTIFICATION_EXTRAS)
            },
            style = MvTheme.type.caption.copy(color = c.inkMuted),
        )
        MvSettingSwitchRow(
            checked = NotificationExtra.Repeat in extras,
            onCheckedChange = { model.setExtra(NotificationExtra.Repeat, it) },
            icon = PlayerIcons.Repeat,
            label = stringResource(R.string.settings_notif_extra_repeat),
            hint = stringResource(R.string.settings_notif_extra_repeat_hint),
            enabled = NotificationExtra.Repeat in extras || !full,
        )
        MvSettingSwitchRow(
            checked = NotificationExtra.Like in extras,
            onCheckedChange = { model.setExtra(NotificationExtra.Like, it) },
            icon = MvIcons.Heart,
            label = stringResource(R.string.settings_notif_extra_like),
            hint = stringResource(R.string.settings_notif_extra_like_hint),
            enabled = NotificationExtra.Like in extras || !full,
        )
        MvSettingSwitchRow(
            checked = NotificationExtra.Shuffle in extras,
            onCheckedChange = { model.setExtra(NotificationExtra.Shuffle, it) },
            icon = PlayerIcons.Shuffle,
            label = stringResource(R.string.settings_notif_extra_shuffle),
            hint = stringResource(R.string.settings_notif_extra_shuffle_hint),
            enabled = NotificationExtra.Shuffle in extras || !full,
        )
    }
}

/** Saklar utama notifikasi dorongan (FCM). Mati = token dihapus dan semua langganan topik dilepas. */
@Composable
private fun PushSection(
    model: PushSettingsModel,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    val on by model.enabled.collectAsState()
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BasicText(
            stringResource(R.string.settings_push_title),
            style = MvTheme.type.sectionTitle.copy(color = c.ink),
            modifier = Modifier.semantics { heading() },
        )
        MvSettingSwitchRow(
            checked = on,
            onCheckedChange = model::setEnabled,
            icon = SettingsIcons.Bell,
            label = stringResource(R.string.settings_push_switch),
            hint = stringResource(R.string.settings_push_hint),
        )
    }
}
