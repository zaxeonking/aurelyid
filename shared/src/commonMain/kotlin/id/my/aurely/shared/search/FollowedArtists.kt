package id.my.aurely.shared.search

import id.my.aurely.shared.home.PLAYTIME_KEY
import id.my.aurely.shared.home.mergePlayTimeRaw
import id.my.aurely.shared.data.storage.KeyValueStore
import id.my.aurely.shared.domain.catalog.Artist
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put

const val ARTIST_FOLLOWED_KEY = "mv:artistFollowed:v1"

const val MAX_FOLLOWED_ARTISTS = Int.MAX_VALUE

data class FollowedArtist(
    val artist: Artist,
    val followedAtMs: Long,
)

fun artistNameKey(name: String): String = name.filter { it.isLetterOrDigit() }.lowercase()

fun isFollowing(
    list: List<FollowedArtist>,
    id: String,
): Boolean = list.any { it.artist.id == id }

fun isFollowingArtist(
    list: List<FollowedArtist>,
    artist: Artist,
): Boolean {
    val key = artistNameKey(artist.name)
    return list.any { it.artist.id == artist.id || (key.isNotEmpty() && artistNameKey(it.artist.name) == key) }
}

private fun FollowedArtist.sameAs(artist: Artist): Boolean {
    val key = artistNameKey(artist.name)
    return this.artist.id == artist.id || (key.isNotEmpty() && artistNameKey(this.artist.name) == key)
}

fun followedWith(
    list: List<FollowedArtist>,
    artist: Artist,
    nowMs: Long,
): List<FollowedArtist> {
    val index = list.indexOfFirst { it.sameAs(artist) }
    if (index >= 0) {
        val old = list[index]
        val merged = artist.copy(pictureUrl = artist.pictureUrl ?: old.artist.pictureUrl)
        return list.mapIndexed { i, f -> if (i == index) f.copy(artist = merged) else f }.distinctBy { it.artist.id }
    }
    return (listOf(FollowedArtist(artist, nowMs)) + list).take(MAX_FOLLOWED_ARTISTS)
}

fun followedWithout(
    list: List<FollowedArtist>,
    artist: Artist,
): List<FollowedArtist> = list.filterNot { it.sameAs(artist) }

fun followedWithout(
    list: List<FollowedArtist>,
    id: String,
): List<FollowedArtist> = list.filter { it.artist.id != id }

data class FollowToggle(
    val list: List<FollowedArtist>,
    val following: Boolean,
)

fun toggleFollow(
    list: List<FollowedArtist>,
    artist: Artist,
    nowMs: Long,
): FollowToggle =
    if (isFollowingArtist(list, artist)) {
        FollowToggle(followedWithout(list, artist), following = false)
    } else {
        FollowToggle(followedWith(list, artist, nowMs), following = true)
    }

class FollowedArtistStore(
    private val store: KeyValueStore,
) {
    suspend fun read(): List<FollowedArtist> = parse(store.get(ARTIST_FOLLOWED_KEY))

    suspend fun write(list: List<FollowedArtist>) {
        store.set(ARTIST_FOLLOWED_KEY, encode(list))
    }

    companion object {
        fun encode(list: List<FollowedArtist>): String =
            buildJsonArray {
                list.forEach { f ->
                    add(
                        buildJsonObject {
                            put("id", f.artist.id)
                            put("name", f.artist.name)
                            put("picture", f.artist.pictureUrl ?: "")
                            put("fans", f.artist.fans)
                            put("at", f.followedAtMs)
                        },
                    )
                }
            }.toString()

        fun parse(raw: String?): List<FollowedArtist> {
            if (raw == null) return emptyList()
            val array =
                try {
                    Json.parseToJsonElement(raw) as? JsonArray
                } catch (_: Exception) {
                    null
                } ?: return emptyList()
            val out = ArrayList<FollowedArtist>()
            val seen = HashSet<String>()
            val seenNames = HashSet<String>()
            for (item in array) {
                val o = item as? JsonObject ?: continue
                val id = (o["id"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: continue
                val name = (o["name"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: continue
                if (!seen.add(id)) continue
                val nameKey = artistNameKey(name)
                if (nameKey.isNotEmpty() && !seenNames.add(nameKey)) continue
                val picture = (o["picture"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.ifEmpty { null }
                val fans = (o["fans"] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.toLong() ?: 0L
                val at = (o["at"] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.toLong() ?: 0L
                out += FollowedArtist(Artist(id, name, picture, fans), at)
                if (out.size >= MAX_FOLLOWED_ARTISTS) break
            }
            return out
        }
    }
}

const val ARTIST_FOLLOW_SEEN_KEY = "mv:artistFollowSeen:v1"

const val MAX_FOLLOW_SEEN = Int.MAX_VALUE

fun isRemoteArtistId(id: String): Boolean = id.startsWith("spotify:") || id.startsWith("ytmusic:")

fun remoteArtistId(
    providerKey: String,
    rawId: String,
): String = "$providerKey:$rawId"

data class FollowMerge(
    val list: List<FollowedArtist>,
    val seen: Set<String>,
    val added: Int,
    val skipped: Int,
)

fun mergeRemoteFollows(
    local: List<FollowedArtist>,
    remote: List<Artist>,
    seen: Set<String>,
    nowMs: Long,
): FollowMerge {
    var list = local
    val newSeen = LinkedHashSet(seen)
    var added = 0
    var skipped = 0
    val fresh = ArrayList<FollowedArtist>()
    for ((index, artist) in remote.withIndex()) {
        if (artist.id in seen) {
            skipped++
            continue
        }
        newSeen.add(artist.id)
        val key = artistNameKey(artist.name)
        val matchAt = if (key.isEmpty()) -1 else list.indexOfFirst { artistNameKey(it.artist.name) == key }
        val dupInBatch = key.isNotEmpty() && fresh.any { artistNameKey(it.artist.name) == key }
        if (matchAt >= 0) {
            val old = list[matchAt]
            if (old.artist.pictureUrl == null && artist.pictureUrl != null) {
                list = list.mapIndexed { i, f -> if (i == matchAt) f.copy(artist = f.artist.copy(pictureUrl = artist.pictureUrl)) else f }
            }
            skipped++
        } else if (dupInBatch) {
            skipped++
        } else {
            fresh += FollowedArtist(artist, (nowMs - index).coerceAtLeast(0))
            added++
        }
    }
    val merged = (list + fresh).sortedByDescending { it.followedAtMs }.take(MAX_FOLLOWED_ARTISTS)
    return FollowMerge(merged, newSeen.toList().takeLast(MAX_FOLLOW_SEEN).toSet(), added, skipped)
}

class FollowSeenStore(
    private val store: KeyValueStore,
) {
    suspend fun read(): Set<String> = parse(store.get(ARTIST_FOLLOW_SEEN_KEY))

    suspend fun write(seen: Set<String>) {
        store.set(ARTIST_FOLLOW_SEEN_KEY, encode(seen))
    }

    companion object {
        fun encode(seen: Set<String>): String = buildJsonArray { seen.forEach { add(JsonPrimitive(it)) } }.toString()

        fun parse(raw: String?): Set<String> {
            if (raw == null) return emptySet()
            val array =
                try {
                    Json.parseToJsonElement(raw) as? JsonArray
                } catch (_: Exception) {
                    null
                } ?: return emptySet()
            return array.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }.toCollection(LinkedHashSet())
        }
    }
}

fun mergeFollowKeyRaw(
    key: String,
    existingRaw: String,
    incomingRaw: String,
): String? =
    when (key) {
        ARTIST_FOLLOWED_KEY -> {
            val mine = FollowedArtistStore.parse(existingRaw)
            val theirs = FollowedArtistStore.parse(incomingRaw)
            val extra = theirs.filter { t -> mine.none { it.sameAs(t.artist) } }.distinctBy { artistNameKey(it.artist.name).ifEmpty { it.artist.id } }
            FollowedArtistStore.encode((mine + extra).sortedByDescending { it.followedAtMs }.take(MAX_FOLLOWED_ARTISTS))
        }
        ARTIST_FOLLOW_SEEN_KEY ->
            FollowSeenStore.encode(
                (FollowSeenStore.parse(existingRaw) + FollowSeenStore.parse(incomingRaw)).toList().takeLast(MAX_FOLLOW_SEEN).toSet(),
            )
        PLAYTIME_KEY -> mergePlayTimeRaw(existingRaw, incomingRaw)
        else -> null
    }
