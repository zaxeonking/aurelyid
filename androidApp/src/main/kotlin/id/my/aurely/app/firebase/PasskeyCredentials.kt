package id.my.aurely.app.firebase

import android.content.Context
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PublicKeyCredential

object PasskeyCredentials {
    suspend fun create(context: Context, optionsJson: String): String {
        val response = CredentialManager.create(context).createCredential(context, CreatePublicKeyCredentialRequest(optionsJson))
        return (response as? CreatePublicKeyCredentialResponse)?.registrationResponseJson
            ?: error("Passkey was not created: unrecognized response.")
    }

    suspend fun get(context: Context, optionsJson: String): String {
        val result = CredentialManager.create(context).getCredential(
            context,
            GetCredentialRequest.Builder().addCredentialOption(GetPublicKeyCredentialOption(optionsJson)).build(),
        )
        return (result.credential as? PublicKeyCredential)?.authenticationResponseJson
            ?: error("Passkey was not returned.")
    }
}
