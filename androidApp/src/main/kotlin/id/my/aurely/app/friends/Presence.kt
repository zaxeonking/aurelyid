package id.my.aurely.app.friends

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Source
import id.my.aurely.app.AurelyApp
import id.my.aurely.app.firebase.AurelyFirebase
import id.my.aurely.shared.domain.player.PlaybackStatus
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class PresenceState { Online, Background, Offline }

/**
 * Status teman. Firestore tidak tahu kalau sambungan putus, jadi app mengirim tanda tiap [BEAT_MS]
 * dan tanda yang terlalu tua dianggap offline. App yang sudah ditutup menghapus tandanya.
 */
object Presence {
    private const val TAG = "MvPresence"
    private const val BEAT_MS = 60_000L
    const val STALE_MS = 150_000L
    // Latar belakang tanpa musik: app bisa dibekukan Android, tanda hanya datang dari PresenceWorker (15 menit).
    private const val STALE_BG_MS = 40 * 60_000L

    private val scope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Main) }
    private var app: AurelyApp? = null
    private var fid: String? = null
    private var started = 0
    private var seenVisible = false
    // Jam server dikurangi jam HP. Tanpa ini, HP yang jamnya meleset membaca semua teman offline.
    private var skewMs = 0L
    private var skewKnown = false

    private fun doc(id: String) = AurelyFirebase.firestore.collection("presence").document(id)

    fun register(application: AurelyApp) {
        app = application
        application.registerActivityLifecycleCallbacks(
            object : Application.ActivityLifecycleCallbacks {
                override fun onActivityStarted(activity: Activity) {
                    seenVisible = true
                    if (started++ == 0) {
                        PresenceWorker.stop(application)
                        publish()
                    }
                }

                override fun onActivityStopped(activity: Activity) {
                    started = (started - 1).coerceAtLeast(0)
                    if (started == 0 && !activity.isChangingConfigurations) {
                        publish()
                        PresenceWorker.keep(application)
                    }
                }

                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
                override fun onActivityResumed(activity: Activity) = Unit
                override fun onActivityPaused(activity: Activity) = Unit
                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
                override fun onActivityDestroyed(activity: Activity) {
                    if (activity.isFinishing) PresenceWorker.check(application)
                }
            },
        )
        scope.launch {
            while (true) {
                delay(BEAT_MS)
                if (!seenVisible) continue
                if (alive()) publish() else remove()
            }
        }
    }

    fun onAccount(id: String?) {
        fid = id
        publish()
    }

    private fun playing() = app?.playbackHost?.snapshot?.value?.state?.status == PlaybackStatus.Playing

    /** Masih terbuka, masih memutar musik, atau masih ada di daftar recent. Selain itu = sudah ditutup. */
    fun alive(): Boolean {
        if (started > 0 || playing()) return true
        val manager = app?.getSystemService(ActivityManager::class.java) ?: return false
        return manager.appTasks.isNotEmpty()
    }

    private fun remove() {
        val id = fid ?: return
        doc(id).delete().addOnFailureListener { Log.w(TAG, "Presence remove failed", it) }
    }

    /** Dipanggil PresenceWorker, juga di proses baru yang belum pernah punya layar. Jangan di main thread. */
    fun beatFromWorker(id: String, alive: Boolean) {
        val task =
            if (alive) {
                doc(id).set(mapOf("state" to if (started > 0) "on" else "bg", "at" to FieldValue.serverTimestamp()))
            } else {
                doc(id).delete()
            }
        Tasks.await(task, 20, TimeUnit.SECONDS)
    }

    private fun publish() {
        val id = fid ?: return
        if (!seenVisible) return
        val state = if (started > 0) "on" else "bg"
        val sentWall = System.currentTimeMillis()
        val sent = SystemClock.elapsedRealtime()
        doc(id).set(mapOf("state" to state, "at" to FieldValue.serverTimestamp()))
            .addOnSuccessListener { if (!skewKnown) syncClock(id, sentWall, sent) }
            .addOnFailureListener { Log.w(TAG, "Presence failed", it) }
    }

    /** Sekali per proses: baca balik tanda sendiri untuk tahu selisih jam. */
    private fun syncClock(id: String, sentWall: Long, sent: Long) {
        // Tulisan yang lama tertahan (sempat offline) tidak bisa dipakai mengukur.
        if (SystemClock.elapsedRealtime() - sent > 10_000L) return
        doc(id).get(Source.SERVER).addOnSuccessListener { d ->
            val at = d.getTimestamp("at")?.toDate()?.time ?: return@addOnSuccessListener
            skewMs = at - sentWall
            skewKnown = true
        }
    }

    /** Memantau satu teman. Kembalikan fungsi untuk berhenti. */
    fun watch(id: String, onValue: (state: String, atMs: Long) -> Unit): () -> Unit {
        val reg =
            doc(id).addSnapshotListener { d, error ->
                if (error != null) {
                    Log.w(TAG, "Presence watch failed", error)
                    return@addSnapshotListener
                }
                val at = d?.getTimestamp("at", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: 0L
                onValue(d?.getString("state").orEmpty(), at)
            }
        return { reg.remove() }
    }

    fun stateOf(state: String, atMs: Long, nowMs: Long): PresenceState =
        when {
            nowMs + skewMs - atMs > (if (state == "bg") STALE_BG_MS else STALE_MS) -> PresenceState.Offline
            state == "on" -> PresenceState.Online
            state == "bg" -> PresenceState.Background
            else -> PresenceState.Offline
        }
}
