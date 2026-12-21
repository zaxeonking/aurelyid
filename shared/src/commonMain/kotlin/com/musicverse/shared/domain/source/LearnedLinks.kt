package com.musicverse.shared.domain.source

/** Rekaman yang pernah cocok untuk sebuah lagu: penyedia + id videonya. */
data class LearnedLink(
    val pluginId: String,
    val videoId: String,
)

/**
 * Ingatan hasil pencarian otomatis per lagu (bukan pilihan pengguna). Lagu impor (mis. Spotify) tidak membawa id
 * YouTube, jadi setelah satu rekaman lolos pemeriksaan ketat (durasi file <= 1,5 dtk dari durasi lagu), rekaman yang
 * SAMA dipakai pada pemutaran berikutnya. Tanpa ini, peringkat hasil pencarian yang berubah-ubah bisa memilih versi
 * lain dan membuat lirik berwaktu bergeser. Pin manual tetap lebih tinggi daripada ingatan ini.
 */
interface LearnedLinks {
    suspend fun linkFor(wanted: WantedTrack): LearnedLink?

    suspend fun remember(
        wanted: WantedTrack,
        link: LearnedLink,
    )

    suspend fun forget(wanted: WantedTrack)

    object None : LearnedLinks {
        override suspend fun linkFor(wanted: WantedTrack): LearnedLink? = null

        override suspend fun remember(
            wanted: WantedTrack,
            link: LearnedLink,
        ) = Unit

        override suspend fun forget(wanted: WantedTrack) = Unit
    }
}
