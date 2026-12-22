package id.my.aurely.shared.data.remote

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

internal suspend fun <T : Any> firstValid(
    sources: List<suspend () -> T?>,
    isValid: (T) -> Boolean = { true },
): T? =
    coroutineScope {
        if (sources.isEmpty()) return@coroutineScope null
        val results = Channel<T?>(sources.size)
        for (source in sources) {
            launch {
                val value =
                    try {
                        source()?.takeIf(isValid)
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (e: Exception) {
                        null
                    }
                results.send(value)
            }
        }
        var winner: T? = null
        for (i in sources.indices) {
            winner = results.receive()
            if (winner != null) break
        }
        coroutineContext.cancelChildren()
        winner
    }
