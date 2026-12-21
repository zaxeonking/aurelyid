package com.musicverse.shared.account.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.*
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Encrypted SharedPreferences payload; AES key is non-exportable in Android Keystore. */
class AndroidAccountAuthSessionStore(context: Context) : AccountAuthSessionStore {
    private val prefs = context.applicationContext.getSharedPreferences("mv_account_auth", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun read(): AccountAuthSession? {
        val encoded = prefs.getString(KEY, null) ?: return null
        return try {
            val bytes = Base64.decode(encoded, Base64.NO_WRAP)
            val iv = bytes.copyOfRange(0, IV_LENGTH)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, iv))
            val value = json.parseToJsonElement(String(cipher.doFinal(bytes, IV_LENGTH, bytes.size - IV_LENGTH), Charsets.UTF_8)).jsonObject
            AccountAuthSession(
                value.getValue("accessToken").jsonPrimitive.content,
                value.getValue("refreshToken").jsonPrimitive.content,
                value.getValue("userId").jsonPrimitive.content,
                value["email"]?.jsonPrimitive?.contentOrNull,
                value.getValue("expiresAtEpochSeconds").jsonPrimitive.long,
            )
        } catch (_: Exception) { prefs.edit().remove(KEY).apply(); null }
    }

    override suspend fun save(session: AccountAuthSession) {
        val value = buildJsonObject {
            put("accessToken", session.accessToken); put("refreshToken", session.refreshToken)
            put("userId", session.userId)
            if (session.email == null) put("email", JsonNull) else put("email", session.email)
            put("expiresAtEpochSeconds", session.expiresAtEpochSeconds)
        }
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, secretKey()) }
        val bytes = cipher.iv + cipher.doFinal(value.toString().toByteArray(Charsets.UTF_8))
        prefs.edit().putString(KEY, Base64.encodeToString(bytes, Base64.NO_WRAP)).apply()
    }

    override suspend fun clear() { prefs.edit().remove(KEY).apply() }

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build())
            generateKey()
        }
    }

    private companion object {
        const val KEY = "session_v1"; const val ALIAS = "mv_account_auth_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"; const val IV_LENGTH = 12; const val TAG_BITS = 128
    }
}
