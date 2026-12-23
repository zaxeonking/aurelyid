package id.my.aurely.shared.together

import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.TrackId
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

const val TOGETHER_PROTOCOL_VERSION: Int = 1

const val TOGETHER_MAX_MESSAGE_CHARS: Int = 128_000
const val TOGETHER_MAX_QUEUE: Int = 24

/** Batas terima tetap 100 (sama dengan server), supaya state dari host APK lama tidak ditolak. */
const val TOGETHER_MAX_QUEUE_IN: Int = 100
const val TOGETHER_MAX_MEMBERS: Int = 100

const val TOGETHER_MAX_CHAT: Int = 300

const val TOGETHER_MAX_CHAT_LOG: Int = 100

const val TOGETHER_MAX_URL: Int = 500

const val TOGETHER_MAX_MID: Int = 40

const val TOGETHER_MAX_QUOTE: Int = 80

val TOGETHER_REACTIONS: List<String> =
    listOf("\uD83D\uDC4D", "\u2764\uFE0F", "\uD83D\uDE02", "\uD83D\uDE2E", "\uD83D\uDE22", "\uD83D\uDD25")
const val TOGETHER_MAX_NAME: Int = 24
const val TOGETHER_ROOM_CODE_LENGTH: Int = 6

const val TOGETHER_MAX_ROOM_TITLE: Int = 80

const val TOGETHER_MAX_PENDING: Int = 4

const val TOGETHER_MAX_SID: Int = 40

const val TOGETHER_MAX_SUGGEST_TRACKS: Int = 25

const val TOGETHER_MAX_SUGGEST_LABEL: Int = 60

private const val MAX_TEXT = 200
private const val MAX_URL = 500
private const val MAX_ID = 200

private const val ROOM_CODE_ALPHABET = "23456789abcdefghjkmnpqrstuvwxyz"

private val json = Json

fun normalizeRoomCode(input: String): String? {
    val code = input.lowercase().filter { it != ' ' && it != '-' }
    if (code.length != TOGETHER_ROOM_CODE_LENGTH) return null
    return code.takeIf { c -> c.all { it in ROOM_CODE_ALPHABET } }
}

fun cleanMemberName(raw: String): String? {
    val noControl = raw.filter { it.code >= 32 && it.code != 127 }
    val tidy = noControl.trim().split(' ').filter { it.isNotEmpty() }.joinToString(" ")
    if (tidy.isEmpty()) return null
    return if (tidy.length > TOGETHER_MAX_NAME) tidy.substring(0, TOGETHER_MAX_NAME).trimEnd() else tidy
}

fun cleanRoomTitle(raw: String): String {
    val noControl = raw.map { if (it.code < 32 || it.code == 127) ' ' else it }.joinToString("")
    val tidy = noControl.trim().split(' ').filter { it.isNotEmpty() }.joinToString(" ")
    return if (tidy.length > TOGETHER_MAX_ROOM_TITLE) tidy.substring(0, TOGETHER_MAX_ROOM_TITLE).trimEnd() else tidy
}

enum class TogetherRole(
    val wire: String,
) {
    Host("host"),
    Guest("guest"),
    ;

    companion object {
        fun fromWire(value: String?): TogetherRole? = entries.firstOrNull { it.wire == value }
    }
}

data class TogetherTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationSeconds: Int?,
    val coverUrl: String?,
    val externalUrl: String?,
    val isrc: String?,
    val local: Boolean = false,
) {
    fun toTrack(): Track =
        Track(
            id = TrackId(id),
            title = title,
            artistText = artist,
            album = album,
            durationSeconds = durationSeconds,
            coverUrl = coverUrl,
            externalUrl = externalUrl,
            isrc = isrc,
        )
}

private fun clip(
    text: String,
    max: Int,
): String = if (text.length > max) text.substring(0, max) else text

fun Track.toTogether(): TogetherTrack {
    val isLocal = externalUrl?.startsWith("local:") == true
    return TogetherTrack(
        id = clip(id.value, MAX_ID),
        title = clip(title.trim(), MAX_TEXT),
        artist = clip(artistText.trim(), MAX_TEXT),
        album = clip(album.trim(), MAX_TEXT),
        durationSeconds = durationSeconds?.takeIf { it > 0 },
        coverUrl = coverUrl?.takeIf { it.startsWith("https://") && it.length <= MAX_URL },
        externalUrl = if (isLocal) null else externalUrl?.takeIf { it.startsWith("https://") && it.length <= MAX_URL },
        isrc = isrc?.takeIf { it.isNotBlank() }?.let { clip(it, 20) },
        local = isLocal,
    )
}

data class TogetherState(
    val seq: Long,
    val track: TogetherTrack?,
    val playing: Boolean,
    val posMs: Long,
    val queue: List<TogetherTrack>? = null,
    val index: Int? = null,
    val repeat: String? = null,
    val shuffle: Boolean? = null,
    val serverMs: Long? = null,
    val hostMs: Long? = null,
    val volume: Int? = null,
)

fun TogetherState.sanitized(): TogetherState {
    val q = queue ?: return copy(posMs = posMs.coerceAtLeast(0), seq = seq.coerceAtLeast(0))
    val cut = if (q.size > TOGETHER_MAX_QUEUE) q.take(TOGETHER_MAX_QUEUE) else q
    val idx = index
    val keep = idx == null || idx in cut.indices
    return copy(
        queue = if (keep) cut else null,
        index = if (keep) idx else null,
        posMs = posMs.coerceAtLeast(0),
        seq = seq.coerceAtLeast(0),
    )
}

data class TogetherMember(
    val id: String,
    val name: String,
    val role: TogetherRole,
    val acct: Boolean = false,
    val avatar: String? = null,
    val face: String? = null,
    val muted: Boolean = false,
    val caps: Set<String> = emptySet(),
    val fid: String? = null,
)

val TOGETHER_CLIENT_CAPS: List<String> = listOf("ready", "hs", "vol", "restart")

const val CAP_READY: String = "ready"

const val CAP_VOLUME: String = "vol"

const val TOGETHER_MAX_CAPS: Int = 8

const val TOGETHER_MAX_FACE: Int = 16

val TOGETHER_FACES: List<String> =
    listOf(
        "\uD83C\uDFA7", "\uD83C\uDFB8", "\uD83C\uDFB9", "\uD83C\uDFA4", "\uD83E\uDD41", "\uD83C\uDFB7",
        "\uD83E\uDEA9", "\uD83C\uDF19", "\uD83D\uDD25", "\uD83C\uDF34", "\uD83D\uDC31", "\uD83E\uDD8A",
        "\uD83C\uDF00", "\uD83C\uDF1F", "\uD83E\uDEBD", "\uD83E\uDDCA", "\u26CF", "\uD83D\uDDE1",
        "\uD83D\uDCD6", "\uD83D\uDC80", "\uD83D\uDFE2", "\uD83D\uDEE1",
    )

fun firstNameOf(raw: String): String? = cleanMemberName(raw)?.split(' ')?.firstOrNull()?.let { cleanMemberName(it) }

data class TogetherJoinRequest(
    val id: String,
    val name: String,
)

sealed interface ClientMessage {
    data class Hello(
        val name: String,
        val deviceId: String,
        val hostToken: String? = null,
        val idToken: String? = null,
        val version: Int = TOGETHER_PROTOCOL_VERSION,
        val face: String? = null,
        val caps: List<String> = TOGETHER_CLIENT_CAPS,
    ) : ClientMessage

    data class Sync(
        val c0: Long,
    ) : ClientMessage

    data class StateUpdate(
        val state: TogetherState,
    ) : ClientMessage

    data object Bye : ClientMessage

    data class Ready(
        val tid: String,
    ) : ClientMessage

    data class Settings(
        val approval: Boolean? = null,
        val accountsOnly: Boolean? = null,
        val chat: Boolean? = null,
        val title: String? = null,
        val isPublic: Boolean? = null,
        val guestControl: Boolean? = null,
        val guestRequests: Boolean? = null,
    ) : ClientMessage

    data object NewCode : ClientMessage

    data class Chat(
        val text: String,
        val link: String? = null,
        val reply: String? = null,
    ) : ClientMessage

    data class Report(
        val mid: String,
    ) : ClientMessage

    data class Profile(
        val summary: PublicProfileSummary,
    ) : ClientMessage

    data class ProfileGet(
        val id: String,
    ) : ClientMessage

    data class React(
        val mid: String,
        val emoji: String,
    ) : ClientMessage

    data class Mute(
        val id: String,
        val muted: Boolean,
    ) : ClientMessage

    data class Decide(
        val id: String,
        val allow: Boolean,
    ) : ClientMessage

    data class Kick(
        val id: String,
    ) : ClientMessage

    data class Transfer(
        val id: String,
    ) : ClientMessage

    data class Suggest(
        val sid: String,
        val track: TogetherTrack,
        val more: List<TogetherTrack> = emptyList(),
        val label: String? = null,
    ) : ClientMessage

    data class Control(
        val act: String,
        val posMs: Long? = null,
    ) : ClientMessage

    data class SuggestReply(
        val sid: String,
        val to: String,
        val accept: Boolean,
    ) : ClientMessage
}

sealed interface ServerMessage {
    data class Welcome(
        val you: String,
        val role: TogetherRole,
        val members: List<TogetherMember>,
        val state: TogetherState?,
        val approval: Boolean = false,
        val requests: List<TogetherJoinRequest> = emptyList(),
        val accountsOnly: Boolean = false,
        val chat: Boolean = true,
        val guestControl: Boolean = false,
        val guestRequests: Boolean = true,
        val title: String = "",
        val isPublic: Boolean = true,
        val chatLog: List<TogetherChatMessage> = emptyList(),
        val caps: Set<String> = emptySet(),
    ) : ServerMessage

    data class SyncReply(
        val c0: Long,
        val s: Long,
    ) : ServerMessage

    data class StateBroadcast(
        val state: TogetherState,
    ) : ServerMessage

    data class Members(
        val members: List<TogetherMember>,
    ) : ServerMessage

    data class Closed(
        val reason: String,
    ) : ServerMessage

    data class Error(
        val code: String,
        val message: String?,
    ) : ServerMessage

    data object Pending : ServerMessage

    data class Requests(
        val list: List<TogetherJoinRequest>,
    ) : ServerMessage

    data class Settings(
        val approval: Boolean,
        val accountsOnly: Boolean = false,
        val chat: Boolean = true,
        val title: String? = null,
        val isPublic: Boolean? = null,
        val guestControl: Boolean? = null,
        val guestRequests: Boolean? = null,
    ) : ServerMessage

    data class CodeChanged(
        val code: String,
    ) : ServerMessage

    data class Chat(
        val message: TogetherChatMessage,
    ) : ServerMessage

    data class Reaction(
        val mid: String,
        val emoji: String,
        val from: String,
        val on: Boolean,
    ) : ServerMessage

    data class Suggestion(
        val sid: String,
        val from: String,
        val name: String,
        val track: TogetherTrack,
        val more: List<TogetherTrack> = emptyList(),
        val label: String? = null,
    ) : ServerMessage {
        val tracks: List<TogetherTrack> get() = listOf(track) + more
    }

    data class Restarting(
        val retryMs: Long,
    ) : ServerMessage

    data class Ready(
        val tid: String,
        val from: String,
    ) : ServerMessage

    data class Control(
        val from: String,
        val name: String,
        val act: String,
        val posMs: Long?,
    ) : ServerMessage

    data class SuggestResult(
        val sid: String,
        val accept: Boolean,
    ) : ServerMessage

    data class RoleChanged(
        val role: TogetherRole,
        val hostToken: String?,
        val seq: Long,
    ) : ServerMessage
}

private fun TogetherTrack.toJson(): JsonObject =
    buildJsonObject {
        put("id", id)
        put("title", title)
        if (artist.isNotEmpty()) put("artist", artist)
        if (album.isNotEmpty()) put("album", album)
        durationSeconds?.let { put("dur", it) }
        coverUrl?.let { put("cover", it) }
        externalUrl?.let { put("ext", it) }
        isrc?.let { put("isrc", it) }
        if (local) put("local", true)
    }

internal fun TogetherState.toJson(): JsonObject {
    val s = sanitized()
    return buildJsonObject {
        put("seq", s.seq)
        put("track", s.track?.toJson() ?: JsonNull)
        put("playing", s.playing)
        put("posMs", s.posMs)
        s.queue?.let { q -> put("queue", buildJsonArray { q.forEach { add(it.toJson()) } }) }
        s.index?.let { put("index", it) }
        s.repeat?.let { put("repeat", it) }
        s.shuffle?.let { put("shuffle", it) }
        s.serverMs?.let { put("s", it) }
        s.hostMs?.takeIf { it > 0 }?.let { put("hs", it) }
        s.volume?.takeIf { it in 0..100 }?.let { put("vol", it) }
    }
}

fun ClientMessage.encode(): String =
    when (this) {
        is ClientMessage.Hello ->
            buildJsonObject {
                put("t", "hello")
                put("v", version)
                put("name", cleanMemberName(name) ?: "Tamu")
                put("deviceId", deviceId)
                hostToken?.let { put("hostToken", it) }
                idToken?.let { put("idToken", it) }
                face?.takeIf { it.isNotEmpty() && it.length <= TOGETHER_MAX_FACE }?.let { put("face", it) }
                if (caps.isNotEmpty()) put("caps", buildJsonArray { caps.take(TOGETHER_MAX_CAPS).forEach { add(JsonPrimitive(it)) } })
            }
        is ClientMessage.Sync ->
            buildJsonObject {
                put("t", "sync")
                put("c0", c0)
            }
        is ClientMessage.StateUpdate ->
            buildJsonObject {
                put("t", "state")
                state.toJson().forEach { (k, v) -> put(k, v) }
            }
        ClientMessage.Bye -> buildJsonObject { put("t", "bye") }
        is ClientMessage.Ready ->
            buildJsonObject {
                put("t", "ready")
                put("tid", tid)
            }
        is ClientMessage.Settings ->
            buildJsonObject {
                put("t", "settings")
                approval?.let { put("approval", it) }
                accountsOnly?.let { put("accountsOnly", it) }
                chat?.let { put("chat", it) }
                title?.let { put("title", cleanRoomTitle(it)) }
                isPublic?.let { put("isPublic", it) }
                guestControl?.let { put("guestControl", it) }
                guestRequests?.let { put("guestRequests", it) }
            }
        ClientMessage.NewCode -> buildJsonObject { put("t", "newcode") }
        is ClientMessage.Chat ->
            buildJsonObject {
                put("t", "chat")
                put("text", clip(text.trim(), TOGETHER_MAX_CHAT))
                link?.takeIf { it.startsWith("https://") && it.length <= TOGETHER_MAX_URL }?.let { put("link", it) }
                reply?.takeIf { it.isNotEmpty() && it.length <= TOGETHER_MAX_MID }?.let { put("reply", it) }
            }
        is ClientMessage.Report ->
            buildJsonObject {
                put("t", "report")
                put("mid", mid.take(TOGETHER_MAX_MID))
            }
        is ClientMessage.Profile ->
            buildJsonObject {
                put("t", "profile")
                summary.handle?.let { put("handle", it.take(24)) }
                put("libSongs", summary.libSongs.coerceIn(0, 10_000_000))
                put("libLists", summary.libLists.coerceIn(0, 10_000_000))
                put("libLikes", summary.libLikes.coerceIn(0, 10_000_000))
                put("totalPlays", summary.totalPlays.coerceIn(0, 10_000_000))
                summary.topArtist?.takeIf { it.isNotBlank() }?.let { put("topArtist", it.take(60)) }
                summary.persona?.takeIf { it.isNotBlank() }?.let { put("persona", it.take(24)) }
                if (summary.hourly.size == 24) put("hourly", JsonArray(summary.hourly.map { JsonPrimitive(it.coerceIn(0, 1_000_000)) }))
                if (summary.weekly.size == 7) put("weekly", JsonArray(summary.weekly.map { JsonPrimitive(it.coerceIn(0, 1_000_000)) }))
                put("uniqueTracks", summary.uniqueTracks.coerceIn(0, 10_000_000))
                put("uniqueArtists", summary.uniqueArtists.coerceIn(0, 10_000_000))
                put("activeDays", summary.activeDays.coerceIn(0, 366))
                put("newTracks", summary.newTracks.coerceIn(0, 10_000_000))
                put("minutes", summary.minutes.coerceIn(0, 10_000_000))
                put("plays", summary.plays.coerceIn(0, 10_000_000))
                put(
                    "songs",
                    buildJsonArray {
                        summary.songs.take(PROFILE_MAX_SONGS).forEach { s ->
                            add(
                                buildJsonObject {
                                    put("title", s.title.take(80))
                                    put("artist", s.artist.take(80))
                                    put("count", s.count.coerceIn(0, 1_000_000))
                                    s.cover?.takeIf { it.startsWith("https://") && it.length <= MAX_URL }?.let { put("cover", it) }
                                },
                            )
                        }
                    },
                )
                put(
                    "artists",
                    buildJsonArray {
                        summary.artists.take(PROFILE_MAX_ARTISTS).forEach { a ->
                            add(
                                buildJsonObject {
                                    put("name", a.name.take(60))
                                    put("count", a.count.coerceIn(0, 1_000_000))
                                    a.img?.takeIf { it.startsWith("https://") && it.length <= MAX_URL }?.let { put("img", it) }
                                },
                            )
                        }
                    },
                )
            }
        is ClientMessage.ProfileGet ->
            buildJsonObject {
                put("t", "pget")
                put("id", id.take(MAX_ID))
            }
        is ClientMessage.React ->
            buildJsonObject {
                put("t", "react")
                put("mid", mid)
                put("emoji", emoji)
            }
        is ClientMessage.Mute ->
            buildJsonObject {
                put("t", "mute")
                put("id", id)
                put("muted", muted)
            }
        is ClientMessage.Decide ->
            buildJsonObject {
                put("t", "decide")
                put("id", id)
                put("allow", allow)
            }
        is ClientMessage.Kick ->
            buildJsonObject {
                put("t", "kick")
                put("id", id)
            }
        is ClientMessage.Transfer ->
            buildJsonObject {
                put("t", "transfer")
                put("id", id)
            }
        is ClientMessage.Suggest ->
            buildJsonObject {
                put("t", "suggest")
                put("sid", sid)
                put("track", track.toJson())
                if (more.isNotEmpty()) put("tracks", buildJsonArray { (listOf(track) + more).forEach { add(it.toJson()) } })
                if (!label.isNullOrBlank()) put("label", clip(label.trim(), TOGETHER_MAX_SUGGEST_LABEL))
            }
        is ClientMessage.Control ->
            buildJsonObject {
                put("t", "ctl")
                put("act", act)
                posMs?.let { put("pos", it) }
            }
        is ClientMessage.SuggestReply ->
            buildJsonObject {
                put("t", "suggest_reply")
                put("sid", sid)
                put("to", to)
                put("accept", accept)
            }
    }.toString()

private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull && it.isString }?.contentOrNull

private fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull && !it.isString }?.longOrNull

private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull && !it.isString }?.intOrNull

private fun JsonObject.bool(key: String): Boolean? =
    (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull && !it.isString }?.booleanOrNull

private fun parseTrack(element: JsonElement?): TogetherTrack? {
    val obj = element as? JsonObject ?: return null
    val id = obj.text("id")?.takeIf { it.isNotBlank() && it.length <= MAX_ID } ?: return null
    val title = obj.text("title")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return TogetherTrack(
        id = id,
        title = clip(title, MAX_TEXT),
        artist = clip(obj.text("artist").orEmpty().trim(), MAX_TEXT),
        album = clip(obj.text("album").orEmpty().trim(), MAX_TEXT),
        durationSeconds = obj.int("dur")?.takeIf { it > 0 },
        coverUrl = obj.text("cover")?.takeIf { it.startsWith("https://") && it.length <= MAX_URL },
        externalUrl = obj.text("ext")?.takeIf { it.startsWith("https://") && it.length <= MAX_URL },
        isrc = obj.text("isrc")?.takeIf { it.isNotBlank() }?.let { clip(it, 20) },
        local = obj.bool("local") == true,
    )
}

internal fun parseState(obj: JsonObject): TogetherState? {
    val seq = obj.long("seq")?.takeIf { it >= 0 } ?: return null
    val playing = obj.bool("playing") ?: return null
    val posMs = obj.long("posMs")?.coerceAtLeast(0) ?: return null
    val trackElement = obj["track"]
    val track =
        if (trackElement == null || trackElement is JsonNull) {
            null
        } else {
            parseTrack(trackElement) ?: return null
        }
    val queueElement = obj["queue"]
    val queue =
        if (queueElement == null || queueElement is JsonNull) {
            null
        } else {
            val array = queueElement as? JsonArray ?: return null
            if (array.size > TOGETHER_MAX_QUEUE_IN) return null
            array.map { parseTrack(it) ?: return null }
        }
    val index = obj.int("index")?.takeIf { it >= 0 }
    if (queue != null && index != null && index !in queue.indices) return null
    return TogetherState(
        seq = seq,
        track = track,
        playing = playing,
        posMs = posMs,
        queue = queue,
        index = index,
        repeat = obj.text("repeat")?.takeIf { it.length <= 8 },
        shuffle = obj.bool("shuffle"),
        serverMs = obj.long("s"),
        hostMs = obj.long("hs")?.takeIf { it > 0 },
        volume = obj.int("vol")?.takeIf { it in 0..100 },
    )
}

private fun parseSuggestMore(
    element: JsonElement?,
    first: JsonElement?,
): List<TogetherTrack> {
    val array = element as? JsonArray ?: return emptyList()
    val firstId = parseTrack(first)?.id
    return array
        .asSequence()
        .mapNotNull { parseTrack(it) }
        .filter { !it.local && it.id != firstId }
        .take(TOGETHER_MAX_SUGGEST_TRACKS - 1)
        .toList()
}

private fun attachmentKind(wire: String?): TogetherAttachmentKind? =
    when (wire) {
        "image" -> TogetherAttachmentKind.Image
        "link" -> TogetherAttachmentKind.Link
        else -> null
    }

private fun parseChatAttachment(element: JsonElement?): TogetherChatAttachment? {
    val o = element as? JsonObject ?: return null
    val kind = attachmentKind(o.text("k")) ?: return null
    val url = o.text("url")?.takeIf { it.startsWith("https://") && it.length <= TOGETHER_MAX_URL && it.none { ch -> ch.code <= 32 || ch.code == 127 } } ?: return null
    return TogetherChatAttachment(kind, url)
}

private fun parseChatQuote(element: JsonElement?): TogetherChatQuote? {
    val o = element as? JsonObject ?: return null
    return TogetherChatQuote(
        mid = o.text("mid")?.takeIf { it.isNotBlank() && it.length <= TOGETHER_MAX_MID } ?: return null,
        name = o.text("name")?.takeIf { it.isNotBlank() }?.take(TOGETHER_MAX_NAME) ?: "?",
        text = clip(o.text("text").orEmpty(), TOGETHER_MAX_QUOTE),
        kind = attachmentKind(o.text("k")),
    )
}

private fun parseReactions(element: JsonElement?): Map<String, List<String>> {
    val o = element as? JsonObject ?: return emptyMap()
    val out = LinkedHashMap<String, List<String>>()
    for ((emoji, value) in o) {
        if (emoji !in TOGETHER_REACTIONS) continue
        val ids =
            (value as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p !is JsonNull && p.isString }?.contentOrNull }
                .filter { it.isNotBlank() && it.length <= MAX_ID }
                .distinct()
                .take(TOGETHER_MAX_MEMBERS)
        if (ids.isNotEmpty()) out[emoji] = ids
    }
    return out
}

private const val FID_LENGTH = 12

private fun parseChatLine(o: JsonObject): TogetherChatMessage? {
    val attachment = parseChatAttachment(o["att"])
    val text = o.text("text")?.trim().orEmpty()
    if (text.isEmpty() && attachment == null) return null
    return TogetherChatMessage(
        n = o.long("n") ?: 0L,
        fromId = o.text("from")?.takeIf { it.isNotBlank() && it.length <= MAX_ID } ?: return null,
        name = o.text("name")?.takeIf { it.isNotBlank() }?.take(TOGETHER_MAX_NAME) ?: "?",
        text = clip(text, TOGETHER_MAX_CHAT),
        tsMs = o.long("ts") ?: 0L,
        mid = o.text("mid")?.takeIf { it.isNotBlank() && it.length <= TOGETHER_MAX_MID }.orEmpty(),
        attachment = attachment,
        reply = parseChatQuote(o["re"]),
        reactions = parseReactions(o["reacts"]),
        fid = o.text("fid")?.takeIf { it.length == FID_LENGTH },
        avatar = o.text("avatar")?.takeIf { it.startsWith("https://") && it.length <= MAX_URL },
        face = o.text("face")?.takeIf { it.length <= TOGETHER_MAX_FACE && it.none { ch -> ch.code < 32 || ch.code == 127 } },
    )
}

private fun parseChatLog(element: JsonElement?): List<TogetherChatMessage> =
    (element as? JsonArray).orEmpty().take(TOGETHER_MAX_CHAT_LOG).mapNotNull { (it as? JsonObject)?.let(::parseChatLine) }

private fun parseMembers(element: JsonElement?): List<TogetherMember>? {
    val array = element as? JsonArray ?: return null
    if (array.size > TOGETHER_MAX_MEMBERS) return null
    return array.map { e ->
        val o = e as? JsonObject ?: return null
        TogetherMember(
            id = o.text("id")?.takeIf { it.isNotBlank() && it.length <= MAX_ID } ?: return null,
            name = cleanMemberName(o.text("name").orEmpty()) ?: "Tamu",
            role = TogetherRole.fromWire(o.text("role")) ?: return null,
            acct = o.bool("acct") == true,
            avatar = o.text("avatar")?.takeIf { it.startsWith("https://") && it.length <= MAX_URL },
            face = o.text("face")?.takeIf { it.length <= TOGETHER_MAX_FACE && it.none { ch -> ch.code < 32 || ch.code == 127 } },
            muted = o.bool("muted") == true,
            caps = parseCaps(o["caps"]),
            fid = o.text("fid")?.takeIf { it.length == FID_LENGTH },
        )
    }
}

private fun parseCaps(element: JsonElement?): Set<String> {
    val array = element as? JsonArray ?: return emptySet()
    return array
        .mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
        .filter { it.length in 1..16 && it.all { ch -> ch in 'a'..'z' || ch in '0'..'9' || ch == '_' } }
        .take(TOGETHER_MAX_CAPS)
        .toSet()
}

private fun parseRequests(element: JsonElement?): List<TogetherJoinRequest>? {
    val array = element as? JsonArray ?: return null
    if (array.size > TOGETHER_MAX_PENDING) return null
    return array.map { e ->
        val o = e as? JsonObject ?: return null
        TogetherJoinRequest(
            id = o.text("id")?.takeIf { it.isNotBlank() && it.length <= MAX_ID } ?: return null,
            name = cleanMemberName(o.text("name").orEmpty()) ?: "Tamu",
        )
    }
}

fun decodeServerMessage(text: String): ServerMessage? {
    if (text.length > TOGETHER_MAX_MESSAGE_CHARS) return null
    val parsed: JsonElement? =
        try {
            json.parseToJsonElement(text)
        } catch (_: IllegalArgumentException) {
            null
        }
    val obj = parsed as? JsonObject ?: return null
    return when (obj.text("t")) {
        "welcome" -> {
            val you = obj.text("you")?.takeIf { it.isNotBlank() } ?: return null
            val role = TogetherRole.fromWire(obj.text("role")) ?: return null
            val members = parseMembers(obj["members"]) ?: return null
            val stateElement = obj["state"]
            val state =
                if (stateElement == null || stateElement is JsonNull) {
                    null
                } else {
                    parseState(stateElement as? JsonObject ?: return null) ?: return null
                }
            ServerMessage.Welcome(
                you,
                role,
                members,
                state,
                obj.bool("approval") == true,
                parseRequests(obj["requests"]).orEmpty(),
                accountsOnly = obj.bool("accountsOnly") == true,
                chat = obj.bool("chat") != false,
                guestControl = obj.bool("guestControl") == true,
                guestRequests = obj.bool("guestRequests") != false,
                title = cleanRoomTitle(obj.text("title").orEmpty()),
                isPublic = obj.bool("isPublic") != false,
                chatLog = parseChatLog(obj["chatLog"]),
                caps = parseCaps(obj["caps"]),
            )
        }
        "sync" -> ServerMessage.SyncReply(obj.long("c0") ?: return null, obj.long("s") ?: return null)
        "state" -> ServerMessage.StateBroadcast(parseState(obj) ?: return null)
        "members" -> ServerMessage.Members(parseMembers(obj["members"]) ?: return null)
        "closed" -> ServerMessage.Closed(obj.text("reason")?.takeIf { it.isNotBlank() } ?: "closed")
        "err" -> ServerMessage.Error(obj.text("code")?.takeIf { it.isNotBlank() } ?: return null, obj.text("msg"))
        "pending" -> ServerMessage.Pending
        "requests" -> ServerMessage.Requests(parseRequests(obj["list"]) ?: return null)
        "settings" ->
            ServerMessage.Settings(
                approval = obj.bool("approval") ?: return null,
                accountsOnly = obj.bool("accountsOnly") == true,
                chat = obj.bool("chat") != false,
                title = obj.text("title")?.let { cleanRoomTitle(it) },
                isPublic = obj.bool("isPublic"),
                guestControl = obj.bool("guestControl"),
                guestRequests = obj.bool("guestRequests"),
            )
        "code" -> ServerMessage.CodeChanged(normalizeRoomCode(obj.text("code").orEmpty()) ?: return null)
        "chat" -> ServerMessage.Chat(parseChatLine(obj) ?: return null)
        "react" ->
            ServerMessage.Reaction(
                mid = obj.text("mid")?.takeIf { it.isNotBlank() && it.length <= TOGETHER_MAX_MID } ?: return null,
                emoji = obj.text("emoji")?.takeIf { it in TOGETHER_REACTIONS } ?: return null,
                from = obj.text("from")?.takeIf { it.isNotBlank() && it.length <= MAX_ID } ?: return null,
                on = obj.bool("on") ?: return null,
            )
        "suggestion" ->
            ServerMessage.Suggestion(
                sid = obj.text("sid")?.takeIf { it.isNotBlank() && it.length <= TOGETHER_MAX_SID } ?: return null,
                from = obj.text("from")?.takeIf { it.isNotBlank() && it.length <= MAX_ID } ?: return null,
                name = cleanMemberName(obj.text("name").orEmpty()) ?: "Tamu",
                track = parseTrack(obj["track"])?.takeIf { !it.local } ?: return null,
                more = parseSuggestMore(obj["tracks"], obj["track"]),
                label = obj.text("label")?.let { clip(it.trim(), TOGETHER_MAX_SUGGEST_LABEL) }?.takeIf { it.isNotBlank() },
            )
        "ready" ->
            ServerMessage.Ready(
                tid = obj.text("tid")?.takeIf { it.isNotBlank() && it.length <= MAX_ID } ?: return null,
                from = obj.text("from")?.takeIf { it.isNotBlank() && it.length <= MAX_ID } ?: return null,
            )
        "restarting" -> ServerMessage.Restarting((obj.long("retryMs") ?: 5_000L).coerceIn(1_000L, 60_000L))
        "ctl" ->
            ServerMessage.Control(
                from = obj.text("from")?.takeIf { it.isNotBlank() && it.length <= MAX_ID } ?: return null,
                name = cleanMemberName(obj.text("name").orEmpty()) ?: "Tamu",
                act = obj.text("act")?.takeIf { it in TOGETHER_CONTROL_ACTS } ?: return null,
                posMs = obj.long("pos")?.takeIf { it >= 0 },
            )
        "suggest_result" ->
            ServerMessage.SuggestResult(
                sid = obj.text("sid")?.takeIf { it.isNotBlank() && it.length <= TOGETHER_MAX_SID } ?: return null,
                accept = obj.bool("accept") ?: return null,
            )
        "role" -> {
            val newRole = TogetherRole.fromWire(obj.text("role")) ?: return null
            val token = obj.text("hostToken")?.takeIf { it.length in 16..256 }
            if (newRole == TogetherRole.Host && token == null) return null
            ServerMessage.RoleChanged(newRole, token, obj.long("seq")?.coerceAtLeast(0) ?: 0L)
        }
        else -> null
    }
}

val TOGETHER_CONTROL_ACTS: Set<String> = setOf("pause", "resume", "toggle", "next", "prev", "seek")

sealed interface PublicChatServerMessage {
    data class Welcome(
        val you: String,
        val acct: Boolean,
        val online: Int,
        val log: List<TogetherChatMessage>,
    ) : PublicChatServerMessage

    data class Online(
        val count: Int,
    ) : PublicChatServerMessage

    data class Line(
        val message: TogetherChatMessage,
    ) : PublicChatServerMessage

    data class Profile(
        val id: String,
        val profile: PublicProfile?,
    ) : PublicChatServerMessage

    data class Closed(
        val reason: String,
    ) : PublicChatServerMessage

    data class Error(
        val code: String,
    ) : PublicChatServerMessage
}

fun decodePublicChatMessage(text: String): PublicChatServerMessage? {
    if (text.length > TOGETHER_MAX_MESSAGE_CHARS) return null
    val parsed: JsonElement? =
        try {
            json.parseToJsonElement(text)
        } catch (_: IllegalArgumentException) {
            null
        }
    val obj = parsed as? JsonObject ?: return null
    return when (obj.text("t")) {
        "pwelcome" ->
            PublicChatServerMessage.Welcome(
                you = obj.text("you")?.takeIf { it.isNotBlank() && it.length <= MAX_ID } ?: return null,
                acct = obj.bool("acct") == true,
                online = (obj.int("online") ?: 0).coerceAtLeast(0),
                log = parseChatLog(obj["log"]),
            )
        "pprofile" -> {
            val id = obj.text("id")?.takeIf { it.isNotBlank() && it.length <= MAX_ID } ?: return null
            PublicChatServerMessage.Profile(id, if (obj.bool("none") == true) null else parsePublicProfile(id, obj))
        }
        "online" -> PublicChatServerMessage.Online((obj.int("n") ?: return null).coerceAtLeast(0))
        "chat" -> PublicChatServerMessage.Line(parseChatLine(obj) ?: return null)
        "closed" -> PublicChatServerMessage.Closed(obj.text("reason")?.take(40).orEmpty())
        "err" -> PublicChatServerMessage.Error(obj.text("code")?.take(40).orEmpty())
        else -> null
    }
}

private fun parseProfileSongs(element: JsonElement?): List<PublicProfileSong> =
    (element as? JsonArray).orEmpty().take(PROFILE_MAX_SONGS).mapNotNull { e ->
        val o = e as? JsonObject ?: return@mapNotNull null
        val title = o.text("title")?.trim()?.takeIf { it.isNotEmpty() }?.take(80) ?: return@mapNotNull null
        PublicProfileSong(
            title,
            o.text("artist").orEmpty().take(80),
            o.text("cover")?.takeIf { it.startsWith("https://") && it.length <= MAX_URL },
            (o.int("count") ?: 0).coerceIn(0, 1_000_000),
        )
    }

private fun parseProfileArtists(element: JsonElement?): List<PublicProfileArtist> =
    (element as? JsonArray).orEmpty().take(PROFILE_MAX_ARTISTS).mapNotNull { e ->
        val o = e as? JsonObject ?: return@mapNotNull null
        val name = o.text("name")?.trim()?.takeIf { it.isNotEmpty() }?.take(60) ?: return@mapNotNull null
        PublicProfileArtist(
            name,
            (o.int("count") ?: 0).coerceIn(0, 1_000_000),
            o.text("img")?.takeIf { it.startsWith("https://") && it.length <= MAX_URL },
        )
    }

private fun parsePublicProfile(
    id: String,
    o: JsonObject,
): PublicProfile =
    PublicProfile(
        id = id,
        name = o.text("name")?.takeIf { it.isNotBlank() }?.take(TOGETHER_MAX_NAME) ?: "?",
        handle = o.text("handle")?.takeIf { it.length in 2..24 },
        avatar = o.text("avatar")?.takeIf { it.startsWith("https://") && it.length <= MAX_URL },
        sinceMs = o.long("since") ?: 0L,
        libSongs = (o.int("libSongs") ?: 0).coerceIn(0, 10_000_000),
        libLists = (o.int("libLists") ?: 0).coerceIn(0, 10_000_000),
        libLikes = (o.int("libLikes") ?: 0).coerceIn(0, 10_000_000),
        totalPlays = (o.int("totalPlays") ?: 0).coerceIn(0, 10_000_000),
        topArtist = o.text("topArtist")?.takeIf { it.isNotBlank() }?.take(60),
        persona = o.text("persona")?.takeIf { it.isNotBlank() }?.take(24),
        hourly = parseSeries(o["hourly"], 24),
        weekly = parseSeries(o["weekly"], 7),
        uniqueTracks = (o.int("uniqueTracks") ?: 0).coerceIn(0, 10_000_000),
        uniqueArtists = (o.int("uniqueArtists") ?: 0).coerceIn(0, 10_000_000),
        activeDays = (o.int("activeDays") ?: 0).coerceIn(0, 366),
        newTracks = (o.int("newTracks") ?: 0).coerceIn(0, 10_000_000),
        minutes = (o.int("minutes") ?: 0).coerceIn(0, 10_000_000),
        plays = (o.int("plays") ?: 0).coerceIn(0, 10_000_000),
        songs = parseProfileSongs(o["songs"]),
        artists = parseProfileArtists(o["artists"]),
    )

private fun parseSeries(
    element: JsonElement?,
    len: Int,
): List<Int> {
    val arr = element as? JsonArray ?: return emptyList()
    if (arr.size != len) return emptyList()
    return arr.map { ((it as? JsonPrimitive)?.content?.toIntOrNull() ?: 0).coerceIn(0, 1_000_000) }
}
