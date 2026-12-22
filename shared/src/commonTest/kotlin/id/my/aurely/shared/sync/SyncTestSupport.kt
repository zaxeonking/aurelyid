package id.my.aurely.shared.sync

import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.TrackId

internal fun t(
    title: String,
    artist: String = "Artis",
    isrc: String? = null,
    dur: Int? = 200,
    url: String? = null,
): Track = Track(TrackId("id-$title-$artist"), title, artist, "", dur, null, url, isrc)

internal fun r(
    id: String,
    track: Track,
): RemoteTrack = RemoteTrack(id, track)
