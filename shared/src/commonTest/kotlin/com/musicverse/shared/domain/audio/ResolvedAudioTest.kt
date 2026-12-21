package com.musicverse.shared.domain.audio

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Padanan `avoidKeyOf` legacy: hanya sumber berawalan `plugin:` yang menjadi kunci `avoid`. */
class ResolvedAudioTest {
    private fun audio(
        source: AudioSourceId?,
        handoff: DirectDownloadHandoff? = null,
    ) = ResolvedAudio(
        streamUrl = "https://stream.test/secret-token",
        source = source,
        loudnessDb = null,
        probedDurationSeconds = null,
        manualPick = false,
        handoff = handoff,
    )

    @Test
    fun pluginFactoryBuildsLegacyKey() {
        assertEquals("plugin:ytmusic", AudioSourceId.plugin("ytmusic").value)
        assertTrue(AudioSourceId.plugin("ytmusic").isPlugin)
    }

    @Test
    fun avoidKeyOnlyForPluginSources() {
        assertEquals(AudioSourceId("plugin:ytmusic"), audio(AudioSourceId("plugin:ytmusic")).avoidKey())
        assertNull(audio(AudioSourceId("offline")).avoidKey())
        assertNull(audio(AudioSourceId("plugin")).avoidKey())
        assertNull(audio(null).avoidKey())
    }

    @Test
    fun toStringHidesTemporaryUrls() {
        val handoff = DirectDownloadHandoff("https://direct.test/secret-direct", "UA/1", "vid123")
        val text = audio(AudioSourceId.plugin("ytmusic"), handoff).toString()
        assertFalse(text.contains("secret-token"))
        assertFalse(text.contains("secret-direct"))
        assertFalse(handoff.toString().contains("secret-direct"))
        assertTrue(text.contains("plugin:ytmusic"))
        assertTrue(handoff.toString().contains("vid123"))
    }
}
