package id.my.aurely.shared.domain.track

import id.my.aurely.shared.core.text.trimJs

fun toStoredTrack(track: Track): Track = track.copy(isrc = null)

fun isValidStoredTrack(track: Track): Boolean =
    track.id.value.isNotEmpty() &&
        track.title.trimJs().isNotEmpty() &&
        !track.externalUrl.isNullOrBlank() &&
        track.externalUrl.trimJs().isNotEmpty()
