package com.musicverse.shared.core.error

/**
 * Keluarga galat tunggal aplikasi (kontrak: docs/migration/05-domain-contracts.md §5).
 *
 * Hanya KODE yang stabil; teks untuk pengguna adalah resource UI, bukan bagian domain (D2).
 * Jangan memasukkan URL, token, atau data pengguna ke field `String`. Logger tetap meredaksi, tetapi
 * jangan mengandalkannya sebagai satu-satunya pagar.
 */
sealed interface MvError {
    /** Gangguan jaringan. [timedOut] = batas waktu habis (legacy: kode `timeout`). */
    data class Network(
        val timedOut: Boolean,
    ) : MvError

    /** Respons ada tetapi gagal diparse atau divalidasi. [detail] hanya untuk diagnosis, tanpa rahasia. */
    data class BadResponse(
        val detail: String,
    ) : MvError

    /** Dibatalkan (legacy: `aborted`). Bukan kegagalan: jangan dicatat sebagai galat dan jangan dicoba ulang. */
    data object Cancelled : MvError

    data class Playback(
        val code: PlayerErrorCode,
    ) : MvError

    data class Storage(
        val error: StorageError,
    ) : MvError

    data object PermissionDenied : MvError

    data object Unsupported : MvError

    /**
     * Exception tak terduga (bug, bukan kegagalan yang diharapkan). Keputusan D7-2: ditambahkan ke kontrak `05` §5.
     * [kind] = NAMA KELAS exception saja, tanpa pesan, supaya tidak mungkin membawa rahasia. Detail lengkap hanya
     * ada di log yang sudah diredaksi.
     */
    data class Unexpected(
        val kind: String,
    ) : MvError
}

/**
 * Nilai legacy `PlayerErrorCode`: resolve_failed, no_audio, clip_only, blocked, network, unsupported,
 * decode, timeout, unknown.
 */
enum class PlayerErrorCode {
    ResolveFailed,
    NoAudio,
    ClipOnly,
    Blocked,
    Network,
    Unsupported,
    Decode,
    Timeout,
    Unknown,
}

/** Nilai legacy `MyPlaylistFailure`: limit, invalid, duplicate, missing, protected. */
enum class StorageError {
    Limit,
    Invalid,
    Duplicate,
    /** Sudah ada playlist lain dengan nama yang sama (setelah dirapikan: huruf kecil, tanda baca dibuang). */
    DuplicateName,
    Missing,
    Protected,
}

/** Nilai legacy `StorageHealth`: ok, recovered (data rusak diabaikan), unavailable. */
enum class StorageHealth {
    Ok,
    Recovered,
    Unavailable,
}
