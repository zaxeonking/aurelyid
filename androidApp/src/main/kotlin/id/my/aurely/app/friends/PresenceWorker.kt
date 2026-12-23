package id.my.aurely.app.friends

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import id.my.aurely.app.firebase.AurelyFirebase
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Menjaga status saat app di latar belakang, dan menghapusnya sesudah app ditutup. */
class PresenceWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val uid = AurelyFirebase.auth.currentUser?.uid ?: return Result.success()
        val alive = withContext(Dispatchers.Main) { Presence.alive() }
        return try {
            withContext(Dispatchers.IO) { Presence.beatFromWorker(Friends.fidOf(uid), alive) }
            Result.success()
        } catch (e: Exception) {
            Log.w("MvPresence", "Presence worker failed", e)
            Result.retry()
        }
    }

    companion object {
        private const val KEEP = "mv_presence_keep"
        private const val CHECK = "mv_presence_check"
        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun keep(context: Context) {
            val request =
                PeriodicWorkRequestBuilder<PresenceWorker>(15, TimeUnit.MINUTES)
                    .setInitialDelay(15, TimeUnit.MINUTES)
                    .setConstraints(online)
                    .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(KEEP, ExistingPeriodicWorkPolicy.UPDATE, request)
        }

        fun stop(context: Context) {
            val work = WorkManager.getInstance(context)
            work.cancelUniqueWork(KEEP)
            work.cancelUniqueWork(CHECK)
        }

        /** Cek beberapa detik lagi apakah app benar sudah ditutup. */
        fun check(context: Context) {
            val request =
                OneTimeWorkRequestBuilder<PresenceWorker>()
                    .setInitialDelay(5, TimeUnit.SECONDS)
                    .setConstraints(online)
                    .build()
            WorkManager.getInstance(context).enqueueUniqueWork(CHECK, ExistingWorkPolicy.REPLACE, request)
        }
    }
}
