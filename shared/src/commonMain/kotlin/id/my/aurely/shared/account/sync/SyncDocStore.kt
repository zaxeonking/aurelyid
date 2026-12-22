package id.my.aurely.shared.account.sync

import id.my.aurely.shared.core.result.AppResult

interface SyncDocStore {
    suspend fun list(collection: String): AppResult<Map<String, Map<String, Any>>>

    suspend fun get(
        collection: String,
        id: String,
    ): AppResult<Map<String, Any>?>

    suspend fun set(
        collection: String,
        id: String,
        fields: Map<String, Any>,
    ): AppResult<Unit>
}
