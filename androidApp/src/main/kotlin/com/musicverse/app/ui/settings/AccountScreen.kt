@file:OptIn(ExperimentalFoundationApi::class)

package com.musicverse.app.ui.settings

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import com.musicverse.app.designsystem.mvLiquidGlass
import com.musicverse.app.shell.MvHideShellHeader
import com.musicverse.app.shell.ShellIcons
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.musicverse.app.MusicVerseApp
import com.musicverse.app.R
import com.musicverse.app.ui.image.AvatarCropDialog
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvConfirmDialog
import com.musicverse.app.designsystem.MvNoticePopup
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvIn
import com.musicverse.app.designsystem.mvPopIn
import com.musicverse.app.designsystem.mvPressScale
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.firebase.AvatarCloudUpload
import com.musicverse.app.firebase.dropCloud
import com.musicverse.app.firebase.pushLocal
import com.musicverse.app.firebase.reconcile
import com.musicverse.app.shell.MvLogoMark
import com.musicverse.app.ui.image.AvatarImportResult
import com.musicverse.app.ui.image.ProfileAvatar
import com.musicverse.app.ui.search.BackPill
import kotlinx.coroutines.launch

/**
 * Halaman Akun MusicVerse (dibuka dari kotak "Account" di Pengaturan).
 *
 * - Belum masuk: halaman akun tamu ([GuestAccountPage]); tombol "Sambungkan ke Google" membuka layar masuk
 *   ([AccountGoogleLoginScreen]); setelah berhasil halaman ini otomatis berisi profil.
 * - Sudah masuk: foto profil di tengah atas, di bawahnya username, lalu kotak ganti username, kotak Sign out, dan
 *   "Remove account" sebagai teks biasa (tanpa kotak).
 *
 * Latar bergambar Bumi ([AccountEarthHero]) memakai warna tema aktif. Semua kotak/tombol memakai liquid glass
 * ([mvLiquidGlass]); header aplikasi diganti bilah atas sendiri ([AccountTopBar]).
 */
@Composable
fun AccountScreen(
    model: AccountAuthModel,
    contentPadding: PaddingValues,
    onUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Selalu gelap seperti angkasa, apa pun tema (aksen tetap ikut tema).
    com.musicverse.app.designsystem.MvDarkScope { AccountScreenBody(model, contentPadding, onUp, modifier) }
}

private enum class AccountPage { Guest, Login, SignedIn }

@Composable
private fun AccountScreenBody(
    model: AccountAuthModel,
    contentPadding: PaddingValues,
    onUp: () -> Unit,
    modifier: Modifier,
) {
    val ui by model.ui.collectAsState()
    // Belum masuk: halaman akun tamu dulu; layar masuk Google hanya setelah tombol sambungkan ditekan. X / Back di layar
    // masuk kembali ke halaman tamu. Setelah berhasil masuk, halaman berganti ke profil dengan memudar.
    var connecting by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(ui.session != null) { if (ui.session != null) connecting = false }
    val page =
        when {
            ui.session != null -> AccountPage.SignedIn
            connecting -> AccountPage.Login
            else -> AccountPage.Guest
        }
    Crossfade(
        targetState = page,
        animationSpec = tween(MvTheme.motion.ms(320)),
        label = "accountSignedIn",
    ) { shown ->
        when (shown) {
            AccountPage.Guest -> GuestAccountPage(contentPadding, onUp, onConnectGoogle = { connecting = true }, modifier = modifier)
            AccountPage.Login -> AccountGoogleLoginScreen(model = model, onClose = { connecting = false }, modifier = modifier)
            AccountPage.SignedIn -> SignedInPage(model, contentPadding, onUp, modifier)
        }
    }
}

@Composable
private fun SignedInPage(
    model: AccountAuthModel,
    contentPadding: PaddingValues,
    onUp: () -> Unit,
    modifier: Modifier,
) {
    val ui by model.ui.collectAsState()
    // Sesi bisa hilang sesaat sebelum Crossfade di atas berganti (keluar): jangan gambar apa pun di frame itu.
    if (ui.session == null) return
    BackHandler(enabled = !ui.busy, onBack = onUp)
    // Header aplikasi (logo + gear) disembunyikan; bilah atas halaman ini (tombol kembali + judul) menggantikannya.
    MvHideShellHeader()

    val c = MvTheme.colors
    val appContext = LocalContext.current
    // Keluar/hapus akun mengosongkan sesi selagi layar ini masih tersusun: jangan crash, layar ditutup oleh navigasi.
    val session = ui.session ?: return

    LaunchedEffect(session.userId) { model.refreshPasskeyStatus() }
    MvNoticePopup(value = ui.message, ok = { ui.messageOk }, text = { it }, onDismiss = model::consumeMessage)

    val keyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    Box(modifier.fillMaxSize().background(c.bg)) {
        // Latar SAMA dengan layar masuk: Bumi di dasar layar (lengkap dengan lampu kota & awan), naik pelan + memudar masuk.
        val reduce = MvTheme.motion.reduce
        val rise = remember { androidx.compose.animation.core.Animatable(if (reduce) 1f else 0f) }
        LaunchedEffect(Unit) {
            if (!reduce) rise.animateTo(1f, tween(900, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        }
        AccountEarthHero(
            Modifier
                .align(Alignment.BottomCenter)
                .graphicsLayer {
                    alpha = rise.value
                    translationY = (1f - rise.value) * 80.dp.toPx()
                },
            height = 560.dp,
            horizon = 0.60f,
            atBottom = true,
        )

        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                // Papan ketik terbuka (ganti username): area gulir menyusut setinggi keyboard supaya kolom nama bisa
                // digulir ke atas keyboard (edge-to-edge: adjustResize saja tidak mengecilkan layar).
                .imePadding()
                // Halaman TERKUNCI (tidak bisa digulir) kecuali papan ketik terbuka, supaya kolom username tetap bisa dijangkau.
                .verticalScroll(rememberScrollState(), enabled = keyboardOpen)
                .padding(
                    start = contentPadding.calculateStartPadding(LayoutDirection.Ltr) + 18.dp,
                    end = contentPadding.calculateEndPadding(LayoutDirection.Ltr) + 18.dp,
                    bottom = contentPadding.calculateBottomPadding() + 24.dp,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AccountTopBar(
                icon = ShellIcons.ArrowLeft,
                iconDescription = stringResource(R.string.nav_settings),
                enabled = !ui.busy,
                onClick = onUp,
                bleed = contentPadding.calculateStartPadding(LayoutDirection.Ltr) + 18.dp - EDGE_INSET,
            )
            SignedInContent(model, ui, session, appContext)
        }
    }
}

// ---------- Sudah masuk ----------

@Composable
private fun SignedInContent(
    model: AccountAuthModel,
    ui: AccountAuthUi,
    session: FirebaseAccountProfile,
    appContext: android.content.Context,
) {
    val c = MvTheme.colors
    val userId = session.userId
    val app = remember(appContext) { appContext.applicationContext as MusicVerseApp }
    val avatarStore = remember { app.profileAvatarStore }
    val avatarCloud = remember { app.profileAvatarCloud }
    val customAvatars by avatarStore.avatars.collectAsState()
    val customAvatar = customAvatars[userId]
    val scope = rememberCoroutineScope()
    var avatarNote by remember { mutableStateOf<AvatarNote?>(null) }

    // Foto/nama tampil setelah semuanya selesai dimuat (tanpa kedipan foto Google -> foto kustom).
    var avatarReady by remember(userId) { mutableStateOf(false) }
    LaunchedEffect(userId) {
        try {
            avatarStore.load(userId)
            if (avatarCloud.configured) {
                kotlinx.coroutines.withTimeoutOrNull(6_000L) { avatarCloud.reconcile(avatarStore, userId) }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("MusicVerseAuth", "Failed to load profile photo", e)
        } finally {
            avatarReady = true
        }
    }
    val profileReady = avatarReady && !ui.profileLoading

    val sAnimatedSet = stringResource(R.string.acct_avatar_animated_set)
    val sChanged = stringResource(R.string.acct_avatar_changed)
    val sSynced = stringResource(R.string.acct_avatar_synced)
    val sSyncLogin = stringResource(R.string.acct_avatar_sync_login)
    val sSyncTooLarge = stringResource(R.string.acct_avatar_sync_toolarge)
    val sTooLarge = stringResource(R.string.acct_avatar_too_large)
    val sUnsupported = stringResource(R.string.acct_avatar_unsupported)
    val sFailed = stringResource(R.string.acct_avatar_failed)
    val sBackGoogle = stringResource(R.string.acct_back_google_photo)
    val sBackGoogleCloud = stringResource(R.string.acct_back_google_photo_cloud)
    // Hasil import (dari editor crop atau GIF/WebP bergerak yang disalin apa adanya) -> catatan + unggah ke cloud.
    suspend fun finishAvatarImport(result: AvatarImportResult) {
        avatarNote =
            when (result) {
                is AvatarImportResult.Ok -> {
                    avatarStore.markChanged(userId)
                    val base = if (result.animated) sAnimatedSet else sChanged
                    val up = if (avatarCloud.configured) avatarCloud.pushLocal(avatarStore, userId) else null
                    when (up) {
                        null -> AvatarNote(base, true)
                        is AvatarCloudUpload.Ok -> AvatarNote("$base $sSynced", true)
                        is AvatarCloudUpload.NeedLogin -> AvatarNote("$base $sSyncLogin", true)
                        is AvatarCloudUpload.TooLarge -> AvatarNote("$base $sSyncTooLarge", true)
                        is AvatarCloudUpload.Failed -> AvatarNote("$base " + appContext.getString(R.string.acct_avatar_sync_failed, up.reason), true)
                    }
                }
                AvatarImportResult.TooLarge -> AvatarNote(sTooLarge, false)
                AvatarImportResult.Unsupported -> AvatarNote(sUnsupported, false)
                AvatarImportResult.Failed -> AvatarNote(sFailed, false)
            }
    }

    // Foto diam yang baru dipilih -> editor crop (geser/zoom/putar). Null = editor tertutup.
    var cropUri by remember { mutableStateOf<android.net.Uri?>(null) }
    val pickAvatar =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picked ->
            if (picked != null) {
                scope.launch {
                    if (avatarStore.isStaticImage(appContext, picked)) {
                        cropUri = picked
                    } else {
                        finishAvatarImport(avatarStore.import(appContext, picked, userId))
                    }
                }
            }
        }
    cropUri?.let { u ->
        AvatarCropDialog(
            uri = u,
            onCancel = { cropUri = null },
            onDone = { jpeg ->
                cropUri = null
                scope.launch { finishAvatarImport(avatarStore.importCropped(jpeg, userId)) }
            },
        )
    }
    fun pick() = pickAvatar.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    var username by remember(userId, session.displayName) { mutableStateOf(session.displayName.orEmpty()) }
    var editing by remember(userId) { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val shownName = username.ifBlank { session.email?.substringBefore('@').orEmpty().ifBlank { "Aurely User" } }

    // --- Foto profil di tengah atas ---
    if (!profileReady) {
        Box(Modifier.size(100.dp), contentAlignment = Alignment.Center) { com.musicverse.app.designsystem.MvLoadingDots() }
        Spacer(Modifier.height(80.dp))
    } else {
        Box(Modifier.size(100.dp).mvPopIn(0.8f).border(2.dp, c.accent.copy(alpha = 0.65f), CircleShape).padding(4.dp)) {
            ProfileAvatar(
                photoUrl = session.photoUrl,
                name = shownName,
                size = 92.dp,
                description = stringResource(R.string.acct_profile_photo),
                localUri = customAvatar,
                modifier = Modifier.clickable(role = Role.Button, onClick = ::pick),
            )
        }
        BasicText(
            shownName,
            style = MvTheme.type.pageTitle.copy(fontSize = 28.sp, lineHeight = 34.sp, color = c.ink, textAlign = TextAlign.Center),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 12.dp, start = 8.dp, end = 8.dp).mvIn(1),
        )
        // Email dalam kapsul kaca.
        Box(Modifier.padding(top = 8.dp).mvIn(2).widthIn(max = 300.dp).mvLiquidGlass(CircleShape).padding(horizontal = 14.dp, vertical = 5.dp)) {
            BasicText(
                session.email.orEmpty(),
                style = MvTheme.type.caption.copy(color = c.ink.copy(alpha = 0.85f), textAlign = TextAlign.Center),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(Modifier.padding(top = 10.dp).mvIn(3).animateContentSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassPill(stringResource(R.string.acct_change_photo), onClick = ::pick, accent = true, compact = true)
            if (customAvatar != null) {
                GlassPill(
                    stringResource(R.string.acct_use_google_photo),
                    onClick = {
                        scope.launch {
                            avatarStore.remove(userId)
                            avatarStore.markChanged(userId)
                            val gone = !avatarCloud.configured || avatarCloud.dropCloud(avatarStore, userId)
                            avatarNote =
                                AvatarNote(
                                    if (gone) sBackGoogle else sBackGoogleCloud,
                                    true,
                                )
                        }
                    },
                    compact = true,
                )
            }
        }
        MvNoticePopup(value = avatarNote, ok = { it.ok }, text = { it.text }, onDismiss = { avatarNote = null })
    }
    Spacer(Modifier.height(22.dp))
    if (!profileReady) return

    // --- Kartu username (liquid glass) ---
    val keyboard = LocalSoftwareKeyboardController.current
    val nameFocus = remember { FocusRequester() }
    val nameInView = remember { BringIntoViewRequester() }
    // Teks yang diedit, kursor di akhir (versi String menaruh kursor di awal).
    var draft by remember(userId) { mutableStateOf(TextFieldValue(username, TextRange(username.length))) }
    fun startEdit() {
        draft = TextFieldValue(username, TextRange(username.length))
        editing = true
    }
    fun stopEdit() {
        keyboard?.hide()
        editing = false
    }
    fun save() {
        val name = draft.text
        if (ui.busy || name.trim().length !in 3..40) return
        model.updateDisplayName(name) {
            username = name
            stopEdit()
        }
    }
    // Masuk mode ganti: fokus langsung + keyboard muncul otomatis.
    LaunchedEffect(editing) {
        if (editing) {
            nameFocus.requestFocus()
            keyboard?.show()
        }
    }
    // Setiap tinggi keyboard berubah selama mengedit (muncul / animasinya naik), gulir kartu supaya tepat di atas keyboard.
    val density = LocalDensity.current
    val imeBottom = WindowInsets.ime.getBottom(density)
    LaunchedEffect(editing, imeBottom) {
        if (editing && imeBottom > 0) nameInView.bringIntoView()
    }
    Column(
        Modifier
            .fillMaxWidth()
            .mvIn(4)
            .bringIntoViewRequester(nameInView)
            .mvLiquidGlass(MvTheme.shapes.card)
            .animateContentSize(tween(MvTheme.motion.ms(260), easing = MvTheme.motion.standard))
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BasicText(
            stringResource(R.string.acct_username_label),
            style = MvTheme.type.label.copy(color = c.accent, letterSpacing = 1.6.sp),
        )
        val swapInMs = MvTheme.motion.ms(220)
        val swapOutMs = MvTheme.motion.ms(120)
        AnimatedContent(
            targetState = editing,
            transitionSpec = {
                (fadeIn(tween(swapInMs, delayMillis = swapOutMs / 2)) + scaleIn(tween(swapInMs, delayMillis = swapOutMs / 2), initialScale = 0.96f))
                    .togetherWith(fadeOut(tween(swapOutMs)))
            },
            label = "usernameEdit",
        ) { isEditing ->
            if (isEditing) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BasicTextField(
                        value = draft,
                        onValueChange = { v -> draft = if (v.text.length > 40) v.copy(text = v.text.take(40), selection = TextRange(minOf(v.selection.end, 40))) else v },
                        singleLine = true,
                        textStyle = MvTheme.type.bodyLarge.copy(color = c.ink),
                        cursorBrush = SolidColor(c.accent),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { save() }),
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .focusRequester(nameFocus)
                                .mvLiquidGlass(CircleShape)
                                .padding(horizontal = 16.dp),
                        decorationBox = { inner ->
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                                if (draft.text.isEmpty()) {
                                    BasicText(stringResource(R.string.acct_username_hint), style = MvTheme.type.bodyLarge.copy(color = c.inkMuted))
                                }
                                inner()
                            }
                        },
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassPill(
                            stringResource(R.string.acct_save),
                            onClick = ::save,
                            enabled = !ui.busy && draft.text.trim().length in 3..40,
                            loading = ui.busy,
                            accent = true,
                            modifier = Modifier.weight(1f),
                        )
                        GlassPill(
                            stringResource(R.string.acct_cancel),
                            onClick = ::stopEdit,
                            enabled = !ui.busy,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicText(
                        username.ifBlank { stringResource(R.string.acct_set_username) },
                        style = MvTheme.type.rowTitleHome.copy(color = if (username.isBlank()) c.inkMuted else c.ink),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    GlassPill(stringResource(R.string.acct_change), onClick = ::startEdit, enabled = !ui.busy, accent = true, compact = true)
                }
            }
        }
    }

    Spacer(Modifier.height(10.dp))

    // --- Sign out ---
    val outSource = remember { MutableInteractionSource() }
    Box(
        Modifier
            .fillMaxWidth()
            .mvIn(5)
            .mvPressScale(outSource)
            .mvLiquidGlass(MvTheme.shapes.card)
            .clickable(interactionSource = outSource, indication = null, role = Role.Button, enabled = !ui.busy, onClick = model::logout)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(stringResource(R.string.acct_sign_out), style = MvTheme.type.buttonLarge.copy(color = c.ink))
    }

    // --- Passkey: satu baris ringkas (hapus akun cukup sidik jari / PIN); hanya muncul bila layanan siap ---
    when (ui.passkey) {
        PasskeyStatus.NotSet -> {
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .mvIn(6)
                    // Kartu ini jatuh tepat di atas pendar tepi Bumi yang terang; kaca tembus pandang saja membuat teks
                    // tenggelam. Lapisan gelap di bawah kaca menjaga kontras teks tanpa mengubah tampilan kartu lain.
                    .clip(MvTheme.shapes.card)
                    .background(Color.Black.copy(alpha = 0.58f))
                    .mvLiquidGlass(MvTheme.shapes.card)
                    .padding(start = 18.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    BasicText(stringResource(R.string.acct_passkey_title), style = MvTheme.type.bodyMedium.copy(color = c.ink))
                    BasicText(stringResource(R.string.acct_passkey_short_hint), style = MvTheme.type.caption.copy(color = c.ink.copy(alpha = 0.85f)))
                }
                GlassPill(
                    stringResource(R.string.acct_passkey_create_short),
                    onClick = { model.registerPasskey(appContext, appContext.getString(R.string.default_web_client_id)) },
                    enabled = !ui.busy || ui.creatingPasskey,
                    loading = ui.creatingPasskey,
                    accent = true,
                    compact = true,
                )
            }
        }
        PasskeyStatus.Active -> {
            BasicText(
                stringResource(R.string.account_passkey_active),
                style = MvTheme.type.caption.copy(color = c.inkMuted, textAlign = TextAlign.Center),
                modifier = Modifier.padding(top = 10.dp).mvIn(6),
            )
        }
        PasskeyStatus.Unavailable -> Unit
    }

    // --- Remove account: teks merah biasa, tanpa kotak ---
    BasicText(
        stringResource(R.string.acct_remove_account),
        style = MvTheme.type.button.copy(color = c.danger, textAlign = TextAlign.Center),
        modifier =
            Modifier
                .padding(top = 6.dp)
                .mvIn(7)
                .clickable(enabled = !ui.busy, role = Role.Button) {
                    // Tanpa passkey tidak ada yang perlu dikonfirmasi: model langsung menampilkan petunjuk (buat passkey dulu).
                    if (ui.passkey == PasskeyStatus.Active) confirmDelete = true else model.deleteAccount(appContext)
                }
                .padding(horizontal = 24.dp, vertical = 10.dp),
    )
    if (ui.busy) {
        BasicText(stringResource(R.string.acct_please_wait), style = MvTheme.type.caption.copy(color = c.inkMuted), modifier = Modifier.padding(top = 2.dp))
    }
    if (confirmDelete) {
        MvConfirmDialog(
            title = stringResource(R.string.account_delete_title),
            message = stringResource(R.string.account_delete_message_passkey),
            confirmText = stringResource(R.string.account_delete_confirm),
            dismissText = stringResource(R.string.account_sync_login_cancel),
            onConfirm = {
                confirmDelete = false
                model.deleteAccount(appContext)
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

/** Tombol kapsul liquid glass. [accent] = teks berwarna aksen tema; [compact] = lebih kecil (chip). */
@Composable
private fun GlassPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: Boolean = false,
    compact: Boolean = false,
    loading: Boolean = false,
) {
    val c = MvTheme.colors
    val source = remember { MutableInteractionSource() }
    Box(
        modifier
            .alpha(if (enabled) 1f else 0.5f)
            .mvPressScale(source)
            .mvLiquidGlass(CircleShape)
            .clickable(interactionSource = source, indication = null, role = Role.Button, enabled = enabled, onClick = onClick)
            .padding(horizontal = if (compact) 14.dp else 18.dp, vertical = if (compact) 7.dp else 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Crossfade(targetState = loading, animationSpec = tween(MvTheme.motion.ms(180)), label = "pillLoading") { busy ->
            Box(contentAlignment = Alignment.Center) {
                if (busy) {
                    com.musicverse.app.designsystem.MvLoadingDots(dot = 5.dp, gap = 4.dp)
                } else {
                    BasicText(
                        text,
                        style = MvTheme.type.button.copy(color = if (accent) c.accent else c.ink, fontSize = if (compact) 13.sp else 14.sp),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

private data class AvatarNote(
    val text: String,
    val ok: Boolean,
)
