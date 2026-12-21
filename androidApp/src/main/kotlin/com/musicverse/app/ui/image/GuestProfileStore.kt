package com.musicverse.app.ui.image

import com.musicverse.shared.data.storage.KeyValueStore
import com.musicverse.shared.together.TogetherIdentityStore
import com.musicverse.shared.together.cleanMemberName
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Id foto profil Guest di [ProfileAvatarStore] (satu profil Guest per HP). */
const val GUEST_AVATAR_ID = "local"

/** Penanda "profil Guest sudah dibuat". Awalan `mv2:` di luar daftar cadangan, jadi tidak ikut pindah perangkat. */
private const val GUEST_PROFILE_KEY = "mv2:guest-profile:v1"

/**
 * Profil Guest. Namanya disimpan di [TogetherIdentityStore] (dipakai juga oleh Dengar Bareng), bukan di tempat baru.
 * Login dan logout tidak menyentuhnya.
 */
class GuestProfileStore(
    private val kv: KeyValueStore,
) {
    private val state = MutableStateFlow<String?>(null)

    /** null = belum ada profil Guest (mis. pengguna lama yang tidak melewati onboarding), atau [load] belum jalan. */
    val name: StateFlow<String?> = state

    suspend fun load() {
        state.value =
            if (kv.get(GUEST_PROFILE_KEY) == null) {
                null
            } else {
                kv.get(TogetherIdentityStore.KEY_NAME)?.let { cleanMemberName(it) }
            }
    }

    suspend fun save(rawName: String) {
        val saved = TogetherIdentityStore(kv).setName(rawName)
        kv.set(GUEST_PROFILE_KEY, "1")
        state.value = saved
    }
}
