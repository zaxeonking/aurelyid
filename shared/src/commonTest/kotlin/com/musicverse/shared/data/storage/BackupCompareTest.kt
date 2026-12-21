package com.musicverse.shared.data.storage

import kotlin.test.Test
import kotlin.test.assertEquals

class BackupCompareTest {
    private fun playlists(vararg trackIds: String): String {
        val tracks = trackIds.joinToString(",") { """{"id":"$it","title":"t","artists":"a","url":""}""" }
        return """{"version":1,"playlists":[{"id":"my-liked","name":"Liked Songs","tracks":[$tracks]}]}"""
    }

    private fun export(vararg items: Pair<String, String>) = LegacyExport(0L, mapOf(*items), 0)

    @Test
    fun sameContentIsSame() {
        val a = export(LegacyKeys.MY_PLAYLISTS to playlists("1", "2"))
        val b = export(LegacyKeys.MY_PLAYLISTS to playlists("2", "1"))
        assertEquals(BackupRelation.Same, compareBackups(a, b).relation)
    }

    @Test
    fun phoneHasMoreTracksAddsToBackup() {
        val local = export(LegacyKeys.MY_PLAYLISTS to playlists("1", "2", "3"))
        val cloud = export(LegacyKeys.MY_PLAYLISTS to playlists("1"))
        val r = compareBackups(local, cloud)
        assertEquals(BackupRelation.LocalHasMore, r.relation)
        assertEquals(2, r.localOnly.tracks)
    }

    @Test
    fun cloudHasMoreAsksRestore() {
        val local = export(LegacyKeys.MY_PLAYLISTS to playlists("1"))
        val cloud = export(LegacyKeys.MY_PLAYLISTS to playlists("1", "2"))
        val r = compareBackups(local, cloud)
        assertEquals(BackupRelation.CloudHasMore, r.relation)
        assertEquals(1, r.cloudOnly.tracks)
    }

    @Test
    fun bothSidesHaveExtrasIsMixed() {
        val local = export(LegacyKeys.MY_PLAYLISTS to playlists("1", "3"))
        val cloud = export(LegacyKeys.MY_PLAYLISTS to playlists("1", "2"))
        assertEquals(BackupRelation.Mixed, compareBackups(local, cloud).relation)
    }

    @Test
    fun differentSettingValuesAreNotMoreOrLess() {
        val local = export(LegacyKeys.MY_PLAYLISTS to playlists("1"), "musicverse:eq:v1" to "{\"a\":1}")
        val cloud = export(LegacyKeys.MY_PLAYLISTS to playlists("1"), "musicverse:eq:v1" to "{\"a\":2}")
        assertEquals(BackupRelation.Same, compareBackups(local, cloud).relation)
    }

    @Test
    fun recentHistoryIsIgnored() {
        val local = export(LegacyKeys.MY_PLAYLISTS to playlists("1"), LegacyKeys.RECENT to """{"items":[{"x":1}]}""")
        val cloud = export(LegacyKeys.MY_PLAYLISTS to playlists("1"))
        assertEquals(BackupRelation.Same, compareBackups(local, cloud).relation)
    }
}
