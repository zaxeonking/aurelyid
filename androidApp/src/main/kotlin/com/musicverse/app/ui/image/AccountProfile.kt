package com.musicverse.app.ui.image

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.musicverse.app.MusicVerseApp
import com.musicverse.app.ui.settings.AccountAuthUi
import kotlinx.coroutines.flow.MutableStateFlow

/** Profil akun yang sedang masuk, siap tampil di Beranda dan Pengaturan. */
data class AccountProfileUi(
    val userId: String,
    val name: String,
    val email: String?,
    val photoUrl: String?,
    /** `file://` foto kustom pilihan pengguna (bisa bergerak); menggantikan [photoUrl] bila ada. */
    val localAvatar: String?,
    /** true selama nama dari server belum selesai dimuat: tampilkan penampung, bukan nama sementara. */
    val loading: Boolean = false,
)

/**
 * Profil akun Firebase yang sedang masuk (null = belum masuk, atau dipanggil tanpa [MusicVerseApp] seperti di
 * pratinjau). Nama: displayName, lalu bagian depan email, lalu "Aurely User". Foto kustom dimuat sekali per akun.
 */
@Composable
fun rememberAccountProfile(): AccountProfileUi? {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as? MusicVerseApp }
    val authFlow = remember(app) { app?.accountAuthModel?.ui ?: MutableStateFlow(AccountAuthUi()) }
    val avatarFlow = remember(app) { app?.profileAvatarStore?.avatars ?: MutableStateFlow(emptyMap()) }
    val auth by authFlow.collectAsState()
    val avatars by avatarFlow.collectAsState()
    val session = auth.session
    LaunchedEffect(session?.userId) {
        val id = session?.userId
        if (id != null) app?.profileAvatarStore?.load(id)
    }
    if (session == null) return null
    val name =
        session.displayName?.trim()?.takeIf { it.isNotEmpty() }
            ?: session.email?.substringBefore('@')?.takeIf { it.isNotBlank() }
            ?: "Aurely User"
    return AccountProfileUi(session.userId, name, session.email, session.photoUrl, avatars[session.userId], loading = auth.profileLoading)
}

/**
 * Profil untuk Beranda dan laci menu: akun bila sudah masuk, kalau tidak profil Guest, kalau tidak ada juga null.
 * Kartu Pengaturan juga memakainya; untuk Guest kartunya tetap menyebut bisa disambungkan ke Google.
 */
@Composable
fun rememberDisplayProfile(): AccountProfileUi? {
    val account = rememberAccountProfile()
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as? MusicVerseApp }
    val nameFlow = remember(app) { app?.guestProfileStore?.name ?: MutableStateFlow<String?>(null) }
    val avatarFlow = remember(app) { app?.profileAvatarStore?.avatars ?: MutableStateFlow(emptyMap()) }
    val guestName by nameFlow.collectAsState()
    val avatars by avatarFlow.collectAsState()
    // Dibaca ulang tiap kali muncul: nama bisa diubah lewat Dengar Bareng.
    LaunchedEffect(app, account == null) {
        if (account == null) {
            app?.guestProfileStore?.load()
            app?.profileAvatarStore?.load(GUEST_AVATAR_ID)
        }
    }
    if (account != null) return account
    val name = guestName ?: return null
    return AccountProfileUi(GUEST_AVATAR_ID, name, email = null, photoUrl = null, localAvatar = avatars[GUEST_AVATAR_ID])
}
