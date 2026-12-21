package com.musicverse.app.local

import androidx.activity.result.ActivityResultLauncher
import kotlinx.coroutines.CompletableDeferred

/**
 * Jembatan dialog izin (Activity) -> `suspend`. `MainActivity` memasang [launcher] (hasil `registerForActivityResult`,
 * wajib didaftarkan sebelum STARTED) dan memanggil [onResult]; [detach] saat Activity dihancurkan. Tanpa Activity,
 * [request] langsung false. Permintaan yang bersamaan berbagi satu dialog.
 */
class AudioPermissionRequester {
    private var launcher: ActivityResultLauncher<String>? = null
    private var pending: CompletableDeferred<Boolean>? = null

    fun attach(launcher: ActivityResultLauncher<String>) {
        this.launcher = launcher
    }

    fun detach() {
        launcher = null
        pending?.complete(false)
        pending = null
    }

    fun onResult(granted: Boolean) {
        pending?.complete(granted)
        pending = null
    }

    /** Harus dipanggil dari thread utama (peluncur Activity). */
    suspend fun request(permission: String): Boolean {
        pending?.let { return it.await() }
        val active = launcher ?: return false
        val deferred = CompletableDeferred<Boolean>()
        pending = deferred
        active.launch(permission)
        return deferred.await()
    }
}
