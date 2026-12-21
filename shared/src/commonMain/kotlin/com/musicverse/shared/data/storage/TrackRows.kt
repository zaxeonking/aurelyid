package com.musicverse.shared.data.storage

import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId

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
