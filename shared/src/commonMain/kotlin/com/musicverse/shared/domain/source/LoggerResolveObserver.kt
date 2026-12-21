package com.musicverse.shared.domain.source

import com.musicverse.shared.core.log.Logger

/** Adaptor [ResolveObserver] -> [Logger] (D18-2). Kejadian tidak membawa URL, jadi aman dicatat apa adanya. */
class LoggerResolveObserver(
    private val logger: Logger,
) : ResolveObserver {
    override fun onEvent(event: ResolveEvent) {
        when (event) {
            is ResolveEvent.PluginFailed -> logger.warn("resolve: ${event.pluginId} failed (${event.errorKind})")
            is ResolveEvent.Finished ->
                logger.info("resolve: ${event.outcome} in ${event.elapsedMs} ms")
            is ResolveEvent.StreamRejected ->
                logger.debug("resolve: stream ${event.pluginId} rejected (${event.reason})")
            is ResolveEvent.Accepted ->
                logger.debug("resolve: ${event.pluginId} accepted score=${event.score} duration=${event.probedSeconds}")
            is ResolveEvent.CacheHit -> logger.debug("resolve: from cache (${event.pluginId})")
            is ResolveEvent.Searched ->
                logger.debug("resolve: ${event.pluginId} q#${event.queryIndex} ${event.hits} hits")
            is ResolveEvent.Candidate -> logger.debug("resolve: candidate ${event.pluginId} score=${event.score}")
        }
    }
}
