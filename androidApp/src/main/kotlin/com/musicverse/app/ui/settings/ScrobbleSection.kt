package com.musicverse.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvSettingSwitchRow
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.designsystem.MvNoticePopup
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.ui.player.PlayerIcons

@Composable
private fun scrobbleMessageText(message: ScrobbleMessage): String =
    stringResource(
        when (message) {
            ScrobbleMessage.LastFmConnected -> R.string.scrobble_msg_lastfm_ok
            ScrobbleMessage.LastFmFailed -> R.string.scrobble_msg_lastfm_failed
            ScrobbleMessage.ListenBrainzConnected -> R.string.scrobble_msg_lb_ok
            ScrobbleMessage.ListenBrainzInvalid -> R.string.scrobble_msg_lb_invalid
            ScrobbleMessage.NeedKeys -> R.string.scrobble_msg_need_fields
        },
    )

/** Bagian "Scrobbling" di layar Pemutaran: Last.fm (kunci API sendiri + masuk) dan ListenBrainz (token). */
@Composable
fun ScrobbleSection(
    model: ScrobbleSettingsModel,
    modifier: Modifier = Modifier,
) {
    val ui by model.ui.collectAsState()
    val cfg = ui.config
    val c = MvTheme.colors
    var apiKey by remember { mutableStateOf("") }
    var apiSecret by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicText(
            stringResource(R.string.scrobble_title),
            style = MvTheme.type.sectionTitle.copy(color = c.ink),
            modifier = Modifier.padding(top = 12.dp).semantics { heading() },
        )
        BasicText(stringResource(R.string.scrobble_hint), style = MvTheme.type.caption.copy(color = c.inkMuted))

        // ---- Last.fm
        BasicText(stringResource(R.string.scrobble_lastfm), style = MvTheme.type.bodyMedium.copy(color = c.ink))
        if (cfg.lastFmSessionKey.isNotBlank()) {
            BasicText(
                stringResource(R.string.scrobble_signed_in_as, cfg.lastFmUsername),
                style = MvTheme.type.caption.copy(color = c.inkMuted),
            )
            MvSettingSwitchRow(
                checked = cfg.lastFmEnabled,
                onCheckedChange = model::setLastFmEnabled,
                icon = PlayerIcons.Radio,
                label = stringResource(R.string.scrobble_enable),
                hint = stringResource(R.string.scrobble_enable_hint),
            )
            MvSettingSwitchRow(
                checked = cfg.lastFmNowPlaying,
                onCheckedChange = model::setLastFmNowPlaying,
                icon = PlayerIcons.Radio,
                label = stringResource(R.string.scrobble_now_playing),
                hint = stringResource(R.string.scrobble_now_playing_hint),
            )
            MvButton(
                text = stringResource(R.string.scrobble_sign_out),
                onClick = model::logoutLastFm,
                variant = MvButtonVariant.Secondary,
            )
        } else {
            ScrobbleField(apiKey, { apiKey = it }, stringResource(R.string.scrobble_api_key))
            ScrobbleField(apiSecret, { apiSecret = it }, stringResource(R.string.scrobble_api_secret))
            ScrobbleField(user, { user = it }, stringResource(R.string.scrobble_username))
            ScrobbleField(pass, { pass = it }, stringResource(R.string.scrobble_password), secret = true)
            MvButton(
                text = stringResource(R.string.scrobble_sign_in),
                onClick = {
                    model.loginLastFm(apiKey, apiSecret, user, pass)
                    pass = ""
                },
                enabled = !ui.busy,
                loading = ui.busy,
            )
        }

        // ---- ListenBrainz
        BasicText(
            stringResource(R.string.scrobble_listenbrainz),
            style = MvTheme.type.bodyMedium.copy(color = c.ink),
            modifier = Modifier.padding(top = 8.dp),
        )
        if (cfg.listenBrainzToken.isNotBlank()) {
            BasicText(
                stringResource(R.string.scrobble_signed_in_as, cfg.listenBrainzUsername),
                style = MvTheme.type.caption.copy(color = c.inkMuted),
            )
            MvSettingSwitchRow(
                checked = cfg.listenBrainzEnabled,
                onCheckedChange = model::setListenBrainzEnabled,
                icon = PlayerIcons.Radio,
                label = stringResource(R.string.scrobble_enable),
                hint = stringResource(R.string.scrobble_enable_hint),
            )
            MvSettingSwitchRow(
                checked = cfg.listenBrainzNowPlaying,
                onCheckedChange = model::setListenBrainzNowPlaying,
                icon = PlayerIcons.Radio,
                label = stringResource(R.string.scrobble_now_playing),
                hint = stringResource(R.string.scrobble_now_playing_hint),
            )
            MvButton(
                text = stringResource(R.string.scrobble_disconnect),
                onClick = model::disconnectListenBrainz,
                variant = MvButtonVariant.Secondary,
            )
        } else {
            ScrobbleField(token, { token = it }, stringResource(R.string.scrobble_lb_token), secret = true)
            MvButton(
                text = stringResource(R.string.scrobble_connect),
                onClick = {
                    model.connectListenBrainz(token, cfg.listenBrainzBaseUrl)
                    token = ""
                },
                enabled = !ui.busy,
                loading = ui.busy,
            )
        }
        MvNoticePopup(
            value = ui.message,
            ok = { it == ScrobbleMessage.LastFmConnected || it == ScrobbleMessage.ListenBrainzConnected },
            text = { scrobbleMessageText(it) },
            onDismiss = model::dismissMessage,
        )
    }
}

@Composable
private fun ScrobbleField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    secret: Boolean = false,
) {
    val c = MvTheme.colors
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .mvSurface(MvSurfaceRole.Raised, MvTheme.shapes.control, solid = true)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            BasicText(placeholder, style = MvTheme.type.rowTitle.copy(color = c.inkFaint), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = MvTheme.type.rowTitle.copy(color = c.ink),
            cursorBrush = SolidColor(c.accent),
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = if (secret) KeyboardType.Password else KeyboardType.Text),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
