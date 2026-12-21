package com.musicverse.app.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.shared.share.parseShareLink

/**
 * Isi sheet "Impor dari tautan" di Pustaka: kolom tempel tautan MusicVerse. "Tempel" membaca papan klip HANYA saat
 * ditekan (Android 13+ menampilkan pemberitahuan baca papan klip, jadi tidak dibaca diam-diam saat sheet dibuka).
 * Tautan yang sah (`https://.../p/<kode>`, `musicverse://p/<kode>`, atau `/p/<kode>`) membuka layar impor; selain
 * itu muncul galat di bawah kolom.
 */
@Composable
fun ImportShareAsk(
    onOpen: (code: String) -> Unit,
    onClose: () -> Unit,
) {
    val c = MvTheme.colors
    val context = LocalContext.current
    var draft by remember { mutableStateOf("") }
    var bad by remember { mutableStateOf(false) }

    fun submit() {
        val code = parseShareLink(draft)
        if (code == null) bad = true else onOpen(code)
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BasicText(stringResource(R.string.shareimport_ask_title), style = MvTheme.type.bodyMedium.copy(color = c.ink))
        Box(
            Modifier
                .fillMaxWidth()
                .clip(MvTheme.shapes.control)
                .mvSurface(MvSurfaceRole.Raised, MvTheme.shapes.control)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            if (draft.isEmpty()) {
                BasicText(stringResource(R.string.shareimport_ask_hint), style = MvTheme.type.body.copy(color = c.inkFaint))
            }
            BasicTextField(
                value = draft,
                onValueChange = {
                    draft = it.take(300)
                    bad = false
                },
                singleLine = true,
                textStyle = MvTheme.type.body.copy(color = c.ink),
                cursorBrush = SolidColor(c.accent),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { submit() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (bad) BasicText(stringResource(R.string.shareimport_ask_bad), style = MvTheme.type.caption.copy(color = c.danger))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MvButton(
                text = stringResource(R.string.shareimport_ask_open),
                onClick = ::submit,
                enabled = draft.isNotBlank(),
            )
            MvButton(
                text = stringResource(R.string.shareimport_ask_paste),
                onClick = {
                    clipboardText(context)?.let {
                        draft = it.trim().take(300)
                        bad = false
                    }
                },
                variant = MvButtonVariant.Secondary,
                leadingIcon = ShareLinkIcons.Clipboard,
            )
            MvButton(stringResource(R.string.plmenu_cancel), onClick = onClose, variant = MvButtonVariant.Secondary)
        }
    }
}
