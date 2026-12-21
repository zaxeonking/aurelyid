package com.musicverse.shared.together

import com.musicverse.shared.data.storage.KeyValueStore
import kotlin.random.Random

/**
 * Identitas mode TANPA AKUN (catatan bagian 17.1, T-2). `deviceId` acak dibuat sekali dan disimpan lokal; nama tampil
 * bawaan "Tamu" + 4 karakter acak, bisa diubah pengguna (maks. [TOGETHER_MAX_NAME]). Tahap F menambah sumber identitas akun
 * di luar kelas ini (memberId = uid), tanpa mengubah controller.
 */
class TogetherIdentityStore(
    private val store: KeyValueStore,
    private val random: Random = Random.Default,
) {
    suspend fun current(): TogetherIdentity {
        val deviceId = store.get(KEY_DEVICE)?.takeIf { it.length in 16..64 } ?: newDeviceId().also { store.set(KEY_DEVICE, it) }
        val name = store.get(KEY_NAME)?.let { cleanMemberName(it) } ?: defaultName().also { store.set(KEY_NAME, it) }
        val face = store.get(KEY_FACE)?.takeIf { it in TOGETHER_FACES }
        return TogetherIdentity(memberId = deviceId, displayName = name, face = face)
    }

    /**
     * Simpan profil sebelum masuk room (tahap E butir 8): NAMA DEPAN saja (kata pertama), kosong = nama acak; [face] harus dari
     * [TOGETHER_FACES], null = inisial. Mengembalikan identitas yang tersimpan.
     */
    suspend fun setProfile(
        rawName: String,
        face: String?,
    ): TogetherIdentity {
        // Nama bawaan "Tamu AB12" yang tidak diubah dibiarkan utuh (kalau tidak, semua tamu jadi "Tamu").
        if (rawName.trim() != store.get(KEY_NAME)) setName(firstNameOf(rawName) ?: "")
        val keep = face?.takeIf { it in TOGETHER_FACES }
        if (keep == null) store.remove(KEY_FACE) else store.set(KEY_FACE, keep)
        return current()
    }

    /** Simpan nama tampil baru; kosong = kembali ke nama acak. Mengembalikan nama yang tersimpan. */
    suspend fun setName(raw: String): String {
        val name = cleanMemberName(raw) ?: defaultName()
        store.set(KEY_NAME, name)
        return name
    }

    private fun newDeviceId(): String = buildString { repeat(DEVICE_ID_LENGTH) { append(ALPHABET[random.nextInt(ALPHABET.length)]) } }

    private fun defaultName(): String =
        "Tamu " + buildString { repeat(NAME_SUFFIX_LENGTH) { append(ALPHABET[random.nextInt(ALPHABET.length)].uppercaseChar()) } }

    companion object {
        const val KEY_DEVICE: String = "mv2:together:device:v1"
        const val KEY_NAME: String = "mv2:together:name:v1"
        const val KEY_FACE: String = "mv2:together:face:v1"
        private const val ALPHABET = "23456789abcdefghjkmnpqrstuvwxyz"
        private const val DEVICE_ID_LENGTH = 24
        private const val NAME_SUFFIX_LENGTH = 4
    }
}
