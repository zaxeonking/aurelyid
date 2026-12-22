package id.my.aurely.shared.search

import id.my.aurely.shared.core.text.trimJs

const val LIVE_SEARCH_DEBOUNCE_MS = 180L

const val ARTIST_LIVE_DEBOUNCE_MS = LIVE_SEARCH_DEBOUNCE_MS

const val ARTIST_LIVE_MIN_LENGTH = 2

sealed interface SubmitPlan {
    data class Empty(
        val mode: SearchMode,
    ) : SubmitPlan

    data class SearchArtist(
        val query: String,
    ) : SubmitPlan

    data class SearchPodcast(
        val query: String,
    ) : SubmitPlan

    data class Load(
        val switchToTrack: Boolean,
    ) : SubmitPlan
}

fun planSubmit(
    text: String,
    mode: SearchMode,
): SubmitPlan =
    when (val parsed = classifyImportInput(text)) {
        ImportInput.Empty -> SubmitPlan.Empty(mode)
        is ImportInput.Search ->
            when (mode) {
                SearchMode.Artist -> SubmitPlan.SearchArtist(parsed.query)
                SearchMode.Podcast -> SubmitPlan.SearchPodcast(parsed.query)
                SearchMode.Track -> SubmitPlan.Load(switchToTrack = false)
            }
        is ImportInput.Track, ImportInput.Playlist -> SubmitPlan.Load(switchToTrack = mode != SearchMode.Track)
    }

enum class SubmitLabel { LoadPlaylist, LoadTrack, SearchArtist, SearchPodcast, SearchTrack }

fun submitLabel(
    text: String,
    mode: SearchMode,
): SubmitLabel =
    when (classifyImportInput(text)) {
        ImportInput.Playlist -> SubmitLabel.LoadPlaylist
        is ImportInput.Track -> SubmitLabel.LoadTrack
        else ->
            when (mode) {
                SearchMode.Artist -> SubmitLabel.SearchArtist
                SearchMode.Podcast -> SubmitLabel.SearchPodcast
                SearchMode.Track -> SubmitLabel.SearchTrack
            }
    }

fun liveArtistQuery(
    text: String,
    mode: SearchMode,
    submitted: String,
): String? {
    if (mode != SearchMode.Artist) return null
    if (classifyImportInput(text) !is ImportInput.Search) return null
    val trimmed = text.trimJs()
    if (trimmed.length < ARTIST_LIVE_MIN_LENGTH || trimmed == submitted) return null
    return trimmed
}

fun liveSearchQuery(
    text: String,
    submitted: String,
): String? {
    if (classifyImportInput(text) !is ImportInput.Search) return null
    val trimmed = text.trimJs()
    if (trimmed.length < ARTIST_LIVE_MIN_LENGTH || trimmed == submitted) return null
    return trimmed
}
