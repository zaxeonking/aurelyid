package id.my.aurely.shared.share

import id.my.aurely.shared.data.storage.KeyValueStore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

data class ShareRecord(
    val code: String,
    val manageToken: String,
    val title: String,
    val createdAtMs: Long,
    val playlistId: String = "",
    val pulled: Boolean = false,
)

class ShareReceiptStore(
    private val store: KeyValueStore,
) {
    suspend fun all(): List<ShareRecord> {
        val raw = store.get(KEY) ?: return emptyList()
        val parsed =
            try {
                Json.parseToJsonElement(raw)
            } catch (e: Exception) {
                null
            }
        val array = parsed as? JsonArray ?: return emptyList()
        return array.mapNotNull { element ->
            val o = element as? JsonObject ?: return@mapNotNull null
            val code = (o["code"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
            val token = (o["token"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
            if (!isValidShareCode(code) || token.isEmpty()) return@mapNotNull null
            ShareRecord(
                code = code,
                manageToken = token,
                title = (o["title"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                createdAtMs = (o["at"] as? JsonPrimitive)?.longOrNull ?: 0L,
                playlistId = (o["pid"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                pulled = (o["pulled"] as? JsonPrimitive)?.booleanOrNull ?: false,
            )
        }
    }

    suspend fun find(code: String): ShareRecord? = all().firstOrNull { it.code == code }

    suspend fun put(record: ShareRecord) {
        write(listOf(record) + all().filterNot { it.code == record.code })
    }

    suspend fun remove(code: String) {
        write(all().filterNot { it.code == code })
    }

    suspend fun mergeOwned(
        remote: List<ShareRecord>,
        prune: Boolean,
    ) {
        val byCode = remote.associateBy { it.code }
        val kept =
            all()
                .filterNot { prune && ShareMode.fromCode(it.code) == ShareMode.Account && it.code !in byCode }
                .map { local ->
                    val server = byCode[local.code] ?: return@map local
                    local.copy(
                        title = server.title.ifEmpty { local.title },
                        playlistId = local.playlistId.ifEmpty { server.playlistId },
                    )
                }
        val known = kept.map { it.code }.toSet()
        val added = remote.filter { it.code !in known }.map { it.copy(pulled = true) }
        write((kept + added).sortedByDescending { it.createdAtMs })
    }

    private suspend fun write(records: List<ShareRecord>) {
        val array =
            JsonArray(
                records.take(MAX_RECORDS).map {
                    buildJsonObject {
                        put("code", it.code)
                        put("token", it.manageToken)
                        put("title", it.title)
                        put("at", it.createdAtMs)
                        put("pid", it.playlistId)
                        if (it.pulled) put("pulled", true)
                    }
                },
            )
        store.set(KEY, array.toString())
    }

    private companion object {
        const val KEY = "mv2:shareReceipts:v1"
        const val MAX_RECORDS = 300
    }
}
