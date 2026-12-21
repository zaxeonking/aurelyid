package com.musicverse.shared.domain.lyrics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LyricSourceIdTest {
    @Test
    fun everyWordProviderIsPickableOnItsOwnWithTheSameId() {
        for (provider in WordProviderId.entries) {
            val source = LyricSourceId.entries.single { it.wordProvider == provider }
            assertEquals(provider.id, source.id)
            assertEquals(source, LyricSourceId.fromId(provider.id))
        }
    }

    @Test
    fun idsAreUnique() {
        assertEquals(LyricSourceId.entries.size, LyricSourceId.entries.map { it.id }.distinct().size)
    }

    @Test
    fun legacyPinsStillResolve() {
        assertEquals(LyricSourceId.Word, LyricSourceId.fromId("word"))
        assertNull(LyricSourceId.Word.wordProvider)
        assertEquals(LyricSourceId.YtMusic, LyricSourceId.fromId("ytmusic"))
        assertEquals(LyricSourceId.Ovh, LyricSourceId.fromId("ovh"))
        assertNull(LyricSourceId.fromId("bad"))
    }
}
