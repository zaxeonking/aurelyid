package com.musicverse.app.firebase

import android.content.Context
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PublicKeyCredential

/**
 * Pembungkus Credential Manager untuk passkey. [context] harus Activity (Compose `LocalContext.current` sudah Activity),
 * karena sheet sidik jari/wajah/PIN ditampilkan sistem di atasnya. Pembatalan oleh pengguna = salah satu dari
 * `CreateCredentialCancellationException` / `GetCredentialCancellationException` (ditangani pemanggil).
 */
object PasskeyCredentials {
    /** Buat passkey dari opsi Worker. Mengembalikan `registrationResponseJson` untuk [PasskeyClient.register]. */
    suspend fun create(context: Context, optionsJson: String): String {
        val response = CredentialManager.create(context).createCredential(context, CreatePublicKeyCredentialRequest(optionsJson))
        return (response as? CreatePublicKeyCredentialResponse)?.registrationResponseJson
            ?: error("Passkey was not created: unrecognized response.")
    }

    /** Minta tanda tangan passkey (userVerification wajib). Mengembalikan `authenticationResponseJson` untuk [PasskeyClient.verifyForDelete]. */
    suspend fun get(context: Context, optionsJson: String): String {
        val result = CredentialManager.create(context).getCredential(
            context,
            GetCredentialRequest.Builder().addCredentialOption(GetPublicKeyCredentialOption(optionsJson)).build(),
        )
        return (result.credential as? PublicKeyCredential)?.authenticationResponseJson
            ?: error("Passkey was not returned.")
    }
}
