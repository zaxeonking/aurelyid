package com.musicverse.shared.sync

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Cookie sesi dienkripsi AES-GCM dengan kunci di Android Keystore (tidak bisa diekspor), lalu disimpan di
 * SharedPreferences. Tidak ikut cadangan: tambahkan `mv_sync_session` ke aturan pengecualian backup di manifest.
 */
class AndroidAccountSessionStore(
    context: Context,
) : AccountSessionStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        gen.init(
            KeyGenParameterSpec
                .Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    override suspend fun cookie(provider: SyncProvider): String? {
        val stored = prefs.getString(provider.key, null) ?: return null
        return try {
            val raw = Base64.decode(stored, Base64.NO_WRAP)
            val iv = raw.copyOfRange(0, IV_LEN)
            val cipher = Cipher.getInstance(TRANSFORM)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, iv))
            String(cipher.doFinal(raw, IV_LEN, raw.size - IV_LEN), Charsets.UTF_8)
        } catch (e: Exception) {
            // Kunci hilang / data rusak: anggap belum login.
            prefs.edit().remove(provider.key).apply()
            null
        }
    }

    override suspend fun save(
        provider: SyncProvider,
        cookie: String,
    ) {
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val out = cipher.iv + cipher.doFinal(cookie.toByteArray(Charsets.UTF_8))
        prefs.edit().putString(provider.key, Base64.encodeToString(out, Base64.NO_WRAP)).apply()
    }

    override suspend fun clear(provider: SyncProvider) {
        prefs.edit().remove(provider.key).apply()
    }

    private companion object {
        const val PREFS = "mv_sync_session"
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "mv_sync_session_key"
        const val TRANSFORM = "AES/GCM/NoPadding"
        const val IV_LEN = 12
        const val TAG_BITS = 128
    }
}
