package com.musicverse.app.ui.settings

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.calculateStartPadding
import com.musicverse.app.MusicVerseApp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvLiquidGlass
import com.musicverse.app.shell.MvHideShellHeader
import com.musicverse.app.shell.ShellIcons
import com.musicverse.app.ui.image.AvatarCropDialog
import com.musicverse.app.ui.image.GUEST_AVATAR_ID
import com.musicverse.app.ui.image.ProfileAvatar
import com.musicverse.shared.together.TOGETHER_MAX_NAME
import com.musicverse.shared.together.cleanMemberName
import kotlinx.coroutines.launch

/** Akun tamu (belum masuk): ganti nama dan foto yang tersimpan di HP ini, lalu tombol sambungkan ke Google. */
@Composable
internal fun GuestAccountPage(
    contentPadding: PaddingValues,
    onUp: () -> Unit,
    onConnectGoogle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as MusicVerseApp }
    val store = app.profileAvatarStore
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val c = MvTheme.colors

    val savedName by app.guestProfileStore.name.collectAsState()
    val avatars by store.avatars.collectAsState()
    val photo = avatars[GUEST_AVATAR_ID]
    var draft by remember(savedName) { mutableStateOf(savedName.orEmpty()) }
    LaunchedEffect(Unit) {
        app.guestProfileStore.load()
        store.load(GUEST_AVATAR_ID)
    }

    var cropUri by remember { mutableStateOf<android.net.Uri?>(null) }
    val pickPhoto =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picked ->
            if (picked != null) {
                scope.launch {
                    if (store.isStaticImage(context, picked)) cropUri = picked else store.import(context, picked, GUEST_AVATAR_ID)
                }
            }
        }
    fun pick() = pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    cropUri?.let { uri ->
        AvatarCropDialog(
            uri = uri,
            onCancel = { cropUri = null },
            onDone = { jpeg ->
                cropUri = null
                scope.launch { store.importCropped(jpeg, GUEST_AVATAR_ID) }
            },
        )
    }

    val clean = cleanMemberName(draft)
    val canSave = clean != null && clean.length >= 3 && clean != savedName

    fun save() {
        if (!canSave) return
        focus.clearFocus()
        scope.launch { app.guestProfileStore.save(draft) }
    }

    BackHandler(onBack = onUp)
    MvHideShellHeader()

    Column(
        modifier
            .fillMaxSize()
            .background(c.bg)
            .statusBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(bottom = contentPadding.calculateBottomPadding() + 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AccountTopBar(
            icon = ShellIcons.ArrowLeft,
            iconDescription = stringResource(R.string.nav_settings),
            enabled = true,
            onClick = onUp,
            bleed = contentPadding.calculateStartPadding(LayoutDirection.Ltr) + 18.dp - EDGE_INSET,
        )
        Box(Modifier.size(100.dp).border(2.dp, c.accent.copy(alpha = 0.65f), CircleShape).padding(4.dp)) {
            ProfileAvatar(
                photoUrl = null,
                name = savedName ?: stringResource(R.string.guest_label),
                size = 92.dp,
                description = stringResource(R.string.acct_profile_photo),
                localUri = photo,
                modifier = Modifier.clickable(role = Role.Button) { pick() },
            )
        }
        MvButton(text = stringResource(R.string.acct_change_photo), onClick = { pick() }, variant = MvButtonVariant.Secondary)
        BasicText(
            stringResource(R.string.guest_hint),
            style = MvTheme.type.caption.copy(color = c.inkMuted, textAlign = TextAlign.Center),
        )
        Spacer(Modifier.height(4.dp))
        Column(
            Modifier.fillMaxWidth().mvLiquidGlass(MvTheme.shapes.card).padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BasicText(stringResource(R.string.acct_username_label), style = MvTheme.type.label.copy(color = c.accent))
            BasicTextField(
                value = draft,
                onValueChange = { draft = it.take(TOGETHER_MAX_NAME) },
                singleLine = true,
                textStyle = MvTheme.type.bodyLarge.copy(color = c.ink),
                cursorBrush = SolidColor(c.accent),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { save() }),
                modifier = Modifier.fillMaxWidth().mvLiquidGlass(CircleShape).padding(horizontal = 16.dp, vertical = 12.dp),
                decorationBox = { inner ->
                    Box {
                        if (draft.isEmpty()) {
                            BasicText(stringResource(R.string.guest_name_hint), style = MvTheme.type.bodyLarge.copy(color = c.inkMuted))
                        }
                        inner()
                    }
                },
            )
            MvButton(
                text = stringResource(R.string.acct_save),
                onClick = { save() },
                enabled = canSave,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        MvButton(
            text = stringResource(R.string.guest_connect),
            onClick = {
                // Nama yang sudah diketik ikut disimpan, supaya itu yang ditawarkan sesudah masuk.
                if (canSave) save()
                app.guestUpgrade.askAgain()
                onConnectGoogle()
            },
            variant = MvButtonVariant.Secondary,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
