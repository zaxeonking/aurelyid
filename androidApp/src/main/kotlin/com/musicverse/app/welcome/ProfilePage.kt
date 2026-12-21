package com.musicverse.app.welcome

import com.musicverse.app.firebase.pushLocal
import com.musicverse.app.designsystem.MvIcons
import androidx.compose.foundation.shape.CircleShape
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.musicverse.app.MusicVerseApp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.ui.image.AvatarCropDialog
import com.musicverse.app.ui.image.AvatarImportResult
import com.musicverse.app.ui.image.GUEST_AVATAR_ID
import com.musicverse.app.ui.image.ProfileAvatar
import com.musicverse.app.ui.image.rememberAccountProfile
import com.musicverse.app.ui.image.rememberDisplayProfile
import com.musicverse.shared.together.TOGETHER_MAX_NAME
import kotlinx.coroutines.launch

/**
 * Layar "Make It Yours". Guest mengisi nama (wajib) dan foto (opsional, tanpa foto = inisial).
 * Akun hanya melihat profil yang sudah ada; mengubahnya tetap lewat Pengaturan.
 */
@Composable
internal fun ProfilePage(
    app: MusicVerseApp,
    name: String,
    onName: (String) -> Unit,
) {
    val c = MvTheme.colors
    val account = rememberAccountProfile()
    Badge(UserIcon)
    Title(stringResource(R.string.ob_profile_title))
    Body(stringResource(if (account != null) R.string.ob_profile_account else R.string.ob_profile_guest))
    Spacer(Modifier.height(24.dp))
    val context = LocalContext.current
    val appContext = context.applicationContext
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val store = app.profileAvatarStore
    var error by remember { mutableStateOf<Int?>(null) }
    fun report(result: AvatarImportResult) {
        error =
            when (result) {
                is AvatarImportResult.Ok -> null
                AvatarImportResult.TooLarge -> R.string.acct_avatar_too_large
                AvatarImportResult.Unsupported -> R.string.acct_avatar_unsupported
                AvatarImportResult.Failed -> R.string.acct_avatar_failed
            }
    }
    // Dipakai akun Google maupun Guest.
    val avatarId = account?.userId ?: GUEST_AVATAR_ID
    suspend fun done(result: AvatarImportResult) {
        report(result)
        // Akun: tandai berubah lalu unggah, sama seperti di halaman Akun.
        if (account != null && result is AvatarImportResult.Ok) {
            store.markChanged(account.userId)
            val cloud = app.profileAvatarCloud
            if (cloud.configured) cloud.pushLocal(store, account.userId)
        }
    }
    var cropUri by remember { mutableStateOf<android.net.Uri?>(null) }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picked ->
            if (picked != null) {
                scope.launch {
                    if (store.isStaticImage(appContext, picked)) {
                        cropUri = picked
                    } else {
                        done(store.import(appContext, picked, avatarId))
                    }
                }
            }
        }
    cropUri?.let { uri ->
        AvatarCropDialog(
            uri = uri,
            onCancel = { cropUri = null },
            onDone = { jpeg ->
                cropUri = null
                scope.launch { done(store.importCropped(jpeg, avatarId)) }
            },
        )
    }

    if (account != null) {
        com.musicverse.app.ui.image.IdentityCard(account.name, account.photoUrl, account.localAvatar, onEdit = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
        Spacer(Modifier.height(16.dp))
        if (account.loading) {
            com.musicverse.app.designsystem.MvLoadingDots()
        } else {
            BasicText(account.name, style = MvTheme.type.sectionTitle.copy(color = c.ink, textAlign = TextAlign.Center))
        }
        error?.let { Body(stringResource(it)) }
        return
    }

    // Memuat nama dan foto Guest yang sudah tersimpan (mis. kembali ke layar ini).
    val saved = rememberDisplayProfile()
    LaunchedEffect(saved?.name) {
        val stored = saved?.name
        if (name.isEmpty() && stored != null) onName(stored)
    }
    // Sebelum nama disimpan belum ada profil Guest, jadi foto dibaca langsung dari penyimpanannya.
    val avatars by store.avatars.collectAsState()
    val photo = avatars[GUEST_AVATAR_ID]
    LaunchedEffect(Unit) { store.load(GUEST_AVATAR_ID) }

    com.musicverse.app.ui.image.IdentityCard(name, null, photo, onEdit = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
    Spacer(Modifier.height(12.dp))
    MvButton(
        text = stringResource(R.string.ob_profile_pick),
        onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        variant = MvButtonVariant.Secondary,
        minHeight = 40.dp,
    )
    if (photo != null) {
        Spacer(Modifier.height(8.dp))
        MvButton(
            text = stringResource(R.string.ob_profile_initial),
            onClick = {
                error = null
                scope.launch { store.remove(GUEST_AVATAR_ID) }
            },
            variant = MvButtonVariant.Secondary,
            minHeight = 40.dp,
        )
    }
    error?.let { Body(stringResource(it)) }
    Spacer(Modifier.height(20.dp))
    Box(
        Modifier.fillMaxWidth().clip(CircleShape).background(c.card).padding(horizontal = 20.dp, vertical = 16.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (name.isEmpty()) {
            BasicText(stringResource(R.string.ob_profile_hint), style = MvTheme.type.bodyLarge.copy(color = c.inkFaint))
        }
        BasicTextField(
            value = name,
            onValueChange = { onName(it.take(TOGETHER_MAX_NAME)) },
            singleLine = true,
            textStyle = MvTheme.type.bodyLarge.copy(color = c.ink),
            cursorBrush = SolidColor(c.accent),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
