package com.musicverse.app.firebase

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.share.ACCOUNT_TOKEN
import com.musicverse.shared.share.OWNED_LIST_LIMIT
import com.musicverse.shared.share.ShareBackend
import com.musicverse.shared.share.ShareErrors
import com.musicverse.shared.share.ShareMode
import com.musicverse.shared.share.ShareReceipt
import com.musicverse.shared.share.ShareRecord
import com.musicverse.shared.share.SharedPlaylist
import com.musicverse.shared.share.isValidShareCode
import com.musicverse.shared.share.newShareCode
import com.musicverse.shared.share.parseSharedPlaylist
import com.musicverse.shared.share.tracksJson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlin.random.Random

private const val COLLECTION = "sharedPlaylists"

/** Indeks pemilik: `users/{uid}/shares/{kode}` (id playlist asal, judul, waktu). Satu-satunya tempat pemilik tercatat. */
private const val OWNER_COLLECTION = "shares"
private const val MAX_PLAYLIST_ID = 300
private const val TIMEOUT_MS = 15_000L
private const val CODE_TRIES = 3

/** Batas dokumen Firestore 1 MiB; disisakan ruang untuk kolom lain. Batas karakter (400.000) dijaga aturan Firestore. */
private const val MAX_TRACKS_BYTES = 900_000

/**
 * Database bagikan mode AKUN: dokumen `sharedPlaylists/{kode}` di Firestore (aturan: `firestore.rules`).
 *
 * - Siapa pun yang punya kode boleh MEMBACA satu dokumen (`get`), tidak ada daftar publik (`list` ditolak). Dokumen publik
 *   TIDAK memuat uid pemilik: pembaca tautan hanya melihat judul, lagu, jumlah, dan waktu.
 * - Pemilik dicatat di indeks `users/{uid}/shares/{kode}` (hanya terbaca oleh akunnya sendiri). Dokumen publik dan indeks
 *   SELALU ditulis bersama dalam satu transaksi; aturan menolak yang timpang. Hanya akun dengan indeks yang boleh
 *   memperbarui/menghapus dokumen publik, jadi tautan bisa dikelola dari perangkat mana pun yang login ke akun yang sama.
 * - Indeks menyimpan id playlist asal, sehingga [listOwned] membuat perangkat baru mengenali tautan lama (tidak membuat kembar).
 * - Semua tulis lewat transaksi: gagal cepat saat offline (tulis biasa Firestore diantre diam-diam dan bisa terbit
 *   belakangan tanpa sepengetahuan pengguna). Kode dibuat di perangkat dengan [random] yang kuat; bentrok kode (sangat
 *   jarang) diulang dengan kode baru.
 * - [manageToken] dari [ShareBackend] tidak dipakai: pemilik diperiksa lewat login Firebase.
 */
class FirestoreShareBackend(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val random: Random,
) : ShareBackend {
    override val mode: ShareMode = ShareMode.Account

    private fun doc(code: String) = firestore.collection(COLLECTION).document(code)

    private fun ownerDoc(
        uid: String,
        code: String,
    ) = firestore.collection("users").document(uid).collection(OWNER_COLLECTION).document(code)

    override suspend fun create(
        playlist: SharedPlaylist,
        playlistId: String,
    ): AppResult<ShareReceipt> {
        val uid = auth.currentUser?.uid ?: return Outcome.Err(MvError.BadResponse("http_401"))
        val tracks = playlist.tracksJson().toString()
        if (tracks.toByteArray(Charsets.UTF_8).size > MAX_TRACKS_BYTES) return Outcome.Err(MvError.BadResponse(ShareErrors.TOO_LARGE))
        repeat(CODE_TRIES) {
            val code = newShareCode(ShareMode.Account, random)
            val created =
                call {
                    firestore
                        .runTransaction<Boolean> { tx ->
                            val ref = doc(code)
                            if (tx.get(ref).exists()) {
                                false
                            } else {
                                tx.set(
                                    ref,
                                    mapOf(
                                        "title" to playlist.title,
                                        "tracks" to tracks,
                                        "count" to playlist.tracks.size,
                                        "createdAt" to FieldValue.serverTimestamp(),
                                        "updatedAt" to FieldValue.serverTimestamp(),
                                    ),
                                )
                                tx.set(
                                    ownerDoc(uid, code),
                                    mapOf(
                                        "playlistId" to playlistId.take(MAX_PLAYLIST_ID),
                                        "title" to playlist.title,
                                        "createdAt" to FieldValue.serverTimestamp(),
                                        "updatedAt" to FieldValue.serverTimestamp(),
                                    ),
                                )
                                true
                            }
                        }.await()
                }
            when (created) {
                is Outcome.Err -> return created
                is Outcome.Ok -> if (created.value) return Outcome.Ok(ShareReceipt(code, ACCOUNT_TOKEN))
            }
        }
        return Outcome.Err(MvError.BadResponse(ShareErrors.BUSY))
    }

    override suspend fun fetch(code: String): AppResult<SharedPlaylist> {
        // Selalu dari server: tautan yang sudah dicabut tidak boleh tetap terbuka dari cache.
        val snap =
            when (val r = call { doc(code).get(Source.SERVER).await() }) {
                is Outcome.Err -> return r
                is Outcome.Ok -> r.value
            }
        if (!snap.exists()) return Outcome.Err(MvError.BadResponse(ShareErrors.NOT_FOUND))
        val title = snap.getString("title")
        val tracksText = snap.getString("tracks")
        val parsed =
            try {
                if (title == null || tracksText == null) null else parseSharedPlaylist(title, Json.parseToJsonElement(tracksText))
            } catch (e: Exception) {
                null
            }
        return if (parsed == null) Outcome.Err(MvError.BadResponse("share_response")) else Outcome.Ok(parsed)
    }

    override suspend fun update(
        code: String,
        manageToken: String,
        playlist: SharedPlaylist,
    ): AppResult<Unit> {
        val uid = auth.currentUser?.uid ?: return Outcome.Err(MvError.BadResponse("http_401"))
        val tracks = playlist.tracksJson().toString()
        if (tracks.toByteArray(Charsets.UTF_8).size > MAX_TRACKS_BYTES) return Outcome.Err(MvError.BadResponse(ShareErrors.TOO_LARGE))
        return owned(code, uid) { tx, ref, index ->
            tx.update(
                ref,
                mapOf(
                    "title" to playlist.title,
                    "tracks" to tracks,
                    "count" to playlist.tracks.size,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            tx.update(index, mapOf("title" to playlist.title, "updatedAt" to FieldValue.serverTimestamp()))
        }
    }

    override suspend fun revoke(
        code: String,
        manageToken: String,
    ): AppResult<Unit> {
        val uid = auth.currentUser?.uid ?: return Outcome.Err(MvError.BadResponse("http_401"))
        // Dokumen publik dan indeksnya dihapus bersama (aturan menolak salah satunya saja).
        return owned(code, uid) { tx, ref, index ->
            tx.delete(ref)
            tx.delete(index)
        }
    }

    /** Tautan milik akun ini dari indeks (terbaru dulu, maks. [OWNED_LIST_LIMIT]); dibaca dari server, bukan cache. */
    override suspend fun listOwned(): AppResult<List<ShareRecord>> {
        val uid = auth.currentUser?.uid ?: return Outcome.Err(MvError.BadResponse("http_401"))
        val snap =
            when (
                val r =
                    call {
                        firestore
                            .collection("users")
                            .document(uid)
                            .collection(OWNER_COLLECTION)
                            .orderBy("createdAt", Query.Direction.DESCENDING)
                            .limit(OWNED_LIST_LIMIT.toLong())
                            .get(Source.SERVER)
                            .await()
                    }
            ) {
                is Outcome.Err -> return r
                is Outcome.Ok -> r.value
            }
        return Outcome.Ok(
            snap.documents.mapNotNull { d ->
                val code = d.id
                if (!isValidShareCode(code) || ShareMode.fromCode(code) != ShareMode.Account) {
                    null
                } else {
                    ShareRecord(
                        code = code,
                        manageToken = ACCOUNT_TOKEN,
                        title = d.getString("title").orEmpty(),
                        createdAtMs = d.getTimestamp("createdAt")?.toDate()?.time ?: 0L,
                        playlistId = d.getString("playlistId").orEmpty(),
                    )
                }
            },
        )
    }

    /**
     * Jalankan [write] hanya bila dokumen publik ada DAN akun ini punya indeksnya; selain itu not_found / forbidden.
     * - indeks ada, dokumen publik hilang: indeks yatim dibersihkan, jawabannya not_found;
     * - dokumen publik ada, indeks tidak ada: milik akun lain, forbidden (tanpa menulis apa pun).
     */
    private suspend fun owned(
        code: String,
        uid: String,
        write: (
            com.google.firebase.firestore.Transaction,
            com.google.firebase.firestore.DocumentReference,
            com.google.firebase.firestore.DocumentReference,
        ) -> Unit,
    ): AppResult<Unit> {
        val verdict =
            call {
                firestore
                    .runTransaction<String> { tx ->
                        val ref = doc(code)
                        val index = ownerDoc(uid, code)
                        val mine = tx.get(index).exists()
                        val exists = tx.get(ref).exists()
                        when {
                            mine && exists -> {
                                write(tx, ref, index)
                                ""
                            }
                            mine -> {
                                tx.delete(index)
                                ShareErrors.NOT_FOUND
                            }
                            exists -> ShareErrors.FORBIDDEN
                            else -> ShareErrors.NOT_FOUND
                        }
                    }.await()
            }
        return when (verdict) {
            is Outcome.Err -> verdict
            is Outcome.Ok -> if (verdict.value.isEmpty()) Outcome.Ok(Unit) else Outcome.Err(MvError.BadResponse(verdict.value))
        }
    }

    private suspend fun <T> call(block: suspend () -> T): AppResult<T> =
        try {
            Outcome.Ok(withTimeout(TIMEOUT_MS) { block() })
        } catch (e: TimeoutCancellationException) {
            Outcome.Err(MvError.Network(timedOut = true))
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            Outcome.Err(MvError.BadResponse(detailOf(e.code)))
        } catch (e: Exception) {
            android.util.Log.w("MusicVerseShare", "Share request failed", e)
            Outcome.Err(MvError.BadResponse("share_response"))
        }

    /** Kode Firestore -> kode galat bagikan / status HTTP tiruan (`http_NNN`) yang dipahami UI ([com.musicverse.shared.share.toShareFailure]). */
    private fun detailOf(code: FirebaseFirestoreException.Code): String =
        when (code) {
            FirebaseFirestoreException.Code.UNAVAILABLE, FirebaseFirestoreException.Code.CANCELLED -> "http_503"
            FirebaseFirestoreException.Code.DEADLINE_EXCEEDED -> "http_504"
            // Aturan menolak (belum dipasang / token kedaluwarsa): sama dengan kunci ditolak.
            FirebaseFirestoreException.Code.PERMISSION_DENIED -> "http_403"
            FirebaseFirestoreException.Code.UNAUTHENTICATED -> "http_401"
            FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED -> ShareErrors.RATE_LIMITED
            FirebaseFirestoreException.Code.NOT_FOUND -> ShareErrors.NOT_FOUND
            FirebaseFirestoreException.Code.ABORTED -> ShareErrors.BUSY
            FirebaseFirestoreException.Code.INVALID_ARGUMENT -> ShareErrors.INVALID
            else -> "http_500"
        }
}
