package com.musicverse.shared.home

import com.musicverse.shared.data.storage.KeyValueStore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/** Umur terlama cache bagian Beranda yang masih boleh tampil sementara (stale-while-revalidate). */
const val REC_SECTIONS_TTL_MS = 7L * 24L * 60L * 60L * 1000L

/**
 * Cache bagian rekomendasi Beranda ([RecSection]) di penyimpanan kunci-nilai: saat Beranda dibuka, bagian terakhir
 * langsung tampil selagi jaringan memuat yang baru, lalu diganti setelah selesai. Bacaan rusak/kedaluwarsa = kosong;
 * tulis kosong diabaikan (hasil gagal tidak menimpa cache yang baik).
 */
class RecSectionsCache(
    private val store: KeyValueStore,
    private val key: String,
    private val ttlMs: Long = REC_SECTIONS_TTL_MS,
) {
    suspend fun read(now: Long): List<RecSection> {
        val obj =
            try {
                Json.parseToJsonElement(store.get(key) ?: return emptyList()) as? JsonObject
            } catch (_: Exception) {
                null
            } ?: return emptyList()
        val at = (obj["at"] as? JsonPrimitive)?.longOrNull ?: return emptyList()
        if (now < at || now - at >= ttlMs) return emptyList()
        val sections = obj["sections"] as? JsonArray ?: return emptyList()
        return sections.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val id = (o["id"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
            val title = (o["title"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
            val subtitle = (o["subtitle"] as? JsonPrimitive)?.contentOrNull
            val tracks = (o["tracks"] as? JsonArray)?.mapNotNull(::trackFromJson).orEmpty()
            if (tracks.isEmpty()) null else RecSection(id, title, subtitle, tracks)
        }
    }

    suspend fun write(
        now: Long,
        sections: List<RecSection>,
    ) {
        if (sections.isEmpty()) return
        val obj =
            JsonObject(
                mapOf(
                    "at" to JsonPrimitive(now),
                    "sections" to
                        JsonArray(
                            sections.map { s ->
                                JsonObject(
                                    buildMap {
                                        put("id", JsonPrimitive(s.id))
                                        put("title", JsonPrimitive(s.title))
                                        s.subtitle?.let { put("subtitle", JsonPrimitive(it)) }
                                        put("tracks", JsonArray(s.tracks.map(::trackToJson)))
                                    },
                                )
                            },
                        ),
                ),
            )
        store.set(key, obj.toString())
    }
}

const val REC_CACHE_KEY = "mv2:home:sections:v1"
const val GENRE_CACHE_KEY = "mv2:home:genres:v1"
