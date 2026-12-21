package com.musicverse.shared.domain.lyrics

import com.musicverse.shared.domain.track.Track

private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
private val VIDEO_URL = Regex("(?:youtube\\.com/watch\\?(?:[^#]*&)?v=|youtu\\.be/)([A-Za-z0-9_-]{11})")

/** Id video milik lagu itu sendiri (id `ytm-`/`ytv-`/`ytpod:` atau tautan YouTube). Tidak menebak lewat pencarian. */
fun youtubeVideoIdFor(track: Track): String? {
    val raw = track.id.value
    for (prefix in listOf("ytm-", "ytv-", "ytpod:")) {
        if (raw.startsWith(prefix)) {
            val id = raw.removePrefix(prefix)
            if (VIDEO_ID.matches(id)) return id
        }
    }
    return track.externalUrl?.let { VIDEO_URL.find(it)?.groupValues?.get(1) }
}
