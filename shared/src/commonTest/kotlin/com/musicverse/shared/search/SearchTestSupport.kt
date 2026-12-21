package com.musicverse.shared.search

import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId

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
