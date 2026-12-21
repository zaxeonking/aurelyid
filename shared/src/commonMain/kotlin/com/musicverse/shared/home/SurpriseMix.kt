package com.musicverse.shared.home

import com.musicverse.shared.domain.catalog.Genre
import com.musicverse.shared.domain.history.recentKey
import com.musicverse.shared.domain.player.radioTrackKey
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.search.shuffledWith
import kotlin.coroutines.cancellation.CancellationException
import kotlin.random.Random

/** Hasil undian "Kejutan": [title] = nama tema/genre yang terpilih, [tracks] = urutan putar (sudah diacak). */
class SurpriseMix(
    val title: String,
    val tracks: List<Track>,
)

/** Lagu lama (pernah diputar) yang boleh terselip di dalam mix: antara 2 dan 4. */
const val SURPRISE_HISTORY_MIN = 2
const val SURPRISE_HISTORY_MAX = 4

/** Maks. lagu baru dari satu tema; sisanya dibuang supaya antrean tidak kepanjangan. */
const val SURPRISE_FRESH_MAX = 30

/** Tema yang menghasilkan lagu baru lebih sedikit dari ini dianggap gagal dan diganti tema lain. */
const val SURPRISE_FRESH_MIN = 5

private const val SURPRISE_ATTEMPTS = 4

/**
 * "Kejutan" yang benar-benar acak: satu TEMA diundi dari semua suasana ([MOODS]) dan semua genre ([genres]) dengan
 * peluang sama rata; lagunya diambil dari tema itu, TANPA lagu yang pernah diputar ([played]) atau yang diblokir.
 * Lalu 2 sampai 4 lagu dari riwayat ([played]) diselipkan, dan seluruh isinya diacak merata (Fisher-Yates), jadi
 * setiap lagu, baru maupun lama, punya peluang yang sama untuk berada di posisi mana pun, termasuk yang diputar pertama.
 *
 * Tema yang gagal dimuat atau terlalu sedikit lagu barunya diganti tema lain (maks. [SURPRISE_ATTEMPTS] kali);
 * null bila semuanya gagal (offline).
 */
suspend fun buildSurpriseMix(
    random: Random,
    genres: List<Genre>,
    moodTracks: suspend (String) -> List<Track>?,
    genreTracks: suspend (String) -> List<Track>?,
    played: List<Track>,
    blockedKeys: Set<String> = emptySet(),
): SurpriseMix? {
    class Theme(
        val title: String,
        val load: suspend () -> List<Track>?,
    )

    val themes =
        MOODS.map { mood -> Theme(mood.title) { moodTracks(mood.query) } } +
            genres.map { genre -> Theme(genre.name) { genreTracks(genre.id) } }
    val playedKeys = HashSet<String>()
    for (track in played) {
        playedKeys += recentKey(track)
        playedKeys += radioTrackKey(track)
    }
    for (theme in shuffledWith(themes, random).take(SURPRISE_ATTEMPTS)) {
        val loaded =
            try {
                theme.load()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            } ?: continue
        val fresh =
            loaded
                .filter { radioTrackKey(it) !in blockedKeys && recentKey(it) !in playedKeys && radioTrackKey(it) !in playedKeys }
                .distinctBy(::recentKey)
        if (fresh.size < SURPRISE_FRESH_MIN) continue
        val freshPick = shuffledWith(fresh, random).take(SURPRISE_FRESH_MAX)
        val old =
            shuffledWith(
                played.filter { radioTrackKey(it) !in blockedKeys }.distinctBy(::recentKey),
                random,
            ).take(random.nextInt(SURPRISE_HISTORY_MIN, SURPRISE_HISTORY_MAX + 1))
        return SurpriseMix(theme.title, shuffledWith(freshPick + old, random))
    }
    return null
}
