package id.my.aurely.shared.account.sync

import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.data.storage.KeyValueStore
import id.my.aurely.shared.domain.history.PlayLogEntry
import id.my.aurely.shared.domain.repository.PlayLogRepository
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.TrackId
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/**
 * History dengar tanpa batas jumlah. Disimpan satu dokumen per bulan (UTC), `syncMeta/playLog-YYYYMM-N`,
 * dan dipecah jadi beberapa bagian kalau mendekati batas 1 MiB per dokumen Firestore.
 * Dokumen lama `syncMeta/playLog` (maks. 1500) hanya dibaca, tidak ditulis lagi.
 */
class PlayLogCloudSync(
    private val docs: SyncDocStore,
    private val playLog: PlayLogRepository,
    private val store: KeyValueStore,
) {
    suspend fun sync(uid: String): AppResult<Unit> {
        val all =
            when (val r = docs.list(COL_META)) {
                is Outcome.Err -> return r
                is Outcome.Ok -> r.value
            }
        val legacy = parse(all[LEGACY_DOC]?.get("json") as? String)
        val shardDocs = all.filterKeys { it.startsWith(SHARD_PREFIX) }
        val shards = shardDocs.mapValues { parse(it.value["json"] as? String) }
        // Bulan yang dokumennya tidak terbaca tidak ditimpa.
        val unreadable = shards.filterValues { it == null }.keys.mapTo(HashSet()) { monthOfDoc(it) }
        val cloud = listOfNotNull(legacy) + shards.values.filterNotNull()

        val localByKey = LinkedHashMap<String, PlayLogEntry>()
        for (e in playLog.entries().first()) localByKey.putIfAbsent(keyOf(e), e)

        val removed = LinkedHashSet<String>()
        for (c in cloud) removed += c.removed
        val previous = readSnapshot(SNAPSHOT_PREFIX + uid)
        if (previous != null) {
            for (k in previous) if (k !in localByKey) removed += k
        } else {
            // Snapshot versi lama: entri di bawah batas 1500 hilang karena dipangkas, bukan dihapus orang.
            val oldest = if (localByKey.size >= LEGACY_CAP) localByKey.values.minOf { it.at } else Long.MIN_VALUE
            for (k in readSnapshot(LEGACY_SNAPSHOT_PREFIX + uid).orEmpty()) {
                if (k !in localByKey && atOf(k) > oldest) removed += k
            }
        }

        val merged = LinkedHashMap<String, PlayLogEntry>()
        for (e in localByKey.values) if (keyOf(e) !in removed) merged.putIfAbsent(keyOf(e), e)
        for (c in cloud) for (e in c.entries) if (keyOf(e) !in removed) merged.putIfAbsent(keyOf(e), e)

        for (e in localByKey.values) {
            if (keyOf(e) in removed) when (val r = playLog.remove(e)) {
                is Outcome.Err -> return r
                is Outcome.Ok -> Unit
            }
        }
        val toAdd = merged.values.filter { keyOf(it) !in localByKey }
        if (toAdd.isNotEmpty()) when (val r = playLog.recordAll(toAdd)) {
            is Outcome.Err -> return r
            is Outcome.Ok -> Unit
        }

        val playsByMonth = merged.values.sortedBy { it.at }.groupBy { monthKey(it.at) }
        val removedByMonth = removed.sortedBy { atOf(it) }.groupBy { monthKey(atOf(it)) }
        val months = playsByMonth.keys + removedByMonth.keys + shardDocs.keys.map { monthOfDoc(it) }
        for (month in months) {
            if (month in unreadable) continue
            val parts = split(playsByMonth[month].orEmpty(), removedByMonth[month].orEmpty())
            val prefix = "$SHARD_PREFIX$month-"
            // Bagian lama yang sudah tidak terpakai ditimpa isi kosong.
            val ids = LinkedHashSet<String>(parts.indices.map { "$prefix$it" })
            ids += shardDocs.keys.filter { it.startsWith(prefix) }
            for (docId in ids) {
                val part = docId.removePrefix(prefix).toIntOrNull()?.let { parts.getOrNull(it) }
                val text = part?.text ?: build(emptyList(), emptyList())
                val hash = FirestoreAccountSyncApi.fnv(text)
                if (hash == shardDocs[docId]?.get("hash")) continue
                val fields = mapOf<String, Any>("json" to text, "hash" to hash, "count" to (part?.count ?: 0).toLong(), "v" to 2L)
                when (val r = docs.set(COL_META, docId, fields)) {
                    is Outcome.Err -> return r
                    is Outcome.Ok -> Unit
                }
            }
        }
        return writeSnapshot(uid, merged.keys)
    }

    private class Part(
        val text: String,
        val count: Int,
    )

    private fun split(
        entries: List<PlayLogEntry>,
        removed: List<String>,
    ): List<Part> {
        if (entries.isEmpty() && removed.isEmpty()) return emptyList()
        var n = 1
        while (true) {
            val playChunk = (entries.size + n - 1) / n
            val removedChunk = (removed.size + n - 1) / n
            val parts =
                (0 until n).map { i ->
                    val p = entries.drop(i * playChunk).take(playChunk)
                    Part(build(p, removed.drop(i * removedChunk).take(removedChunk)), p.size)
                }
            val fits = parts.all { it.text.encodeToByteArray().size <= MAX_DOC_BYTES }
            if (fits || n >= maxOf(entries.size, removed.size)) return parts
            n++
        }
    }

    private fun monthOfDoc(id: String): String = id.removePrefix(SHARD_PREFIX).substringBefore('-')

    private class Cloud(
        val entries: List<PlayLogEntry>,
        val removed: List<String>,
    )

    private fun parse(text: String?): Cloud? {
        if (text == null) return null
        return runCatching {
            val o = Json.parseToJsonElement(text).jsonObject
            val tracks = o["tracks"]!!.jsonArray.map { trackFromJson(it.jsonObject) }
            val entries =
                o["plays"]!!.jsonArray.mapNotNull { p ->
                    val a = p.jsonArray
                    val track = tracks.getOrNull(a[1].jsonPrimitive.int) ?: return@mapNotNull null
                    PlayLogEntry(track = track, at = a[0].jsonPrimitive.long, fromNativeJournal = a[2].jsonPrimitive.int == 1)
                }
            val removed = (o["removed"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            Cloud(entries, removed)
        }.getOrNull()
    }

    private fun trackFromJson(t: JsonObject): Track =
        Track(
            id = TrackId(t["id"]!!.jsonPrimitive.content),
            title = t["ti"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            artistText = t["ar"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            album = t["al"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            durationSeconds = t["du"]?.jsonPrimitive?.intOrNull,
            coverUrl = t["cv"]?.jsonPrimitive?.contentOrNull,
            externalUrl = t["ex"]?.jsonPrimitive?.contentOrNull,
            isrc = t["is"]?.jsonPrimitive?.contentOrNull,
        )

    private fun trackToJson(t: Track): JsonObject =
        buildJsonObject {
            put("id", JsonPrimitive(t.id.value))
            put("ti", JsonPrimitive(t.title))
            put("ar", JsonPrimitive(t.artistText))
            put("al", JsonPrimitive(t.album))
            t.durationSeconds?.let { put("du", JsonPrimitive(it)) }
            t.coverUrl?.let { put("cv", JsonPrimitive(it)) }
            t.externalUrl?.let { put("ex", JsonPrimitive(it)) }
            t.isrc?.let { put("is", JsonPrimitive(it)) }
        }

    private fun build(
        use: List<PlayLogEntry>,
        removed: List<String>,
    ): String {
        val index = LinkedHashMap<String, Int>()
        val tracks = ArrayList<JsonObject>()
        val plays =
            buildJsonArray {
                for (e in use) {
                    val i =
                        index.getOrPut(e.track.id.value) {
                            tracks.add(trackToJson(e.track))
                            tracks.size - 1
                        }
                    add(
                        buildJsonArray {
                            add(JsonPrimitive(e.at))
                            add(JsonPrimitive(i))
                            add(JsonPrimitive(if (e.fromNativeJournal) 1 else 0))
                        },
                    )
                }
            }
        return buildJsonObject {
            put("v", JsonPrimitive(1))
            put("tracks", JsonArray(tracks))
            put("plays", plays)
            put("removed", JsonArray(removed.map { JsonPrimitive(it) }))
        }.toString()
    }

    private fun keyOf(e: PlayLogEntry): String = "${e.at}|${e.track.id.value}"

    private fun atOf(key: String): Long = key.substringBefore('|').toLongOrNull() ?: 0L

    private suspend fun readSnapshot(key: String): Set<String>? =
        runCatching {
            val text = store.get(key) ?: return null
            Json.parseToJsonElement(text).jsonArray.mapTo(HashSet()) { it.jsonPrimitive.content }
        }.getOrNull()

    private suspend fun writeSnapshot(
        uid: String,
        keys: Set<String>,
    ): AppResult<Unit> = store.set(SNAPSHOT_PREFIX + uid, JsonArray(keys.map { JsonPrimitive(it) }).toString())

    private companion object {
        const val COL_META = FirestoreAccountSyncApi.COL_META
        const val LEGACY_DOC = "playLog"
        const val SHARD_PREFIX = "playLog-"
        const val SNAPSHOT_PREFIX = "mv:account-sync:playlog-snapshot:v2:"
        const val LEGACY_SNAPSHOT_PREFIX = "mv:account-sync:playlog-snapshot:v1:"
        const val LEGACY_CAP = 1500
        const val MAX_DOC_BYTES = 900_000
    }
}

/** "YYYYMM" (UTC) dari epoch milidetik. */
internal fun monthKey(atMs: Long): String {
    val z = atMs.floorDiv(86_400_000L) + 719_468L
    val era = z.floorDiv(146_097L)
    val doe = z - era * 146_097L
    val yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val month = if (mp < 10) mp + 3 else mp - 9
    val year = yoe + era * 400 + if (month <= 2) 1 else 0
    return "$year${month.toString().padStart(2, '0')}"
}
