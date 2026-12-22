package id.my.aurely.shared.domain.download.local

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

fun localAudioPermissionFor(sdkInt: Int): String =
    if (sdkInt >= TIRAMISU_SDK) "android.permission.READ_MEDIA_AUDIO" else "android.permission.READ_EXTERNAL_STORAGE"

private const val TIRAMISU_SDK = 33

class AndroidLocalAudioPermission(
    private val context: Context,
    private val requester: suspend (permission: String) -> Boolean,
) : LocalAudioPermission {
    private val name: String get() = localAudioPermissionFor(Build.VERSION.SDK_INT)

    override fun isGranted(): Boolean = context.checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED

    override suspend fun request(): Boolean {
        if (isGranted()) return true
        requester(name)
        return isGranted()
    }
}
