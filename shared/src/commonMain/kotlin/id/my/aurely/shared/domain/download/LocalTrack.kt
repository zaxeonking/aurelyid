package id.my.aurely.shared.domain.download

import id.my.aurely.shared.domain.track.LOCAL_KEY_PREFIX
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.TrackId
import id.my.aurely.shared.domain.track.localUrlFor

const val DEFAULT_LOCAL_TITLE = "Untitled"

data class LocalTrack(
    val id: String,
    val title: String,
    val artistText: String,
    val album: String,
    val durationSeconds: Int?,
    val bytes: Long,
    val addedAt: Long,
)

enum class LocalScanStatus { Idle, Scanning, Ready, Denied, Unsupported, Error }

data class LocalMediaState(
    val status: LocalScanStatus,
    val tracks: List<LocalTrack>,
    val scannedAt: Long,
) {
    companion object {
        val Initial = LocalMediaState(LocalScanStatus.Idle, emptyList(), 0L)
    }
}

fun LocalTrack.toTrack(): Track =
    Track(
        id = TrackId("$LOCAL_KEY_PREFIX$id"),
        title = title,
        artistText = artistText,
        album = album,
        durationSeconds = durationSeconds,
        coverUrl = null,
        externalUrl = localUrlFor(id),
        isrc = null,
    )

fun List<LocalTrack>.totalBytes(): Long = sumOf { it.bytes }

fun sortLocalTracks(
    tracks: List<LocalTrack>,
    text: Comparator<String>,
): List<LocalTrack> =
    tracks.sortedWith(
        compareBy<LocalTrack, String>(text) { it.title }
            .thenBy(text) { it.artistText }
            .thenBy { it.addedAt },
    )
