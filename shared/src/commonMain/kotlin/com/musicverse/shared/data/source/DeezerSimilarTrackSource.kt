package com.musicverse.shared.data.source

import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.text.normalizeSearchText
import com.musicverse.shared.data.remote.DeezerApi
import com.musicverse.shared.domain.catalog.RadioCandidate
import com.musicverse.shared.domain.catalog.TrackLookupRow
import com.musicverse.shared.domain.player.SimilarTrackSource
import com.musicverse.shared.domain.player.splitArtistNames
import com.musicverse.shared.domain.track.Track
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import kotlin.random.Random

private const val ARTIST_RADIO_LIMIT = 60

/** Paling banyak album yang dicek genrenya dan lagu yang dicek temponya (menjaga jumlah permintaan ke Deezer). */
private const val MAX_GENRE_ALBUMS = 28
private const val MAX_TEMPO_TRACKS = 16

/** Selisih tempo (BPM) yang masih dianggap suasananya sama. */
private const val TEMPO_NEAR = 15.0
private const val CONCURRENCY = 5
private const val GENRE_SCORE = 2.0

/** Genre yang jarang di antara calon lebih membedakan daripada genre umum (mis. Pop): bonus sampai sekian. */
private const val GENRE_RARITY_BONUS = 0.9

/** Tiap genre bersama tambahan (maks. 2) menambah sekian. */
private const val GENRE_EXTRA_BONUS = 0.3
private const val TEMPO_SCORE = 1.0

/**
 * Radio lewat jaringan (`onlineSimilar` + `rankByVibe` di `services/radio.ts` legacy): cari artis utama lagu di Deezer,
 * ambil "radio artis" (60 lagu), lalu urutkan menurut kecocokan dengan lagu acuan: genre album sama dulu (+2, ditambah
 * bonus genre langka), lalu tempo berdekatan (sampai +1, makin dekat makin tinggi, hanya untuk 16 calon teratas). Bagian yang gagal dilewati; pengacak dulu supaya nilai yang
 * sama tidak selalu berurutan sama. Galat apa pun = daftar kosong (pemanggil jatuh ke Riwayat); pembatalan merambat.
 *
 * Beda dari legacy (disengaja): tanpa cache genre/tempo sesi (N20).
 */
class DeezerSimilarTrackSource(
    private val api: DeezerApi,
    private val random: Random = Random.Default,
) : SimilarTrackSource {
    private class Seed(
        val artistId: String?,
        val trackId: String?,
        val albumId: String?,
    )

    override suspend fun similarTo(seed: Track): List<Track> {
        val name = splitArtistNames(seed.artistText).firstOrNull() ?: return emptyList()
        val found = findSeed(seed.title, name)
        val artistId = found?.artistId ?: artistIdByName(name) ?: return emptyList()
        val candidates = (api.artistRadioCandidates(artistId, ARTIST_RADIO_LIMIT) as? Outcome.Ok)?.value.orEmpty()
        if (candidates.isEmpty()) return emptyList()
        val ranked =
            try {
                rankByVibe(candidates, found?.albumId, found?.trackId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                candidates
            }
        return ranked.map { it.track }
    }

    /** `findDeezerSeed`: judul+artis sama dulu, lalu artis saja. Gagal/tidak ketemu = null (tanpa data genre/tempo). */
    private suspend fun findSeed(
        title: String,
        artist: String,
    ): Seed? {
        val rows = (api.seedLookup(title, artist) as? Outcome.Ok)?.value ?: return null
        val wantedTitle = normalizeSearchText(title)
        val wantedArtist = normalizeSearchText(artist)

        fun sameArtist(row: TrackLookupRow) = normalizeSearchText(row.artistName.orEmpty()) == wantedArtist
        val hit =
            rows.firstOrNull { sameArtist(it) && normalizeSearchText(it.title.orEmpty()) == wantedTitle }
                ?: rows.firstOrNull { sameArtist(it) }
                ?: return null
        return Seed(hit.artistId, hit.deezerTrackId, hit.albumId)
    }

    private suspend fun artistIdByName(name: String): String? {
        val hits = (api.searchArtists(name) as? Outcome.Ok)?.value ?: return null
        val wanted = normalizeSearchText(name)
        return (hits.firstOrNull { normalizeSearchText(it.name) == wanted } ?: hits.firstOrNull())?.id
    }

    private suspend fun rankByVibe(
        candidates: List<RadioCandidate>,
        seedAlbumId: String?,
        seedTrackId: String?,
    ): List<RadioCandidate> {
        val shuffled = candidates.shuffled(random)
        val score = DoubleArray(shuffled.size)

        // 1) Genre: genre album sama dengan lagu acuan (+2); makin langka genre itu di antara calon makin tinggi,
        //    dan genre bersama yang lebih dari satu menambah sedikit.
        val seedGenres = seedAlbumId?.let { genresOf(it) }.orEmpty()
        if (seedGenres.isNotEmpty()) {
            val albumIds = shuffled.mapNotNull { it.albumId }.distinct().take(MAX_GENRE_ALBUMS)
            val genres = limited(albumIds) { genresOf(it) }
            val byAlbum = albumIds.zip(genres).toMap()
            val known = shuffled.mapNotNull { c -> c.albumId?.let { byAlbum[it] } }.filter { it.isNotEmpty() }
            for ((i, c) in shuffled.withIndex()) {
                val ids = c.albumId?.let { byAlbum[it] }.orEmpty()
                val shared = ids.filter { it in seedGenres }
                if (shared.isEmpty()) continue
                val rarest = shared.minOf { g -> known.count { g in it }.toDouble() / known.size }
                score[i] += GENRE_SCORE + GENRE_RARITY_BONUS * (1.0 - rarest) + GENRE_EXTRA_BONUS * (shared.size - 1).coerceAtMost(2)
            }
        }

        // 2) Suasana lewat tempo, hanya untuk calon teratas. Makin dekat BPM-nya makin tinggi; separuh/dua kali
        //    tempo dianggap sama iramanya (70 dan 140 BPM terasa sama).
        val seedTempo = seedTrackId?.let { tempoOf(it) } ?: 0.0
        if (seedTempo > 0.0) {
            val top =
                shuffled.indices
                    .sortedByDescending { score[it] }
                    .filter { shuffled[it].deezerTrackId != null }
                    .take(MAX_TEMPO_TRACKS)
            val tempos = limited(top) { tempoOf(shuffled[it].deezerTrackId!!) }
            for ((k, i) in top.withIndex()) {
                val t = tempos[k]
                if (t <= 0.0) continue
                val gap = minOf(abs(t - seedTempo), abs(t * 2 - seedTempo), abs(t / 2 - seedTempo))
                if (gap <= TEMPO_NEAR) score[i] += TEMPO_SCORE * (1.0 - gap / TEMPO_NEAR)
            }
        }
        return shuffled.indices.sortedByDescending { score[it] }.map { shuffled[it] } // sort stabil
    }

    private suspend fun genresOf(albumId: String): List<Long> =
        (api.albumGenreIds(albumId) as? Outcome.Ok)?.value.orEmpty()

    private suspend fun tempoOf(trackId: String): Double = (api.trackTempo(trackId) as? Outcome.Ok)?.value ?: 0.0

    /** `mapLimited`: paling banyak [CONCURRENCY] sekaligus (hasil tetap berurutan seperti masukan). */
    private suspend fun <T, R> limited(
        items: List<T>,
        fn: suspend (T) -> R,
    ): List<R> where R : Any {
        val gate = Semaphore(CONCURRENCY)
        return coroutineScope { items.map { item -> async { gate.withPermit { fn(item) } } }.awaitAll() }
    }
}
