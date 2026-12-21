package com.musicverse.shared.data.source

import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.data.storage.KeyValueStore
import com.musicverse.shared.domain.source.LearnedLink
import com.musicverse.shared.domain.source.LearnedLinks
import com.musicverse.shared.domain.source.ResolveCache
import com.musicverse.shared.domain.source.WantedTrack
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

const val LEARNED_LINKS_KEY = "mv:learnedLinks:v1"
private const val MAX_LINKS = 1000

private class LinkEntry(
    val link: LearnedLink,
    val at: Long,
)

/** [LearnedLinks] di [KeyValueStore]; kunci = judul + artis huruf kecil (sama dengan cache resolve). Tidak pernah melempar. */
class KvLearnedLinks(
    private val store: KeyValueStore,
    private val clock: Clock,
) : LearnedLinks {
    private val lock = Mutex()

    override suspend fun linkFor(wanted: WantedTrack): LearnedLink? =
        lock.withLock { read()[ResolveCache.cacheKeyOf(wanted)]?.link }

    override suspend fun remember(
        wanted: WantedTrack,
        link: LearnedLink,
    ) {
        lock.withLock {
            val map = read()
            val key = ResolveCache.cacheKeyOf(wanted)
            if (map[key]?.link == link) return
            map[key] = LinkEntry(link, clock.nowMs())
            write(map)
        }
    }

    override suspend fun forget(wanted: WantedTrack) {
        lock.withLock {
            val map = read()
            if (map.remove(ResolveCache.cacheKeyOf(wanted)) != null) write(map)
        }
    }

    private suspend fun read(): LinkedHashMap<String, LinkEntry> {
        val out = LinkedHashMap<String, LinkEntry>()
        val root =
            try {
                Json.parseToJsonElement(store.get(LEARNED_LINKS_KEY) ?: return out) as? JsonObject ?: return out
            } catch (e: IllegalArgumentException) {
                return out
            }
        for ((key, value) in root) {
            val obj = value as? JsonObject ?: continue
            val plugin = (obj["p"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() } ?: continue
            val id = (obj["v"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() } ?: continue
            out[key] = LinkEntry(LearnedLink(plugin, id), (obj["at"] as? JsonPrimitive)?.longOrNull ?: 0L)
        }
        return out
    }

    private suspend fun write(map: LinkedHashMap<String, LinkEntry>) {
        if (map.size > MAX_LINKS) {
            val oldest = map.entries.sortedBy { it.value.at }.take(map.size - MAX_LINKS).map { it.key }
            for (key in oldest) map.remove(key)
        }
        val json =
            buildJsonObject {
                for ((key, entry) in map) {
                    putJsonObject(key) {
                        put("p", entry.link.pluginId)
                        put("v", entry.link.videoId)
                        put("at", entry.at)
                    }
                }
            }
        store.set(LEARNED_LINKS_KEY, json.toString())
    }
}
