package id.my.aurely.app.ui.image

import id.my.aurely.app.AurelyApp
import id.my.aurely.app.firebase.AvatarCloudDownload
import id.my.aurely.app.firebase.AvatarMetaResult
import id.my.aurely.app.firebase.pushLocal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private fun answeredKey(userId: String) = "mv2:guest-upgrade:$userId"

private const val PHOTO_CHECK_TIMEOUT_MS = 8_000L

class GuestUpgrade(
    private val app: AurelyApp,
    private val scope: CoroutineScope,
) {
    private var askRequested = false

    fun askAgain() {
        askRequested = true
    }

    suspend fun pendingName(userId: String): String? {
        if (!askRequested && app.keyValueStore.get(answeredKey(userId)) != null) return null
        app.guestProfileStore.load()
        return app.guestProfileStore.name.value
    }

    suspend fun markAnswered(userId: String) {
        askRequested = false
        app.keyValueStore.set(answeredKey(userId), "1")
    }

    suspend fun hasGuestPhoto(): Boolean = app.profileAvatarStore.localCopy(GUEST_AVATAR_ID) != null

    suspend fun accountHasPhoto(userId: String): Boolean? {
        if (app.profileAvatarStore.localCopy(userId) != null) return true
        val cloud = app.profileAvatarCloud
        if (!cloud.configured) return false
        return withTimeoutOrNull(PHOTO_CHECK_TIMEOUT_MS) {
            when (val meta = cloud.readMeta()) {
                is AvatarMetaResult.Found -> meta.meta.has
                AvatarMetaResult.Failed -> null
                AvatarMetaResult.Absent ->
                    when (cloud.download()) {
                        is AvatarCloudDownload.Ok -> true
                        AvatarCloudDownload.None -> false
                        else -> null
                    }
            }
        }
    }

    fun adoptPhoto(userId: String) {
        scope.launch {
            try {
                val store = app.profileAvatarStore
                val (bytes, mime) = store.localCopy(GUEST_AVATAR_ID) ?: return@launch
                if (store.importBytes(bytes, mime, userId) !is AvatarImportResult.Ok) return@launch
                store.markChanged(userId)
                store.markPendingCloud(userId, ProfileAvatarStore.PENDING_PUT)
                if (app.profileAvatarCloud.configured) app.profileAvatarCloud.pushLocal(store, userId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                app.logger.warn("Guest photo upgrade failed")
            }
        }
    }
}
