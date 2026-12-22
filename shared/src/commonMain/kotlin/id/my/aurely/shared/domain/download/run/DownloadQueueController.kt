package id.my.aurely.shared.domain.download.run

import id.my.aurely.shared.core.log.Logger
import id.my.aurely.shared.core.time.Clock
import id.my.aurely.shared.domain.download.DEFAULT_FAILURE_TEXT
import id.my.aurely.shared.domain.download.DOWNLOAD_CONDITION_POLL_MS
import id.my.aurely.shared.domain.download.DownloadJob
import id.my.aurely.shared.domain.download.DownloadQueueMachine
import id.my.aurely.shared.domain.download.DownloadSettings
import id.my.aurely.shared.domain.download.JobEvent
import id.my.aurely.shared.domain.download.QueueAction
import id.my.aurely.shared.domain.download.QueueEffect
import id.my.aurely.shared.domain.download.QueueEvent
import id.my.aurely.shared.domain.download.QueueReply
import id.my.aurely.shared.domain.download.QueueState
import id.my.aurely.shared.domain.download.QueueSystemEvent
import id.my.aurely.shared.domain.download.SavedDownloadQueue
import id.my.aurely.shared.domain.download.finish.PublicCopyPort
import id.my.aurely.shared.domain.download.index.copyDownloadsToPublicFolder
import id.my.aurely.shared.domain.download.restoreDownloadQueue
import id.my.aurely.shared.domain.repository.DownloadRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

val QueueState.isActive: Boolean
    get() = running || queue.any { it.forced } || (!paused && queue.any { !it.held })

class DownloadQueueController(
    private val repository: DownloadRepository,
    private val executor: DownloadJobExecutor,
    private val conditions: DownloadConditionsReader,
    private val notifier: DownloadNotifier,
    private val permission: NotificationPermissionPort,
    private val lyrics: DownloadLyricsSaver,
    private val clock: Clock,
    private val scope: CoroutineScope,
    private val publicCopy: PublicCopyPort? = null,
    private val logger: Logger? = null,
    private val discardPartial: suspend (String) -> Unit = {},
    private val machine: DownloadQueueMachine = DownloadQueueMachine(),
) {
    private class Envelope(
        val event: QueueEvent,
        val reply: CompletableDeferred<QueueReply?>?,
    )

    private val stateFlow = MutableStateFlow(QueueState())
    private val inbox = Channel<Envelope>(Channel.UNLIMITED)
    private val queueWrites = Channel<SavedDownloadQueue>(Channel.CONFLATED)
    private val settingsWrites = Channel<DownloadSettings>(Channel.CONFLATED)
    private var started = false
    private var watchJob: Job? = null
    private var permissionAsked = false

    val state: StateFlow<QueueState> = stateFlow.asStateFlow()

    val activity: Flow<Boolean> = stateFlow.map { it.isActive }.distinctUntilChanged()

    suspend fun start() {
        if (started) return
        started = true
        scope.launch { consume() }
        scope.launch { writeQueues() }
        scope.launch { writeSettings() }
        val settings = repository.settings()
        val keys = repository.downloadedKeys()
        val restored = restoreDownloadQueue(repository.loadQueue(), keys)
        post(QueueSystemEvent.SettingsChanged(settings))
        post(QueueSystemEvent.DownloadedKeysChanged(keys))
        post(QueueSystemEvent.Restore(restored))
    }

    suspend fun dispatch(action: QueueAction): QueueReply? {
        refreshConditionsIfNeeded()
        val reply = CompletableDeferred<QueueReply?>()
        inbox.send(Envelope(action, reply))
        return reply.await()
    }

    fun post(event: QueueEvent) {
        inbox.trySend(Envelope(event, null))
    }

    fun updateSettings(settings: DownloadSettings) {
        val before = stateFlow.value.settings
        post(QueueSystemEvent.SettingsChanged(settings))
        val port = publicCopy
        if (port != null && settings.exportMusic && !before.exportMusic) {
            scope.launch { copyExisting(port) }
        }
    }

    suspend fun refreshDownloadedKeys() {
        post(QueueSystemEvent.DownloadedKeysChanged(repository.downloadedKeys()))
    }

    private suspend fun consume() {
        for (envelope in inbox) {
            val transition =
                try {
                    machine.reduce(stateFlow.value, envelope.event, clock.nowMs())
                } catch (e: CancellationException) {
                    throw e
                } catch (e: IllegalStateException) {
                    logger?.error("The download queue engine rejected an event (${e::class.simpleName}).")
                    envelope.reply?.complete(null)
                    continue
                }
            stateFlow.value = transition.state
            envelope.reply?.complete(transition.reply)
            for (effect in transition.effects) run(effect)
        }
    }

    private suspend fun run(effect: QueueEffect) {
        when (effect) {
            is QueueEffect.StartJob -> scope.launch { runJob(effect.job) }
            is QueueEffect.Persist -> queueWrites.trySend(effect.saved)
            is QueueEffect.PersistSettings -> settingsWrites.trySend(effect.settings)
            is QueueEffect.WatchConditions -> watch(effect.enabled)
            is QueueEffect.Notify -> notifier.show(effect)
            is QueueEffect.DiscardPartial ->
                try {
                    discardPartial(effect.key)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logger?.warn("Partial download was not removed (${e::class.simpleName}).")
                }
            QueueEffect.AskNotificationPermission -> askPermissionOnce()
            is QueueEffect.SaveLyrics ->
                scope.launch {
                    try {
                        lyrics.save(effect.track, effect.key)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        logger?.warn("Download lyrics were not saved (${e::class.simpleName}).")
                    }
                }
        }
    }

    private suspend fun runJob(job: DownloadJob) {
        val key = job.key
        val result =
            try {
                executor.run(
                    job = job,
                    settings = stateFlow.value.settings,
                    shouldInterrupt = { stateFlow.value.shouldInterrupt(key) },
                    shouldAbort = { stateFlow.value.shouldAbort(key) },
                    report = { post(it) },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger?.error("Download failed unexpectedly (${e::class.simpleName}).")
                JobResult.Failed(DEFAULT_FAILURE_TEXT)
            }
        refreshConditionsIfNeeded()
        post(
            when (result) {
                is JobResult.Done -> JobEvent.Succeeded(key)
                is JobResult.Failed -> JobEvent.Failed(key, result.message)
                JobResult.Interrupted -> JobEvent.Interrupted(key)
            },
        )
    }

    private suspend fun writeQueues() {
        for (saved in queueWrites) {
            try {
                repository.saveQueue(saved)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger?.warn("Download queue was not saved (${e::class.simpleName}).")
            }
        }
    }

    private suspend fun writeSettings() {
        for (settings in settingsWrites) {
            try {
                repository.setSettings(settings)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger?.warn("Download settings were not saved (${e::class.simpleName}).")
            }
        }
    }

    private fun watch(enabled: Boolean) {
        watchJob?.cancel()
        watchJob = null
        if (!enabled) return
        watchJob =
            scope.launch {
                while (true) {
                    postConditions()
                    delay(DOWNLOAD_CONDITION_POLL_MS)
                }
            }
    }

    private suspend fun refreshConditionsIfNeeded() {
        val settings = stateFlow.value.settings
        if (!settings.wifiOnly && !settings.chargingOnly) return
        postConditions()
    }

    private suspend fun postConditions() {
        try {
            val read = conditions.read()
            post(QueueSystemEvent.ConditionsRead(read.cellular, read.unplugged))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            post(QueueSystemEvent.ConditionsRead(cellular = false, unplugged = false))
        }
    }

    private fun askPermissionOnce() {
        if (permissionAsked) return
        permissionAsked = true
        scope.launch {
            try {
                permission.requestOnce()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger?.warn("Notification permission could not be requested (${e::class.simpleName}).")
            }
        }
    }

    private suspend fun copyExisting(port: PublicCopyPort) {
        try {
            val items = repository.downloads().first()
            val summary = copyDownloadsToPublicFolder(items, { stateFlow.value.settings.exportMusic }, port)
            logger?.info(
                "Copy to Music: ${summary.copied} copied, ${summary.failed} failed" +
                    if (summary.interrupted) " (interrupted)." else ".",
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger?.warn("Copy to Music failed (${e::class.simpleName}).")
        }
    }
}
