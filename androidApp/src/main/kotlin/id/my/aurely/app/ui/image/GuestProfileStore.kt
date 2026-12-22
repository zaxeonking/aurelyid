package id.my.aurely.app.ui.image

import id.my.aurely.shared.data.storage.KeyValueStore
import id.my.aurely.shared.together.TogetherIdentityStore
import id.my.aurely.shared.together.cleanMemberName
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

const val GUEST_AVATAR_ID = "local"

private const val GUEST_PROFILE_KEY = "mv2:guest-profile:v1"

class GuestProfileStore(
    private val kv: KeyValueStore,
) {
    private val state = MutableStateFlow<String?>(null)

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
