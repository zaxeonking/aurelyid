package com.musicverse.shared.domain.player

import com.musicverse.shared.core.text.normalizeSearchText
import com.musicverse.shared.core.text.trimJs
import com.musicverse.shared.domain.track.Track
import kotlin.coroutines.cancellation.CancellationException
import kotlin.random.Random

/** Angka `AutoRadioSync.tsx` dan `radio.ts` legacy **[K]**. */
object RadioPolicy {
    /** Isi ulang bila lagu tersisa setelah lagu aktif <= ini (besar: native memindah lagu saat JS beku di legacy). */
    const val LOW_WATER: Int = 12

    /** Lagu yang ditambahkan tiap kali radio mengisi. */
    const val BATCH: Int = 15

    /** Daur ulang Riwayat menghindari sekian lagu terakhir di antrean. */
    const val RECENT_AVOID: Int = 20

    /** Bila lagu aktif tak menghasilkan apa-apa: coba sekian lagu terakhir di antrean (terbaru dulu). */
    const val OTHER_SEEDS: Int = 5

    /** Lagu yang baru diputar (menurut Riwayat) diturunkan ke belakang daftar calon radio; tetap dipakai bila tak ada pilihan lain. */
    const val RECENT_PLAYED_PENALTY: Int = 40

    /** Satu batch radio sebisa mungkin memuat paling banyak sekian lagu dari satu artis (lunak: dilonggarkan bila calon habis). */
    const val ARTIST_CAP: Int = 3
}

/**
 * Menyusun ulang calon radio (sudah berurut kecocokan, terbaik dulu) menjadi batch yang enak didengar: tetap menghormati
 * urutan kecocokan, tetapi (1) artis yang sama tidak berturut-turut dan (2) satu artis tidak menguasai batch
 * ([cap] lagu). Aturan ini lunak: bila hanya tersisa lagu dari artis yang sama, tetap diambil supaya batch tidak
 * kosong. Hasil paling banyak [limit] lagu.
 */
internal fun diversifyByArtist(
    candidates: List<Track>,
    limit: Int,
    cap: Int = RadioPolicy.ARTIST_CAP,
): List<Track> {
    val remaining = ArrayList(candidates)
    val out = ArrayList<Track>()
    val perArtist = HashMap<String, Int>()
    var previous = ""
    while (remaining.isNotEmpty() && out.size < limit) {
        fun artistOf(i: Int) = leadArtist(remaining[i])

        fun under(i: Int) = artistOf(i).let { it.isEmpty() || (perArtist[it] ?: 0) < cap }

        fun apart(i: Int) = artistOf(i).let { it.isEmpty() || it != previous }
        val pick =
            remaining.indices.firstOrNull { apart(it) && under(it) } // 1) bukan artis barusan dan belum penuh
                ?: remaining.indices.firstOrNull { apart(it) } // 2) variasi lebih penting daripada batas
                ?: remaining.indices.firstOrNull { under(it) } // 3) terpaksa berturut-turut
                ?: 0
        val chosen = remaining.removeAt(pick)
        val artist = leadArtist(chosen)
        if (artist.isNotEmpty()) perArtist.merge(artist, 1, Int::plus)
        previous = artist
        out += chosen
    }
    return out
}

/** Artis dipisah koma, dipangkas, yang kosong dibuang (`splitArtists` legacy). */
fun splitArtistNames(artistText: String): List<String> =
    artistText.split(',').map { it.trimJs() }.filter { it.isNotEmpty() }

/** Kunci "lagu yang sama" untuk radio (`trackKey`): judul + artis pertama, dinormalkan. Bukan `recentKey`. */
fun radioTrackKey(track: Track): String =
    "${normalizeSearchText(track.title)}|${normalizeSearchText(splitArtistNames(track.artistText).firstOrNull() ?: "")}"

/**
 * Kapan radio mengisi antrean (`AutoRadioSync` legacy **[K]**): radio otomatis menyala atau radio dimulai pengguna;
 * bukan ulang-satu-lagu; bukan berhenti-setelah-lagu (sleep timer); ada lagu aktif; sisa <= [RadioPolicy.LOW_WATER].
 */
fun shouldRefillRadio(
    autoEnabled: Boolean,
    radioActive: Boolean,
    repeat: RepeatMode,
    stopAfterTrack: Boolean,
    currentIndex: Int?,
    upcomingCount: Int,
): Boolean =
    (autoEnabled || radioActive) &&
        repeat != RepeatMode.One &&
        !stopAfterTrack &&
        currentIndex != null &&
        upcomingCount <= RadioPolicy.LOW_WATER

/** Sumber lagu mirip lewat jaringan (Deezer; Fase 19+). Boleh melempar/kosong: radio jatuh ke Riwayat. */
fun interface SimilarTrackSource {
    suspend fun similarTo(seed: Track): List<Track>
}

/**
 * Mencari lagu untuk radio (`findSimilarTracks`/`findEndlessTracks` legacy **[K]**). Hanya MENAMBAH ke akhir antrean;
 * penerapannya (dispatch `AddToQueue(End, fromSearch = true)` satu per satu) di pemanggil.
 * @param online null = tanpa jaringan/belum ada (hanya Riwayat).
 * @param history log Riwayat, terbaru di atas, boleh memuat lagu sama berulang.
 */
class RadioFinder(
    private val online: SimilarTrackSource?,
    private val history: suspend () -> List<Track>,
    private val random: Random = Random.Default,
    /** Kunci ([radioTrackKey]) lagu "tidak suka" yang tidak boleh muncul di radio. */
    private val blocked: suspend () -> Set<String> = { emptySet() },
    /** true = hasil jaringan dipakai sesuai urutan sumbernya (cara Mochy): tanpa penurunan lagu baru diputar dan batas per artis. */
    private val keepOnlineOrder: Boolean = false,
) {
    /** Lagu mirip [seed] tanpa yang kuncinya ada di [exclude], paling banyak [RadioPolicy.BATCH]. */
    suspend fun findSimilar(
        seed: Track,
        exclude: Set<String>,
    ): List<Track> {
        var candidates: List<Track> = emptyList()
        var fromOnline = false
        if (online != null) {
            candidates =
                try {
                    online.similarTo(seed)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emptyList() // tanpa internet / ditolak: pakai Riwayat
                }
            fromOnline = candidates.isNotEmpty()
        }
        if (candidates.isEmpty()) candidates = historySimilar(seed, history())
        val seen = HashSet(exclude)
        seen += blockedKeys()
        seen += radioTrackKey(seed)
        var unique = candidates.filter { seen.add(radioTrackKey(it)) }
        if (fromOnline && keepOnlineOrder) return unique.take(RadioPolicy.BATCH)
        // Hasil jaringan: lagu yang baru diputar turun ke belakang (radio = menemukan, bukan mengulang).
        if (fromOnline) unique = demoteRecentlyPlayed(unique)
        return diversifyByArtist(unique, RadioPolicy.BATCH)
    }

    private suspend fun blockedKeys(): Set<String> =
        try {
            blocked()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptySet()
        }

    /** Stabil: calon yang kuncinya ada di [RadioPolicy.RECENT_PLAYED_PENALTY] putaran terakhir Riwayat dipindah ke belakang. */
    private suspend fun demoteRecentlyPlayed(candidates: List<Track>): List<Track> {
        val recent =
            try {
                history().take(RadioPolicy.RECENT_PLAYED_PENALTY).mapTo(HashSet()) { radioTrackKey(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return candidates
            }
        if (recent.isEmpty()) return candidates
        val (old, fresh) = candidates.partition { radioTrackKey(it) in recent }
        return fresh + old
    }

    /**
     * Radio tanpa akhir: lagu mirip dari lagu aktif; habis -> dari [RadioPolicy.OTHER_SEEDS] lagu terakhir di antrean;
     * habis -> putar ulang Riwayat (tanpa [RadioPolicy.RECENT_AVOID] lagu terakhir antrean).
     * Kosong hanya bila Riwayat kosong.
     */
    suspend fun findEndless(
        seed: Track,
        queue: List<Track>,
    ): List<Track> {
        val exclude = queue.map(::radioTrackKey).toSet()
        var out = findSimilar(seed, exclude)
        if (out.isNotEmpty()) return out
        val seedKey = radioTrackKey(seed)
        for (other in queue.asReversed().filter { radioTrackKey(it) != seedKey }.take(RadioPolicy.OTHER_SEEDS)) {
            out = findSimilar(other, exclude)
            if (out.isNotEmpty()) return out
        }
        val recent = queue.takeLast(RadioPolicy.RECENT_AVOID).map(::radioTrackKey).toMutableSet()
        recent += seedKey
        val seen = HashSet<String>()
        recent += blockedKeys()
        val recycled = ArrayList<Track>()
        for (track in history().shuffled(random)) {
            val key = radioTrackKey(track)
            if (key in recent || !seen.add(key)) continue
            recycled += track
            if (recycled.size >= RadioPolicy.BATCH) break
        }
        return recycled
    }

    /** Cadangan dari Riwayat: artis yang sama dengan [seed] didahulukan, tiap kelompok diacak; satu per kunci. */
    private fun historySimilar(
        seed: Track,
        log: List<Track>,
    ): List<Track> {
        val seedArtists = splitArtistNames(seed.artistText).map(::normalizeSearchText).toSet()
        val seen = HashSet<String>()
        val same = ArrayList<Track>()
        val other = ArrayList<Track>()
        for (track in log) {
            if (!seen.add(radioTrackKey(track))) continue
            val sameArtist = splitArtistNames(track.artistText).any { normalizeSearchText(it) in seedArtists }
            (if (sameArtist) same else other) += track
        }
        return same.shuffled(random) + other.shuffled(random)
    }
}
