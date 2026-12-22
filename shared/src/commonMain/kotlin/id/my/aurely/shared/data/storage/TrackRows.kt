package id.my.aurely.shared.data.storage

import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.TrackId

/** Kolom lagu di semua tabel `*_track`/`recent_play`/`play_log` -> [Track]. Satu tempat, supaya pemetaan seragam. */
internal fun trackOf(
    trackId: String,
    title: String,
    artistText: String,
    album: String,
    durationSeconds: Long?,
    coverUrl: String?,
    externalUrl: String?,
    isrc: String?,
): Track =
    Track(
        id = TrackId(trackId),
        title = title,
        artistText = artistText,
        album = album,
        durationSeconds = durationSeconds?.toInt(),
        coverUrl = coverUrl,
        externalUrl = externalUrl,
        isrc = isrc,
    )
