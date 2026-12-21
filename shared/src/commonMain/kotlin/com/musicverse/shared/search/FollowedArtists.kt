package com.musicverse.shared.search

import com.musicverse.shared.data.storage.KeyValueStore
import com.musicverse.shared.domain.catalog.Artist
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put

/**
 * Kunci daftar artis yang diikuti. Berawalan `mv:` supaya ikut Cadangan/Pulihkan (`isBackupKey`) dan, bila ada
 * di berkas cadangan lama, dibawa sebagai `Setting` (`classifyLegacyKey`). Bentuk mirip `mv:artistRecent:v1`
 * ditambah `at` (waktu ikut, ms).
 */
const val ARTIST_FOLLOWED_KEY = "mv:artistFollowed:v1"

/** Batas aman supaya satu nilai `kv` tidak membengkak; yang paling lama diikuti dibuang lebih dulu. */
const val MAX_FOLLOWED_ARTISTS = 500

/** Satu artis yang diikuti. [followedAtMs] = waktu diikuti (0 = tidak diketahui). */
data class FollowedArtist(
    val artist: Artist,
    val followedAtMs: Long,
)

/** Kunci "artis yang sama" lintas sumber (Deezer, Spotify, YouTube Music punya id berbeda): nama tanpa spasi/tanda baca/huruf besar. */
fun artistNameKey(name: String): String = name.filter { it.isLetterOrDigit() }.lowercase()

/** Apakah artis [id] ada di [list] (hanya cocok id; untuk cocok-nama pakai [isFollowingArtist]). */
fun isFollowing(
    list: List<FollowedArtist>,
    id: String,
): Boolean = list.any { it.artist.id == id }

/**
 * Apakah [artist] sudah diikuti: id sama ATAU nama sama (artis yang sama bisa datang dari Deezer lewat Cari, atau dari
 * Spotify/YouTube Music lewat sinkron, dengan id berbeda). Nama kosong setelah dibersihkan hanya dicocokkan lewat id.
 */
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

/**
 * Ikuti [artist]: ditaruh di depan (terbaru dulu), tanpa duplikat id, maksimal [MAX_FOLLOWED_ARTISTS]. Bila sudah
 * diikuti, daftar dikembalikan apa adanya (urutan dan waktu ikut asli tidak berubah), kecuali nama/foto/penggemar
 * diperbarui dari [artist] yang baru dibuka.
 */
fun followedWith(
    list: List<FollowedArtist>,
    artist: Artist,
    nowMs: Long,
): List<FollowedArtist> {
    // Sudah ada (id sama, atau artis yang sama dari sumber lain, mis. hasil sinkron Spotify): perbarui di tempat dan
    // pakai [artist] baru (id Deezer asli, foto, penggemar). Waktu ikut dan urutan asli tetap; tidak jadi dua entri.
    val index = list.indexOfFirst { it.sameAs(artist) }
    if (index >= 0) {
        val old = list[index]
        val merged = artist.copy(pictureUrl = artist.pictureUrl ?: old.artist.pictureUrl)
        return list.mapIndexed { i, f -> if (i == index) f.copy(artist = merged) else f }.distinctBy { it.artist.id }
    }
    return (listOf(FollowedArtist(artist, nowMs)) + list).take(MAX_FOLLOWED_ARTISTS)
}

/** Berhenti mengikuti artis [artist]: semua entri dengan id atau nama yang sama dibuang (juga yang asalnya sinkron). */
fun followedWithout(
    list: List<FollowedArtist>,
    artist: Artist,
): List<FollowedArtist> = list.filterNot { it.sameAs(artist) }

/** Berhenti mengikuti artis [id]; id yang tidak ada = daftar sama. */
fun followedWithout(
    list: List<FollowedArtist>,
    id: String,
): List<FollowedArtist> = list.filter { it.artist.id != id }

/** Hasil satu ketukan tombol Ikuti: daftar baru dan apakah artisnya kini diikuti. */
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

/** Penyimpanan daftar artis yang diikuti di `kv` ([ARTIST_FOLLOWED_KEY]). */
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

        /**
         * Toleran seperti `ArtistRecentStore.parse`: bukan array = kosong; elemen tanpa `id`/`name` teks dilewati;
         * `picture` bukan teks = kosong; `fans`/`at` bukan angka = 0; id kembar hanya yang pertama dipakai.
         */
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
                // Artis yang sama dari sumber lain (id beda, nama sama) hanya satu: berlaku juga untuk data dari cadangan.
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

/* ------------------------------------- sinkron artis dari akun Spotify / YouTube Music ------------------------------------- */

/** Kunci id artis remote yang SUDAH pernah diimpor ("spotify:<id>" / "ytmusic:<id>"). Ikut Cadangan (awalan `mv:`). */
const val ARTIST_FOLLOW_SEEN_KEY = "mv:artistFollowSeen:v1"

/** Batas daftar id yang sudah diimpor. */
const val MAX_FOLLOW_SEEN = 5000

/** True bila [id] id hasil sinkron ("spotify:…", "ytmusic:…"), bukan id Deezer: tidak bisa dibuka langsung di halaman artis Cari. */
fun isRemoteArtistId(id: String): Boolean = id.startsWith("spotify:") || id.startsWith("ytmusic:")

/** Id artis hasil sinkron: berawalan kunci layanan supaya tidak pernah sama dengan id Deezer lokal. */
fun remoteArtistId(
    providerKey: String,
    rawId: String,
): String = "$providerKey:$rawId"

/** Hasil menggabungkan artis akun ke daftar lokal. */
data class FollowMerge(
    val list: List<FollowedArtist>,
    val seen: Set<String>,
    /** Artis baru yang masuk daftar. */
    val added: Int,
    /** Artis yang sudah ada (id/nama sama) atau sudah pernah diimpor lalu dibuang pengguna: dilewati. */
    val skipped: Int,
)

/**
 * Gabungkan [remote] (artis yang diikuti di Spotify/YouTube Music; `id` sudah berupa [remoteArtistId]) ke [local]. HANYA MENAMBAH:
 * - sudah ada artis dengan nama sama (Deezer, layanan lain, atau hasil sinkron sebelumnya): TIDAK ditambah lagi; foto
 *   dilengkapi bila entri lokal belum punya; id remote dicatat di [seen];
 * - id remote sudah ada di [seen] (pernah diimpor, lalu dibuang pengguna): TIDAK dihidupkan lagi;
 * - sisanya masuk dengan waktu ikut `nowMs - urutan` (urutan di akun terjaga, semuanya lebih lama dari ikutan yang baru dibuat).
 * Artis yang sudah diikuti di aplikasi tidak pernah diubah id/nama/urutannya.
 */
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

/** Penyimpanan id artis remote yang sudah diimpor ([ARTIST_FOLLOW_SEEN_KEY]): larik JSON berisi teks. */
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

/**
 * Pulihkan cadangan = GABUNG, bukan timpa/lewati. Dipakai penulis impor untuk dua kunci artis: bila kunci [key] belum ada
 * nilainya dipakai apa adanya (juga oleh pemanggil); bila sudah ada, [existingRaw] dan [incomingRaw] digabung tanpa
 * duplikat (id atau nama sama = satu artis; yang sudah ada menang, jadi ikutan yang kamu buat tidak berubah).
 * Null = [key] bukan kunci artis (pemanggil memakai aturan biasa).
 */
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
        else -> null
    }
