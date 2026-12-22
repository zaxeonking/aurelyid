package id.my.aurely.shared.domain.download

import id.my.aurely.shared.domain.track.Track
import kotlin.math.max

const val NOTIFY_MIN_GAP_MS: Long = 600L

const val DOWNLOAD_CONDITION_POLL_MS: Long = 4_000L

data class FailedEntry(
    val job: DownloadJob,
    val epoch: Int,
)

data class QueueState(
    val queue: List<DownloadJob> = emptyList(),
    val current: DownloadJob? = null,
    val transfers: Map<String, Transfer> = emptyMap(),
    val failed: Map<String, FailedEntry> = emptyMap(),
    val downloadedKeys: Set<String> = emptySet(),
    val settings: DownloadSettings = DownloadSettings(),
    val cellular: Boolean = false,
    val unplugged: Boolean = false,
    val paused: Boolean = false,
    val restored: Int = 0,
    val sessionTotal: Int = 0,
    val sessionDone: Int = 0,
    val sessionFailed: Int = 0,
    val sessionEpoch: Int = 0,
    val watching: Boolean = false,
    val notifyAtMs: Long? = null,
) {
    val running: Boolean get() = current != null

    val unmetCondition: HeldReason? get() = heldReason(settings, cellular, unplugged)

    val pendingCount: Int get() = queue.size + (if (current != null) 1 else 0)

    fun shouldInterrupt(key: String): Boolean {
        val job = current ?: return false
        if (job.key != key) return false
        return job.cancelled || job.held || (!job.forced && paused)
    }

    fun shouldAbort(key: String): Boolean {
        val job = current ?: return false
        return job.key == key && (job.cancelled || job.held)
    }

    fun saved(): SavedDownloadQueue =
        SavedDownloadQueue(
            queue = (listOfNotNull(current) + queue).map { it.track },
            failed =
                failed.values.map {
                    FailedDownload(it.job.track, transfers[it.job.key]?.message ?: DEFAULT_FAILURE_TEXT)
                },
        )

    private fun wantsWatch(): Boolean =
        (settings.wifiOnly || settings.chargingOnly) && (queue.isNotEmpty() || current != null)

    internal fun withWatch(): QueueState = copy(watching = wantsWatch())
}

sealed interface QueueEvent

sealed interface QueueAction : QueueEvent {
    data class Enqueue(
        val track: Track,
    ) : QueueAction

    data class EnqueueAll(
        val tracks: List<Track>,
    ) : QueueAction

    data class Cancel(
        val key: String,
    ) : QueueAction

    data class DismissError(
        val key: String,
    ) : QueueAction

    data class Retry(
        val key: String,
    ) : QueueAction

    data object RetryAllFailed : QueueAction

    data object Pause : QueueAction

    data object Resume : QueueAction

    data class Hold(
        val key: String,
    ) : QueueAction

    data class ResumeHeld(
        val key: String,
    ) : QueueAction

    data class DownloadNow(
        val key: String,
    ) : QueueAction
}

sealed interface QueueSystemEvent : QueueEvent {
    data class SettingsChanged(
        val settings: DownloadSettings,
    ) : QueueSystemEvent

    data class ConditionsRead(
        val cellular: Boolean,
        val unplugged: Boolean,
    ) : QueueSystemEvent

    data class DownloadedKeysChanged(
        val keys: Set<String>,
    ) : QueueSystemEvent

    data class Restore(
        val restored: RestoredDownloadQueue,
    ) : QueueSystemEvent
}

sealed interface JobEvent : QueueEvent {
    val key: String

    data class Downloading(
        override val key: String,
    ) : JobEvent

    data class Progress(
        override val key: String,
        val bytes: Long,
        val contentLength: Long,
    ) : JobEvent

    data class Succeeded(
        override val key: String,
    ) : JobEvent

    data class Failed(
        override val key: String,
        val message: String,
    ) : JobEvent

    data class Interrupted(
        override val key: String,
    ) : JobEvent
}

enum class NotifyAction { Pause, Resume }

sealed interface QueueEffect {
    data class StartJob(
        val job: DownloadJob,
    ) : QueueEffect

    data class Persist(
        val saved: SavedDownloadQueue,
    ) : QueueEffect

    data class PersistSettings(
        val settings: DownloadSettings,
    ) : QueueEffect

    data class WatchConditions(
        val enabled: Boolean,
    ) : QueueEffect

    data class Notify(
        val title: String,
        val text: String,
        val percent: Int?,
        val done: Boolean,
        val force: Boolean,
        val waiting: Boolean,
        val action: NotifyAction?,
    ) : QueueEffect

    data object AskNotificationPermission : QueueEffect

    data class DiscardPartial(
        val key: String,
    ) : QueueEffect

    data class SaveLyrics(
        val track: Track,
        val key: String,
    ) : QueueEffect
}

sealed interface QueueReply {
    data class Enqueued(
        val result: EnqueueResult,
    ) : QueueReply

    data class Bulk(
        val result: BulkEnqueueResult,
    ) : QueueReply

    data class Accepted(
        val ok: Boolean,
    ) : QueueReply

    data class RetriedAll(
        val count: Int,
    ) : QueueReply
}

data class QueueTransition(
    val state: QueueState,
    val effects: List<QueueEffect> = emptyList(),
    val reply: QueueReply? = null,
)

class DownloadQueueMachine {
    private class Acc(
        var s: QueueState,
        val nowMs: Long,
    ) {
        val fx = ArrayList<QueueEffect>()
        var reply: QueueReply? = null
    }

    fun reduce(
        state: QueueState,
        event: QueueEvent,
        nowMs: Long,
    ): QueueTransition {
        val a = Acc(state, nowMs)
        dispatch(a, event)
        val next = a.s.withWatch()
        val fx = a.fx
        val saved = next.saved()
        if (saved != state.saved()) fx += QueueEffect.Persist(saved)
        if (next.settings != state.settings) fx += QueueEffect.PersistSettings(next.settings)
        if (next.watching != state.watching) fx += QueueEffect.WatchConditions(next.watching)
        return QueueTransition(next, fx, a.reply)
    }

    private fun dispatch(
        a: Acc,
        event: QueueEvent,
    ) {
        when (event) {
            is QueueAction -> action(a, event)
            is QueueSystemEvent -> system(a, event)
            is JobEvent -> job(a, event)
        }
    }

    private fun action(
        a: Acc,
        e: QueueAction,
    ) {
        when (e) {
            is QueueAction.Enqueue -> {
                val result = enqueueOne(a, e.track)
                a.reply = QueueReply.Enqueued(result)
                if (result == EnqueueResult.Queued) {
                    a.fx += QueueEffect.AskNotificationPermission
                    pump(a)
                }
            }
            is QueueAction.EnqueueAll -> {
                var queued = 0
                var already = 0
                var busy = 0
                for (track in e.tracks) {
                    when (enqueueOne(a, track)) {
                        EnqueueResult.Queued -> queued += 1
                        EnqueueResult.Already -> already += 1
                        EnqueueResult.Busy -> busy += 1
                        EnqueueResult.Unsupported -> Unit
                    }
                }
                a.reply = QueueReply.Bulk(BulkEnqueueResult(queued, already, busy))
                if (queued > 0) {
                    a.fx += QueueEffect.AskNotificationPermission
                    pump(a)
                }
            }
            is QueueAction.Cancel -> cancel(a, e.key)
            is QueueAction.DismissError -> {
                val s = a.s
                if (s.current?.key == e.key) return
                a.s = s.copy(failed = s.failed - e.key, transfers = s.transfers - e.key)
            }
            is QueueAction.Retry -> a.reply = QueueReply.Accepted(retryOne(a, e.key))
            QueueAction.RetryAllFailed -> {
                var count = 0
                for (key in a.s.failed.keys.toList()) if (retryOne(a, key)) count += 1
                a.reply = QueueReply.RetriedAll(count)
            }
            QueueAction.Pause -> {
                if (a.s.queue.isNotEmpty()) a.s = a.s.copy(paused = true)
            }
            QueueAction.Resume -> {
                a.s = a.s.copy(paused = false, restored = 0)
                pump(a)
            }
            is QueueAction.Hold -> a.reply = QueueReply.Accepted(hold(a, e.key))
            is QueueAction.ResumeHeld -> {
                val s = a.s
                val index = s.queue.indexOfFirst { it.key == e.key }
                if (index < 0) {
                    a.reply = QueueReply.Accepted(false)
                    return
                }
                a.s =
                    s.copy(
                        queue = s.queue.mapIndexed { i, j -> if (i == index) j.copy(held = false) else j },
                        transfers = s.transfers.withHeld(e.key, false),
                    )
                a.reply = QueueReply.Accepted(true)
                pump(a)
            }
            is QueueAction.DownloadNow -> {
                val s = a.s
                val index = s.queue.indexOfFirst { it.key == e.key }
                if (index < 0) {
                    a.reply = QueueReply.Accepted(false)
                    return
                }
                val base = s.transfers[e.key] ?: Transfer(e.key, TransferStatus.Queued)
                a.s =
                    s.copy(
                        queue = s.queue.mapIndexed { i, j -> if (i == index) forceNow(j) else j },
                        transfers = s.transfers.withTransfer(base.copy(forced = true, held = false)),
                    )
                a.reply = QueueReply.Accepted(true)
                pump(a)
            }
        }
    }

    private fun enqueueOne(
        a: Acc,
        track: Track,
    ): EnqueueResult {
        val s = a.s
        val result = decideEnqueue(track, s.downloadedKeys, s.transfers)
        if (result != EnqueueResult.Queued) return result
        val key = downloadKeyOf(track)
        a.s =
            s.copy(
                queue = s.queue + DownloadJob(track, key),
                sessionTotal = s.sessionTotal + 1,
                transfers = s.transfers + (key to Transfer(key, TransferStatus.Queued, title = track.title)),
            )
        return result
    }

    private fun retryOne(
        a: Acc,
        key: String,
    ): Boolean {
        val entry = a.s.failed[key] ?: return false
        var s = a.s.copy(failed = a.s.failed - key)
        if (entry.epoch == s.sessionEpoch) s = s.copy(sessionFailed = max(0, s.sessionFailed - 1))
        a.s = s
        val result = enqueueOne(a, entry.job.track)
        if (result != EnqueueResult.Queued) return false
        a.fx += QueueEffect.AskNotificationPermission
        pump(a)
        return true
    }

    private fun cancel(
        a: Acc,
        key: String,
    ) {
        var s = a.s
        val running = s.current
        if (running != null && running.key == key) {
            if (running.cancelled) return
            a.s = s.copy(current = running.copy(cancelled = true), transfers = s.transfers - key)
            return
        }
        val index = s.queue.indexOfFirst { it.key == key }
        if (index >= 0) {
            s = s.copy(queue = s.queue.filterIndexed { i, _ -> i != index }, sessionTotal = max(0, s.sessionTotal - 1))
        }
        s = s.copy(transfers = s.transfers - key)
        if (s.queue.isEmpty() && s.current == null) s = s.copy(paused = false, restored = 0)
        a.s = s
    }

    private fun hold(
        a: Acc,
        key: String,
    ): Boolean {
        val s = a.s
        val index = s.queue.indexOfFirst { it.key == key }
        val isCurrent = index < 0 && s.current?.key == key
        if (index < 0 && !isCurrent) return false
        if (isCurrent && (s.current?.cancelled == true || s.current?.held == true)) return false
        a.s =
            if (index >= 0) {
                s.copy(
                    queue = s.queue.mapIndexed { i, j -> if (i == index) j.copy(held = true) else j },
                    transfers = s.transfers.withHeld(key, true),
                )
            } else {
                s.copy(current = s.current?.copy(held = true), transfers = s.transfers.withHeld(key, true))
            }
        return true
    }

    private fun system(
        a: Acc,
        e: QueueSystemEvent,
    ) {
        when (e) {
            is QueueSystemEvent.SettingsChanged -> {
                val s = a.s
                a.s =
                    s.copy(
                        settings = e.settings,
                        cellular = if (e.settings.wifiOnly) s.cellular else false,
                        unplugged = if (e.settings.chargingOnly) s.unplugged else false,
                    )
                maybeAutoStart(a)
            }
            is QueueSystemEvent.ConditionsRead -> {
                val s = a.s
                a.s =
                    s.copy(
                        cellular = if (s.settings.wifiOnly) e.cellular else s.cellular,
                        unplugged = if (s.settings.chargingOnly) e.unplugged else s.unplugged,
                    )
                maybeAutoStart(a)
            }
            is QueueSystemEvent.DownloadedKeysChanged -> a.s = a.s.copy(downloadedKeys = e.keys)
            is QueueSystemEvent.Restore -> restore(a, e.restored)
        }
    }

    private fun restore(
        a: Acc,
        restored: RestoredDownloadQueue,
    ) {
        var s = a.s
        val failed = LinkedHashMap(s.failed)
        var transfers = s.transfers
        for (entry in restored.failed) {
            val key = downloadKeyOf(entry.track)
            if (key in s.downloadedKeys || key in failed) continue
            failed[key] = FailedEntry(DownloadJob(entry.track, key), s.sessionEpoch)
            val transfer = Transfer(key, TransferStatus.Error, title = entry.track.title, message = entry.message)
            transfers = transfers.withTransfer(transfer)
        }
        val queue = ArrayList(s.queue)
        var count = 0
        for (job in restored.jobs) {
            val key = job.key
            if (key in s.downloadedKeys || key in failed || key in transfers) continue
            queue += DownloadJob(job.track, key)
            transfers = transfers + (key to Transfer(key, TransferStatus.Queued, title = job.track.title))
            count += 1
        }
        s = s.copy(failed = failed, transfers = transfers, queue = queue, sessionTotal = s.sessionTotal + count)
        if (count > 0) s = s.copy(paused = true, restored = count)
        a.s = s
    }

    private fun job(
        a: Acc,
        e: JobEvent,
    ) {
        val s = a.s
        val job = s.current ?: return
        if (job.key != e.key) return
        val title = job.track.title
        if (job.cancelled) {
            when (e) {
                is JobEvent.Downloading, is JobEvent.Progress -> return
                is JobEvent.Interrupted, is JobEvent.Failed -> {
                    finishCancelled(a, job)
                    return
                }
                is JobEvent.Succeeded -> Unit
            }
        }
        when (e) {
            is JobEvent.Downloading -> {
                val transfer = Transfer(e.key, TransferStatus.Downloading, title = title, forced = job.forced)
                a.s = s.copy(transfers = s.transfers.withTransfer(transfer))
            }
            is JobEvent.Progress -> {
                val percent = progressPercent(e.bytes, e.contentLength)
                val transfer =
                    Transfer(
                        key = e.key,
                        status = TransferStatus.Downloading,
                        percent = percent,
                        title = title,
                        bytes = e.bytes,
                        total = if (e.contentLength > 0L) e.contentLength else null,
                        forced = s.transfers[e.key]?.forced ?: false,
                    )
                a.s = s.copy(transfers = s.transfers + (e.key to transfer))
                notify(a, title, a.s.line(), percent, action = NotifyAction.Pause)
            }
            is JobEvent.Succeeded -> {
                a.s =
                    s.copy(
                        current = null,
                        transfers = s.transfers - e.key,
                        failed = s.failed - e.key,
                        downloadedKeys = s.downloadedKeys + e.key,
                        sessionDone = s.sessionDone + 1,
                    )
                a.fx += QueueEffect.SaveLyrics(job.track, e.key)
                advance(a)
            }
            is JobEvent.Failed -> {
                val message = e.message.ifBlank { DEFAULT_FAILURE_TEXT }
                val errorTransfer = Transfer(e.key, TransferStatus.Error, title = title, message = message)
                a.s =
                    s.copy(
                        current = null,
                        sessionFailed = s.sessionFailed + 1,
                        failed = s.failed + (e.key to FailedEntry(job, s.sessionEpoch)),
                        transfers = s.transfers.withTransfer(errorTransfer),
                    )
                advance(a)
            }
            is JobEvent.Interrupted -> {
                val queuedTransfer = Transfer(e.key, TransferStatus.Queued, title = title, held = job.held)
                a.s =
                    s.copy(
                        current = null,
                        queue = listOf(DownloadJob(job.track, job.key, held = job.held)) + s.queue,
                        transfers = s.transfers.withTransfer(queuedTransfer),
                    )
                advance(a)
            }
        }
    }

    private fun finishCancelled(
        a: Acc,
        job: DownloadJob,
    ) {
        val s = a.s
        a.s =
            s.copy(
                current = null,
                transfers = s.transfers - job.key,
                failed = s.failed - job.key,
                sessionTotal = max(0, s.sessionTotal - 1),
            )
        a.fx += QueueEffect.DiscardPartial(job.key)
        advance(a)
    }

    private fun maybeAutoStart(a: Acc) {
        val s = a.s
        if (s.queue.any { !it.held } && s.current == null && !s.paused && s.unmetCondition == null) pump(a)
    }

    private fun pump(a: Acc) {
        if (a.s.current != null) return
        advance(a)
    }

    private fun advance(a: Acc) {
        val s = a.s
        val wantsForced = s.queue.any { it.forced }
        val stop = !wantsForced && (s.paused || s.queue.none { !it.held } || s.unmetCondition != null)
        if (stop) {
            exitLoop(a)
            return
        }
        val index = if (wantsForced) s.queue.indexOfFirst { it.forced } else s.queue.indexOfFirst { !it.held }
        if (index < 0) {
            exitLoop(a)
            return
        }
        val job = s.queue[index]
        val resolving = Transfer(job.key, TransferStatus.Resolving, title = job.track.title, forced = job.forced)
        a.s =
            s.copy(
                queue = s.queue.filterIndexed { i, _ -> i != index },
                current = job,
                transfers = s.transfers.withTransfer(resolving),
            )
        notify(a, job.track.title, s.line(), force = true, action = NotifyAction.Pause)
        a.fx += QueueEffect.StartJob(job)
    }

    private fun exitLoop(a: Acc) {
        val s = a.s
        val waiting = s.queue.size
        val reason = s.unmetCondition
        when {
            waiting > 0 && s.paused ->
                notify(
                    a,
                    "Downloads paused",
                    "$waiting ${songsWord(waiting)} waiting. Open Downloads to resume.",
                    done = true,
                    force = true,
                    action = NotifyAction.Resume,
                )
            waiting > 0 && reason != null ->
                notify(
                    a,
                    "Waiting for ${reason.text}",
                    "$waiting ${songsWord(waiting)} waiting. Resumes automatically when ${resumeHintText(reason)}.",
                    force = true,
                    waiting = true,
                )
            else -> {
                a.s = s.copy(paused = false, restored = 0)
                finishSession(a)
            }
        }
    }

    private fun finishSession(a: Acc) {
        val s = a.s
        val text = finishSessionText(s.sessionDone, s.sessionFailed) ?: return
        notify(a, "Downloads finished", text, done = true, force = true)
        a.s = a.s.copy(sessionTotal = 0, sessionDone = 0, sessionFailed = 0, sessionEpoch = s.sessionEpoch + 1)
    }

    private fun notify(
        a: Acc,
        title: String,
        text: String,
        percent: Int? = null,
        done: Boolean = false,
        force: Boolean = false,
        waiting: Boolean = false,
        action: NotifyAction? = null,
    ) {
        val last = a.s.notifyAtMs
        if (!force && last != null && a.nowMs - last < NOTIFY_MIN_GAP_MS) return
        a.s = a.s.copy(notifyAtMs = a.nowMs)
        a.fx += QueueEffect.Notify(title, text, percent, done, force, waiting, action)
    }
}

private fun Map<String, Transfer>.withTransfer(transfer: Transfer): Map<String, Transfer> =
    this + (transfer.key to transfer)

private fun forceNow(job: DownloadJob): DownloadJob = job.copy(forced = true, held = false)

private fun QueueState.line(): String = sessionLine(sessionTotal, sessionDone, sessionFailed)

private fun Map<String, Transfer>.withHeld(
    key: String,
    held: Boolean,
): Map<String, Transfer> {
    val transfer = this[key] ?: return this
    return this + (key to transfer.copy(held = held))
}
