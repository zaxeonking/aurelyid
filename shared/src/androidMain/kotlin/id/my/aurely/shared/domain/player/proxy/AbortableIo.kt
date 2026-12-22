package id.my.aurely.shared.domain.player.proxy

import java.util.concurrent.Executor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine

private val ioExecutor: Executor = Dispatchers.IO.asExecutor()

internal suspend fun <T> abortableIo(
    abort: () -> Unit,
    block: () -> T,
): T =
    suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation {
            try {
                abort()
            } catch (ignored: RuntimeException) {
            }
        }
        ioExecutor.execute { cont.resumeWith(runCatching(block)) }
    }
