package id.my.aurely.app.local

import androidx.activity.result.ActivityResultLauncher
import kotlinx.coroutines.CompletableDeferred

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

    suspend fun request(permission: String): Boolean {
        pending?.let { return it.await() }
        val active = launcher ?: return false
        val deferred = CompletableDeferred<Boolean>()
        pending = deferred
        active.launch(permission)
        return deferred.await()
    }
}
