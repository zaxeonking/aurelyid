package id.my.aurely.shared.home

import id.my.aurely.shared.domain.catalog.Genre
import id.my.aurely.shared.domain.history.recentKey
import id.my.aurely.shared.domain.player.radioTrackKey
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.search.shuffledWith
import kotlin.coroutines.cancellation.CancellationException
import kotlin.random.Random

class SurpriseMix(
    val title: String,
    val tracks: List<Track>,
)

const val SURPRISE_HISTORY_MIN = 2
const val SURPRISE_HISTORY_MAX = 4

const val SURPRISE_FRESH_MAX = 30

const val SURPRISE_FRESH_MIN = 5

private const val SURPRISE_ATTEMPTS = 4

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
