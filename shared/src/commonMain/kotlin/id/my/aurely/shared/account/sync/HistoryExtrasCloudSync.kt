package id.my.aurely.shared.account.sync

import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.domain.history.RecentPlay
import id.my.aurely.shared.domain.player.sleep.SleepLog
import id.my.aurely.shared.domain.repository.LibraryRepository
import id.my.aurely.shared.home.PlayTimeLog
import id.my.aurely.shared.home.trackFromJson
import id.my.aurely.shared.home.trackToJson
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/** "Recently played" dan catatan sleep timer, pelengkap PlayLogCloudSync. */
class HistoryExtrasCloudSync(
    private val docs: SyncDocStore,
    private val library: LibraryRepository,
    private val sleepLog: SleepLog,
    private val playTimes: PlayTimeLog,
    private val nowMs: () -> Long,
) {
    suspend fun sync(): AppResult<Unit> {
        when (val r = syncRecent()) {
            is Outcome.Err -> return r
            is Outcome.Ok -> Unit
        }
        when (val r = syncSleep()) {
            is Outcome.Err -> return r
            is Outcome.Ok -> Unit
        }
        return syncPlayTime()
    }

    private suspend fun syncPlayTime(): AppResult<Unit> {
        val doc =
            when (val r = docs.get(FirestoreAccountSyncApi.COL_META, PLAYTIME_DOC)) {
                is Outcome.Err -> return r
                is Outcome.Ok -> r.value
            }
        val text = playTimes.mergeForSync(doc?.get("json") as? String)
        if (doc == null && text == "[]") return Outcome.Ok(Unit)
        val count = (Json.parseToJsonElement(text) as? JsonArray)?.size ?: 0
        return upload(PLAYTIME_DOC, text, doc?.get("hash") as? String, count)
    }

    private suspend fun syncRecent(): AppResult<Unit> {
        val doc =
            when (val r = docs.get(FirestoreAccountSyncApi.COL_META, RECENT_DOC)) {
                is Outcome.Err -> return r
                is Outcome.Ok -> r.value
            }
        val cloud = (doc?.get("json") as? String)?.let { runCatching { Json.parseToJsonElement(it) as? JsonObject }.getOrNull() }
        val incoming =
            (cloud?.get("items") as? JsonArray).orEmpty().mapNotNull { e ->
                val o = e as? JsonObject ?: return@mapNotNull null
                RecentPlay(
                    track = o["t"]?.let { trackFromJson(it) } ?: return@mapNotNull null,
                    playedAt = (o["at"] as? JsonPrimitive)?.longOrNull ?: return@mapNotNull null,
                    playlistId = (o["pl"] as? JsonPrimitive)?.contentOrNull,
                    playlistTitle = (o["pt"] as? JsonPrimitive)?.contentOrNull,
                )
            }
        val cloudCleared = (cloud?.get("clearedAt") as? JsonPrimitive)?.longOrNull ?: 0L
        if (doc == null && library.recent().first().isEmpty()) return Outcome.Ok(Unit)
        val (plays, clearedAt) =
            when (val r = library.mergeRecent(incoming, cloudCleared)) {
                is Outcome.Err -> return r
                is Outcome.Ok -> r.value
            }
        val text =
            buildJsonObject {
                put("clearedAt", JsonPrimitive(clearedAt))
                put(
                    "items",
                    JsonArray(
                        plays.map { p ->
                            buildJsonObject {
                                put("t", trackToJson(p.track))
                                put("at", JsonPrimitive(p.playedAt))
                                p.playlistId?.let { put("pl", JsonPrimitive(it)) }
                                p.playlistTitle?.let { put("pt", JsonPrimitive(it)) }
                            }
                        },
                    ),
                )
            }.toString()
        return upload(RECENT_DOC, text, doc?.get("hash") as? String, plays.size)
    }

    private suspend fun syncSleep(): AppResult<Unit> {
        val doc =
            when (val r = docs.get(FirestoreAccountSyncApi.COL_META, SLEEP_DOC)) {
                is Outcome.Err -> return r
                is Outcome.Ok -> r.value
            }
        val text = sleepLog.mergeForSync(doc?.get("json") as? String, nowMs())
        if (doc == null && text == "[]") return Outcome.Ok(Unit)
        val count = (Json.parseToJsonElement(text) as? JsonArray)?.size ?: 0
        return upload(SLEEP_DOC, text, doc?.get("hash") as? String, count)
    }

    private suspend fun upload(
        id: String,
        text: String,
        cloudHash: String?,
        count: Int,
    ): AppResult<Unit> {
        val hash = FirestoreAccountSyncApi.fnv(text)
        if (hash == cloudHash) return Outcome.Ok(Unit)
        val fields = mapOf<String, Any>("json" to text, "hash" to hash, "count" to count.toLong(), "v" to 1L)
        return docs.set(FirestoreAccountSyncApi.COL_META, id, fields)
    }

    private companion object {
        const val RECENT_DOC = "recentPlays"
        const val SLEEP_DOC = "sleepLog"
        const val PLAYTIME_DOC = "playTime"
    }
}
