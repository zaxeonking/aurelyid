package com.musicverse.shared.together

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FakePublicSocket : TogetherSocket {
    val sent = mutableListOf<String>()
    var closedWith: String? = null

    override fun send(text: String): Boolean {
        if (closedWith != null) return false
        sent += text
        return true
    }

    override fun close(
        code: Int,
        reason: String,
    ) {
        closedWith = reason
    }
}

private class FakePublicTransport(
    var supported: Boolean = true,
) : TogetherTransport {
    override val isConfigured: Boolean = true
    val opened = mutableListOf<Pair<TogetherSocketListener, FakePublicSocket>>()

    override suspend fun createRoom(
        isPublic: Boolean,
        title: String,
        description: String,
        coverBase64: String,
        guestControl: Boolean,
        guestRequests: Boolean,
    ): CreateRoomResult = CreateRoomResult.Failed("unconfigured")

    override fun open(
        code: String,
        listener: TogetherSocketListener,
    ): TogetherSocket = error("room tidak dipakai di tes chat publik")

    override fun openPublicChat(listener: TogetherSocketListener): TogetherSocket? {
        if (!supported) return null
        val socket = FakePublicSocket()
        opened += listener to socket
        return socket
    }

    val last get() = opened.last()
}

private fun welcome(
    acct: Boolean,
    log: String = "[]",
    you: String = "me",
    online: Int = 2,
) = """{"t":"pwelcome","you":"$you","acct":$acct,"online":$online,"log":$log}"""

private fun line(
    n: Int,
    from: String,
    text: String,
    extra: String = "",
) = """{"t":"chat","n":$n,"mid":"m$n","from":"$from","name":"N$from","text":"$text","ts":$n$extra}"""

@OptIn(ExperimentalCoroutinesApi::class)
class TogetherPublicChatTest {
    private val guestId = TogetherIdentity(memberId = "dev-guest-0123456789", displayName = "Tamu")
    private val accountId = TogetherIdentity(memberId = "dev-acct-01234567890", displayName = "Ayu", isAccount = true)

    private fun TestScopeHolder.chat(
        identity: TogetherIdentity,
        token: String? = "tok",
        config: PublicChatConfig = PublicChatConfig(),
    ) = TogetherPublicChat(scope, transport, { identity }, { token }, config)

    private class TestScopeHolder(
        val scope: kotlinx.coroutines.CoroutineScope,
        val transport: FakePublicTransport,
    )

    @Test
    fun accountSendsHelloWithTokenAndGetsWelcome() =
        runTest(UnconfinedTestDispatcher()) {
            val h = TestScopeHolder(backgroundScope, FakePublicTransport())
            val chat = h.chat(accountId)
            chat.start()
            assertEquals(PublicChatPhase.Connecting, chat.state.value.phase)
            h.transport.last.first.onOpen()
            runCurrent()
            val hello = h.transport.last.second.sent.single()
            assertTrue(hello.contains("\"t\":\"hello\""))
            assertTrue(hello.contains("\"idToken\":\"tok\""))
            h.transport.last.first.onMessage(welcome(acct = true, log = "[${line(1, "u2", "halo")}]"))
            runCurrent()
            val st = chat.state.value
            assertEquals(PublicChatPhase.Connected, st.phase)
            assertTrue(st.canWrite)
            assertEquals("me", st.you)
            assertEquals(2, st.online)
            assertEquals(listOf("halo"), chat.lines.value.map { it.text })
        }

    @Test
    fun guestSendsNoTokenAndCannotWrite() =
        runTest(UnconfinedTestDispatcher()) {
            val h = TestScopeHolder(backgroundScope, FakePublicTransport())
            val chat = h.chat(guestId)
            chat.start()
            h.transport.last.first.onOpen()
            runCurrent()
            assertFalse(h.transport.last.second.sent.single().contains("idToken"))
            h.transport.last.first.onMessage(welcome(acct = false))
            runCurrent()
            assertFalse(chat.state.value.canWrite)
            assertFalse(chat.send("halo"))
            assertEquals(1, h.transport.last.second.sent.size) // hanya hello
        }

    @Test
    fun sendSplitsFirstLinkIntoAttachmentAndKeepsReply() =
        runTest(UnconfinedTestDispatcher()) {
            val h = TestScopeHolder(backgroundScope, FakePublicTransport())
            val chat = h.chat(accountId)
            chat.start()
            h.transport.last.first.onOpen()
            runCurrent()
            h.transport.last.first.onMessage(welcome(acct = true))
            runCurrent()
            assertTrue(chat.send("lihat ini https://example.com/a.png ya", replyTo = "m7"))
            val sent = h.transport.last.second.sent.last()
            assertTrue(sent.contains("\"t\":\"chat\""))
            assertTrue(sent.contains("\"text\":\"lihat ini ya\""))
            assertTrue(sent.contains("\"link\":\"https://example.com/a.png\""))
            assertTrue(sent.contains("\"reply\":\"m7\""))
            assertFalse(chat.send("   "))
            assertTrue(chat.send("https://example.com/x")) // tautan saja tanpa teks tetap sah
            assertTrue(chat.send("halo"))
        }

    @Test
    fun lineWithQuoteAndAttachmentIsParsedAndDuplicatesDropped() =
        runTest(UnconfinedTestDispatcher()) {
            val h = TestScopeHolder(backgroundScope, FakePublicTransport())
            val chat = h.chat(guestId)
            chat.start()
            h.transport.last.first.onOpen()
            runCurrent()
            h.transport.last.first.onMessage(welcome(acct = false))
            val rich =
                line(
                    5,
                    "u2",
                    "",
                    extra = ""","att":{"k":"image","url":"https://i.example.com/p.png"},"re":{"mid":"m1","name":"Budi","text":"halo","k":"link"}""",
                )
            h.transport.last.first.onMessage(rich)
            h.transport.last.first.onMessage(rich) // siaran ganda
            runCurrent()
            val got = chat.lines.value.single()
            assertEquals(TogetherAttachmentKind.Image, got.attachment?.kind)
            assertEquals("https://i.example.com/p.png", got.attachment?.url)
            assertEquals("m1", got.reply?.mid)
            assertEquals("Budi", got.reply?.name)
            assertEquals(TogetherAttachmentKind.Link, got.reply?.kind)
        }

    @Test
    fun unreadCountsOnlyOthersWhileClosed() =
        runTest(UnconfinedTestDispatcher()) {
            val h = TestScopeHolder(backgroundScope, FakePublicTransport())
            val chat = h.chat(accountId)
            chat.start()
            h.transport.last.first.onOpen()
            runCurrent()
            h.transport.last.first.onMessage(welcome(acct = true, you = "me"))
            chat.setOpen(false)
            h.transport.last.first.onMessage(line(1, "u2", "a"))
            h.transport.last.first.onMessage(line(2, "me", "b"))
            h.transport.last.first.onMessage(line(3, "u3", "c"))
            runCurrent()
            assertEquals(2, chat.unread.value)
            chat.setOpen(true)
            assertEquals(0, chat.unread.value)
        }

    @Test
    fun rateAndNeedAccountAreNoticesNotFailures() =
        runTest(UnconfinedTestDispatcher()) {
            val h = TestScopeHolder(backgroundScope, FakePublicTransport())
            val chat = h.chat(accountId)
            val notices = mutableListOf<String>()
            backgroundScope.launch { chat.notices.collect { notices += it } }
            chat.start()
            h.transport.last.first.onOpen()
            runCurrent()
            h.transport.last.first.onMessage(welcome(acct = true))
            h.transport.last.first.onMessage("""{"t":"err","code":"rate"}""")
            h.transport.last.first.onMessage("""{"t":"err","code":"need_account"}""")
            runCurrent()
            assertEquals(listOf("rate", "need_account"), notices)
            assertEquals(PublicChatPhase.Connected, chat.state.value.phase)
        }

    @Test
    fun roomRateIsANoticeNotAFailure() =
        runTest(UnconfinedTestDispatcher()) {
            val h = TestScopeHolder(backgroundScope, FakePublicTransport())
            val chat = h.chat(accountId)
            val notices = mutableListOf<String>()
            backgroundScope.launch { chat.notices.collect { notices += it } }
            chat.start()
            h.transport.last.first.onOpen()
            runCurrent()
            h.transport.last.first.onMessage(welcome(acct = true))
            h.transport.last.first.onMessage("""{"t":"err","code":"room_rate"}""")
            runCurrent()
            assertEquals(listOf("room_rate"), notices)
            assertEquals(PublicChatPhase.Connected, chat.state.value.phase)
        }

    @Test
    fun networkDropReconnectsWithBackoffAndStopCancelsIt() =
        runTest(UnconfinedTestDispatcher()) {
            val h = TestScopeHolder(backgroundScope, FakePublicTransport())
            val chat = h.chat(accountId, config = PublicChatConfig(backoffMs = listOf(1_000L, 2_000L)))
            chat.start()
            h.transport.last.first.onOpen()
            runCurrent()
            h.transport.last.first.onMessage(welcome(acct = true))
            h.transport.last.first.onFailure("putus", null)
            runCurrent()
            assertEquals(PublicChatPhase.Connecting, chat.state.value.phase)
            assertEquals(1, h.transport.opened.size)
            advanceTimeBy(999)
            assertEquals(1, h.transport.opened.size)
            advanceTimeBy(2)
            runCurrent()
            assertEquals(2, h.transport.opened.size)
            // stop: putus, kosongkan, dan tidak menyambung lagi.
            chat.stop()
            assertEquals(PublicChatState(), chat.state.value)
            assertTrue(chat.lines.value.isEmpty())
            advanceTimeBy(60_000)
            assertEquals(2, h.transport.opened.size)
        }

    @Test
    fun blockedReplacedAndFullDoNotReconnectAndRetryWorks() =
        runTest(UnconfinedTestDispatcher()) {
            val h = TestScopeHolder(backgroundScope, FakePublicTransport())
            val chat = h.chat(accountId)
            chat.start()
            h.transport.last.first.onOpen()
            runCurrent()
            h.transport.last.first.onClosed(1008, "full")
            runCurrent()
            assertEquals(PublicChatPhase.Failed, chat.state.value.phase)
            assertEquals("full", chat.state.value.failure)
            advanceTimeBy(60_000)
            assertEquals(1, h.transport.opened.size)
            chat.retry()
            runCurrent()
            assertEquals(2, h.transport.opened.size)
            assertEquals(PublicChatPhase.Connecting, chat.state.value.phase)
            h.transport.last.first.onMessage("""{"t":"closed","reason":"replaced"}""")
            runCurrent()
            assertEquals("replaced", chat.state.value.failure)
        }

    @Test
    fun authRejectedRetriesOnceThenFallsBackToGuest() =
        runTest(UnconfinedTestDispatcher()) {
            val h = TestScopeHolder(backgroundScope, FakePublicTransport())
            val forced = mutableListOf<Boolean>()
            val chat = TogetherPublicChat(backgroundScope, h.transport, { accountId }, { force -> forced += force; "tok" })
            chat.start()
            h.transport.last.first.onOpen()
            runCurrent()
            h.transport.last.first.onMessage("""{"t":"err","code":"auth"}""")
            runCurrent()
            assertEquals(2, h.transport.opened.size)
            h.transport.last.first.onOpen()
            runCurrent()
            assertEquals(listOf(false, true), forced) // percobaan ulang meminta token baru
            h.transport.last.first.onMessage("""{"t":"err","code":"auth"}""")
            runCurrent()
            assertEquals(3, h.transport.opened.size)
            h.transport.last.first.onOpen()
            runCurrent()
            assertFalse(h.transport.last.second.sent.single().contains("idToken")) // tamu: tanpa token
            assertEquals(listOf(false, true), forced)
        }

    @Test
    fun unsupportedTransportFailsAsUnconfigured() =
        runTest(UnconfinedTestDispatcher()) {
            val h = TestScopeHolder(backgroundScope, FakePublicTransport(supported = false))
            val chat = h.chat(accountId)
            chat.start()
            assertEquals(PublicChatPhase.Failed, chat.state.value.phase)
            assertEquals("unconfigured", chat.state.value.failure)
        }

    @Test
    fun defaultTransportDoesNotSupportPublicChat() {
        val bare =
            object : TogetherTransport {
                override val isConfigured = true

                override suspend fun createRoom(
                    isPublic: Boolean,
                    title: String,
                    description: String,
                    coverBase64: String,
                    guestControl: Boolean,
                    guestRequests: Boolean,
                ): CreateRoomResult = CreateRoomResult.Failed("unconfigured")

                override fun open(
                    code: String,
                    listener: TogetherSocketListener,
                ): TogetherSocket = error("tidak dipakai")
            }
        assertNull(bare.openPublicChat(object : TogetherSocketListener {
            override fun onOpen() = Unit

            override fun onMessage(text: String) = Unit

            override fun onClosed(code: Int, reason: String) = Unit

            override fun onFailure(message: String?, httpStatus: Int?) = Unit
        }))
    }

    @Test
    fun decodeIgnoresBrokenMessages() {
        assertNull(decodePublicChatMessage("bukan json"))
        assertNull(decodePublicChatMessage("""{"t":"pwelcome","acct":true}""")) // tanpa `you`
        assertNull(decodePublicChatMessage("""{"t":"chat","n":1,"from":"a","name":"A","text":"","ts":1}""")) // kosong tanpa lampiran
        assertNull(decodePublicChatMessage("""{"t":"aneh"}"""))
        val online = decodePublicChatMessage("""{"t":"online","n":-3}""")
        assertEquals(PublicChatServerMessage.Online(0), online)
    }

    @Test
    fun reportSendsMidOnlyForConnectedAccount() =
        runTest(UnconfinedTestDispatcher()) {
            val h = TestScopeHolder(backgroundScope, FakePublicTransport())
            val chat = h.chat(accountId)
            assertFalse(chat.report("m1")) // belum tersambung
            chat.start()
            h.transport.last.first.onOpen()
            runCurrent()
            h.transport.last.first.onMessage(welcome(acct = true, log = "[${line(1, "u2", "halo")}]"))
            runCurrent()
            assertFalse(chat.report("")) // mid kosong
            assertTrue(chat.report("m1"))
            val sent = h.transport.last.second.sent.last()
            assertTrue(sent.contains("\"t\":\"report\""))
            assertTrue(sent.contains("\"mid\":\"m1\""))
        }

    @Test
    fun guestCannotReport() =
        runTest(UnconfinedTestDispatcher()) {
            val h = TestScopeHolder(backgroundScope, FakePublicTransport())
            val chat = h.chat(guestId)
            chat.start()
            h.transport.last.first.onOpen()
            runCurrent()
            h.transport.last.first.onMessage(welcome(acct = false, log = "[${line(1, "u2", "halo")}]"))
            runCurrent()
            assertFalse(chat.report("m1"))
            assertEquals(1, h.transport.last.second.sent.size) // hanya hello
        }

    @Test
    fun profileRoundTrip() =
        runTest(UnconfinedTestDispatcher()) {
            val h = TestScopeHolder(backgroundScope, FakePublicTransport())
            val chat = h.chat(accountId)
            chat.start()
            h.transport.last.first.onOpen()
            runCurrent()
            h.transport.last.first.onMessage(welcome(acct = true))
            runCurrent()
            assertTrue(chat.uploadProfile(PublicProfileSummary(handle = "ayu", minutes = 120, plays = 30)))
            val up = h.transport.last.second.sent.last()
            assertTrue(up.contains("\"t\":\"profile\"") && up.contains("\"minutes\":120") && up.contains("\"handle\":\"ayu\""))

            chat.requestProfile("u2")
            assertEquals(PublicProfileEntry.Loading, chat.profiles.value["u2"])
            assertTrue(h.transport.last.second.sent.last().contains("\"t\":\"pget\""))
            h.transport.last.first.onMessage(
                """{"t":"pprofile","id":"u2","name":"Bimo","handle":"bimo","since":1000,"minutes":2433,"plays":655,""" +
                    """"songs":[{"title":"the cure","artist":"Olivia Rodrigo","cover":"https://x/y.jpg"},{"title":""}],""" +
                    """"artists":[{"name":"NIKI","img":"http://bad"}]}""",
            )
            runCurrent()
            val found = chat.profiles.value["u2"] as PublicProfileEntry.Found
            assertEquals(2433, found.profile.minutes)
            assertEquals(1, found.profile.songs.size) // lagu tanpa judul dibuang
            assertNull(found.profile.artists.single().img) // bukan https

            chat.requestProfile("u3")
            h.transport.last.first.onMessage("""{"t":"pprofile","id":"u3","none":true}""")
            runCurrent()
            assertEquals(PublicProfileEntry.Missing, chat.profiles.value["u3"])
        }

    @Test
    fun profileHandleFromDisplayName() {
        assertEquals("reza.pahlevi", profileHandleOf("Reza.Pahlevi!"))
        assertNull(profileHandleOf("あ"))
    }
}
