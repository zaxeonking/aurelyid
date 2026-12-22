package id.my.aurely.shared.together

import id.my.aurely.shared.data.storage.KeyValueStore
import kotlin.random.Random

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

    suspend fun setProfile(
        rawName: String,
        face: String?,
    ): TogetherIdentity {
        if (rawName.trim() != store.get(KEY_NAME)) setName(firstNameOf(rawName) ?: "")
        val keep = face?.takeIf { it in TOGETHER_FACES }
        if (keep == null) store.remove(KEY_FACE) else store.set(KEY_FACE, keep)
        return current()
    }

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
