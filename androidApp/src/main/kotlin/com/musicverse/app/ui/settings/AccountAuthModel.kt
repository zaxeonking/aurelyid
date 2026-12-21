package com.musicverse.app.ui.settings

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.SetOptions
import androidx.annotation.StringRes
import com.musicverse.app.R
import com.musicverse.app.firebase.PasskeyClient
import com.musicverse.app.firebase.PasskeyCredentials
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

data class FirebaseAccountProfile(
    val userId: String,
    val displayName: String?,
    val email: String?,
    val photoUrl: String?,
)

data class AccountAuthUi(
    val session: FirebaseAccountProfile? = null,
    val busy: Boolean = false,
    val message: String? = null,
    /** true = [message] adalah kabar baik (popup hijau); false = galat/peringatan. Tidak bergantung pada bahasa pesan. */
    val messageOk: Boolean = false,
    /** true selama profil (nama tersimpan di Firestore) masih dimuat: UI menunggu, jangan tampilkan nama sementara. */
    val profileLoading: Boolean = false,
    /** Passkey untuk hapus akun: Unavailable = Worker belum siap (baris disembunyikan), NotSet = belum dibuat, Active = sudah ada. */
    val passkey: PasskeyStatus = PasskeyStatus.Unavailable,
    /** true selama pembuatan passkey berjalan (login Google baru + sheet sistem + simpan di Worker): tombol menampilkan spinner. */
    val creatingPasskey: Boolean = false,
)

enum class PasskeyStatus { Unavailable, NotSet, Active }

/** Hapus akun lewat passkey tidak bisa dilanjutkan. Pesannya ditampilkan apa adanya; tidak ada jalur cadangan lewat pemilih akun Google. */
private class PasskeyDeleteFailure(message: String, cause: Throwable? = null) : Exception(message, cause)

class AccountAuthModel(
    private val scope: CoroutineScope,
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
    /** Context aplikasi: dipakai mengambil pesan dari string resource (ikut bahasa perangkat). */
    private val appContext: Context,
    /** Dipanggil setelah akun benar-benar terhapus (userId lama): bersihkan data lokal milik akun itu. */
    private val onAccountDeleted: (String) -> Unit = {},
    /** Hapus data R2 akun (backup + avatar) dengan ID token segar. Gagal = hapus akun dibatalkan dan bisa diulang. */
    private val eraseCloudData: suspend (idToken: String) -> Unit = {},
    /** Dipanggil sebelum data cloud dihapus (menghentikan sync supaya tidak menulis ulang dokumen di tengah penghapusan). */
    private val onBeforeDelete: () -> Unit = {},
    /** Passkey (hapus akun tanpa login ulang Google). null/belum dikonfigurasi = alur Google lama dipakai. */
    private val passkey: PasskeyClient? = null,
) {
    private val state = MutableStateFlow(AccountAuthUi())

    private fun t(@StringRes id: Int, vararg args: Any): String = appContext.getString(id, *args)
    val ui: StateFlow<AccountAuthUi> = state

    init {
        restore()
    }

    private fun profileFromUser(
        user: com.google.firebase.auth.FirebaseUser,
        displayName: String? = user.displayName,
    ) = FirebaseAccountProfile(
        userId = user.uid,
        displayName = displayName,
        email = user.email,
        photoUrl = user.photoUrl?.toString(),
    )

    /** Buang pesan yang sudah ditampilkan (popup ditutup). */
    fun consumeMessage() = state.update { it.copy(message = null, messageOk = false) }

    fun restore() {
        val user = auth.currentUser
        if (user == null) {
            state.value = AccountAuthUi()
            return
        }

        state.update { it.copy(session = profileFromUser(user), profileLoading = true) }

        scope.launch {
            try {
                // Batas waktu supaya loading tidak menggantung bila jaringan macet.
                val snapshot = kotlinx.coroutines.withTimeoutOrNull(PROFILE_TIMEOUT_MS) {
                    firestore.collection("users")
                        .document(user.uid)
                        .get()
                        .await()
                }

                val savedName = snapshot?.getString("displayName")
                    ?.takeIf { it.isNotBlank() }

                val currentUser = auth.currentUser
                if (currentUser?.uid == user.uid) {
                    state.update {
                        it.copy(
                            session = profileFromUser(user, savedName ?: user.displayName),
                            profileLoading = false,
                        )
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w(
                    "MusicVerseAuth",
                    "Failed to load Firestore profile",
                    e,
                )
                // Gagal = pakai nama dari Firebase Auth, loading selesai.
                state.update { it.copy(profileLoading = false) }
            }
        }
    }

    fun signIn(
        context: Context,
        webClientId: String,
        onSuccess: () -> Unit = {},
    ) {
        scope.launch {
            state.update { it.copy(busy = true, message = null) }

            try {
                val credentialManager = CredentialManager.create(context)

                val googleOption = GetGoogleIdOption.Builder()
                    .setServerClientId(webClientId)
                    .setFilterByAuthorizedAccounts(false)
                    .setAutoSelectEnabled(false)
                    .build()

                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(googleOption)
                    .build()

                val result = credentialManager.getCredential(context, request)
                val credential = result.credential

                if (
                    credential !is CustomCredential ||
                    credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                ) {
                    error(t(R.string.acct_err_google_credential))
                }

                val google = GoogleIdTokenCredential.createFrom(credential.data)
                val firebaseCredential = GoogleAuthProvider.getCredential(
                    google.idToken,
                    null,
                )

                val authResult = auth.signInWithCredential(firebaseCredential).await()
                val user = authResult.user
                    ?: error(t(R.string.acct_err_firebase_profile))

                val userRef = firestore.collection("users").document(user.uid)
                val existing = userRef.get().await()

                // Pertahankan nama yang sebelumnya diedit pengguna.
                val savedName = existing.getString("displayName")
                    ?.takeIf { it.isNotBlank() }

                val resolvedName = savedName
                    ?: user.displayName?.takeIf { it.isNotBlank() }
                    ?: google.displayName?.takeIf { it.isNotBlank() }
                    ?: user.email?.substringBefore("@")
                        ?.replace(".", "_")
                        ?.takeIf { it.isNotBlank() }
                    ?: "Aurely User"

                if (user.displayName != resolvedName) {
                    user.updateProfile(
                        UserProfileChangeRequest.Builder()
                            .setDisplayName(resolvedName)
                            .build(),
                    ).await()
                }

                val profile = mutableMapOf<String, Any>(
                    "uid" to user.uid,
                    "displayName" to resolvedName,
                    "provider" to "google.com",
                    "updatedAt" to FieldValue.serverTimestamp(),
                )

                user.email?.let { profile["email"] = it }
                user.photoUrl?.toString()?.let { profile["photoURL"] = it }

                if (!existing.exists()) {
                    profile["createdAt"] = FieldValue.serverTimestamp()
                }

                var profileMessage = t(R.string.acct_msg_signed_in)
                var profileOk = true

                try {
                    userRef.set(profile, SetOptions.merge()).await()
                } catch (e: Exception) {
                    android.util.Log.e(
                        "MusicVerseAuth",
                        "Failed to save Firestore profile",
                        e,
                    )
                    profileMessage = t(R.string.acct_msg_signed_in_unsaved)
                    profileOk = false
                }

                state.value = AccountAuthUi(
                    session = profileFromUser(user, resolvedName),
                    message = profileMessage,
                    messageOk = profileOk,
                )

                onSuccess()
            } catch (e: GoogleIdTokenParsingException) {
                state.update {
                    it.copy(
                        busy = false,
                        message = t(R.string.acct_msg_bad_token),
                        messageOk = false,
                    )
                }
            } catch (e: Exception) {
                android.util.Log.e(
                    "MusicVerseAuth",
                    "Google sign-in failed",
                    e,
                )

                state.update {
                    it.copy(
                        busy = false,
                        message = e.localizedMessage
                            ?: t(R.string.acct_msg_google_failed),
                        messageOk = false,
                    )
                }
            }
        }
    }

    fun updateDisplayName(
        rawName: String,
        onSuccess: () -> Unit = {},
    ) {
        val name = rawName.trim()

        if (name.length !in 3..40) {
            state.update {
                it.copy(message = t(R.string.acct_msg_name_length), messageOk = false)
            }
            return
        }

        val user = auth.currentUser
        if (user == null) {
            state.update { it.copy(message = t(R.string.acct_msg_login_again), messageOk = false) }
            return
        }

        scope.launch {
            state.update { it.copy(busy = true, message = null) }

            try {
                user.updateProfile(
                    UserProfileChangeRequest.Builder()
                        .setDisplayName(name)
                        .build(),
                ).await()

                val profile = mutableMapOf<String, Any>(
                    "uid" to user.uid,
                    "displayName" to name,
                    "provider" to "google.com",
                    "updatedAt" to FieldValue.serverTimestamp(),
                )

                user.email?.let { profile["email"] = it }
                user.photoUrl?.toString()?.let { profile["photoURL"] = it }

                firestore.collection("users")
                    .document(user.uid)
                    .set(profile, SetOptions.merge())
                    .await()

                // update + copy (bukan AccountAuthUi() baru): status passkey harus dipertahankan, kalau tidak baris
                // Passkey kembali "Unavailable" dan hilang sampai halaman dibuka ulang.
                state.update {
                    it.copy(
                        session = profileFromUser(user, name),
                        busy = false,
                        profileLoading = false,
                        message = t(R.string.acct_msg_name_updated),
                        messageOk = true,
                    )
                }

                onSuccess()
            } catch (e: Exception) {
                android.util.Log.e(
                    "MusicVerseAuth",
                    "Failed to update account name",
                    e,
                )

                state.update {
                    it.copy(
                        busy = false,
                        message = e.localizedMessage
                            ?: t(R.string.acct_msg_name_save_failed),
                        messageOk = false,
                    )
                }
            }
        }
    }

    /**
     * Hapus akun permanen, HANYA lewat passkey (tidak ada lagi pemilih akun Google): sidik jari/wajah/PIN -> Worker memeriksa
     * tanda tangan dan memberi tiket -> data Firestore dihapus dari app -> Worker menghapus data cloud + akun Auth.
     * Tidak ada yang dihapus sebelum tanda tangan sah. Pengguna menutup sheet passkey = batal tanpa pesan. Akun tanpa passkey,
     * Worker belum siap, atau passkey tidak ada di HP ini = pesan di layar, akun tidak dihapus. Data lokal tidak disentuh kecuali
     * lewat [onAccountDeleted].
     */
    fun deleteAccount(context: Context) {
        val user = auth.currentUser
        if (user == null) {
            state.update { it.copy(message = t(R.string.acct_msg_login_again), messageOk = false) }
            return
        }
        val client = passkey?.takeIf { it.configured }
        if (client == null) {
            state.update { it.copy(message = t(R.string.acct_msg_passkey_not_configured), messageOk = false) }
            return
        }
        scope.launch {
            state.update { it.copy(busy = true, message = null) }
            val uid = user.uid
            try {
                val ticket = passkeyDeleteTicket(context, user, client)
                deleteWithPasskeyTicket(user, ticket, client)
                onAccountDeleted(uid)
                state.value = AccountAuthUi(message = t(R.string.acct_msg_account_deleted), messageOk = true)
            } catch (e: GetCredentialCancellationException) {
                // Pengguna menutup sheet passkey: batal tanpa pesan.
                state.update { it.copy(busy = false) }
            } catch (e: PasskeyDeleteFailure) {
                android.util.Log.e("MusicVerseAuth", "Passkey account deletion failed", e)
                state.update { it.copy(busy = false, message = e.message, messageOk = false) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("MusicVerseAuth", "Account deletion failed", e)
                state.update { it.copy(busy = false, message = t(R.string.acct_msg_delete_failed), messageOk = false) }
            }
        }
    }

    /**
     * Pastikan login Google masih "baru" (Worker menolak pendaftaran passkey bila `auth_time` > 10 menit), dengan gangguan
     * sesedikit mungkin:
     * 1. Login <= [RECENT_LOGIN_SKIP_S] detik lalu: tidak perlu apa-apa.
     * 2. Login ulang diam-diam: akun Google yang sudah pernah dipakai di app ini dipilih otomatis (hanya kilasan "Masuk sebagai ...").
     * 3. Gagal (tidak ada akun tersimpan, lebih dari satu akun, akun lain, auto-select sedang dijeda sistem): pemilih akun seperti dulu.
     * Keamanan tetap: pembuatan passkey sendiri wajib sidik jari/wajah/PIN HP (Worker memeriksa flag UV).
     */
    private suspend fun ensureRecentGoogleLogin(
        context: Context,
        webClientId: String,
        user: FirebaseUser,
    ) {
        val authTime = runCatching { user.getIdToken(false).await().authTimestamp }.getOrDefault(0L)
        if (authTime > 0 && System.currentTimeMillis() / 1000 - authTime <= RECENT_LOGIN_SKIP_S) return
        try {
            reauthenticateWithGoogle(context, webClientId, user, silent = true)
            return
        } catch (e: GetCredentialCancellationException) {
            throw e // pengguna menutup kilasan auto-select = batal
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.i("MusicVerseAuth", "Silent re-login unavailable; using account picker", e)
        }
        reauthenticateWithGoogle(context, webClientId, user, silent = false)
    }

    /**
     * Login ulang Google + `reauthenticate`. [silent] = hanya akun yang sudah pernah memberi izin ke app ini, dipilih otomatis
     * tanpa pemilih (Credential Manager auto-select); selain itu pemilih akun penuh.
     */
    private suspend fun reauthenticateWithGoogle(
        context: Context,
        webClientId: String,
        user: FirebaseUser,
        silent: Boolean,
    ) {
        val option = GetGoogleIdOption.Builder()
            .setServerClientId(webClientId)
            .setFilterByAuthorizedAccounts(silent)
            .setAutoSelectEnabled(silent)
            .build()
        val result = CredentialManager.create(context).getCredential(
            context,
            GetCredentialRequest.Builder().addCredentialOption(option).build(),
        )
        val credential = result.credential
        if (
            credential !is CustomCredential ||
            credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            error(t(R.string.acct_err_google_credential))
        }
        val google = GoogleIdTokenCredential.createFrom(credential.data)
        // Akun Google lain = Firebase menolak (user mismatch); jalur diam-diam lalu jatuh ke pemilih akun.
        user.reauthenticate(GoogleAuthProvider.getCredential(google.idToken, null)).await()
    }

    /**
     * Tiket hapus akun dari Worker setelah pengguna membuka passkey. Semua kegagalan dilempar sebagai [PasskeyDeleteFailure]
     * (pesan tampil di layar); pembatalan pengguna dilempar lagi supaya hapus akun berhenti tanpa pesan.
     */
    private suspend fun passkeyDeleteTicket(
        context: Context,
        user: FirebaseUser,
        client: PasskeyClient,
    ): String {
        val needPasskey = t(R.string.acct_msg_need_passkey)
        return try {
            val idToken = user.getIdToken(true).await().token ?: error(t(R.string.acct_err_firebase_token))
            val status = client.status(idToken)
            if (!status.available) throw PasskeyDeleteFailure(t(R.string.acct_msg_passkey_server_not_ready))
            if (!status.registered) throw PasskeyDeleteFailure(needPasskey)
            val options = client.deleteOptions(idToken) ?: throw PasskeyDeleteFailure(needPasskey)
            client.verifyForDelete(idToken, PasskeyCredentials.get(context, options))
        } catch (e: PasskeyDeleteFailure) {
            throw e
        } catch (e: GetCredentialCancellationException) {
            throw e
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: NoCredentialException) {
            throw PasskeyDeleteFailure(t(R.string.acct_msg_passkey_not_found), e)
        } catch (e: Exception) {
            android.util.Log.w("MusicVerseAuth", "Passkey failed", e)
            val detail = when (e) {
                is PasskeyClient.HttpFailure -> t(R.string.acct_msg_passkey_rejected, e.error ?: e.code)
                else -> e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
            }
            throw PasskeyDeleteFailure(t(R.string.acct_msg_passkey_failed, detail), e)
        }
    }

    private suspend fun deleteWithPasskeyTicket(
        user: FirebaseUser,
        ticket: String,
        client: PasskeyClient,
    ) {
        val uid = user.uid
        onBeforeDelete()
        // Firestore dibersihkan selagi masih masuk; Worker menghapus akun Auth paling akhir, jadi tidak ada lagi akses klien sesudahnya.
        eraseSyncCollections(uid)
        eraseShares(uid)
        firestore.collection("users").document(uid).delete().await()
        val idToken = user.getIdToken(true).await().token
            ?: error(t(R.string.acct_err_firebase_token))
        client.deleteAccount(idToken, ticket) // data cloud + akun Auth + passkey, semua di Worker
        auth.signOut() // pengguna lokal sudah tidak ada di server
    }

    /** Muat status passkey akun (menentukan baris Passkey di layar Akun). Galat jaringan = disembunyikan. */
    fun refreshPasskeyStatus() {
        val client = passkey?.takeIf { it.configured }
        val user = auth.currentUser
        if (client == null || user == null) {
            state.update { it.copy(passkey = PasskeyStatus.Unavailable) }
            return
        }
        scope.launch {
            val status = try {
                client.status(user.getIdToken(false).await().token ?: return@launch)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("MusicVerseAuth", "Failed to load passkey status", e)
                null
            }
            state.update {
                it.copy(
                    passkey = when {
                        status == null || !status.available -> PasskeyStatus.Unavailable
                        status.registered -> PasskeyStatus.Active
                        else -> PasskeyStatus.NotSet
                    },
                )
            }
        }
    }

    /**
     * Buat passkey untuk akun ini. Worker meminta login Google baru (<= 10 menit) supaya orang yang hanya memegang HP terbuka
     * tidak bisa mendaftarkan passkey miliknya sendiri; [ensureRecentGoogleLogin] memenuhinya tanpa pemilih akun bila bisa.
     */
    fun registerPasskey(
        context: Context,
        webClientId: String,
    ) {
        val client = passkey?.takeIf { it.configured }
        val user = auth.currentUser
        if (client == null || user == null) {
            state.update { it.copy(message = t(R.string.acct_msg_login_again), messageOk = false) }
            return
        }
        scope.launch {
            state.update { it.copy(busy = true, creatingPasskey = true, message = null) }
            try {
                ensureRecentGoogleLogin(context, webClientId, user)
                val idToken = user.getIdToken(true).await().token
                    ?: error(t(R.string.acct_err_firebase_token))
                val created = PasskeyCredentials.create(context, client.registerOptions(idToken))
                client.register(idToken, created)
                state.update { it.copy(busy = false, creatingPasskey = false, passkey = PasskeyStatus.Active, message = t(R.string.acct_msg_passkey_created), messageOk = true) }
            } catch (e: GetCredentialCancellationException) {
                state.update { it.copy(busy = false, creatingPasskey = false) }
            } catch (e: CreateCredentialCancellationException) {
                state.update { it.copy(busy = false, creatingPasskey = false) }
            } catch (e: Exception) {
                android.util.Log.e("MusicVerseAuth", "Failed to create passkey", e)
                state.update {
                    it.copy(
                        busy = false,
                        creatingPasskey = false,
                        message = t(R.string.acct_msg_passkey_create_failed),
                        messageOk = false,
                    )
                }
            }
        }
    }

    /**
     * Hapus semua dokumen `users/{uid}/syncPlaylists` dan `users/{uid}/syncMeta` (klien tidak bisa menghapus subkoleksi
     * sekaligus). Dibagi per 400 dokumen per batch (batas batch Firestore 500). Dibaca dari server supaya tidak ada
     * dokumen yang terlewat karena cache.
     */
    private suspend fun eraseSyncCollections(uid: String) {
        val userRef = firestore.collection("users").document(uid)
        for (name in SYNC_COLLECTIONS) {
            val docs = userRef.collection(name).get(com.google.firebase.firestore.Source.SERVER).await().documents
            for (chunk in docs.chunked(ERASE_BATCH_SIZE)) {
                val batch = firestore.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
        }
    }

    /**
     * Hapus semua tautan bagikan akun: dokumen publik `sharedPlaylists/{kode}` BERSAMA indeksnya `users/{uid}/shares/{kode}`
     * (aturan Firestore menolak menghapus salah satunya saja, jadi tiap pasangan satu batch). Tanpa ini tautan akun yang
     * dihapus tetap terbuka selamanya tanpa pemilik. Per 5 pasangan: aturan membatasi 20 pemeriksaan dokumen per batch
     * (3 per pasangan). Dibaca dari server; aman diulang.
     */
    private suspend fun eraseShares(uid: String) {
        val docs =
            firestore.collection("users").document(uid).collection("shares")
                .get(com.google.firebase.firestore.Source.SERVER).await().documents
        for (chunk in docs.chunked(ERASE_SHARE_PAIRS)) {
            val batch = firestore.batch()
            chunk.forEach { index ->
                batch.delete(firestore.collection("sharedPlaylists").document(index.id))
                batch.delete(index.reference)
            }
            batch.commit().await()
        }
    }

    fun logout() {
        scope.launch {
            state.update { it.copy(busy = true, message = null) }

            try {
                auth.signOut()
                state.value = AccountAuthUi(
                    message = t(R.string.acct_msg_signed_out),
                    messageOk = true,
                )
            } catch (e: Exception) {
                state.update {
                    it.copy(
                        busy = false,
                        message = t(R.string.acct_msg_logout_failed),
                        messageOk = false,
                    )
                }
            }
        }
    }

    private companion object {
        val SYNC_COLLECTIONS = listOf("syncPlaylists", "syncMeta")
        const val ERASE_BATCH_SIZE = 400
        const val ERASE_SHARE_PAIRS = 5
        const val PROFILE_TIMEOUT_MS = 8_000L

        /** Login selama ini dianggap masih baru (batas Worker 10 menit; sisa 3 menit untuk sheet passkey + kirim). */
        const val RECENT_LOGIN_SKIP_S = 7 * 60L
    }
}
