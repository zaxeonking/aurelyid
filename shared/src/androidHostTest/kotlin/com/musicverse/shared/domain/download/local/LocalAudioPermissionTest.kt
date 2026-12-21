package com.musicverse.shared.domain.download.local

import kotlin.test.Test
import kotlin.test.assertEquals

/** Mengunci pemilihan izin per versi (`audioAlias` legacy): nama izin adalah konstanta platform, jadi diuji di sini. */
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
