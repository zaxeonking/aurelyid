package com.musicverse.app.firebase

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import com.musicverse.shared.account.sync.SyncDocStore
import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Penyimpanan dokumen sync akun di Firestore: `users/{uid}/{koleksi}/{id}`. uid selalu dari sesi Firebase yang sedang
 * masuk (rules: hanya pemilik). Baca memakai [Source.SERVER] supaya merge tidak berjalan di atas cache basi (offline =
 * gagal, WorkManager mengulang). Tulis diberi batas waktu karena `set().await()` menunggu konfirmasi server dan akan
 * menggantung saat offline; tulisan yang sudah masuk antrean Firestore tetap terkirim nanti (idempoten: isinya sama).
 */
internal class FirestoreSyncDocStore(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
) : SyncDocStore {
    private fun collection(name: String): CollectionReference? =
        auth.currentUser?.uid?.let { firestore.collection("users").document(it).collection(name) }

    private fun plain(data: Map<String, Any?>?): Map<String, Any> =
        buildMap {
            data?.forEach { (k, v) ->
                when (v) {
                    is String, is Long, is Boolean -> put(k, v)
                    is Int -> put(k, v.toLong())
                    else -> Unit
                }
            }
        }

    override suspend fun list(collection: String): AppResult<Map<String, Map<String, Any>>> =
        try {
            val col = collection(collection) ?: return Outcome.Err(MvError.BadResponse("account_session_missing"))
            val snap = withTimeoutOrNull(READ_TIMEOUT_MS) { col.get(Source.SERVER).await() }
            if (snap == null) {
                Outcome.Err(MvError.Network(timedOut = true))
            } else {
                Outcome.Ok(snap.documents.associate { it.id to plain(it.data) })
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Outcome.Err(MvError.Unexpected(describe(e)))
        }

    override suspend fun get(
        collection: String,
        id: String,
    ): AppResult<Map<String, Any>?> =
        try {
            val col = collection(collection) ?: return Outcome.Err(MvError.BadResponse("account_session_missing"))
            val snap = withTimeoutOrNull(READ_TIMEOUT_MS) { col.document(id).get(Source.SERVER).await() }
            when {
                snap == null -> Outcome.Err(MvError.Network(timedOut = true))
                !snap.exists() -> Outcome.Ok(null)
                else -> Outcome.Ok(plain(snap.data))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Outcome.Err(MvError.Unexpected(describe(e)))
        }

    override suspend fun set(
        collection: String,
        id: String,
        fields: Map<String, Any>,
    ): AppResult<Unit> =
        try {
            val col = collection(collection) ?: return Outcome.Err(MvError.BadResponse("account_session_missing"))
            // `Task<Void>.await()` mengembalikan null saat BERHASIL, jadi nilainya tidak boleh dipakai sebagai tanda selesai:
            // blok mengembalikan true, dan hanya null dari withTimeoutOrNull yang berarti batas waktu habis.
            val done = withTimeoutOrNull(WRITE_TIMEOUT_MS) {
                col.document(id).set(fields, SetOptions.merge()).await()
                true
            }
            if (done == null) Outcome.Err(MvError.Network(timedOut = true)) else Outcome.Ok(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Outcome.Err(MvError.Unexpected(describe(e)))
        }

    /**
     * Nama kelas + kode Firestore (mis. `FirebaseFirestoreException:PERMISSION_DENIED`). Pesan lengkap TIDAK dibawa ke
     * [MvError.Unexpected] (kontraknya: tanpa pesan, supaya tidak membawa rahasia); hanya ke logcat perangkat sendiri.
     */
    private fun describe(e: Exception): String {
        android.util.Log.w("MvFirestoreSync", "Sync document operation failed", e)
        val code = (e as? FirebaseFirestoreException)?.code?.name
        return listOfNotNull(e.javaClass.simpleName, code).joinToString(":")
    }

    private companion object {
        const val READ_TIMEOUT_MS = 20_000L
        const val WRITE_TIMEOUT_MS = 20_000L
    }
}
