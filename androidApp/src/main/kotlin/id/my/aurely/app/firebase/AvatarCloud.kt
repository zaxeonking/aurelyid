package id.my.aurely.app.firebase

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import id.my.aurely.app.ui.image.AvatarImportResult
import id.my.aurely.app.ui.image.ProfileAvatarStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

internal sealed interface AvatarCloudUpload {
    data object Ok : AvatarCloudUpload

    data object NeedLogin : AvatarCloudUpload

    data object TooLarge : AvatarCloudUpload

    data class Failed(val reason: String) : AvatarCloudUpload
}

internal sealed interface AvatarCloudDownload {
    class Ok(val bytes: ByteArray, val mime: String) : AvatarCloudDownload

    data object None : AvatarCloudDownload

    data object NeedLogin : AvatarCloudDownload

    data class Failed(val reason: String) : AvatarCloudDownload
}

internal class AvatarRemoteMeta(val stamp: Long, val has: Boolean)

internal sealed interface AvatarMetaResult {
    class Found(val meta: AvatarRemoteMeta) : AvatarMetaResult

    data object Absent : AvatarMetaResult

    data object Failed : AvatarMetaResult
}

internal class AvatarCloudClient(private val baseUrl: String) {
    val configured: Boolean get() = baseUrl.isNotBlank()

    private fun open(): HttpURLConnection =
        (URL(baseUrl.trimEnd('/') + "/v1/avatar").openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 60_000
        }

    suspend fun put(
        idToken: String,
        bytes: ByteArray,
        mime: String,
    ): Int =
        withContext(Dispatchers.IO) {
            val conn = open()
            try {
                conn.requestMethod = "PUT"
                conn.setRequestProperty("Authorization", "Bearer $idToken")
                conn.setRequestProperty("Content-Type", mime)
                conn.doOutput = true
                conn.setFixedLengthStreamingMode(bytes.size)
                conn.outputStream.use { it.write(bytes) }
                val code = conn.responseCode
                (if (code in 200..299) conn.inputStream else conn.errorStream)?.use { it.readBytes() }
                code
            } finally {
                conn.disconnect()
            }
        }

    suspend fun get(idToken: String): Triple<Int, ByteArray?, String?> =
        withContext(Dispatchers.IO) {
            val conn = open()
            try {
                conn.requestMethod = "GET"
                conn.setRequestProperty("Authorization", "Bearer $idToken")
                val code = conn.responseCode
                if (code != 200) {
                    conn.errorStream?.use { it.readBytes() }
                    return@withContext Triple(code, null, null)
                }
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                conn.inputStream.use { input ->
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        if (out.size() > MAX_BYTES) return@withContext Triple(413, null, null)
                    }
                }
                Triple(code, out.toByteArray(), conn.contentType?.substringBefore(';')?.trim()?.lowercase())
            } finally {
                conn.disconnect()
            }
        }

    suspend fun delete(idToken: String): Int =
        withContext(Dispatchers.IO) {
            val conn = open()
            try {
                conn.requestMethod = "DELETE"
                conn.setRequestProperty("Authorization", "Bearer $idToken")
                val code = conn.responseCode
                (if (code in 200..299) conn.inputStream else conn.errorStream)?.use { it.readBytes() }
                code
            } finally {
                conn.disconnect()
            }
        }

    companion object {
        const val MAX_BYTES = 6 * 1024 * 1024
    }
}

internal class FirebaseAvatarCloud(
    private val client: AvatarCloudClient,
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore? = null,
) {
    val configured: Boolean get() = client.configured

    private fun userDoc() = auth.currentUser?.uid?.let { firestore?.collection("users")?.document(it) }

    suspend fun readMeta(): AvatarMetaResult =
        try {
            val doc = userDoc() ?: return AvatarMetaResult.Failed
            val snap = doc.get().await()
            val stamp = snap.getLong("avatarUpdatedAt")
            val has = snap.getBoolean("avatarHasCloud")
            if (stamp == null || has == null) AvatarMetaResult.Absent else AvatarMetaResult.Found(AvatarRemoteMeta(stamp, has))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AvatarMetaResult.Failed
        }

    suspend fun writeMeta(
        stamp: Long,
        has: Boolean,
    ): Boolean =
        try {
            val doc = userDoc() ?: return false
            doc.set(mapOf("avatarUpdatedAt" to stamp, "avatarHasCloud" to has), SetOptions.merge()).await()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }

    private suspend fun currentToken(): String? = auth.currentUser?.getIdToken(false)?.await()?.token

    suspend fun upload(
        bytes: ByteArray,
        mime: String,
    ): AvatarCloudUpload =
        try {
            val token = currentToken() ?: return AvatarCloudUpload.NeedLogin
            when (val code = client.put(token, bytes, mime)) {
                201 -> AvatarCloudUpload.Ok
                401 -> AvatarCloudUpload.NeedLogin
                413 -> AvatarCloudUpload.TooLarge
                else -> AvatarCloudUpload.Failed("HTTP $code")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AvatarCloudUpload.Failed(e.javaClass.simpleName)
        }

    suspend fun download(): AvatarCloudDownload =
        try {
            val token = currentToken() ?: return AvatarCloudDownload.NeedLogin
            val (code, bytes, mime) = client.get(token)
            when {
                code == 404 -> AvatarCloudDownload.None
                code == 401 -> AvatarCloudDownload.NeedLogin
                code == 200 && bytes != null && bytes.isNotEmpty() && mime != null -> AvatarCloudDownload.Ok(bytes, mime)
                else -> AvatarCloudDownload.Failed("HTTP $code")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AvatarCloudDownload.Failed(e.javaClass.simpleName)
        }

    suspend fun delete(): Boolean =
        try {
            val token = currentToken() ?: return false
            client.delete(token) in 200..299
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
}

internal suspend fun FirebaseAvatarCloud.pushLocal(
    store: ProfileAvatarStore,
    userId: String,
): AvatarCloudUpload {
    store.markPendingCloud(userId, ProfileAvatarStore.PENDING_PUT)
    val (bytes, mime) = store.localCopy(userId) ?: run {
        store.clearPendingCloud(userId)
        return AvatarCloudUpload.Ok
    }
    val r = upload(bytes, mime)
    if (r is AvatarCloudUpload.Ok) {
        store.clearPendingCloud(userId)
        var stamp = store.localStamp(userId)
        if (stamp <= 0L) {
            stamp = System.currentTimeMillis()
            store.setLocalStamp(userId, stamp)
        }
        writeMeta(stamp, true)
    }
    return r
}

internal suspend fun FirebaseAvatarCloud.dropCloud(
    store: ProfileAvatarStore,
    userId: String,
): Boolean {
    store.markPendingCloud(userId, ProfileAvatarStore.PENDING_DELETE)
    val ok = delete()
    if (ok) {
        store.clearPendingCloud(userId)
        var stamp = store.localStamp(userId)
        if (stamp <= 0L) {
            stamp = System.currentTimeMillis()
            store.setLocalStamp(userId, stamp)
        }
        writeMeta(stamp, false)
    }
    return ok
}

internal suspend fun FirebaseAvatarCloud.reconcile(
    store: ProfileAvatarStore,
    userId: String,
) {
    when (store.pendingCloud(userId)) {
        ProfileAvatarStore.PENDING_PUT -> pushLocal(store, userId)
        ProfileAvatarStore.PENDING_DELETE -> {
            if (store.localCopy(userId) != null) pushLocal(store, userId) else dropCloud(store, userId)
        }
        else -> reconcileWithRemote(store, userId)
    }
}

private suspend fun FirebaseAvatarCloud.reconcileWithRemote(
    store: ProfileAvatarStore,
    userId: String,
) {
    val hasLocal = store.localCopy(userId) != null
    val localStamp = store.localStamp(userId)
    when (val meta = readMeta()) {
        AvatarMetaResult.Failed -> Unit
        is AvatarMetaResult.Found -> {
            val m = meta.meta
            when {
                m.stamp > localStamp || (!hasLocal && m.has) -> {
                    if (m.has) {
                        val d = download()
                        if (d is AvatarCloudDownload.Ok && store.importBytes(d.bytes, d.mime, userId) is AvatarImportResult.Ok) {
                            store.setLocalStamp(userId, m.stamp)
                        }
                    } else if (hasLocal) {
                        store.remove(userId)
                        store.setLocalStamp(userId, m.stamp)
                    }
                }
                m.stamp < localStamp -> if (hasLocal) pushLocal(store, userId) else dropCloud(store, userId)
                else -> Unit
            }
        }
        AvatarMetaResult.Absent ->
            when (val d = download()) {
                is AvatarCloudDownload.Ok ->
                    if (!hasLocal) {
                        if (store.importBytes(d.bytes, d.mime, userId) is AvatarImportResult.Ok) {
                            val now = System.currentTimeMillis()
                            store.setLocalStamp(userId, now)
                            writeMeta(now, true)
                        }
                    } else {
                        val stamp = localStamp.takeIf { it > 0L } ?: System.currentTimeMillis().also { store.setLocalStamp(userId, it) }
                        writeMeta(stamp, true)
                    }
                AvatarCloudDownload.None -> if (hasLocal) pushLocal(store, userId)
                else -> Unit
            }
    }
}
