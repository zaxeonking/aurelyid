package id.my.aurely.shared.core.policy

data class TimeoutPolicy(
    val perRequestMs: Long,
    val totalMs: Long,
) {
    init {
        require(perRequestMs > 0) { "perRequestMs must be > 0" }
        require(totalMs >= perRequestMs) { "totalMs must be >= perRequestMs" }
    }
}
