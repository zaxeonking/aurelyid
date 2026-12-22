package id.my.aurely.shared.data.storage

object LegacyKeys {
    const val LIBRARY = "aurely:library:v1"
    const val RECENT = "aurely:recent:v1"
    const val MY_PLAYLISTS = "aurely:my-playlists:v1"
    const val PLAY_LOG = "aurely:play-log:v1"
    const val PLAYER_QUEUE = "aurely.player.queue.v1"
    const val PLAYER_POSITION = "aurely.player.position.v1"
    const val PLAYER_PREFS = "aurely.player.prefs.v1"

    const val DOWNLOADS = "aurely:downloads:v1"
    const val DOWNLOAD_QUEUE = "aurely:download-queue:v1"

    const val PLAYBACK_LOG = "aurely:playback-log:v1"
}

enum class LegacyKeyClass {
    Structured,

    Setting,

    Flag,

    Derived,

    Cache,

    Diagnostic,

    Foreign,
}

private val STRUCTURED_KEYS =
    setOf(
        LegacyKeys.LIBRARY,
        LegacyKeys.RECENT,
        LegacyKeys.MY_PLAYLISTS,
        LegacyKeys.PLAY_LOG,
        LegacyKeys.PLAYER_QUEUE,
        LegacyKeys.PLAYER_POSITION,
        LegacyKeys.PLAYER_PREFS,
    )

private val DERIVED_KEYS = setOf(LegacyKeys.DOWNLOADS, LegacyKeys.DOWNLOAD_QUEUE)

private val CACHE_KEYS = setOf("mv:availability:v2", "mv:plugin:ytmusic:visitor")
private val CACHE_PREFIXES = listOf("mv:home:", "mv:browse:")

private val FLAG_KEYS =
    setOf(
        "aurely:apk-promo:v1",
        "aurely:update-dismissed:v1",
        "mv:notif:seen",
        "aurely:batteryExemptionAsked",
        "aurely:bgGuardAsks",
        "aurely:localAudioAsked",
    )
private const val FLAG_PREFIX = "mv:tour:"

private val OWN_PREFIXES = listOf("aurely:", "aurely.", "mv:")

fun classifyLegacyKey(key: String): LegacyKeyClass =
    when {
        key in STRUCTURED_KEYS -> LegacyKeyClass.Structured
        key in DERIVED_KEYS -> LegacyKeyClass.Derived
        key == LegacyKeys.PLAYBACK_LOG -> LegacyKeyClass.Diagnostic
        key in CACHE_KEYS || CACHE_PREFIXES.any { key.startsWith(it) } -> LegacyKeyClass.Cache
        key in FLAG_KEYS || key.startsWith(FLAG_PREFIX) -> LegacyKeyClass.Flag
        OWN_PREFIXES.any { key.startsWith(it) } || isBackupMv2Key(key) -> LegacyKeyClass.Setting
        else -> LegacyKeyClass.Foreign
    }
