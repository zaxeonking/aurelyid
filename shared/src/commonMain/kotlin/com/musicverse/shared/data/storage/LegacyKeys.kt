package com.musicverse.shared.data.storage

/**
 * Kunci `localStorage` aplikasi lama yang punya pembaca terstruktur (Fase 8). Sumber: `01-current-state.md` §6.2
 * dan `05-domain-contracts.md` §8. Semua nilai = teks JSON.
 */
object LegacyKeys {
    const val LIBRARY = "musicverse:library:v1"
    const val RECENT = "musicverse:recent:v1"
    const val MY_PLAYLISTS = "musicverse:my-playlists:v1"
    const val PLAY_LOG = "musicverse:play-log:v1"
    const val PLAYER_QUEUE = "musicverse.player.queue.v1"
    const val PLAYER_POSITION = "musicverse.player.position.v1"
    const val PLAYER_PREFS = "musicverse.player.prefs.v1"

    /** Indeks unduhan: diturunkan dari isi perangkat, tidak ikut cadangan legacy (rekonsiliasi = Fase 16). */
    const val DOWNLOADS = "musicverse:downloads:v1"
    const val DOWNLOAD_QUEUE = "musicverse:download-queue:v1"

    /** Log diagnosis maks. 200 baris. */
    const val PLAYBACK_LOG = "musicverse:playback-log:v1"
}

/** Nasib sebuah kunci legacy saat impor (keputusan S1, `10-storage.md` §4). */
enum class LegacyKeyClass {
    /** Punya pembaca di `data/stored`; diubah menjadi tipe domain. */
    Structured,

    /** Pengaturan/preferensi tanpa pembaca (belum ada tipe domain): teks mentah dibawa apa adanya. */
    Setting,

    /** Penanda sekali-tampil (tutorial, banner, izin): dibawa mentah supaya tidak muncul ulang. */
    Flag,

    /** Diturunkan dari berkas di perangkat (indeks/antrean unduhan): dibawa mentah untuk Fase 16. */
    Derived,

    /** Cache yang bisa dibangun ulang (Beranda, Jelajah, ketersediaan, visitor data): dibuang. */
    Cache,

    /** Log diagnosis: dibuang. */
    Diagnostic,

    /** Bukan kunci MusicVerse (mis. milik pustaka lain di `localStorage`): dibuang. */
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
        "musicverse:apk-promo:v1",
        "musicverse:update-dismissed:v1",
        "mv:notif:seen",
        "musicverse:batteryExemptionAsked",
        "musicverse:bgGuardAsks",
        "musicverse:localAudioAsked",
    )
private const val FLAG_PREFIX = "mv:tour:"

private val OWN_PREFIXES = listOf("musicverse:", "musicverse.", "mv:")

/**
 * Mengklasifikasi kunci legacy. Kunci yang tidak dikenal tetapi berawalan `musicverse:`, `musicverse.`, atau `mv:`
 * dianggap [LegacyKeyClass.Setting] (aman dibawa; lebih baik membawa daripada menghilangkan data pengguna).
 */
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
