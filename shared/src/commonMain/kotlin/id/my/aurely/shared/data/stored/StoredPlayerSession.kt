package id.my.aurely.shared.data.stored

import id.my.aurely.shared.data.dto.asObjectOrNull
import id.my.aurely.shared.data.dto.isJsonTrue
import id.my.aurely.shared.data.dto.numberOrNull
import id.my.aurely.shared.data.dto.stringOrNull
import id.my.aurely.shared.domain.player.CROSSFADE_OPTIONS_S
import id.my.aurely.shared.domain.player.DEFAULT_CROSSFADE_S
import id.my.aurely.shared.domain.player.PlayerPrefs
import id.my.aurely.shared.domain.player.RepeatMode
import id.my.aurely.shared.domain.player.SavedSession
import id.my.aurely.shared.domain.track.Track
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlin.math.floor

private fun JsonElement?.integerOrNull(): Double? {
    val d = numberOrNull() ?: return null
    return if (d.isFinite() && d == floor(d)) d else null
}

fun readPlayerPrefs(value: JsonElement?): PlayerPrefs {
    val obj = value.asObjectOrNull() ?: return PlayerPrefs()
    val crossfade = obj["crossfadeSeconds"].integerOrNull()
    return PlayerPrefs(
        shuffle = obj["shuffle"].isJsonTrue(),
        repeat = RepeatMode.fromStoredName(obj["repeat"].stringOrNull()),
        crossfadeSeconds = CROSSFADE_OPTIONS_S.firstOrNull { it.toDouble() == crossfade } ?: DEFAULT_CROSSFADE_S,
    )
}

fun readPlayerSession(
    queue: JsonElement?,
    position: JsonElement?,
): SavedSession? {
    val raw = queue.asObjectOrNull() ?: return null
    val items = raw["tracks"] as? JsonArray ?: return null

    val tracks = ArrayList<Track>(items.size)
    val seen = HashSet<String>()
    for (item in items) {
        val track = parseStoredTrack(item) ?: return null
        if (!seen.add(track.id.value)) return null
        tracks.add(track)
    }
    val indexValue = raw["index"].integerOrNull() ?: return null
    if (indexValue < 0.0 || indexValue >= tracks.size) return null
    val index = indexValue.toInt()

    return SavedSession(
        queue = tracks,
        index = index,
        shuffleOrder = readShuffleOrder(raw["shuffleOrder"], tracks.size),
        positionSeconds = readPosition(position, tracks[index].id.value),
    )
}

private fun readShuffleOrder(
    value: JsonElement?,
    size: Int,
): List<Int>? {
    val array = value as? JsonArray ?: return null
    if (array.size != size) return null
    val order = ArrayList<Int>(size)
    val seen = HashSet<Int>()
    for (element in array) {
        val n = element.integerOrNull() ?: return null
        if (n < 0.0 || n >= size) return null
        val i = n.toInt()
        if (!seen.add(i)) return null
        order.add(i)
    }
    return order
}

private fun readPosition(
    position: JsonElement?,
    activeId: String,
): Double {
    val obj = position.asObjectOrNull() ?: return 0.0
    if (obj["trackId"].stringOrNull() != activeId) return 0.0
    val seconds = obj["seconds"].numberOrNull() ?: return 0.0
    return if (seconds.isFinite() && seconds > 0.0) seconds else 0.0
}

fun readSavedPositionAt(position: JsonElement?): Double {
    val at = position.asObjectOrNull()?.get("at").numberOrNull() ?: return 0.0
    return if (at.isFinite()) at else 0.0
}
