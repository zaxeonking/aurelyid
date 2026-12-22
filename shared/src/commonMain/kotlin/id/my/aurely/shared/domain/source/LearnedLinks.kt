package id.my.aurely.shared.domain.source

data class LearnedLink(
    val pluginId: String,
    val videoId: String,
)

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
