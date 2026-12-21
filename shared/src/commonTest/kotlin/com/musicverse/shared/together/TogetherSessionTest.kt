package com.musicverse.shared.together

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TogetherSessionTest {
    private val host = TogetherMember("m0", "Host", TogetherRole.Host)
    private val me = TogetherMember("m1", "Aku", TogetherRole.Guest)

    @Test
    fun welcomeMovesConnectingToInRoom() {
        val next =
            reduceTogetherStatus(
                TogetherStatus.Connecting("abc234"),
                ServerMessage.Welcome("m1", TogetherRole.Guest, listOf(host, me), null),
                roomCode = "abc234",
            )
        val room = next as TogetherStatus.InRoom
        assertEquals("abc234", room.code)
        assertEquals("m1", room.you)
        assertEquals(TogetherRole.Guest, room.role)
        assertEquals(2, room.members.size)
        assertTrue(room.syncing)
    }

    @Test
    fun hostCreatingRoomGetsCodeFromConnectingStateOrArgument() {
        val fromArg =
            reduceTogetherStatus(
                TogetherStatus.Connecting(null),
                ServerMessage.Welcome("m0", TogetherRole.Host, listOf(host), null),
                roomCode = "zzz222",
            ) as TogetherStatus.InRoom
        assertEquals("zzz222", fromArg.code)

        val fromState =
            reduceTogetherStatus(
                TogetherStatus.Reconnecting("kkk333", TogetherRole.Host),
                ServerMessage.Welcome("m0", TogetherRole.Host, listOf(host), null),
                roomCode = null,
            ) as TogetherStatus.InRoom
        assertEquals("kkk333", fromState.code)
    }

    @Test
    fun welcomeWithoutAnyCodeKeepsStatus() {
        val idle = TogetherStatus.Idle
        assertEquals(idle, reduceTogetherStatus(idle, ServerMessage.Welcome("m", TogetherRole.Guest, emptyList(), null), null))
    }

    @Test
    fun membersUpdateOnlyInsideRoom() {
        val inRoom = TogetherStatus.InRoom("abc234", "m1", TogetherRole.Guest, listOf(host, me))
        val updated = reduceTogetherStatus(inRoom, ServerMessage.Members(listOf(host)), "abc234") as TogetherStatus.InRoom
        assertEquals(listOf(host), updated.members)
        assertEquals(TogetherStatus.Idle, reduceTogetherStatus(TogetherStatus.Idle, ServerMessage.Members(listOf(host)), null))
    }

    @Test
    fun closedAndErrorEndTheSession() {
        val inRoom = TogetherStatus.InRoom("abc234", "m1", TogetherRole.Guest, listOf(host, me))
        assertEquals(TogetherStatus.Ended("host_left"), reduceTogetherStatus(inRoom, ServerMessage.Closed("host_left"), "abc234"))
        assertEquals(
            TogetherStatus.Failed("full"),
            reduceTogetherStatus(TogetherStatus.Connecting("abc234"), ServerMessage.Error("full", null), "abc234"),
        )
    }

    @Test
    fun syncAndStateMessagesDoNotChangeStatus() {
        val inRoom = TogetherStatus.InRoom("abc234", "m1", TogetherRole.Guest, listOf(host, me))
        assertEquals(inRoom, reduceTogetherStatus(inRoom, ServerMessage.SyncReply(1, 2), "abc234"))
        val state = TogetherState(1, null, false, 0)
        assertEquals(inRoom, reduceTogetherStatus(inRoom, ServerMessage.StateBroadcast(state), "abc234"))
    }

    @Test
    fun identityWithoutAccountDefaults() {
        val id = TogetherIdentity(memberId = "dev-1", displayName = "Tamu 7f3a")
        assertEquals(false, id.isAccount)
        assertEquals(null, id.avatarUrl)
    }

    @Test
    fun settingsUpdateTitleAndPublicAndCodeChangeKeepsRoom() {
        val inRoom = TogetherStatus.InRoom("abc234", "m1", TogetherRole.Host, listOf(host, me))
        val renamed = reduceTogetherStatus(inRoom, ServerMessage.Settings(approval = false, title = "Malam", isPublic = false), "abc234") as TogetherStatus.InRoom
        assertEquals("Malam", renamed.title)
        assertEquals(false, renamed.isPublic)
        // pesan dari server lama (tanpa nama/publik) tidak menghapus nilai yang ada
        val kept = reduceTogetherStatus(renamed, ServerMessage.Settings(approval = true), "abc234") as TogetherStatus.InRoom
        assertEquals("Malam", kept.title)
        assertEquals(false, kept.isPublic)
        val recoded = reduceTogetherStatus(kept, ServerMessage.CodeChanged("xyz789"), "xyz789") as TogetherStatus.InRoom
        assertEquals("xyz789", recoded.code)
        assertEquals(2, recoded.members.size)
    }

    @Test
    fun settingsUpdateGuestPermissionsAndKeepThemWhenOmitted() {
        val inRoom = TogetherStatus.InRoom("abc234", "m1", TogetherRole.Host, listOf(host, me))
        val changed = reduceTogetherStatus(inRoom, ServerMessage.Settings(approval = false, guestControl = true, guestRequests = false), "abc234") as TogetherStatus.InRoom
        assertEquals(true, changed.guestControl)
        assertEquals(false, changed.guestRequests)
        // server lama (tanpa dua bidang itu) tidak menimpa nilai yang ada
        val kept = reduceTogetherStatus(changed, ServerMessage.Settings(approval = false), "abc234") as TogetherStatus.InRoom
        assertEquals(true, kept.guestControl)
        assertEquals(false, kept.guestRequests)
    }
}
