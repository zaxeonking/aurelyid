package id.my.aurely.app.ui.settings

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
import id.my.aurely.app.R
import id.my.aurely.app.firebase.PasskeyClient
import id.my.aurely.app.firebase.PasskeyCredentials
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
    val messageOk: Boolean = false,
    val profileLoading: Boolean = false,
    val passkey: PasskeyStatus = PasskeyStatus.Unavailable,
    val creatingPasskey: Boolean = false,
    val logoutAsk: String? = null,
)

enum class PasskeyStatus { Unavailable, NotSet, Active }

private class PasskeyDeleteFailure(message: String, cause: Throwable? = null) : Exception(message, cause)

class AccountAuthModel(
    private val scope: CoroutineScope,
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
    private val appContext: Context,
    private val onAccountDeleted: (String) -> Unit = {},
    private val eraseCloudData: suspend (idToken: String) -> Unit = {},
    private val onBeforeDelete: () -> Unit = {},
    private val passkey: PasskeyClient? = null,
    private val logoutWarning: suspend () -> String? = { null },
    private val backupBeforeLogout: suspend () -> Boolean = { true },
    private val onLoggedOut: () -> Unit = {},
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
                    "AurelyAuth",
                    "Failed to load Firestore profile",
                    e,
                )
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
                        "AurelyAuth",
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
                    "AurelyAuth",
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
                    "AurelyAuth",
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
                state.update { it.copy(busy = false) }
            } catch (e: PasskeyDeleteFailure) {
                android.util.Log.e("AurelyAuth", "Passkey account deletion failed", e)
                state.update { it.copy(busy = false, message = e.message, messageOk = false) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("AurelyAuth", "Account deletion failed", e)
                state.update { it.copy(busy = false, message = t(R.string.acct_msg_delete_failed), messageOk = false) }
            }
        }
    }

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
            throw e
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.i("AurelyAuth", "Silent re-login unavailable; using account picker", e)
        }
        reauthenticateWithGoogle(context, webClientId, user, silent = false)
    }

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
        user.reauthenticate(GoogleAuthProvider.getCredential(google.idToken, null)).await()
    }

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
            android.util.Log.w("AurelyAuth", "Passkey failed", e)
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
        eraseSyncCollections(uid)
        eraseShares(uid)
        firestore.collection("users").document(uid).delete().await()
        val idToken = user.getIdToken(true).await().token
            ?: error(t(R.string.acct_err_firebase_token))
        client.deleteAccount(idToken, ticket)
        auth.signOut()
    }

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
                android.util.Log.w("AurelyAuth", "Failed to load passkey status", e)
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
                android.util.Log.e("AurelyAuth", "Failed to create passkey", e)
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

    /** Cek dulu apakah ada data yang belum dicadangkan; kalau ada, tanya pengguna. */
    fun logout() {
        scope.launch {
            state.update { it.copy(busy = true, message = null) }
            val warning = try {
                logoutWarning()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                t(R.string.logout_check_failed)
            }
            if (warning == null) signOutNow() else state.update { it.copy(busy = false, logoutAsk = warning) }
        }
    }

    fun confirmLogout(backupFirst: Boolean) {
        scope.launch {
            state.update { it.copy(busy = true, message = null, logoutAsk = null) }
            val ready = try {
                !backupFirst || backupBeforeLogout()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                false
            }
            if (ready) {
                signOutNow()
            } else {
                state.update { it.copy(busy = false, message = t(R.string.logout_backup_failed), messageOk = false) }
            }
        }
    }

    fun cancelLogout() {
        state.update { it.copy(logoutAsk = null) }
    }

    private fun signOutNow() {
        try {
            auth.signOut()
            state.value = AccountAuthUi(message = t(R.string.acct_msg_signed_out), messageOk = true)
            onLoggedOut()
        } catch (e: Exception) {
            state.update { it.copy(busy = false, message = t(R.string.acct_msg_logout_failed), messageOk = false) }
        }
    }

    private companion object {
        val SYNC_COLLECTIONS = listOf("syncPlaylists", "syncMeta")
        const val ERASE_BATCH_SIZE = 400
        const val ERASE_SHARE_PAIRS = 5
        const val PROFILE_TIMEOUT_MS = 8_000L

        const val RECENT_LOGIN_SKIP_S = 7 * 60L
    }
}
