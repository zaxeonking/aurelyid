package id.my.aurely.app.ui

import id.my.aurely.app.R
import id.my.aurely.shared.core.error.MvError

/** Teks untuk pengguna = resource UI, bukan domain (D2). `null` = tidak ada pesan ([MvError.Cancelled]). */
fun MvError.messageResOrNull(): Int? =
    when (this) {
        MvError.Cancelled -> null
        is MvError.Network -> if (timedOut) R.string.error_timeout else R.string.error_network
        is MvError.BadResponse -> R.string.error_bad_response
        is MvError.Playback -> R.string.error_playback
        is MvError.Storage -> R.string.error_storage
        MvError.PermissionDenied -> R.string.error_permission_denied
        MvError.Unsupported -> R.string.error_unsupported
        is MvError.Unexpected -> R.string.error_unexpected
    }
