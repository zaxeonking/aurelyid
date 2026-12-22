package id.my.aurely.shared.domain.download.local

import kotlin.test.Test
import kotlin.test.assertEquals

class LocalAudioPermissionTest {
    @Test
    fun android13UsesReadMediaAudio() {
        assertEquals("android.permission.READ_MEDIA_AUDIO", localAudioPermissionFor(33))
        assertEquals("android.permission.READ_MEDIA_AUDIO", localAudioPermissionFor(35))
    }

    @Test
    fun olderVersionsUseReadExternalStorage() {
        assertEquals("android.permission.READ_EXTERNAL_STORAGE", localAudioPermissionFor(32))
        assertEquals("android.permission.READ_EXTERNAL_STORAGE", localAudioPermissionFor(23))
    }
}
