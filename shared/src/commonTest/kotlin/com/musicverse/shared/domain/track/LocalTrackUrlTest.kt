package com.musicverse.shared.domain.track

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ekspektasi dari `localIdOf`/`isLocalTrackUrl` legacy (`utils/localTrack.ts`) yang dijalankan di Node [V]. */
class LocalTrackUrlTest {
    @Test
    fun extractsValidIds() {
        assertEquals("12345", localIdOf("local:12345"))
        assertEquals("0", localIdOf("local:0"))
        assertEquals("007", localIdOf("local:007"))
        assertEquals("123456789012345678", localIdOf("local:123456789012345678"))
    }

    @Test
    fun rejectsInvalidIdsAndOtherUrls() {
        assertNull(localIdOf(null))
        assertNull(localIdOf(""))
        assertNull(localIdOf("local:"))
        assertNull(localIdOf("local:12a"))
        assertNull(localIdOf("LOCAL:1"))
        assertNull(localIdOf(" local:1"))
        assertNull(localIdOf("local:1234567890123456789"))
        assertNull(localIdOf("local:12\n"))
        assertNull(localIdOf("local:-1"))
        assertNull(localIdOf("local:\u0661\u0662"))
        assertNull(localIdOf("https://x"))
    }

    @Test
    fun isLocalTrackUrlFollowsLocalIdOf() {
        assertTrue(isLocalTrackUrl("local:12345"))
        assertFalse(isLocalTrackUrl("local:"))
        assertFalse(isLocalTrackUrl(null))
    }

    @Test
    fun buildsUrlAndValidatesIds() {
        assertEquals("local:42", localUrlFor("42"))
        assertEquals("lc-", LOCAL_KEY_PREFIX)
        assertTrue(isValidLocalId("42"))
        assertFalse(isValidLocalId(""))
        assertFalse(isValidLocalId("4 2"))
    }
}
