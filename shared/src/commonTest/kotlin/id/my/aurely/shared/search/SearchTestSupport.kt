package id.my.aurely.shared.search

import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.TrackId

internal fun searchTrack(
    id: String,
    title: String,
    artists: String,
    album: String = "",
    url: String? = null,
) = Track(TrackId(id), title, artists, album, 200, null, url, null)

internal fun songRef(
    id: String,
    title: String,
    artists: String,
    url: String? = null,
) = SongRef(id, title, artists, url)
