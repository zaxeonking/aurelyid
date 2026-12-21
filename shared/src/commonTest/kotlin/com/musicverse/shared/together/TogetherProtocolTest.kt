package com.musicverse.shared.together

import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TogetherProtocolTest {
    private fun obj(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

    private fun track(
        id: String = "t1",
        title: String = "Lagu",
        ext: String? = "https://open.spotify.com/track/abc",
    ) = TogetherTrack(id, title, "Artis", "Album", 200, "https://img/x.jpg", ext, null)

    // ---------- kode room ----------

    @Test
    fun roomCodeIsNormalized() {
        assertEquals("abc234", normalizeRoomCode("ABC-234"))
        assertEquals("abc234", normalizeRoomCode(" abc 234 "))
        assertNull(normalizeRoomCode("abc23")) // terlalu pendek
        assertNull(normalizeRoomCode("abc2345")) // terlalu panjang
        assertNull(normalizeRoomCode("abc10o")) // karakter tertukar (1, 0, o) tidak ada di alfabet
        assertNull(normalizeRoomCode(""))
    }

    @Test
    fun memberNameIsCleaned() {
        assertEquals("Budi Santoso", cleanMemberName("  Budi   Santoso  "))
        assertEquals("AB", cleanMemberName("A\u0000B"))
        assertNull(cleanMemberName("   "))
        assertNull(cleanMemberName("\u0001\u0002"))
        val long = cleanMemberName("x".repeat(100))
        assertEquals(TOGETHER_MAX_NAME, long?.length)
    }

    // ---------- tulis ----------

    @Test
    fun helloEncodesAndReservesIdToken() {
        val o = obj(ClientMessage.Hello(name = "  Dewi ", deviceId = "dev1", hostToken = "tok").encode())
        assertEquals("hello", o["t"]?.jsonPrimitive?.content)
        assertEquals(TOGETHER_PROTOCOL_VERSION, o["v"]?.jsonPrimitive?.content?.toInt())
        assertEquals("Dewi", o["name"]?.jsonPrimitive?.content)
        assertEquals("tok", o["hostToken"]?.jsonPrimitive?.content)
        assertFalse("idToken" in o) // dicadangkan; kosong di v1

        val withToken = obj(ClientMessage.Hello(name = "x", deviceId = "d", idToken = "jwt").encode())
        assertEquals("jwt", withToken["idToken"]?.jsonPrimitive?.content)
    }

    @Test
    fun helloFallsBackToDefaultName() {
        val o = obj(ClientMessage.Hello(name = "   ", deviceId = "d").encode())
        assertEquals("Tamu", o["name"]?.jsonPrimitive?.content)
    }

    @Test
    fun syncAndByeEncode() {
        assertEquals("sync", obj(ClientMessage.Sync(123L).encode())["t"]?.jsonPrimitive?.content)
        assertEquals("123", obj(ClientMessage.Sync(123L).encode())["c0"]?.jsonPrimitive?.content)
        assertEquals("bye", obj(ClientMessage.Bye.encode())["t"]?.jsonPrimitive?.content)
    }

    @Test
    fun stateUpdateEncodesFlat() {
        val state = TogetherState(seq = 5, track = track(), playing = true, posMs = 1_500)
        val o = obj(ClientMessage.StateUpdate(state).encode())
        assertEquals("state", o["t"]?.jsonPrimitive?.content)
        assertEquals("5", o["seq"]?.jsonPrimitive?.content)
        assertEquals("true", o["playing"]?.jsonPrimitive?.content)
        assertEquals("1500", o["posMs"]?.jsonPrimitive?.content)
        assertEquals("t1", o["track"]?.jsonObject?.get("id")?.jsonPrimitive?.content)
        // stempel jam server (`s`) milik server: host tidak mengirimnya
        assertFalse("s" in o)
    }

    @Test
    fun stateWithoutTrackEncodesNull() {
        val o = obj(ClientMessage.StateUpdate(TogetherState(1, null, false, 0)).encode())
        assertEquals("null", o["track"]?.toString())
    }

    @Test
    fun queueIsTruncatedAndIndexGuarded() {
        val q = (0 until 150).map { track(id = "t$it") }
        val cut = TogetherState(1, q[0], true, 0, queue = q, index = 3).sanitized()
        assertEquals(TOGETHER_MAX_QUEUE, cut.queue?.size)
        assertEquals(3, cut.index)

        val outside = TogetherState(1, q[120], true, 0, queue = q, index = 120).sanitized()
        assertNull(outside.queue) // indeks jatuh di luar potongan: antrean tidak dikirim
        assertNull(outside.index)
        assertEquals("t120", outside.track?.id)
    }

    @Test
    fun negativePositionIsClamped() {
        val s = TogetherState(seq = -4, track = null, playing = false, posMs = -50).sanitized()
        assertEquals(0, s.seq)
        assertEquals(0, s.posMs)
    }

    // ---------- Track <-> TogetherTrack ----------

    @Test
    fun localTrackIsMarkedAndUrlStripped() {
        val local = Track(TrackId("loc1"), "Berkas", "A", "B", 100, null, "local:42", null)
        val t = local.toTogether()
        assertTrue(t.local)
        assertNull(t.externalUrl)
    }

    @Test
    fun nonHttpsUrlsAreDropped() {
        val tr = Track(TrackId("x"), "J", "A", "B", 0, "http://img", "http://x", "  ")
        val t = tr.toTogether()
        assertNull(t.coverUrl)
        assertNull(t.externalUrl)
        assertNull(t.durationSeconds) // 0 = tidak diketahui
        assertNull(t.isrc)
        assertFalse(t.local)
    }

    @Test
    fun togetherTrackMapsBackToTrackWithSameId() {
        val back = track(id = "ytpod:abc").toTrack()
        assertEquals("ytpod:abc", back.id.value)
        assertEquals("Lagu", back.title)
        assertEquals("Artis", back.artistText)
        assertEquals(200, back.durationSeconds)
    }

    // ---------- baca ----------

    @Test
    fun decodesWelcomeWithState() {
        val text =
            """{"t":"welcome","you":"m1","role":"guest",
            |"members":[{"id":"m0","name":"Host","role":"host"},{"id":"m1","name":"  Aku ","role":"guest","acct":false}],
            |"state":{"seq":7,"track":{"id":"t1","title":"Lagu","artist":"A","dur":180},"playing":true,"posMs":4000,"s":10000}}
            """.trimMargin().replace("\n", "")
        val msg = decodeServerMessage(text) as ServerMessage.Welcome
        assertEquals("m1", msg.you)
        assertEquals(TogetherRole.Guest, msg.role)
        assertEquals(2, msg.members.size)
        assertEquals("Aku", msg.members[1].name)
        assertEquals(TogetherRole.Host, msg.members[0].role)
        assertFalse(msg.members[0].acct)
        val st = assertNotNull(msg.state)
        assertEquals(7, st.seq)
        assertEquals(10_000L, st.serverMs)
        assertEquals(180, st.track?.durationSeconds)
    }

    @Test
    fun decodesWelcomeWithoutState() {
        val text = """{"t":"welcome","you":"m1","role":"host","members":[],"state":null}"""
        val msg = decodeServerMessage(text) as ServerMessage.Welcome
        assertNull(msg.state)
        assertEquals(TogetherRole.Host, msg.role)
    }

    @Test
    fun decodesSyncReplyStateMembersClosedAndError() {
        assertEquals(ServerMessage.SyncReply(5, 9), decodeServerMessage("""{"t":"sync","c0":5,"s":9}"""))
        val st = decodeServerMessage("""{"t":"state","seq":1,"track":null,"playing":false,"posMs":0,"s":3}""")
        assertTrue(st is ServerMessage.StateBroadcast)
        assertEquals(3L, (st as ServerMessage.StateBroadcast).state.serverMs)
        assertEquals(
            ServerMessage.Members(listOf(TogetherMember("a", "B", TogetherRole.Host))),
            decodeServerMessage("""{"t":"members","members":[{"id":"a","name":"B","role":"host"}]}"""),
        )
        assertEquals(ServerMessage.Closed("host_left"), decodeServerMessage("""{"t":"closed","reason":"host_left"}"""))
        assertEquals(ServerMessage.Closed("closed"), decodeServerMessage("""{"t":"closed"}"""))
        assertEquals(ServerMessage.Error("full", null), decodeServerMessage("""{"t":"err","code":"full"}"""))
        assertEquals(ServerMessage.Error("rate", "pelan"), decodeServerMessage("""{"t":"err","code":"rate","msg":"pelan"}"""))
    }

    @Test
    fun rejectsGarbage() {
        assertNull(decodeServerMessage(""))
        assertNull(decodeServerMessage("bukan json"))
        assertNull(decodeServerMessage("[1,2]"))
        assertNull(decodeServerMessage("""{"t":"aneh"}"""))
        assertNull(decodeServerMessage("""{"x":1}"""))
        assertNull(decodeServerMessage("""{"t":"sync","c0":"a","s":1}"""))
        assertNull(decodeServerMessage("""{"t":"err"}"""))
    }

    @Test
    fun rejectsOversizedMessage() {
        val padded = """{"t":"closed","reason":"${"x".repeat(TOGETHER_MAX_MESSAGE_CHARS)}"}"""
        assertNull(decodeServerMessage(padded))
    }

    @Test
    fun rejectsStateWithBrokenParts() {
        // posisi/seq/playing wajib
        assertNull(decodeServerMessage("""{"t":"state","track":null,"playing":true,"posMs":1}"""))
        assertNull(decodeServerMessage("""{"t":"state","seq":1,"track":null,"posMs":1}"""))
        assertNull(decodeServerMessage("""{"t":"state","seq":1,"track":null,"playing":true}"""))
        assertNull(decodeServerMessage("""{"t":"state","seq":-1,"track":null,"playing":true,"posMs":1}"""))
        // lagu tanpa judul atau tanpa id = seluruh pesan ditolak
        assertNull(decodeServerMessage("""{"t":"state","seq":1,"track":{"id":"a","title":" "},"playing":true,"posMs":1}"""))
        assertNull(decodeServerMessage("""{"t":"state","seq":1,"track":{"title":"x"},"playing":true,"posMs":1}"""))
        // indeks di luar antrean
        assertNull(
            decodeServerMessage(
                """{"t":"state","seq":1,"track":null,"playing":true,"posMs":1,"queue":[{"id":"a","title":"x"}],"index":4}""",
            ),
        )
    }

    @Test
    fun rejectsQueueOverLimitAndTooManyMembers() {
        val items = (0..TOGETHER_MAX_QUEUE).joinToString(",") { """{"id":"i$it","title":"x"}""" }
        assertNull(decodeServerMessage("""{"t":"state","seq":1,"track":null,"playing":false,"posMs":0,"queue":[$items]}"""))
        val members = (0..TOGETHER_MAX_MEMBERS).joinToString(",") { """{"id":"m$it","name":"n","role":"guest"}""" }
        assertNull(decodeServerMessage("""{"t":"members","members":[$members]}"""))
    }

    @Test
    fun unsafeUrlsInIncomingTracksAreDropped() {
        val text =
            """{"t":"state","seq":1,"playing":true,"posMs":0,
            |"track":{"id":"a","title":"x","cover":"http://evil","ext":"javascript:alert(1)"}}
            """.trimMargin().replace("\n", "")
        val st = (decodeServerMessage(text) as ServerMessage.StateBroadcast).state
        assertNull(st.track?.coverUrl)
        assertNull(st.track?.externalUrl)
    }

    @Test
    fun hostStateSurvivesEncodeThenDecodeAsBroadcast() {
        val original =
            TogetherState(
                seq = 12,
                track = track(),
                playing = true,
                posMs = 42_000,
                queue = listOf(track(id = "a"), track(id = "b")),
                index = 1,
                repeat = "all",
                shuffle = false,
                serverMs = 7_777,
            )
        // pesan host ("t":"state") memakai bentuk yang sama dengan siaran server
        val wire = ClientMessage.StateUpdate(original).encode()
        val back = (decodeServerMessage(wire) as ServerMessage.StateBroadcast).state
        assertEquals(original, back)
    }

    // ---------- saran playlist ----------

    @Test
    fun singleSuggestionEncodesWithoutTracksOrLabel() {
        val json = obj(ClientMessage.Suggest("s1", track("a")).encode())
        assertEquals("suggest", json["t"]!!.jsonPrimitive.content)
        assertNull(json["tracks"])
        assertNull(json["label"])
    }

    @Test
    fun playlistSuggestionRoundTripsThroughServerMessage() {
        val sent = obj(ClientMessage.Suggest("s2", track("a"), listOf(track("b"), track("c")), "  Santai  ").encode())
        // Server meneruskan apa adanya ke host sebagai `suggestion`.
        val wire = """{"t":"suggestion","sid":"s2","from":"m2","name":"Tamu","track":${sent["track"]},"tracks":${sent["tracks"]},"label":${sent["label"]}}"""
        val message = decodeServerMessage(wire) as ServerMessage.Suggestion
        assertEquals(listOf("a", "b", "c"), message.tracks.map { it.id })
        assertEquals("Santai", message.label)
    }

    @Test
    fun suggestionFromOldServerHasOnlyOneTrack() {
        val wire = """{"t":"suggestion","sid":"s3","from":"m2","name":"Tamu","track":${obj(ClientMessage.Suggest("s3", track("a")).encode())["track"]}}"""
        val message = decodeServerMessage(wire) as ServerMessage.Suggestion
        assertEquals(1, message.tracks.size)
        assertNull(message.label)
    }

    // ---------- mulai bareng + cap jam host ----------

    @Test
    fun readyMessageEncodesAndDecodes() {
        val o = obj(ClientMessage.Ready("t1").encode())
        assertEquals("ready", o["t"]?.jsonPrimitive?.content)
        assertEquals("t1", o["tid"]?.jsonPrimitive?.content)
        assertEquals(ServerMessage.Ready("t1", "m2"), decodeServerMessage("""{"t":"ready","tid":"t1","from":"m2"}"""))
        assertNull(decodeServerMessage("""{"t":"ready","tid":"","from":"m2"}"""))
        assertNull(decodeServerMessage("""{"t":"ready","tid":"t1"}"""))
    }

    @Test
    fun hostStampRoundTrips() {
        val o = obj(ClientMessage.StateUpdate(TogetherState(1, null, false, 0, hostMs = 123_456)).encode())
        assertEquals(123_456L, o["hs"]?.jsonPrimitive?.content?.toLong())
        val none = obj(ClientMessage.StateUpdate(TogetherState(1, null, false, 0)).encode())
        assertFalse(none.containsKey("hs"))
        val st = decodeServerMessage("""{"t":"state","seq":1,"track":null,"playing":false,"posMs":0,"s":300,"hs":250}""") as ServerMessage.StateBroadcast
        assertEquals(250L, st.state.hostMs)
        assertEquals(300L, st.state.serverMs)
    }

    @Test
    fun helloCarriesCapsAndOldHelloStillValid() {
        val o = obj(ClientMessage.Hello(name = "x", deviceId = "d").encode())
        val caps = (o["caps"] as kotlinx.serialization.json.JsonArray).map { it.jsonPrimitive.content }
        assertEquals(TOGETHER_CLIENT_CAPS, caps)
        val none = obj(ClientMessage.Hello(name = "x", deviceId = "d", caps = emptyList()).encode())
        assertFalse(none.containsKey("caps"))
    }

    @Test
    fun welcomeCapsAndMemberCapsAreParsedLeniently() {
        val text =
            """{"t":"welcome","you":"m1","role":"host","caps":["ready","vol","Bad Cap",5],
               "members":[{"id":"m1","name":"A","role":"host","caps":["ready","hs"]},{"id":"m2","name":"B","role":"guest"}]}"""
        val w = decodeServerMessage(text) as ServerMessage.Welcome
        assertEquals(setOf("ready", "vol"), w.caps)
        assertEquals(setOf("ready", "hs"), w.members[0].caps)
        assertTrue(w.members[1].caps.isEmpty()) // klien lama
        val old = decodeServerMessage("""{"t":"welcome","you":"m1","role":"host","members":[{"id":"m1","name":"A","role":"host"}]}""") as ServerMessage.Welcome
        assertTrue(old.caps.isEmpty())
    }

    @Test
    fun volumeRoundTripsAndOutOfRangeIsIgnored() {
        val o = obj(ClientMessage.StateUpdate(TogetherState(1, null, false, 0, volume = 40)).encode())
        assertEquals(40, o["vol"]?.jsonPrimitive?.content?.toInt())
        assertFalse(obj(ClientMessage.StateUpdate(TogetherState(1, null, false, 0)).encode()).containsKey("vol"))
        assertFalse(obj(ClientMessage.StateUpdate(TogetherState(1, null, false, 0, volume = 150)).encode()).containsKey("vol"))
        val ok = decodeServerMessage("""{"t":"state","seq":1,"track":null,"playing":false,"posMs":0,"vol":0}""") as ServerMessage.StateBroadcast
        assertEquals(0, ok.state.volume)
        val bad = decodeServerMessage("""{"t":"state","seq":1,"track":null,"playing":false,"posMs":0,"vol":101}""") as ServerMessage.StateBroadcast
        assertNull(bad.state.volume)
    }

    @Test
    fun restartingIsClampedAndDefaulted() {
        assertEquals(ServerMessage.Restarting(7_000), decodeServerMessage("""{"t":"restarting","retryMs":7000}"""))
        assertEquals(ServerMessage.Restarting(1_000), decodeServerMessage("""{"t":"restarting","retryMs":5}"""))
        assertEquals(ServerMessage.Restarting(60_000), decodeServerMessage("""{"t":"restarting","retryMs":999999}"""))
        assertEquals(ServerMessage.Restarting(5_000), decodeServerMessage("""{"t":"restarting"}"""))
    }

    @Test
    fun guestPermissionSettingsRoundTrip() {
        val sent = obj(ClientMessage.Settings(guestControl = true, guestRequests = false).encode())
        assertEquals("true", sent["guestControl"]!!.jsonPrimitive.content)
        assertEquals("false", sent["guestRequests"]!!.jsonPrimitive.content)
        assertFalse(sent.containsKey("approval"))
        val got = decodeServerMessage("""{"t":"settings","approval":false,"guestControl":true,"guestRequests":false}""") as ServerMessage.Settings
        assertEquals(true, got.guestControl)
        assertEquals(false, got.guestRequests)
        val old = decodeServerMessage("""{"t":"settings","approval":true}""") as ServerMessage.Settings
        assertNull(old.guestControl)
        assertNull(old.guestRequests)
    }

    @Test
    fun roomTitleAndPublicSettingsRoundTrip() {
        val sent = obj(ClientMessage.Settings(title = "  Ruang   malam ", isPublic = false).encode())
        assertEquals("settings", sent["t"]!!.jsonPrimitive.content)
        assertEquals("Ruang malam", sent["title"]!!.jsonPrimitive.content)
        assertEquals("false", sent["isPublic"]!!.jsonPrimitive.content)
        assertFalse(sent.containsKey("approval"))
        assertEquals("", cleanRoomTitle("   "))
        assertEquals(TOGETHER_MAX_ROOM_TITLE, cleanRoomTitle("x".repeat(200)).length)

        val settings = decodeServerMessage("""{"t":"settings","approval":false,"title":"Malam","isPublic":false}""") as ServerMessage.Settings
        assertEquals("Malam", settings.title)
        assertEquals(false, settings.isPublic)
        // server lama tidak mengirim kedua bidang: null = nilai yang ada dipertahankan
        val old = decodeServerMessage("""{"t":"settings","approval":true}""") as ServerMessage.Settings
        assertNull(old.title)
        assertNull(old.isPublic)

        val welcome =
            decodeServerMessage("""{"t":"welcome","you":"m1","role":"host","members":[{"id":"m1","name":"Aku","role":"host"}],"title":"Malam","isPublic":false}""") as ServerMessage.Welcome
        assertEquals("Malam", welcome.title)
        assertFalse(welcome.isPublic)
    }

    @Test
    fun newCodeMessagesRoundTrip() {
        assertEquals("newcode", obj(ClientMessage.NewCode.encode())["t"]!!.jsonPrimitive.content)
        assertEquals(ServerMessage.CodeChanged("xyz789"), decodeServerMessage("""{"t":"code","code":"XYZ-789"}"""))
        assertNull(decodeServerMessage("""{"t":"code","code":"bad"}"""))
    }
}
