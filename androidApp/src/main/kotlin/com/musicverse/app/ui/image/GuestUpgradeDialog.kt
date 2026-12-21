package com.musicverse.app.ui.image

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.musicverse.app.MusicVerseApp
import com.musicverse.app.R
import com.musicverse.app.designsystem.LocalMvBackdrop
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvPopupSurface
import kotlinx.coroutines.launch

/** Tawaran satu kali sesudah Guest masuk dengan Google. Tidak tampil untuk pengguna tanpa profil Guest. */
@Composable
fun GuestUpgradeDialog(app: MusicVerseApp) {
    val ui by app.accountAuthModel.ui.collectAsState()
    val session = ui.session ?: return
    // Tunggu nama akun yang sebenarnya selesai dimuat.
    if (ui.profileLoading) return

    val userId = session.userId
    var guestName by remember(userId) { mutableStateOf<String?>(null) }
    LaunchedEffect(userId) {
        val pending = app.guestUpgrade.pendingName(userId)
        // Nama sama dan tidak ada foto tamu = tidak ada yang perlu dipilih.
        if (pending != null && pending == session.displayName?.trim() && !app.guestUpgrade.hasGuestPhoto()) {
            app.guestUpgrade.markAnswered(userId)
        } else {
            guestName = pending
        }
    }
    val guest = guestName ?: return

    val accountName = session.displayName.orEmpty()
    var draft by rememberSaveable(userId) { mutableStateOf(guest) }
    var guestPhoto by remember(userId) { mutableStateOf(false) }
    var usePhoto by rememberSaveable(userId) { mutableStateOf(false) }
    var photoChecked by remember(userId) { mutableStateOf(false) }
    var accountPhoto by remember(userId) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(userId) {
        guestPhoto = app.guestUpgrade.hasGuestPhoto()
        if (guestPhoto) {
            accountPhoto = app.guestUpgrade.accountHasPhoto(userId)
            // Dicentang otomatis hanya bila dipastikan tidak menimpa foto akun.
            usePhoto = accountPhoto == false
            photoChecked = true
        }
    }
    val scope = rememberCoroutineScope()
    var closed by remember(userId) { mutableStateOf(false) }

    fun close(applyPhoto: Boolean) {
        if (closed) return
        closed = true
        if (applyPhoto) app.guestUpgrade.adoptPhoto(userId)
        scope.launch {
            app.guestUpgrade.markAnswered(userId)
            guestName = null
        }
    }

    val c = MvTheme.colors
    val valid = draft.trim().length in 3..40
    val checking = guestPhoto && !photoChecked

    Dialog(
        onDismissRequest = { close(applyPhoto = false) },
        properties = DialogProperties(dismissOnClickOutside = false),
    ) {
        CompositionLocalProvider(LocalMvBackdrop provides null) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(MvTheme.shapes.surface)
                    .mvPopupSurface(MvTheme.shapes.surface)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BasicText(stringResource(R.string.ob_upgrade_title), style = MvTheme.type.emptyTitle.copy(color = c.ink))
                BasicText(stringResource(R.string.ob_upgrade_body), style = MvTheme.type.body.copy(color = c.inkMuted))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MvButton(
                        text = stringResource(R.string.ob_upgrade_guest_name),
                        onClick = { draft = guest },
                        modifier = Modifier.weight(1f),
                        variant = if (draft == guest) MvButtonVariant.Primary else MvButtonVariant.Secondary,
                    )
                    if (accountName.isNotBlank()) {
                        MvButton(
                            text = stringResource(R.string.ob_upgrade_account_name),
                            onClick = { draft = accountName },
                            modifier = Modifier.weight(1f),
                            variant = if (draft == accountName) MvButtonVariant.Primary else MvButtonVariant.Secondary,
                        )
                    }
                }
                Box(Modifier.fillMaxWidth().clip(MvTheme.shapes.rowLarge).background(c.card).padding(14.dp)) {
                    BasicTextField(
                        value = draft,
                        onValueChange = { draft = it.take(40) },
                        singleLine = true,
                        textStyle = MvTheme.type.bodyLarge.copy(color = c.ink),
                        cursorBrush = SolidColor(c.accent),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (!valid) {
                    BasicText(stringResource(R.string.acct_msg_name_length), style = MvTheme.type.caption.copy(color = c.coral))
                }
                if (guestPhoto) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .toggleable(value = usePhoto, enabled = !checking, role = Role.Checkbox, onValueChange = { usePhoto = it })
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.clip(MvTheme.shapes.control).background(if (usePhoto) c.accent else c.inkFaint.copy(alpha = 0.3f)).padding(3.dp),
                        ) {
                            MvIcon(MvIcons.Check, contentDescription = null, tint = if (usePhoto) c.onAccent else c.inkFaint, size = 18.dp)
                        }
                        BasicText(
                            stringResource(
                                when {
                                    checking -> R.string.ob_upgrade_photo_checking
                                    accountPhoto == false -> R.string.ob_upgrade_photo
                                    else -> R.string.ob_upgrade_photo_replace
                                },
                            ),
                            style = MvTheme.type.body.copy(color = c.ink),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                val error = ui.message
                if (error != null && !ui.messageOk) BasicText(error, style = MvTheme.type.caption.copy(color = c.coral))
                MvButton(
                    text = stringResource(R.string.ob_upgrade_save),
                    onClick = {
                        val name = draft.trim()
                        val applyPhoto = usePhoto
                        if (name == accountName) {
                            close(applyPhoto)
                        } else {
                            app.accountAuthModel.updateDisplayName(name) { close(applyPhoto) }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = valid && !checking,
                    loading = ui.busy,
                )
                MvButton(
                    text = stringResource(R.string.ob_upgrade_keep),
                    onClick = { close(applyPhoto = false) },
                    modifier = Modifier.fillMaxWidth(),
                    variant = MvButtonVariant.Secondary,
                )
            }
        }
    }
}
