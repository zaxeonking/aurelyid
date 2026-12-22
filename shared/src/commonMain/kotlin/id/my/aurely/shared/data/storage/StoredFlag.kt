package id.my.aurely.shared.data.storage

import kotlinx.coroutines.CancellationException

class StoredFlag(
    private val store: KeyValueStore,
    private val key: String,
    private val default: Boolean,
) {
    suspend fun get(): Boolean =
        try {
            when (store.get(key)) {
                "1" -> true
                "0" -> false
                else -> default
            }
        } catch (c: CancellationException) {
            throw c
        } catch (_: Exception) {
            default
        }

    suspend fun set(value: Boolean): Boolean =
        try {
            store.set(key, if (value) "1" else "0") is id.my.aurely.shared.core.result.Outcome.Ok
        } catch (c: CancellationException) {
            throw c
        } catch (_: Exception) {
            false
        }
}

object FeatureFlagKeys {
    const val LYRIC_INDEX_AUTO: String = "mv2:lyric-index-auto:v1"

    const val DISCOVERY_AUTO: String = "mv2:discovery-auto:v1"
}
